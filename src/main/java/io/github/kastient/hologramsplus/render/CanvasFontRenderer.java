package io.github.kastient.hologramsplus.render;

import cn.nukkit.utils.SerializedImage;
import io.github.kastient.hologramsplus.config.Hologram.Style;
import io.github.kastient.hologramsplus.config.Hologram.Background;
import io.github.kastient.hologramsplus.config.Hologram.Corners;
import io.github.kastient.hologramsplus.config.Hologram.Panel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Ultra-fast server-side pixel bitmap renderer:
 *  1. Official Minecraft-Seven-Pixel-Perfect Regular + Bold font (bundled in JAR)
 *  2. Rich built-in Unicode box/bar/symbol glyphs (▎, ▍, ▌, ┃, ◆, ✦, ➜, ✓, ♛, etc.)
 *  3. Automatic loader for server Resource Pack custom Unicode sheets (font/glyph_XX.png)
 *     from the server's resource_packs/ (.mcpack, .zip, folders) — supports RGBA icons.
 */
public final class CanvasFontRenderer {

    public static final int SKIN_TEX_SIZE = 128;
    public static final int MAX_TILE_W = 64;
    public static final int MAX_TILE_H = 128;

    private static final int GLYPH_H_1X = 11;
    private static final int LINE_CAP_H_1X = 8;
    private static final int SPACE_ADV_1X = 4;

    private static final Pattern GLYPH_FILE_PATTERN = Pattern.compile("(?i)(?:.*/)?font/glyph_([0-9a-f]{2})\\.png$");

    record GlyphBitmap(int width, int height, int advance, boolean[] mask, int density) {
        GlyphBitmap(int width, int height, int advance, boolean[] mask) {
            this(width, height, advance, mask, 1);
        }
    }
    private UnicodeFont unicode;

    /** Full-color RGBA custom icon from resource_packs/.../font/glyph_XX.png */
    private record ColorGlyph(int width, int height, int yOffset, int advance, int density, int[] argb) {}

    public record RenderedTile(
            int col,
            int row,
            int usedW,
            int usedH,
            float offsetXFromCenterPx,
            float offsetYFromCenterPx,
            String textureId,
            SerializedImage image
    ) {}

    public record RenderedCanvas(
            int totalW,
            int totalH,
            int density,
            int cols,
            int rows,
            List<RenderedTile> tiles,
            List<PanelLayer> panels
    ) {
    }

    private final Map<Integer, GlyphBitmap> regular = new HashMap<>();
    private final Map<Integer, GlyphBitmap> bold = new HashMap<>();
    private final Map<Integer, ColorGlyph> rpColorGlyphs = new HashMap<>();
    private final Map<Integer, GlyphBitmap> rpMonoGlyphs = new HashMap<>();
    private GlyphBitmap fallbackReg;
    private GlyphBitmap fallbackBold;

    public void load(InputStream fontPngStream, InputStream metricsCsvStream) throws IOException {
        regular.clear();
        bold.clear();
        if (fontPngStream == null || metricsCsvStream == null) {
            throw new IOException("Missing font.png or font_metrics.csv in JAR resources!");
        }
        BufferedImage atlasImg = ImageIO.read(fontPngStream);
        if (atlasImg == null) {
            throw new IOException("Failed to decode bundled font.png");
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(metricsCsvStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split(",");
                if (p.length < 7) continue;

                int ch = Integer.parseInt(p[0].trim());
                boolean isBold = Integer.parseInt(p[1].trim()) != 0;
                int u = Integer.parseInt(p[2].trim());
                int v = Integer.parseInt(p[3].trim());
                int uw2x = Integer.parseInt(p[4].trim());
                int uh2x = Integer.parseInt(p[5].trim());
                int adv2x = Integer.parseInt(p[6].trim());

                int w1 = Math.max(1, (uw2x + 1) / 2);
                int h1 = Math.max(1, (uh2x + 1) / 2);
                int adv1 = Math.max(w1 + 1, (adv2x + 1) / 2);

                boolean[] mask = new boolean[w1 * h1];
                for (int y = 0; y < h1; y++) {
                    int sy = Math.min(atlasImg.getHeight() - 1, v + y * 2);
                    for (int x = 0; x < w1; x++) {
                        int sx = Math.min(atlasImg.getWidth() - 1, u + x * 2);
                        int alpha = (atlasImg.getRGB(sx, sy) >>> 24) & 0xFF;
                        mask[y * w1 + x] = alpha >= 128;
                    }
                }

                GlyphBitmap bmp = new GlyphBitmap(w1, h1, adv1, mask);
                if (isBold) {
                    bold.put(ch, bmp);
                } else {
                    regular.put(ch, bmp);
                }
            }
        }

        unicode = new UnicodeFont(CanvasFontRenderer.class.getResourceAsStream("/unifont.zip"));
        registerBuiltinExtraUnicodes();
        fallbackReg = regular.getOrDefault((int) '?', new GlyphBitmap(5, GLYPH_H_1X, 6, new boolean[5 * GLYPH_H_1X]));
        fallbackBold = bold.getOrDefault((int) '?', fallbackReg);
    }

    /**
     * Scans the server's resource_packs/ folder (.mcpack, .zip, and unpacked directories)
     * and loads all custom Bedrock Unicode pages (font/glyph_XX.png).
     */
    public synchronized int loadResourcePackGlyphs(File resourcePacksDir) {
        rpColorGlyphs.clear();
        rpMonoGlyphs.clear();
        if (resourcePacksDir == null || !resourcePacksDir.isDirectory()) {
            return 0;
        }
        File[] entries = resourcePacksDir.listFiles();
        if (entries == null) return 0;

        Arrays.sort(entries, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        int loaded = 0;
        for (File entry : entries) {
            if (entry.isDirectory()) {
                File fontDir = new File(entry, "font");
                if (fontDir.isDirectory()) {
                    File[] files = fontDir.listFiles();
                    if (files != null) {
                        for (File f : files) {
                            Matcher m = GLYPH_FILE_PATTERN.matcher("font/" + f.getName());
                            if (m.matches()) {
                                int page = Integer.parseInt(m.group(1), 16);
                                try {
                                    BufferedImage img = ImageIO.read(f);
                                    if (img != null) loaded += parseGlyphSheet(page, img);
                                } catch (Exception ignored) {}
                            }
                        }
                    }
                }
            } else {
                String lower = entry.getName().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".mcpack") || lower.endsWith(".zip")) {
                    try (ZipFile zf = new ZipFile(entry)) {
                        Enumeration<? extends ZipEntry> en = zf.entries();
                        while (en.hasMoreElements()) {
                            ZipEntry ze = en.nextElement();
                            if (ze.isDirectory()) continue;
                            String name = ze.getName().replace('\\', '/');
                            Matcher m = GLYPH_FILE_PATTERN.matcher(name);
                            if (m.matches()) {
                                int page = Integer.parseInt(m.group(1), 16);
                                try (InputStream in = zf.getInputStream(ze)) {
                                    BufferedImage img = ImageIO.read(in);
                                    if (img != null) loaded += parseGlyphSheet(page, img);
                                } catch (Exception ignored) {}
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        return loaded;
    }

    private int parseGlyphSheet(int page, BufferedImage sheet) {
        int cellW = sheet.getWidth() / 16;
        int cellH = sheet.getHeight() / 16;
        if (cellW < 4 || cellH < 4) return 0;

        int added = 0;
        for (int row = 0; row < 16; row++) {
            for (int col = 0; col < 16; col++) {
                int cp = (page << 8) | (row << 4) | col;
                if (cp < 0x20 || cp > 0xFFFF) continue;
                int ch = cp;

                int x0 = col * cellW;
                int y0 = row * cellH;

                int minX = cellW, maxX = -1, minY = cellH, maxY = -1;
                boolean hasColor = false;

                for (int y = 0; y < cellH; y++) {
                    for (int x = 0; x < cellW; x++) {
                        int argb = sheet.getRGB(x0 + x, y0 + y);
                        int a = (argb >>> 24) & 0xFF;
                        if (a >= 40) {
                            if (x < minX) minX = x;
                            if (x > maxX) maxX = x;
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                            int r = (argb >>> 16) & 0xFF;
                            int g = (argb >>> 8) & 0xFF;
                            int b = argb & 0xFF;
                            if (Math.abs(r - g) > 18 || Math.abs(g - b) > 18 || Math.abs(r - b) > 18 || r < 210) {
                                hasColor = true;
                            }
                        }
                    }
                }
                if (maxX < minX) continue; // Empty cell

                // Pack cells can be mostly padding (e.g. a 43x10 title inside a 64x64 cell).
                // Crop first. Keep pixel art at its native resolution whenever it fits.
                int trimW = maxX - minX + 1;
                int trimH = maxY - minY + 1;
                int density = trimH <= 10 && trimW <= 64 ? 1 : 2;
                double scale = Math.min(1.0, Math.min(18.0 / trimH, 128.0 / trimW));
                int dstW = Math.max(1, (int) Math.round(trimW * scale));
                int dstH = Math.max(1, (int) Math.round(trimH * scale));
                int yOffset = (GLYPH_H_1X * density - dstH) / 2;
                int advance = (dstW + density - 1) / density + 1;
                int[] pixels = scale == 1.0
                        ? sheet.getRGB(x0 + minX, y0 + minY, trimW, trimH, null, 0, trimW)
                        : resampleArea(sheet, x0 + minX, y0 + minY, trimW, trimH, dstW, dstH);

                if (hasColor) {
                    rpColorGlyphs.put(ch, new ColorGlyph(dstW, dstH, yOffset, advance, density, pixels));
                    rpMonoGlyphs.remove(ch);
                } else {
                    int height = GLYPH_H_1X * density;
                    boolean[] mask = new boolean[dstW * height];
                    for (int i = 0; i < pixels.length; i++) {
                        mask[yOffset * dstW + i] = (pixels[i] >>> 24) >= 96;
                    }
                    rpMonoGlyphs.put(ch, new GlyphBitmap(dstW, height, advance, mask, density));
                    rpColorGlyphs.remove(ch);
                }
                added++;
            }
        }
        return added;
    }

    private static int[] resampleArea(BufferedImage src, int sx0, int sy0, int sw, int sh, int dw, int dh) {
        int[] out = new int[dw * dh];
        for (int dy = 0; dy < dh; dy++) {
            double fy0 = sy0 + (dy * (double) sh) / dh;
            double fy1 = sy0 + ((dy + 1) * (double) sh) / dh;
            int iy0 = Math.max(0, (int) Math.floor(fy0));
            int iy1 = Math.min(src.getHeight() - 1, Math.max(iy0, (int) Math.ceil(fy1) - 1));
            for (int dx = 0; dx < dw; dx++) {
                double fx0 = sx0 + (dx * (double) sw) / dw;
                double fx1 = sx0 + ((dx + 1) * (double) sw) / dw;
                int ix0 = Math.max(0, (int) Math.floor(fx0));
                int ix1 = Math.min(src.getWidth() - 1, Math.max(ix0, (int) Math.ceil(fx1) - 1));

                long sumA = 0, sumR = 0, sumG = 0, sumB = 0;
                int count = 0;
                for (int y = iy0; y <= iy1; y++) {
                    for (int x = ix0; x <= ix1; x++) {
                        int argb = src.getRGB(x, y);
                        int a = (argb >>> 24) & 0xFF;
                        sumA += a;
                        sumR += ((argb >>> 16) & 0xFF) * a;
                        sumG += ((argb >>> 8) & 0xFF) * a;
                        sumB += (argb & 0xFF) * a;
                        count++;
                    }
                }
                int avgA = count > 0 ? (int) (sumA / count) : 0;
                if (avgA < 96 || sumA == 0) {
                    out[dy * dw + dx] = 0;
                } else {
                    int avgR = (int) Math.min(255, sumR / sumA);
                    int avgG = (int) Math.min(255, sumG / sumA);
                    int avgB = (int) Math.min(255, sumB / sumA);
                    out[dy * dw + dx] = (255 << 24) | (avgR << 16) | (avgG << 8) | avgB;
                }
            }
        }
        return out;
    }

    /**
     * Registers popular server-formatting Unicode characters (bars, dividers, arrows, badges)
     * directly in crisp 1x Minecraft pixel art so none of them ever show as '?'.
     */
    private void registerBuiltinExtraUnicodes() {
        // Vertical bars / blocks (▏ ▎ ▍ ▌ ▋ ▊ ▉ ┃ ║)
        putExtra('▏', new String[]{"#", "#", "#", "#", "#", "#", "#"}, 2);
        putExtra('▎', new String[]{"##", "##", "##", "##", "##", "##", "##"}, 3);
        putExtra('▍', new String[]{"##", "##", "##", "##", "##", "##", "##"}, 3);
        putExtra('▌', new String[]{"###", "###", "###", "###", "###", "###", "###"}, 4);
        putExtra('▋', new String[]{"####", "####", "####", "####", "####", "####", "####"}, 5);
        putExtra('▊', new String[]{"#####", "#####", "#####", "#####", "#####", "#####", "#####"}, 6);
        putExtra('▉', new String[]{"######", "######", "######", "######", "######", "######", "######"}, 7);
        putExtra('┃', new String[]{"##", "##", "##", "##", "##", "##", "##"}, 3);
        putExtra('║', new String[]{"#.#", "#.#", "#.#", "#.#", "#.#", "#.#", "#.#"}, 4);
        putExtra('━', new String[]{"......", "......", "######", "######", "......", "......", "......"}, 6);

        // Box corners & junctions
        putExtra('┌', new String[]{"....", "....", "....", ".###", ".#..", ".#..", ".#.."}, 4);
        putExtra('┐', new String[]{"....", "....", "....", "###.", "..#.", "..#.", "..#."}, 4);
        putExtra('└', new String[]{".#..", ".#..", ".#..", ".###", "....", "....", "...."}, 4);
        putExtra('┘', new String[]{"..#.", "..#.", "..#.", "###.", "....", "....", "...."}, 4);
        putExtra('┏', new String[]{"....", "....", "####", "##..", "##..", "##..", "##.."}, 4);
        putExtra('┓', new String[]{"....", "....", "####", "..##", "..##", "..##", "..##"}, 4);
        putExtra('┗', new String[]{"##..", "##..", "##..", "####", "....", "....", "...."}, 4);
        putExtra('┛', new String[]{"..##", "..##", "..##", "####", "....", "....", "...."}, 4);

        // Bullets, squares, diamonds, stars, arrows, checks, crown
        putExtra('▪', new String[]{"...", "...", "##.", "##.", "...", "...", "..."}, 3);
        putExtra('▫', new String[]{"...", "...", "##.", "##.", "...", "...", "..."}, 3);
        putExtra('■', new String[]{".....", ".####", ".####", ".####", ".####", ".....", "....."}, 6);
        putExtra('□', new String[]{".....", ".####", ".#..#", ".#..#", ".####", ".....", "....."}, 6);
        putExtra('●', new String[]{".....", "..##.", ".####", ".####", "..##.", ".....", "....."}, 6);
        putExtra('○', new String[]{".....", "..##.", ".#..#", ".#..#", "..##.", ".....", "....."}, 6);
        putExtra('◆', new String[]{"..#..", ".###.", "#####", ".###.", "..#..", ".....", "....."}, 6);
        putExtra('◇', new String[]{"..#..", ".#.#.", "#...#", ".#.#.", "..#..", ".....", "....."}, 6);
        putExtra('❖', new String[]{"..#..", ".#.#.", "#.#.#", ".#.#.", "..#..", ".....", "....."}, 6);
        putExtra('✧', new String[]{"..#..", ".#.#.", "#...#", ".#.#.", "..#..", ".....", "....."}, 6);
        putExtra('✪', new String[]{".###.", "#.#.#", "#####", "#.#.#", ".###.", ".....", "....."}, 6);
        putExtra('›', new String[]{"...", "#..", ".#.", "..#", ".#.", "#..", "..."}, 4);
        putExtra('‹', new String[]{"...", "..#", ".#.", "#..", ".#.", "..#", "..."}, 4);
        putExtra('➔', new String[]{"..#..", "...#.", "#####", "...#.", "..#..", ".....", "....."}, 6);
        putExtra('➜', new String[]{"..#..", "...#.", "#####", "...#.", "..#..", ".....", "....."}, 6);
        putExtra('➡', new String[]{"..#..", "...#.", "#####", "...#.", "..#..", ".....", "....."}, 6);
        putExtra('→', new String[]{".....", "...#.", "#####", "...#.", ".....", ".....", "....."}, 6);
        putExtra('←', new String[]{".....", ".#...", "#####", ".#...", ".....", ".....", "....."}, 6);
        putExtra('✓', new String[]{".....", "....#", "...##", "#.##.", "###..", ".#...", "....."}, 6);
        putExtra('✕', new String[]{".....", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "....."}, 6);
        putExtra('✖', new String[]{".....", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "....."}, 6);
        putExtra('✗', new String[]{".....", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "....."}, 6);
        putExtra('♛', new String[]{"#.#.#", "#.#.#", "#####", "#####", ".###.", ".....", "....."}, 6);
        putExtra('♕', new String[]{"#.#.#", "#.#.#", "#####", "#...#", "#####", ".....", "....."}, 6);
        putExtra('⚔', new String[]{"#...#", ".#.#.", "..#..", ".#.#.", "##.##", ".....", "....."}, 6);
        putExtra('☠', new String[]{".###.", "#.#.#", "#####", ".###.", "#...#", ".....", "....."}, 6);
    }

    private void putExtra(int ch, String[] rows7, int advance) {
        int w = rows7[0].length();
        boolean[] mask = new boolean[w * GLYPH_H_1X];
        int yOff = 2; // Align to Minecraft cap height inside 11px box
        for (int ry = 0; ry < rows7.length; ry++) {
            String row = rows7[ry];
            for (int rx = 0; rx < w; rx++) {
                if (row.charAt(rx) == '#') {
                    mask[(yOff + ry) * w + rx] = true;
                }
            }
        }
        GlyphBitmap bmp = new GlyphBitmap(w, GLYPH_H_1X, advance, mask);
        regular.putIfAbsent(ch, bmp);
        bold.putIfAbsent(ch, bmp);
    }

    public int glyphCount() {
        return regular.size() + bold.size() + unicode.size();
    }

    public int rpGlyphCount() {
        return rpColorGlyphs.size() + rpMonoGlyphs.size();
    }

    private GlyphBitmap getMonoGlyph(int ch, boolean isBold) {
        GlyphBitmap rp = rpMonoGlyphs.get(ch);
        if (rp != null) return rp;
        GlyphBitmap g = isBold ? bold.get(ch) : null;
        if (g == null) g = regular.get(ch);
        if (g == null) g = unicode.lookup(ch);
        return g != null ? g : (isBold ? fallbackBold : fallbackReg);
    }

    private record Cell(List<StyledTextParser.StyledChar> text, int width, int density, boolean clear) {}

    private Cell measure(String text) {
        boolean clear = text.startsWith("<no-bg>");
        var styled = StyledTextParser.parse(clear ? text.substring(7) : text);
        int width = 0, density = 1;
        boolean visible = false;
        for (var sc : styled) {
            int ch = sc.ch();
            if (ch==' ' || ch=='\t' || Character.isSpaceChar(ch)) width += SPACE_ADV_1X;
            else if (ch>=32) {
                ColorGlyph icon = rpColorGlyphs.get(ch);
                if (icon!=null) {
                    density = Math.max(density,icon.density);
                    width += icon.advance;
                } else {
                    GlyphBitmap glyph = getMonoGlyph(ch,sc.bold());
                    density = Math.max(density,glyph.density);
                    width += glyph.advance;
                }
                visible = true;
            }
        }
        return new Cell(styled,visible ? Math.max(1,width-1) : 0,density,clear);
    }

    public synchronized RenderedCanvas render(Style model, List<String> resolvedLines) {
        int lineCount = resolvedLines.size();
        var layout = new ArrayList<List<Cell>>(lineCount);
        int maxLineW = 0;
        var bg = model.background();
        boolean byLine = bg.visible() && bg.mode() == Panel.LINES;
        int density = 1;
        int[] widths = model.columns().stream().mapToInt(Integer::intValue).toArray();
        int first = -1;
        var options = model.table();
        boolean columns = bg.mode()==Panel.COLUMNS;
        int titleScale = widths.length>0 && !resolvedLines.isEmpty() && !resolvedLines.getFirst().contains("|")
                ? options.titleScale() : 1;
        // Widths are shared by all rows, including the personal footer.
        for (String line : resolvedLines) {
            String[] parts = widths.length>0 ? line.split("\\|",-1) : new String[]{line};
            boolean table = parts.length==widths.length;
            if (table) {
                if (first<0) first = layout.size();

            } else parts = new String[]{line};
            var cells = new ArrayList<Cell>(parts.length);
            for (int col=0; col<parts.length; col++) {
                Cell cell = measure(table ? parts[col].strip() : parts[col]);
                cells.add(cell);
                density = Math.max(density,cell.density);
                if (table) widths[col] = Math.max(widths[col],cell.width+6);
                else maxLineW = Math.max(maxLineW,cell.width*(layout.isEmpty()?titleScale:1));
            }
            layout.add(cells);
        }
        int tableWidth = Arrays.stream(widths).sum()+options.gap()*(widths.length-1);
        if (first>=0) maxLineW = Math.max(maxLineW,tableWidth);

        int lineStep = Math.max(8, Math.round(LINE_CAP_H_1X * model.spacing()));
        int rowHeight = GLYPH_H_1X + (model.shadow() ? 1 : 0);
        // Two one-pixel margins and one clear row between neighbouring plates.
        if (byLine) lineStep = Math.max(lineStep,rowHeight + 3);
        if (columns) lineStep = Math.max(10,lineStep);
        int header = options.header() ? first : -1;
        int[] offsets = new int[lineCount];
        for (int i=1;i<lineCount;i++) {
            offsets[i] = offsets[i-1]+lineStep;
            if (i==1) offsets[i] += (titleScale-1)*rowHeight;
            if (columns && header>=0 && (i==header || i==header+1)) offsets[i] += options.gap();
        }
        int contentW = Math.max(8,maxLineW+(model.shadow() ? titleScale : 0));
        int contentH = lineCount==0 ? GLYPH_H_1X : offsets[lineCount-1]+Math.max(columns ? lineStep : 0, rowHeight*(lineCount==1 ? titleScale : 1));
        int pad = columns ? Math.max(2,options.padding()) : bg.visible() ? 3 : 2;
        int rawW = contentW + pad * 2;
        int rawH = contentH + pad * 2;

        // Round to whole tiles. Small changes in width keep the grid and UVs stable.
        int totalW = ((rawW * density + MAX_TILE_W - 1) / MAX_TILE_W) * MAX_TILE_W;
        int totalH = ((rawH * density + MAX_TILE_H - 1) / MAX_TILE_H) * MAX_TILE_H;
        if ((long)totalW * totalH > 128L * MAX_TILE_W * MAX_TILE_H)
            throw new IllegalArgumentException("Too much text for one hologram");

        byte[] fullRgba = new byte[totalW * totalH * 4];
        int blockX0 = (totalW / density - contentW) / 2;
        int blockY0 = (totalH / density - contentH) / 2;

        int tableX = blockX0+(maxLineW-tableWidth)/2;
        if (bg.visible()) {
            if (bg.mode()==Panel.FULL || columns && options.backing()>=0) {
                var base = columns ? new Background(true,Panel.FULL,options.backing(),bg.opacity(),bg.corners()) : bg;
                plate(fullRgba,totalW,density,base,blockX0-pad,blockY0-pad,contentW+2*pad,contentH+2*pad);
            }
            // Paint all backgrounds first. Adjacent rows share a single continuous column.
            for (int row=0; row<lineCount; row++) {
                var cells = layout.get(row);
                boolean table = cells.size()>1;
                boolean hidden = model.noBackground().contains(row+1);
                int y = blockY0+offsets[row];
                int scale = row==0 ? titleScale : 1;
                int left = tableX;
                for (int col=0; col<cells.size(); col++) {
                    var cell = cells.get(col);
                    boolean skip = hidden || cell.clear;
                    int width = table ? widths[col] : cell.width*scale+6+(model.shadow()?scale:0);
                    int x = table ? left : blockX0+(maxLineW-cell.width*scale)/2-3;
                    if (bg.mode()==Panel.FULL && skip) {
                        int from = row==0 ? blockY0-pad : y;
                        int until = row+1==lineCount ? blockY0+contentH+pad : blockY0+offsets[row+1];
                        boolean all = hidden || !table;
                        erase(fullRgba,totalW,density,all ? blockX0-pad : x,from,
                                all ? contentW+2*pad : width,until-from);
                        if (all) break;
                    } else if (!skip && (table || cell.width>0)) {
                        if (byLine) plate(fullRgba,totalW,density,bg,x,y-1,width,rowHeight*scale+2);
                        if (columns) {
                            int end = row;
                            if (table && row!=header) {
                                if (connected(model,layout,row-1,col,header)) {
                                    left += width+options.gap();
                                    continue;
                                }
                                while (connected(model,layout,end+1,col,header)) end++;
                            }
                            var fill = columnFill(bg,options.backing(),row==header ?
                                    options.headerOpacity() : options.bodyOpacity());
                            int height = offsets[end]-offsets[row]+(table ? lineStep : rowHeight*scale);
                            plate(fullRgba,totalW,density,fill,x,y,width,height);
                        }
                    }
                    left += width+options.gap();
                }
            }
        }

        List<PanelLayer> panels = bg.visible() ? PanelLayer.extract(fullRgba,totalW,totalH,density) : List.of();
        for (int row=0; row<lineCount; row++) {
            var cells = layout.get(row);
            int y = blockY0+offsets[row];
            int left = tableX;
            for (int col=0; col<cells.size(); col++) {
                var cell = cells.get(col);
                int scale = row==0 ? titleScale : 1;
                int x = blockX0+(maxLineW-cell.width*scale)/2;
                if (cells.size()>1) {
                    x = left + (row==header ? (widths[col]-cell.width)/2 : switch (options.alignment(col)) {
                        case LEFT -> 3;
                        case RIGHT -> widths[col]-cell.width-3;
                        case CENTER -> (widths[col]-cell.width)/2;
                    });
                    left += widths[col]+options.gap();
                }
                if (scale==1) drawCell(fullRgba,totalW,totalH,density,cell,x,y,model.shadow());
                else drawTitle(fullRgba,totalW,density,cell,x,y,model.shadow(),scale);
            }
        }

        int cols = Math.max(1, (totalW + MAX_TILE_W - 1) / MAX_TILE_W);
        int rows = Math.max(1, (totalH + MAX_TILE_H - 1) / MAX_TILE_H);
        List<RenderedTile> tiles = new ArrayList<>(cols * rows);
        java.security.MessageDigest hash;
        try { hash = java.security.MessageDigest.getInstance("SHA-256"); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }

        for (int r = 0; r < rows; r++) {
            int srcY0 = r * MAX_TILE_H;
            int usedH = Math.min(MAX_TILE_H, totalH - srcY0);
            for (int c = 0; c < cols; c++) {
                int srcX0 = c * MAX_TILE_W;
                int usedW = Math.min(MAX_TILE_W, totalW - srcX0);

                byte[] tileRgba = new byte[SKIN_TEX_SIZE * SKIN_TEX_SIZE * 4];
                for (int y = 0; y < usedH; y++) {
                    int src = ((srcY0 + y) * totalW + srcX0) * 4;
                    System.arraycopy(fullRgba, src, tileRgba, y * SKIN_TEX_SIZE * 4, usedW * 4);
                }

                float offX = (srcX0 + usedW * 0.5f) - (totalW * 0.5f);
                float offY = (totalH * 0.5f) - (srcY0 + usedH * 0.5f);

                tiles.add(new RenderedTile(
                        c, r, usedW, usedH, offX, offY,
                        java.util.HexFormat.of().formatHex(hash.digest(tileRgba),0,16),
                        new SerializedImage(SKIN_TEX_SIZE, SKIN_TEX_SIZE, tileRgba)
                ));
            }
        }

        return new RenderedCanvas(totalW, totalH, density, cols, rows, tiles, panels);
    }

    private static boolean connected(Style model,List<List<Cell>> rows,int row,int col,int header) {
        return row>=0 && row<rows.size() && row!=header && rows.get(row).size()>1
                && !model.noBackground().contains(row+1) && !rows.get(row).get(col).clear;
    }

    private static Background columnFill(Background bg,int backing,int opacity) {
        if (backing<0) return new Background(true,bg.mode(),bg.rgb(),(bg.opacity()*opacity+50)/100,bg.corners());
        // Blend the black plate into the optional board before applying global coverage.
        int rgb = 0;
        for (int shift=0;shift<=16;shift+=8) {
            int a = (bg.rgb()>>shift)&255, b = (backing>>shift)&255;
            rgb |= ((a*opacity+b*(100-opacity)+50)/100)<<shift;
        }
        return new Background(true,bg.mode(),rgb,bg.opacity(),bg.corners());
    }

    private static void erase(byte[] rgba,int stride,int density,int x,int y,int width,int height) {
        for (int row=y*density;row<(y+height)*density;row++) {
            int from = (row*stride+x*density)*4;
            Arrays.fill(rgba,from,from+width*density*4,(byte)0);
        }
    }

    private void drawTitle(byte[] dst,int stride,int density,Cell cell,int x,int y,boolean shadow,int scale) {
        int w = density*(cell.width+(shadow?1:0)), h = density*(GLYPH_H_1X+(shadow?1:0));
        if (w==0) return;
        byte[] image = new byte[w*h*4];
        drawCell(image,w,h,density,cell,0,0,shadow);
        for (int v=0;v<h;v++) for (int u=0;u<w;u++) {
            int offset = (v*w+u)*4;
            if (image[offset+3]==0) continue;
            putPixel(dst,stride,dst.length/4/stride,x*density+u*scale,y*density+v*scale,scale,
                    image[offset]&255,image[offset+1]&255,image[offset+2]&255,image[offset+3]&255);
        }
    }

    private void drawCell(byte[] fullRgba,int totalW,int totalH,int density,Cell cell,
                          int cursorX,int startY,boolean shadow) {
        for (var sc : cell.text) {
            int ch = sc.ch();
            if (ch == ' ' || ch == '\t' || Character.isSpaceChar(ch)) {
                cursorX += SPACE_ADV_1X;
                continue;
            }
            if (ch < 32) continue;

            // Full-color custom RP icon from resource_packs/.../font/glyph_XX.png
            ColorGlyph cg = rpColorGlyphs.get(ch);
            if (cg != null) {
                blitColorGlyph(fullRgba, totalW, totalH, density, cg, cursorX, startY);
                cursorX += cg.advance;
                continue;
            }

            GlyphBitmap g = getMonoGlyph(ch, sc.bold());
            if (shadow) {
                int sr = Math.round(sc.r() * 0.24f);
                int sg = Math.round(sc.g() * 0.24f);
                int sb = Math.round(sc.b() * 0.24f);
                blitGlyph(fullRgba, totalW, totalH, density, g, cursorX + 1, startY + 1, sr, sg, sb);
            }
            blitGlyph(fullRgba, totalW, totalH, density, g, cursorX, startY, sc.r(), sc.g(), sc.b());
            cursorX += g.advance;
        }
    }

    private static void blitGlyph(
            byte[] rgba, int imgW, int imgH,
            int density, GlyphBitmap g, int dstX, int dstY,
            int r, int gc, int b
    ) {
        int step = density / g.density;
        dstX *= density;
        dstY *= density;
        if (g.density == 2 && g.height == 16) dstY += 4; // top of cap at y=2, baseline at y=9
        int gw = g.width;
        int gh = g.height;
        boolean[] mask = g.mask;
        for (int y = 0; y < gh; y++) {
            int py = dstY + y * step;
            if (py < 0 || py >= imgH) continue;
            int rowOff = y * gw;
            for (int x = 0; x < gw; x++) {
                if (!mask[rowOff + x]) continue;
                int px = dstX + x * step;
                if (px < 0 || px >= imgW) continue;
                putPixel(rgba, imgW, imgH, px, py, step, r, gc, b, 255);
            }
        }
    }

    private static void blitColorGlyph(byte[] rgba, int imgW, int imgH, int density, ColorGlyph g, int dstX, int dstY) {
        int step = density / g.density;
        dstX *= density;
        dstY = dstY * density + g.yOffset * step;
        for (int y = 0; y < g.height; y++) {
            int py = dstY + y * step;
            if (py < 0 || py >= imgH) continue;
            int rowOff = y * g.width;
            for (int x = 0; x < g.width; x++) {
                int argb = g.argb[rowOff + x];
                int a = (argb >>> 24) & 0xFF;
                if (a < 128) continue;
                int px = dstX + x * step;
                if (px < 0 || px >= imgW) continue;
                putPixel(rgba, imgW, imgH, px, py, step, (argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, 255);
            }
        }
    }

    private static void plate(byte[] rgba, int stride, int density, Background bg,
                              int left, int top, int width, int height) {
        int alpha = (bg.opacity()*255 + 50)/100;
        int right = (left+width)*density;
        int bottom = (top+height)*density;
        left *= density;
        top *= density;
        for (int y=top; y<bottom; y++) {
            int inset = bg.corners()==Corners.CUT && (y<top+density || y>=bottom-density) ? density : 0;
            for (int x=left+inset; x<right-inset; x++) {
                int off = (y*stride+x)*4;
                rgba[off]=(byte)(bg.rgb()>>16);
                rgba[off+1]=(byte)(bg.rgb()>>8);
                rgba[off+2]=(byte)bg.rgb();
                rgba[off+3]=(byte)alpha;
            }
        }
    }

    private static void putPixel(byte[] rgba, int w, int h, int x, int y, int step, int r, int g, int b, int a) {
        for (int dy = 0; dy < step; dy++) {
            for (int dx = 0; dx < step; dx++) {
                setPixel(rgba, w, h, x + dx, y + dy, r, g, b, a);
            }
        }
    }

    private static void setPixel(byte[] rgba, int w, int h, int x, int y, int r, int g, int b, int a) {
        if (x < 0 || x >= w || y < 0 || y >= h) return;
        int idx = (y * w + x) * 4;
        rgba[idx] = (byte) (r & 0xFF);
        rgba[idx + 1] = (byte) (g & 0xFF);
        rgba[idx + 2] = (byte) (b & 0xFF);
        rgba[idx + 3] = (byte) (a & 0xFF);
    }
}
