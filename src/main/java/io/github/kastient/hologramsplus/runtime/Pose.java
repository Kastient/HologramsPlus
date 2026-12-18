package io.github.kastient.hologramsplus.runtime;

import io.github.kastient.hologramsplus.config.Hologram;

public record Pose(float yaw, float pitch) {
    public static Pose forViewer(Hologram h, double x, double eyeY, double z, float fallback) {
        if (h.mode() == Hologram.Mode.FIXED) return new Pose(0,0);
        double dx = x - h.x(), dz = z - h.z();
        double horizontal = Math.hypot(dx,dz);
        float yaw = horizontal < 1e-4 ? fallback : (float)Math.toDegrees(Math.atan2(-dx,dz));
        float pitch = h.mode() == Hologram.Mode.FULL
                ? (float)Math.toDegrees(Math.atan2(eyeY - h.y(), horizontal)) : 0;
        // Keep the short arc across the -180/180 seam.
        return new Pose(fallback + (float)Math.IEEEremainder(yaw-fallback,360),pitch);
    }

    // Bedrock's absolute movement encodes each angle in one byte.
    // Round once here so sub-step movement does not flood the network.
    Pose network() {
        return new Pose(step(yaw),step(pitch));
    }

    private static float step(float angle) {
        return Math.round((float)Math.IEEEremainder(angle,360)/1.40625f)*1.40625f;
    }

    boolean closeTo(Pose other) {
        return other != null && Math.abs(Math.IEEEremainder(yaw-other.yaw,360)) < 0.02
                && Math.abs(pitch-other.pitch) < 0.02;
    }
}
