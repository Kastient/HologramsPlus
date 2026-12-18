package io.github.kastient.hologramsplus.runtime;

import cn.nukkit.Server;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.entity.custom.EntityManager;
import cn.nukkit.entity.data.EntityMetadata;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.*;
import io.github.kastient.hologramsplus.render.PanelLayer;
import java.util.*;
import java.util.function.Consumer;

/** Client-only rectangles. No world actors, collision, AI or server tick tasks. */
public final class PanelPackets {
    static final String TYPE="hologramsplus:panel";
    static final UUID PACK=UUID.fromString("defa1bfa-9af1-4ec3-8dba-cc71b215a21f");
    private static boolean available;
    private PanelPackets() {}

    // A definition for the login registry only. There is deliberately no world
    // factory or summon command for this per-viewer packet entity.
    public static final class PanelEntity extends Entity implements CustomEntity {
        private static final EntityDefinition DEFINITION =
                new EntityDefinition(TYPE,"",false,"",PanelEntity.class);
        public PanelEntity(FullChunk chunk,CompoundTag nbt) { super(chunk,nbt); }
        @Override public EntityDefinition getEntityDefinition() { return DEFINITION; }
        @Override public int getNetworkId() { return DEFINITION.getRuntimeId(); }
    }

    public static boolean register(Server server) {
        available = server.getResourcePackManager().getPackById(PACK)!=null;
        if(!available) return false;
        try {
            registerIdentifiers(server);
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            available = false;
            server.getLogger().warning("HologramsPlus could not register backgrounds. " + e);
            return false;
        }
    }

    // Only inspect the server API at startup. MOT delegates the login packet to
    // EntityManager. Lumi uses the entity registry only with experiments enabled.
    private static void registerIdentifiers(Server server) throws ReflectiveOperationException {
        var definition = PanelEntity.DEFINITION;
        definition.getNetworkTag().putBoolean("summonable",false);
        Class<?> registries;
        try {
            registries = Class.forName("cn.nukkit.registry.Registries");
        } catch (ClassNotFoundException mot) {
            var manager = EntityManager.get();
            var lookup = manager.getClass().getMethod("getDefinition",String.class);
            if (lookup.invoke(manager,TYPE) == null) manager.registerDefinition(definition);
            if (lookup.invoke(manager,TYPE) == null)
                throw new IllegalStateException("Nukkit-MOT rejected the panel definition");
            return;
        }
        var settings = server.getClass().getMethod("getSettings").invoke(server);
        var features = settings.getClass().getMethod("features").invoke(settings);
        if ((boolean) features.getClass().getMethod("enableExperimentMode").invoke(features)) {
            var registry = registries.getField("ENTITY").get(null);
            var api = registry.getClass();
            if (api.getMethod("getCustomEntityDefinition",String.class).invoke(registry,TYPE) == null)
                api.getMethod("registerCustomEntityDefinition",EntityDefinition.class).invoke(registry,definition);
            api.getMethod("buildNetworkIdentifiersCache").invoke(registry);
            return;
        }
        int rid=definition.getRuntimeId();
        for(int protocol : ProtocolInfo.SUPPORTED_PROTOCOLS) {
            if(protocol<685) continue;
            var idList=Entity.getEntityIdentifiers(protocol).getList("idlist",CompoundTag.class);
            if(idList.getAll().stream().anyMatch(tag->TYPE.equals(tag.getString("id")))) continue;
            var tag=new CompoundTag().putString("id",TYPE).putString("bid","")
                    .putBoolean("hasspawnegg",false).putBoolean("summonable",false).putInt("rid",rid);
            Entity.registerEntityIdentifier(TYPE,rid,tag,protocol);
        }
    }

    record Point(float x,float y,float z,float yaw,float pitch) {}

    static Point point(Frame f,Pose pose,double right,double up,double normal) {
        var h=f.h();
        float yaw=f.follows()?pose.yaw():f.modelYaw();
        float pitch=f.follows()?pose.pitch():f.tilt();
        double a=Math.toRadians(yaw), b=Math.toRadians(pitch);
        double forward=normal*Math.cos(b)-up*Math.sin(b);
        return new Point((float)(h.x()+right*Math.cos(a)-forward*Math.sin(a)),
                (float)(h.y()+up*Math.cos(b)+normal*Math.sin(b)),
                (float)(h.z()+right*Math.sin(a)+forward*Math.cos(a)),yaw,pitch);
    }

    static Point text(Frame f,Pose pose) {
        // Leave the plate at the configured plane. Walls can be as close as 0.002 blocks.
        return point(f,pose,0,0,f.image().panels().isEmpty()?0:0.012);
    }

    private static Point centre(Frame f,Pose pose,PanelLayer rect) {
        double unit=0.032*f.h().scale();
        return point(f,pose,rect.x()*unit,rect.y()*unit,0);
    }

    static int variant(PanelLayer rect,float pitch) {
        return rect.opacity()+(rect.cut()?128:0)+256*Math.round((pitch+90)*100);
    }

    static AddEntityPacket add(long eid,Frame f,Pose pose,PanelLayer rect) {
        var p=centre(f,pose,rect);
        var pk=new AddEntityPacket();
        pk.entityUniqueId=pk.entityRuntimeId=eid;
        pk.id=TYPE;
        pk.x=p.x; pk.y=p.y; pk.z=p.z;
        pk.yaw=pk.headYaw=pk.bodyYaw=p.yaw;
        pk.metadata=metadata(f,pose,rect);
        return pk;
    }

    private static EntityMetadata metadata(Frame f,Pose pose,PanelLayer rect) {
        return new EntityMetadata()
                .putLong(Entity.DATA_FLAGS,(1L<<Entity.DATA_FLAG_SILENT)|(1L<<Entity.DATA_FLAG_IMMOBILE))
                .putFloat(Entity.DATA_SCALE,0.512f*f.h().scale())
                .putFloat(Entity.DATA_BOUNDING_BOX_WIDTH,0).putFloat(Entity.DATA_BOUNDING_BOX_HEIGHT,0)
                .putInt(Entity.DATA_VARIANT,variant(rect,f.follows()?pose.pitch():f.tilt()))
                .putInt(Entity.DATA_MARK_VARIANT,rect.width()+8192*rect.height())
                .putInt(Entity.DATA_SKIN_ID,rect.rgb());
    }

    static final class View {
        private final Consumer<DataPacket> send;
        private long[] ids=new long[0];
        private Frame frame;
        private Pose last;
        View(Consumer<DataPacket> send) { this.send=send; }

        void clear() {
            for(long id:ids) {
                var pk=new RemoveEntityPacket();
                pk.eid=id;
                send.accept(pk);
            }
            ids=new long[0];
            frame=null;
            last=null;
        }

        void apply(Frame next,Pose pose) {
            if(!available || next.image().panels().isEmpty()) {
                if(frame!=null) clear();
                return;
            }
            var layers=next.image().panels();
            if(frame!=null && next.compatible(frame) && next.h().scale()==frame.h().scale()
                    && layers.size()==ids.length) {
                var old=frame.image().panels();
                for(int i=0;i<ids.length;i++) {
                    var before=old.get(i);
                    var after=layers.get(i);
                    if(before.equals(after)) continue;
                    if(before.x()!=after.x() || before.y()!=after.y()) {
                        var remove=new RemoveEntityPacket();
                        remove.eid=ids[i];
                        send.accept(remove);
                        ids[i]=TilePackets.nextId();
                        send.accept(add(ids[i],next,pose,after));
                    } else {
                        // Only the changed layer needs a new texture selection.
                        var change=new SetEntityDataPacket();
                        change.eid=ids[i];
                        change.metadata=metadata(next,pose,after);
                        send.accept(change);
                    }
                }
                frame=next;
                move(pose);
                return;
            }
            clear();
            frame=next;
            ids=new long[layers.size()];
            for(int i=0;i<ids.length;i++) {
                ids[i]=TilePackets.nextId();
                send.accept(add(ids[i],next,pose,layers.get(i)));
            }
            last=pose;
        }

        void move(Pose pose) {
            if(frame==null || pose.closeTo(last)) return;
            for(int i=0;i<ids.length;i++) {
                var rect=frame.image().panels().get(i);
                var p=centre(frame,pose,rect);
                var pk=new MoveEntityAbsolutePacket();
                pk.eid=ids[i];
                pk.x=p.x; pk.y=p.y; pk.z=p.z;
                pk.yaw=pk.headYaw=p.yaw;
                pk.teleport=pk.forceCompletion=true;
                send.accept(pk);
                if(last.pitch()!=pose.pitch()) {
                    var tilt=new SetEntityDataPacket();
                    tilt.eid=ids[i];
                    tilt.metadata=new EntityMetadata().putInt(Entity.DATA_VARIANT,variant(rect,p.pitch));
                    send.accept(tilt);
                }
            }
            last=pose;
        }
    }
}
