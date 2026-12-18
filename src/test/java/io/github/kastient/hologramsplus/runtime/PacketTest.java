package io.github.kastient.hologramsplus.runtime;

import cn.nukkit.network.protocol.*;
import io.github.kastient.hologramsplus.config.Hologram;
import io.github.kastient.hologramsplus.render.CanvasFontRenderer;
import java.util.*;

public final class PacketTest {
    static Object property(Object skin,String name) throws Exception {
        return skin.getClass().getMethod(name).invoke(skin);
    }
    static Object skinOf(PlayerListPacket.Entry entry) throws Exception {
        return entry.getClass().getField("skin").get(entry);
    }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static Hologram model(Hologram.Mode mode) {
        return new Hologram("test",true,"world",0,70,0,0,0,mode,1,32,
                new Hologram.Style(1.35f,true),List.of("test"));
    }
    public static void run() throws Exception {
        var fonts = new CanvasFontRenderer();
        try (var a = PacketTest.class.getResourceAsStream("/font.png");
             var b = PacketTest.class.getResourceAsStream("/font_metrics.csv")) { fonts.load(a,b); }
        var h = model(Hologram.Mode.FULL);
        var image = fonts.render(h.style(),List.of("Тестовая строка 000000","❶","❷","❸","❹","❺","❻"));
        var next = fonts.render(h.style(),List.of("Тестовая строка 000001","❶","❷","❸","❹","❺","❻"));
        var large = fonts.render(h.style(),List.of("Очень длинная строка для нового теста ❶❷❸❹","❶","❷","❸","❹","❺","❻"));
        check(image.tiles().size()>1 && image.rows()>1 && large.tiles().size()>image.tiles().size());
        check(Pose.forViewer(model(Hologram.Mode.HORIZONTAL),1,100,0,0).pitch()==0);
        check(Pose.forViewer(h,0,90,0,0).pitch()==90);
        check(Pose.forViewer(h,0,10,0,0).pitch()==-90);
        var hor = model(Hologram.Mode.HORIZONTAL);
        check(Pose.forViewer(hor,1,120,0,0).equals(Pose.forViewer(hor,1,0,0,0)));
        check(Math.abs(Pose.forViewer(hor,0.01,70,-1,179).yaw()-179)<2);
        // All cube edges touch exactly in local space, independent of observer pose.
        var f = new Frame(h,image);
        for (int i=0;i<f.size();i++) {
            var skin = TilePackets.skin(f,i);
            var desc = com.google.gson.JsonParser.parseString((String)property(skin,"getGeometryData")).getAsJsonObject()
                    .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            var bone = desc.getAsJsonArray("bones").get(1).getAsJsonObject();
            var pos = bone.getAsJsonArray("cubes").get(0).getAsJsonObject().getAsJsonArray("origin");
            check(pos.get(0).getAsInt()==i%image.cols()*64-image.totalW()/2);
            check(pos.get(1).getAsInt()==image.totalH()/2-(1+i/image.cols())*128);
            check(bone.get("name").getAsString().equals("head"));
        }
        Frame previous = null;
        for(float angle : new float[]{0,25,45,47,89,90,95,135,180,181,225,270,359,360,-90,720.25f}) {
            var fixed = new Frame(Hologram.create("top","world",0,70,0,angle),image);
            check(!fixed.compatible(previous));
            for(int i=0;i<fixed.size();i++) {
                var skin=TilePackets.skin(fixed,i);
                var bones=com.google.gson.JsonParser.parseString((String)property(skin,"getGeometryData")).getAsJsonObject()
                        .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
                float actual=bones.get(0).getAsJsonObject().getAsJsonArray("rotation").get(1).getAsFloat();
                check(Math.IEEEremainder(actual-angle,360)==0 && (boolean)property(skin,"isValid"));
                if(previous!=null) check(!property(skin,"getSkinId").equals(property(TilePackets.skin(previous,i),"getSkinId")));
                check(Pose.forViewer(fixed.h(),13,85,5,0).yaw()==0);
            }
            previous=fixed;
        }
        System.out.println("FIXED_GEOMETRY_OK");
        var protocols = ProtocolInfo.SUPPORTED_PROTOCOLS.stream().filter(n -> n>=685).distinct().sorted().toList();
        check(protocols.contains(685) && protocols.contains(ProtocolInfo.CURRENT_PROTOCOL));
        for (int protocol : protocols) {
            var packets = new ArrayList<DataPacket>();
            TileView view = new TileView(packet -> {
                packet.protocol = protocol;
                packet.tryEncode();
                check(packet.getBuffer().length>1);
                packets.add(packet);
            },protocol);
            var shade = new Hologram.Background(true,Hologram.Panel.FULL,0,35,Hologram.Corners.CUT);
            var styled = new Hologram.Style(1.35f,true,shade);
            var text = fonts.render(styled,List.of("ABC123"));
            var pointH = Hologram.create("top","world",14.998,81,46.5,90);
            var panelFrame = new Frame(pointH,text);
            // The local Entity idlist can be correct while the client receives no panel.
            var login=new AvailableEntityIdentifiersPacket();
            login.protocol=protocol;
            login.tryEncode();
            var stream=new cn.nukkit.utils.BinaryStream();
            stream.setBuffer(login.getBuffer());
            check(stream.getUnsignedVarInt()==login.packetId());
            var root=(cn.nukkit.nbt.tag.CompoundTag)cn.nukkit.nbt.NBTIO.readNetwork(
                    new java.io.ByteArrayInputStream(stream.get()));
            var registered=root.getList("idlist",cn.nukkit.nbt.tag.CompoundTag.class).getAll();
            var panels=registered.stream().filter(it->it.getString("id").equals(PanelPackets.TYPE)).toList();
            check(panels.size()==1 && !panels.getFirst().getBoolean("summonable"));
            int rid=panels.getFirst().getInt("rid");
            check(registered.stream().filter(it->it.getInt("rid")==rid).count()==1);
            view.submit(panelFrame,0);
            for(int n=0;n<=5;n++) view.tick(n,11,81,46);
            var alpha=packets.stream().filter(AddEntityPacket.class::isInstance)
                    .map(AddEntityPacket.class::cast).findFirst().orElseThrow();
            check(PanelPackets.TYPE.equals(alpha.id) && alpha.yaw==90 && alpha.x==(float)pointH.x());
            check(alpha.metadata.getInt(cn.nukkit.entity.Entity.DATA_VARIANT)%256==128+35);
            var rect=text.panels().getFirst();
            check(alpha.metadata.getInt(cn.nukkit.entity.Entity.DATA_MARK_VARIANT)==rect.height()*8192+rect.width());
            packets.clear();
            view.submit(new Frame(pointH,fonts.render(styled,List.of("ABC124"))),6);
            view.tick(6,11,81,46);
            check(packets.stream().noneMatch(pk->pk instanceof AddEntityPacket || pk instanceof RemoveEntityPacket));
            packets.clear();
            var brighter = new Hologram.Style(1.35f,true,new Hologram.Background(true,Hologram.Panel.FULL,
                    0,60,Hologram.Corners.CUT));
            var changedPanel=new Hologram("top",true,"world",14.998,81,46.5,90,0,Hologram.Mode.FIXED,
                    1,32,brighter,pointH.lines());
            view.submit(new Frame(changedPanel,fonts.render(brighter,List.of("ABC124"))),7);
            view.tick(7,11,81,46);
            check(packets.size()==1 && packets.getFirst() instanceof SetEntityDataPacket change &&
                    change.eid==alpha.entityRuntimeId &&
                    change.metadata.getInt(cn.nukkit.entity.Entity.DATA_VARIANT)%128==60);
            view.clear();
            check(packets.stream().anyMatch(pk->pk instanceof RemoveEntityPacket rm && rm.eid==alpha.entityRuntimeId));
            Set<Long> live = new HashSet<>();
            for (double[] point : new double[][]{{14.995,81,3.5},{14.995,80.5,3.5},{14.995,81,3.5},
                    {14.2,81,3.5},{14.2,81,3.2},{14.995,80.5,3.5}}) {
                packets.clear();
                var panel = Hologram.create("top","world",point[0],point[1],point[2],90);
                view.submit(new Frame(panel,image),0);
                for (int n=0;n<=5;n++) view.tick(n,11,81,3);
                Set<Long> fresh = new HashSet<>(), moved = new HashSet<>();
                check(packets.getFirst() instanceof PlayerListPacket);
                for (var pk : packets) {
                    if (pk instanceof AddPlayerPacket add)
                        check(add.x==(float)panel.x() && add.z==(float)panel.z() &&
                                !live.contains(add.entityRuntimeId) && fresh.add(add.entityRuntimeId));
                    if (pk instanceof MoveEntityAbsolutePacket abs)
                        check(abs.x==(float)panel.x() && abs.z==(float)panel.z() && abs.y==(float)panel.y()+1.62f
                                && abs.yaw==0 && abs.headYaw==0 && abs.pitch==0 && moved.add(abs.eid));
                    if (pk instanceof RemoveEntityPacket remove) check(live.remove(remove.eid));
                }
                check(live.isEmpty() && fresh.size()==image.tiles().size() && moved.equals(fresh));
                live = fresh;
            }
            view.clear();
            // Replay consecutive edits to the same file with identical pixels.
            long startTick = 0;
            for (float angle : new float[]{90,95,180,270}) {
                var sign = Hologram.create("top","world",0,70,0,angle);
                packets.clear();
                view.submit(new Frame(sign,image),startTick);
                for (int n=0;n<=5;n++) view.tick(startTick+n,1,80,10);
                var first=(PlayerListPacket)packets.getFirst();
                check(first.type==PlayerListPacket.TYPE_ADD);
                var mount=com.google.gson.JsonParser.parseString((String)property(skinOf(first.entries[0]),"getGeometryData"))
                        .getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                        .getAsJsonArray("bones").get(0).getAsJsonObject();
                check(Math.IEEEremainder(mount.getAsJsonArray("rotation").get(1).getAsFloat()-angle,360)==0);
                for (var pk : packets) if (pk instanceof MoveEntityAbsolutePacket abs)
                    check(abs.yaw==0 && abs.headYaw==0 && abs.pitch==0);
                packets.clear();
                view.tick(startTick+6,-10,60,0);
                check(packets.isEmpty());
                startTick+=7;
            }
            view.submit(new Frame(hor,image),0);
            for (int n=0;n<=5;n++) view.tick(n,0,70,10);
            for (int i=1;i<=256;i++) {
                packets.clear();
                double angle=i*360.0/256;
                double r=Math.toRadians(angle);
                view.tick(i+5,-10*Math.sin(r),70+i%20,10*Math.cos(r));
                check(packets.size()==image.tiles().size());
                for (var pk : packets) {
                    var absolute = (MoveEntityAbsolutePacket)pk;
                    check(absolute.pitch==0 && absolute.yaw==absolute.headYaw);
                    byte[] buf=pk.getBuffer();
                    check((buf[buf.length-1]&255)==(i&255) && (buf[buf.length-2]&255)==(i&255));
                }
            }
            packets.clear();
            view.tick(262,0,118,10);
            check(packets.isEmpty());
            view.clear();
            packets.clear();
            view.submit(new Frame(h,image),0);
            for (int t = 0; t <= 5; t++) view.tick(t,0,70,10);
            int count = image.tiles().size();
            check(packets.stream().filter(AddPlayerPacket.class::isInstance).count()==count);
            check(packets.stream().filter(SetEntityDataPacket.class::isInstance).count()==count);
            for (var pk : packets) {
                if (pk instanceof AddPlayerPacket add) {
                    check(add.metadata.getFloat(cn.nukkit.entity.Entity.DATA_SCALE)==0 && add.y < 20);
                }
                if (pk instanceof PlayerListPacket list && list.type == PlayerListPacket.TYPE_ADD)
                    for (var entry : list.entries) check((boolean)property(skinOf(entry),"isValid"));
                if (pk instanceof MoveEntityAbsolutePacket move)
                    check(move.teleport && move.forceCompletion && move.x==0 && move.z==0 && move.y==71.62f);
            }
            packets.clear();
            view.tick(6,0,70,10);
            check(packets.isEmpty());
            view.tick(7,10,80,0);
            check(packets.size()==count);
            for (var pk : packets) {
                var move = (MoveEntityAbsolutePacket)pk;
                check(move.yaw==-90 && move.pitch==-45 && move.x==0 && move.y==71.62f && move.z==0);
            }
            packets.clear();
            view.submit(new Frame(h,next),8);
            view.tick(8,10,80,0);
            check(!packets.isEmpty() && packets.size()<count && packets.stream().allMatch(PlayerSkinPacket.class::isInstance));
            packets.clear();
            view.submit(new Frame(h,large),9);
            for (int t = 9; t < 14; t++) view.tick(t,10,80,0);
            check(packets.stream().noneMatch(RemoveEntityPacket.class::isInstance));
            view.tick(14,10,80,0);
            check(packets.stream().filter(RemoveEntityPacket.class::isInstance).count()==count);
            check(packets.get(packets.size()-2) instanceof RemoveEntityPacket);
            view.clear();
            packets.clear();
            var small = Hologram.atPlayer("top","world",0,70,0,178);
            view.submit(new Frame(small,fonts.render(small.style(),small.lines())),20);
            for(int t=20;t<=25;t++) view.tick(t,0,70,10);
            long original = packets.stream().filter(AddPlayerPacket.class::isInstance)
                    .map(p -> ((AddPlayerPacket)p).entityRuntimeId).findFirst().orElseThrow();
            packets.clear();
            view.submit(new Frame(h,image),26);
            for(int t=26;t<=31;t++) view.tick(t,0,70,10);
            check(packets.stream().anyMatch(p -> p instanceof RemoveEntityPacket r && r.eid==original));
            packets.clear();
            view.submit(new Frame(h,large),32);
            view.tick(33,0,70,10);
            view.clear();
            check(packets.stream().filter(RemoveEntityPacket.class::isInstance).count()==count+large.tiles().size());
        }
        System.out.println("PACKETS_OK "+protocols);
        var frame = new Frame(model(Hologram.Mode.FIXED),image);
        var views = new ArrayList<TileView>();
        int[] sent = {0};
        for (int i=0; i<100; i++) {
            var view = new TileView(packet -> sent[0]++, ProtocolInfo.CURRENT_PROTOCOL);
            views.add(view);
            view.submit(frame,0);
            view.tick(1,0,70,10);
            view.tick(5,0,70,10);
        }
        sent[0] = 0;
        long start = System.nanoTime();
        for (int t=6; t<1006; t++) for (var view : views) view.tick(t,0,70,10);
        check(sent[0]==0);
        System.out.println("IDLE_OK 100 views x 1000 ticks, 0 packets, elapsed ns="+(System.nanoTime()-start));
    }
}
