package io.github.kastient.hologramsplus.config;

import java.util.List;

public record Hologram(String id, boolean enabled, String world, double x, double y, double z,
                       float yaw, float pitch, Mode mode, float scale,
                       double distance, Style style, List<String> lines) {
    public enum Mode { FIXED, HORIZONTAL, FULL }
    public enum Panel { FULL, LINES, COLUMNS }
    public enum Corners { SQUARE, CUT }
    public record Background(boolean enabled, Panel mode, int rgb, int opacity, Corners corners) {
        public static final Background DEFAULT = new Background(false,Panel.FULL,0x000000,65,Corners.CUT);
        public boolean visible() { return enabled && opacity > 0; }
    }
    public enum Align { LEFT, CENTER, RIGHT }
    public record Table(List<Align> align, int gap, int titleScale, boolean header,
                        int backing, int padding, int headerOpacity, int bodyOpacity) {
        public static final Table DEFAULT = new Table(List.of(),2,1,true,-1,0,100,100);
        public Table { align = List.copyOf(align); }
        public Align alignment(int col) { return align.isEmpty() ? Align.CENTER : align.get(col); }
    }
    public record Style(float spacing, boolean shadow, Background background, List<Integer> columns, Table table, List<Integer> noBackground) {
        public Style { columns = List.copyOf(columns); noBackground = List.copyOf(noBackground); }
        public Style(float spacing, boolean shadow, Background background) {
            this(spacing,shadow,background,List.of(),Table.DEFAULT,List.of());
        }
        public Style(float spacing, boolean shadow) { this(spacing,shadow,Background.DEFAULT); }
    }

    public Hologram {
        lines = List.copyOf(lines);
    }
    public static Hologram atPlayer(String id, String world, double x, double eyeY, double z, double lookYaw) {
        // Align near-cardinal views to the wall, retain intentional diagonal placements.
        double angle = ((lookYaw + 180) % 360 + 360) % 360;
        double axis = Math.round(angle / 90) * 90;
        float facing = (float)(Math.abs(axis-angle) <= 5 ? axis % 360 : angle);
        return create(id,world,x,eyeY,z,facing);
    }

    public static Hologram create(String id, String world, double x, double y, double z, float yaw) {
        return new Hologram(id, true, world, x, y, z, yaw, 0, Mode.FIXED, 1, 32,
                new Style(1.35f, true), List.of("&f" + id));
    }
}
