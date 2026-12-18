package io.github.kastient.hologramsplus.runtime;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.data.EntityMetadata;
import cn.nukkit.item.Item;
import cn.nukkit.network.protocol.*;
import io.github.kastient.hologramsplus.config.Hologram;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

final class TilePackets {
    private static final AtomicLong NEXT = new AtomicLong(900_000_000L);
    static long nextId() { return NEXT.incrementAndGet(); }
    final UUID uuid = UUID.randomUUID();
    final long eid = nextId();

    // Put every tile in the same model space. Moving separate player bodies around
    // the viewer makes Bedrock turn each one into its own direction of travel.
    static Object skin(Frame frame, int index) {
        var image = frame.image();
        var tile = image.tiles().get(index);
        int x = Math.round(tile.offsetXFromCenterPx() - tile.usedW()/2f);
        int y = Math.round(tile.offsetYFromCenterPx() - tile.usedH()/2f);
        int bounds = 2 + (int)Math.ceil(Math.hypot(image.totalW(),image.totalH()) / 16);
        // Do not attach fixed displays to the animated torso or head.
        String bone = frame.follows() ? "head" : "hp_panel";
        float yaw = frame.modelYaw();
        String id = "hologramsplus_" + tile.textureId() + "_" + bone + "_" + Integer.toHexString(Float.floatToIntBits(yaw)) + "_" + Integer.toHexString(x) + "_"
                + Integer.toHexString(y) + "_" + bounds + "_" + Integer.toHexString(Float.floatToIntBits(frame.tilt()));
        String geometry = """
                {"format_version":"1.12.0","minecraft:geometry":[{"description":{
                "identifier":"geometry.%s","texture_width":128,"texture_height":128,
                "visible_bounds_width":%d,"visible_bounds_height":%d,"visible_bounds_offset":[0,0,0]},
                "bones":[{"name":"hp_mount","pivot":[0,0,0],"rotation":[0,%s,0]},
                {"name":"%s","parent":"hp_mount","pivot":[0,0,0],"rotation":[%s,0,0],
                "cubes":[{"origin":[%d,%d,0],"size":[64,128,0],"uv":[0,0]}]}]}]}
                """.formatted(id,bounds,bounds,yaw,bone,-frame.tilt(),x,y);
        return SkinAdapter.create(id,geometry,tile.image());
    }

    PlayerListPacket.Entry register(Object skin) {
        return SkinAdapter.entry(uuid,eid,skin);
    }

    static PlayerListPacket list(boolean add, PlayerListPacket.Entry[] entries) {
        var pk = new PlayerListPacket();
        pk.type = add ? PlayerListPacket.TYPE_ADD : PlayerListPacket.TYPE_REMOVE;
        pk.entries = entries;
        return pk;
    }

    private static EntityMetadata metadata(float scale, boolean follow, int protocol) {
        long flags = 1L << Entity.DATA_FLAG_SILENT;
        if (!follow) flags |= 1L << Entity.DATA_FLAG_IMMOBILE;
        if (scale == 0) flags |= 1L << Entity.DATA_FLAG_INVISIBLE;
        var data = new EntityMetadata().putLong(Entity.DATA_FLAGS,flags).putFloat(Entity.DATA_SCALE,scale)
                .putFloat(Entity.DATA_BOUNDING_BOX_WIDTH,0).putFloat(Entity.DATA_BOUNDING_BOX_HEIGHT,0)
                .putString(Entity.DATA_NAMETAG,"").putByte(Entity.DATA_ALWAYS_SHOW_NAMETAG,0);
        if (follow && protocol >= ProtocolInfo.v1_21_90) {
            data.putLong(Entity.DATA_FLAGS_EXTENDED,1L << (Entity.DATA_FLAG_BODY_ROTATION_ALWAYS_FOLLOWS_HEAD - 64));
        }
        return data;
    }

    AddPlayerPacket spawn(Frame frame, PanelPackets.Point point, Pose pose, int protocol) {
        var pk = new AddPlayerPacket();
        pk.uuid = uuid;
        pk.entityUniqueId = pk.entityRuntimeId = eid;
        pk.username = pk.platformChatId = pk.deviceId = "";
        // Keep even the fallback player model away from the sign during skin decoding.
        pk.x = (float)point.x(); pk.y = (float)point.y() - 64; pk.z = (float)point.z();
        pk.yaw = pk.headYaw = pose.yaw();
        pk.pitch = frame.h().mode() == Hologram.Mode.FULL ? -pose.pitch() : 0;
        pk.item = Item.AIR_ITEM;
        pk.metadata = metadata(0,frame.h().mode()!=Hologram.Mode.FIXED,protocol);
        pk.buildPlatform = -1;
        return pk;
    }

    MoveEntityAbsolutePacket move(Frame frame, PanelPackets.Point point, Pose pose) {
        var pk = new MoveEntityAbsolutePacket();
        pk.eid = eid;
        // Player movement uses the base offset of EntityHuman (1.62), unlike AddPlayer.
        pk.x = (float)point.x(); pk.y = (float)point.y() + 1.62f; pk.z = (float)point.z();
        pk.yaw = pk.headYaw = pose.yaw();
        pk.pitch = frame.h().mode() == Hologram.Mode.FULL ? -pose.pitch() : 0;
        pk.teleport = true;
        pk.forceCompletion = true;
        pk.onGround = true;
        return pk;
    }

    SetEntityDataPacket reveal(Frame frame, int protocol) {
        var pk = new SetEntityDataPacket();
        pk.eid = eid;
        pk.metadata = metadata(0.032f * 16 / 0.9375f * frame.h().scale() / frame.image().density(),frame.follows(),protocol);
        return pk;
    }

    PlayerSkinPacket repaint(Object skin) {
        var pk = new PlayerSkinPacket();
        pk.uuid = uuid;
        SkinAdapter.attach(pk,skin);
        pk.newSkinName = pk.oldSkinName = "";
        return pk;
    }

    RemoveEntityPacket remove() {
        var pk = new RemoveEntityPacket();
        pk.eid = eid;
        return pk;
    }
}
