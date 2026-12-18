package io.github.kastient.hologramsplus.config;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

import static java.nio.file.StandardCopyOption.*;

public final class HologramFiles {
    public record Snapshot(int ticks, Map<String,Hologram> items, boolean autoReload) {
        public Snapshot(int ticks, Map<String,Hologram> items) { this(ticks,items,true); }
    }
    private final Path folder, config, archive;
    private Map<String,Path> paths = Map.of();
    private static final Pattern ID = Pattern.compile("[\\p{L}\\p{N}_-]{1,48}");
    private static final Pattern RESERVED = Pattern.compile("(?i)con|prn|aux|nul|com[1-9]|lpt[1-9]");
    private static final Pattern LINES = Pattern.compile("\\s*lines:\\s*(#.*)?");
    private static final Pattern ITEM = Pattern.compile("^[ \\t]*-(?:\\s.*)?$");

    public HologramFiles(Path root) {
        config = root.resolve("config.yml");
        folder = root.resolve("holograms");
        archive = root.resolve("archive");
    }

    private static Map<?,?> yaml(String text) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        Object result = new Yaml(new SafeConstructor(options)).load(text);
        if (result instanceof Map<?,?> map) return map;
        throw new IllegalArgumentException("Expected a YAML mapping");
    }

    // Only touch the lines key and its list markers. Keep comments, quotes and line endings.
    public static String indent(String text, boolean legacy) {
        String[] rows = text.split("(?<=\n)", -1);
        String prefix = null;
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i].stripTrailing();
            String clean = row.stripLeading();
            if (LINES.matcher(row).matches()) {
                prefix = legacy ? row.substring(0, row.length()-clean.length()) : "";
                rows[i] = prefix + rows[i].stripLeading();
            } else if (prefix != null && !clean.isBlank() && !clean.startsWith("#")) {
                if (ITEM.matcher(row).matches()) rows[i] = prefix + "  " + rows[i].stripLeading();
                else prefix = null;
            }
        }
        return String.join("", rows);
    }

    public static String validId(String id) {
        if (!ID.matcher(id).matches() || RESERVED.matcher(id).matches())
            throw new IllegalArgumentException("Use 1 to 48 letters, digits, underscores or hyphens for the ID");
        return id;
    }

    private static String value(Map<?,?> m, String key, String fallback) {
        if (!m.containsKey(key)) {
            if (fallback != null) return fallback;
            throw new IllegalArgumentException("Missing field " + key);
        }
        Object v = m.get(key);
        if (v == null || v instanceof Collection || v instanceof Map || v.toString().isBlank())
            throw new IllegalArgumentException("Invalid field " + key);
        return v.toString();
    }

    private static boolean flag(Map<?,?> m, String key) {
        return switch (value(m, key, "true").toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException(key + " must be true or false");
        };
    }

    private static double number(Map<?,?> m, String key, Number fallback, double min, double max) {
        try {
            double n = Double.parseDouble(value(m, key, Objects.toString(fallback,null)));
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException(key + " must be between " + min + " and " + max);
    }

    private static Hologram.Background background(Map<?,?> m) {
        var defaults = Hologram.Background.DEFAULT;
        if (!m.containsKey("background")) return defaults;
        if (m.get("background") instanceof Boolean enabled)
            return new Hologram.Background(enabled,defaults.mode(),defaults.rgb(),defaults.opacity(),defaults.corners());
        if (!(m.get("background") instanceof Map<?,?> b))
            throw new IllegalArgumentException("Check indentation under background");
        var mode = switch (value(b,"mode","full").toLowerCase(Locale.ROOT)) {
            case "full" -> Hologram.Panel.FULL;
            case "lines" -> Hologram.Panel.LINES;
            case "columns" -> Hologram.Panel.COLUMNS;
            default -> throw new IllegalArgumentException("background.mode must be full, lines or columns");
        };
        var corners = switch (value(b,"corners","cut").toLowerCase(Locale.ROOT)) {
            case "square" -> Hologram.Corners.SQUARE;
            case "cut" -> Hologram.Corners.CUT;
            default -> throw new IllegalArgumentException("background.corners must be square or cut");
        };
        String color = value(b,"color","#000000");
        if (!color.matches("#[0-9A-Fa-f]{6}"))
            throw new IllegalArgumentException("background.color — use a quoted color such as '#10121A'");
        double opacity = number(b,"opacity",defaults.opacity(),0,100);
        if (opacity != (int)opacity)
            throw new IllegalArgumentException("background.opacity — integer from 0 to 100");
        return new Hologram.Background(flag(b,"enabled"),mode,Integer.parseInt(color.substring(1),16),
                (int)opacity,corners);
    }

    private static List<Integer> columns(Map<?,?> m) {
        if (!m.containsKey("columns")) return List.of();
        if (!(m.get("columns") instanceof List<?> list) || list.size()<2 || list.size()>8)
            throw new IllegalArgumentException("columns — use 2 to 8 widths such as [24, 100, 52]");
        var widths = new ArrayList<Integer>();
        for (Object item : list) {
            if (!(item instanceof Integer n) || n<8 || n>256)
                throw new IllegalArgumentException("Column widths must be integers from 8 to 256");
            widths.add(n);
        }
        return widths;
    }

    private static int integer(Map<?,?> m, String key, int fallback, int min, int max) {
        double n = number(m,key,fallback,min,max);
        if (n!=(int)n) throw new IllegalArgumentException(key+" must be an integer");
        return (int)n;
    }

    private static Hologram.Table table(Map<?,?> m,int count) {
        if (!m.containsKey("table")) return Hologram.Table.DEFAULT;
        if (!(m.get("table") instanceof Map<?,?> options) || count==0)
            throw new IllegalArgumentException("Specify columns and table settings");
        var align = new ArrayList<Hologram.Align>();
        if (options.containsKey("align")) {
            if (!(options.get("align") instanceof List<?> list) || list.size()!=count)
                throw new IllegalArgumentException("Expected table.align to have "+count+" entries");
            for (Object side : list) {
                try { align.add(Hologram.Align.valueOf(String.valueOf(side).toUpperCase(Locale.ROOT))); }
                catch (IllegalArgumentException ex) { throw new IllegalArgumentException("table.align must use left, center or right"); }
            }
        }
        int backing = -1;
        if (options.containsKey("backing")) {
            String color = value(options,"backing",null);
            if (!color.matches("#[0-9A-Fa-f]{6}"))
                throw new IllegalArgumentException("table.backing — use a quoted color such as '#30231F'");
            backing = Integer.parseInt(color.substring(1),16);
        }
        return new Hologram.Table(align,integer(options,"gap",2,0,24),integer(options,"title-scale",1,1,3),
                flag(options,"header"),backing,integer(options,"padding",0,0,64),
                integer(options,"header-opacity",100,0,100),integer(options,"body-opacity",100,0,100));
    }

    private static List<Integer> noBackground(Map<?,?> m) {
        if (!m.containsKey("no-background")) return List.of();
        if (!(m.get("no-background") instanceof List<?> list))
            throw new IllegalArgumentException("no-background — list of row numbers such as [1, 2]");
        var rows = new ArrayList<Integer>();
        for (Object value : list) {
            if (!(value instanceof Integer n) || n<1 || n>64)
                throw new IllegalArgumentException("Row numbers in no-background must be between 1 and 64");
            rows.add(n);
        }
        return rows;
    }

    private static Hologram parse(Map<?,?> m, String oldId, double distance) {
        String id = validId(oldId == null ? value(m,"id",null) : oldId);
        String mode = oldId == null ? value(m,"rotation","fixed") :
                ("fixed".equalsIgnoreCase(value(m,"billboard","fixed")) ? "fixed" : "horizontal");
        Hologram.Mode rotation;
        if (mode.equalsIgnoreCase("spin")) mode = "horizontal";
        try { rotation = Hologram.Mode.valueOf(mode.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("rotation must be fixed, horizontal or full");
        }
        if (!(m.get("lines") instanceof List<?> list) || list.isEmpty() || list.size() > 64)
            throw new IllegalArgumentException("Provide 1 to 64 lines");
        var widths = oldId==null ? columns(m) : List.<Integer>of();
        List<String> lines = new ArrayList<>();
        for (Object line : list) {
            if (!(line instanceof String s) || s.length() > 1024)
                throw new IllegalArgumentException("Use quoted lines up to 1024 characters each");
            if (!widths.isEmpty() && s.contains("|") && s.chars().filter(ch -> ch=='|').count()!=widths.size()-1)
                throw new IllegalArgumentException("Row "+(lines.size()+1)+" requires "+widths.size()+" cells separated by |");
            lines.add(s);
        }
        var bg = oldId==null ? background(m) : Hologram.Background.DEFAULT;
        if (bg.mode()==Hologram.Panel.COLUMNS && widths.isEmpty())
            throw new IllegalArgumentException("Set columns to use column backgrounds");
        return new Hologram(id,flag(m,"enabled"),value(m,"world",null),
                number(m,"x",null,-30000000,30000000),number(m,"y",null,-2048,2048),
                number(m,"z",null,-30000000,30000000),(float)number(m,"yaw",0,-36000,36000),
                (float)number(m,"pitch",0,-90,90), rotation,
                (float)number(m,"scale",1,0.1,20),number(m,"view-distance",distance,1,256),
                new Hologram.Style((float)number(m,"line-spacing",1.35,0.9,4),flag(m,"shadow"),bg,widths,
                        oldId==null ? table(m,widths.size()) : Hologram.Table.DEFAULT,oldId==null ? noBackground(m) : List.of()), lines);
    }

    private static String quote(String s) { return "'" + s.replace("'","''") + "'"; }

    public static String format(Hologram h) {
        var bg = h.style().background();
        StringBuilder text = new StringBuilder("""
                # Change this ID to rename the hologram in /holo. The file name can stay the same.
                id: %s
                enabled: %s

                # World and center position in blocks.
                world: %s
                x: %s
                y: %s
                z: %s

                # fixed keeps the angles below. horizontal turns to face each viewer.
                # full also tilts up and down.
                rotation: %s
                yaw: %s       # Yaw in degrees for fixed mode.
                pitch: %s     # Upward tilt in degrees for fixed mode.

                scale: %s         # Size multiplier.
                view-distance: %s # Visible range in blocks.
                line-spacing: %s  # Space between lines.
                shadow: %s       # Text shadow.

                background:
                  enabled: %s    # Show a background.
                  mode: %s       # full for one panel, lines for separate panels.
                  color: '#%06X'
                  opacity: %d      # 0 is transparent, 100 is opaque.
                  corners: %s     # square or cut. Cut removes one pixel at each corner.

                no-background: []  # Use [1, 2] to skip the first two rows.

                # Blank line = ''. Colors include &a, &#FFAA00 or <gradient:#FFD700:#FFAA00>text</gradient>.
                lines:
                """.formatted(quote(h.id()), h.enabled(), quote(h.world()), h.x(), h.y(), h.z(),
                h.mode().name().toLowerCase(Locale.ROOT), h.yaw(),h.pitch(),
                h.scale(),h.distance(),h.style().spacing(),h.style().shadow(),
                bg.enabled(),bg.mode().name().toLowerCase(Locale.ROOT),bg.rgb(),bg.opacity(),
                bg.corners().name().toLowerCase(Locale.ROOT)));
        if (!h.style().columns().isEmpty())
            text.insert(text.lastIndexOf("lines:"),"columns: "+h.style().columns()+"\n");
        if (!h.style().noBackground().isEmpty())
            text.replace(text.indexOf("no-background: []"),text.indexOf("no-background: []")+"no-background: []".length(),
                    "no-background: "+h.style().noBackground());
        var table = h.style().table();
        if (!table.equals(Hologram.Table.DEFAULT)) {
            var options = new StringBuilder("table:\n");
            if (!table.align().isEmpty()) options.append("  align: ").append(table.align().toString().toLowerCase(Locale.ROOT)).append('\n');
            if (table.backing()!=-1) options.append("  backing: '#%06X'\n".formatted(table.backing()));
            options.append("  gap: %d\n  title-scale: %d\n  header: %s\n  padding: %d\n  header-opacity: %d\n  body-opacity: %d\n"
                    .formatted(table.gap(),table.titleScale(),table.header(),table.padding(),table.headerOpacity(),table.bodyOpacity()));
            text.insert(text.lastIndexOf("lines:"),options);
        }
        for (String line : h.lines()) text.append("  - ").append(quote(line)).append('\n');
        return text.toString();
    }

    private static void replace(Path path, String before, String after) throws IOException {
        Path tmp = Files.createTempFile(path.getParent(),".hp-", ".tmp");
        try {
            Files.writeString(tmp, after);
            if (!Files.readString(path).equals(before)) throw new IOException("File changed while loading. Try again.");
            try { Files.move(tmp,path,ATOMIC_MOVE,REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp,path,REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }

    private void migrate(Map<?,?> old, String original, int ticks) throws IOException {
        if (!(old.get("displays") instanceof Map<?,?> entries))
            throw new IllegalArgumentException("Invalid displays section");
        Files.createDirectories(archive);
        Files.copy(config,archive.resolve("config-"+UUID.randomUUID()+".yml"));
        double distance = old.get("settings") instanceof Map<?,?> s ?
                number(s,"default-view-distance",32,1,256) : 32;
        var pending = new LinkedHashMap<Path,String>();
        for (var entry : entries.entrySet()) {
            if (!(entry.getValue() instanceof Map<?,?> fields)) throw new IllegalArgumentException("Check " + entry.getKey());
            var h = parse(fields,entry.getKey().toString(),distance);
            Path file = folder.resolve(h.id()+".yml");
            String data = format(h);
            if (pending.put(file,data) != null || Files.exists(file) && !Files.readString(file).equals(data))
                throw new IOException("File already exists — " + file.getFileName());
        }
        for (var e : pending.entrySet())
            if (!Files.exists(e.getKey())) Files.writeString(e.getKey(),e.getValue(),StandardOpenOption.CREATE_NEW);
        try (var in = HologramFiles.class.getResourceAsStream("/config.yml")) {
            replace(config, original, new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)
                    .replace("update-ticks: 20","update-ticks: "+ticks));
        }
    }

    public Snapshot load() throws IOException {
        Files.createDirectories(folder);
        String original = Files.readString(config);
        var root = yaml(indent(original,true));
        var settings = root.get("settings") instanceof Map<?,?> s ? s : root;
        double interval = number(settings,"update-ticks",20,1,72000);
        if (interval != (int)interval) throw new IllegalArgumentException("update-ticks must be an integer");
        if (root.containsKey("displays")) migrate(root,original,(int)interval);
        var items = new TreeMap<String,Hologram>(String.CASE_INSENSITIVE_ORDER);
        var sources = new TreeMap<String,Path>(String.CASE_INSENSITIVE_ORDER);
        try (var stream = Files.list(folder)) {
            for (Path path : stream.filter(HologramFiles::isYaml).sorted().toList()) {
                String raw = Files.readString(path);
                String fixed = indent(raw,false);
                Hologram h;
                try { h = parse(yaml(fixed),null,32); }
                catch (RuntimeException e) { throw new IOException(path.getFileName()+" — "+e.getMessage(),e); }
                if (items.put(h.id(),h) != null) throw new IOException("Duplicate ID " + h.id());
                sources.put(h.id(),path);
                if (!raw.equals(fixed)) replace(path,raw,fixed);
            }
        }
        paths = sources;
        return new Snapshot((int)interval, Collections.unmodifiableMap(items),flag(settings,"auto-reload"));
    }

    private static boolean isYaml(Path p) {
        return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".yml");
    }

    public void create(Hologram h) throws IOException {
        validId(h.id());
        if (paths.containsKey(h.id())) throw new IOException("ID already in use");
        Path path = folder.resolve(h.id()+".yml");
        if (Files.exists(path)) path = folder.resolve(h.id()+"-"+UUID.randomUUID()+".yml");
        Files.writeString(path,format(h),StandardOpenOption.CREATE_NEW);
    }

    // Preserve user formatting and comments, especially the text block and custom icons.
    public void move(Hologram target) throws IOException {
        Path file = paths.get(target.id());
        if (file == null) throw new IOException("Unknown hologram " + target.id());
        String raw = Files.readString(file);
        String data = raw;
        var values = new LinkedHashMap<String,String>();
        values.put("world",quote(target.world()));
        values.put("x",Double.toString(target.x()));
        values.put("y",Double.toString(target.y()));
        values.put("z",Double.toString(target.z()));
        values.put("yaw",Float.toString(target.yaw()));
        values.put("pitch","0.0");
        for (var entry : values.entrySet()) {
            var key = entry.getKey();
            var matcher = Pattern.compile("(?m)^"+key+"[ \\t]*:[ \\t]*(?:'[^']*(?:''[^']*)*'|\"[^\"]*\"|[^#\\r\\n]*?)([ \\t]*(?:#[^\\r\\n]*)?)$").matcher(data);
            String field = key+": "+entry.getValue();
            if (matcher.find()) data = matcher.replaceFirst(java.util.regex.Matcher.quoteReplacement(field+matcher.group(1)));
            else data = field+"\n"+data;
        }
        var moved = parse(yaml(data),null,32);
        if (!moved.id().equalsIgnoreCase(target.id()) || !moved.world().equals(target.world())
                || moved.x()!=target.x() || moved.y()!=target.y() || moved.z()!=target.z()
                || moved.yaw()!=target.yaw() || moved.pitch()!=0)
            throw new IOException("Check coordinates in " + file.getFileName());
        replace(file,raw,data);
    }

    public void delete(String id) throws IOException {
        Path file = paths.get(id);
        if (file == null) throw new IOException("Unknown hologram " + id);
        Files.createDirectories(archive);
        Files.move(file, archive.resolve(id+"-"+UUID.randomUUID()+".yml"));
    }

    public WatchService watch() throws IOException {
        WatchService watcher = FileSystems.getDefault().newWatchService();
        for (Path dir : List.of(config.getParent(),folder))
            dir.register(watcher,StandardWatchEventKinds.ENTRY_CREATE,StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE);
        return watcher;
    }
    public boolean changed(WatchKey key) {
        boolean dirty = false;
        for (var event : key.pollEvents()) {
            if (!(event.context() instanceof Path file) || (key.watchable().equals(folder)
                    ? isYaml(file) : file.equals(config.getFileName()))) dirty = true;
        }
        return dirty;
    }
}
