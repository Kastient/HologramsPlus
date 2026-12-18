package io.github.kastient.hologramsplus.runtime;

import cn.nukkit.network.protocol.PlayerListPacket;
import cn.nukkit.network.protocol.PlayerSkinPacket;
import cn.nukkit.utils.SerializedImage;
import java.lang.reflect.*;
import java.util.UUID;

/** Lumi moved Skin into a subpackage. Resolve the packet's actual type once. */
final class SkinAdapter {
    private SkinAdapter() {}
    private static final Field SKIN;
    private static final Constructor<?> NEW_SKIN;
    private static final Constructor<PlayerListPacket.Entry> ENTRY;
    private static final Method ID, FULL_ID, PATCH, GEOMETRY, VERSION, PIXELS, TRUSTED;

    static {
        try {
            SKIN = PlayerSkinPacket.class.getField("skin");
            var type = SKIN.getType();
            NEW_SKIN = type.getConstructor();
            ENTRY = PlayerListPacket.Entry.class.getConstructor(UUID.class,long.class,String.class,type,String.class);
            ID = type.getMethod("setSkinId",String.class);
            FULL_ID = type.getMethod("setFullSkinId",String.class);
            PATCH = type.getMethod("setSkinResourcePatch",String.class);
            GEOMETRY = type.getMethod("setGeometryData",String.class);
            VERSION = type.getMethod("setGeometryDataEngineVersion",String.class);
            PIXELS = type.getMethod("setSkinData",SerializedImage.class);
            TRUSTED = type.getMethod("setTrusted",boolean.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    static Object create(String id, String geometry, SerializedImage pixels) {
        try {
            var skin = NEW_SKIN.newInstance();
            ID.invoke(skin,id);
            FULL_ID.invoke(skin,id);
            PATCH.invoke(skin,"{\"geometry\":{\"default\":\"geometry."+id+"\"}}");
            GEOMETRY.invoke(skin,geometry);
            VERSION.invoke(skin,"0.0.0");
            PIXELS.invoke(skin,pixels);
            TRUSTED.invoke(skin,true);
            return skin;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create hologram skin",e);
        }
    }

    static PlayerListPacket.Entry entry(UUID uuid,long eid,Object skin) {
        try {
            return ENTRY.newInstance(uuid,eid,"",skin,"");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create player list entry",e);
        }
    }

    static void attach(PlayerSkinPacket packet,Object skin) {
        try {
            SKIN.set(packet,skin);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot update hologram skin",e);
        }
    }
}
