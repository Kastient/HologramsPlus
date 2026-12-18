package io.github.kastient.hologramsplus.runtime;

import io.github.kastient.hologramsplus.config.Hologram;
import io.github.kastient.hologramsplus.render.CanvasFontRenderer.RenderedCanvas;

record Frame(Hologram h, RenderedCanvas image) {
    int size() { return image.tiles().size(); }
    boolean follows() { return h.mode() != Hologram.Mode.FIXED; }
    // A fixed panel is authored in model space. The carrier never turns.
    float modelYaw() { return follows() ? 0 : (float)Math.IEEEremainder(h.yaw(),360); }
    float tilt() { return follows() ? 0 : h.pitch(); }

    // A lateral teleport can turn an existing Bedrock player toward its motion.
    // Rebuild at the new centre like a yaw edit, using only vertical reveal moves.
    // Placeholder-only changes still reuse matching tiles.
    boolean compatible(Frame old) {
        return old != null && h.world().equals(old.h.world())
                && h.x()==old.h.x() && h.y()==old.h.y() && h.z()==old.h.z()
                && image.panels().isEmpty()==old.image.panels().isEmpty()
                && image.cols() == old.image.cols() && image.rows() == old.image.rows()
                && image.density() == old.image.density() && h.mode() == old.h.mode() && modelYaw() == old.modelYaw()
                && tilt() == old.tilt() && h.lines().equals(old.h.lines());
    }

    boolean samePixels(Frame old, int i) {
        return image == old.image || image.tiles().get(i).textureId().equals(old.image.tiles().get(i).textureId());
    }
}
