package io.github.kastient.hologramsplus.render;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Packed 16-row GNU Unifont. Keep only the pages present in the archive. */
final class UnicodeFont {
    private final short[][] pages = new short[0x1100][];
    private final ConcurrentHashMap<Integer, CanvasFontRenderer.GlyphBitmap> cache = new ConcurrentHashMap<>();
    private int count;

    UnicodeFont(InputStream input) throws IOException {
        if (input == null) throw new IOException("Missing unifont.zip");
        try (ZipInputStream zip = new ZipInputStream(input)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                if (!entry.getName().endsWith(".hex")) continue;
                BufferedReader lines = new BufferedReader(new InputStreamReader(zip, StandardCharsets.US_ASCII));
                for (String line; (line = lines.readLine()) != null;) {
                    int split = line.indexOf(':');
                    if (split < 1) continue;
                    int cp = Integer.parseInt(line, 0, split, 16);
                    int digits = line.length() - split - 1;
                    if (!Character.isValidCodePoint(cp) || (digits != 32 && digits != 64)) continue;
                    int stride = digits / 16;
                    int page = cp >>> 8;
                    if (pages[page] == null) pages[page] = new short[256 * 16];
                    int offset = (cp & 255) * 16;
                    for (int y = 0; y < 16; y++) {
                        int start = split + 1 + y * stride;
                        pages[page][offset + y] = (short) HexFormat.fromHexDigits(line, start, start + stride);
                    }
                    count++;
                }
            }
        }
        if (count == 0) throw new IOException("Empty Unifont archive");
    }

    int size() { return count; }

    CanvasFontRenderer.GlyphBitmap lookup(int cp) {
        if (!Character.isValidCodePoint(cp) || pages[cp >>> 8] == null) return null;
        return cache.computeIfAbsent(cp, this::decode);
    }

    private CanvasFontRenderer.GlyphBitmap decode(int cp) {
        short[] page = pages[cp >>> 8];
        int offset = (cp & 255) * 16;
        int occupied = 0;
        for (int row = 0; row < 16; row++) occupied |= page[offset + row] & 0xffff;
        if (occupied == 0) return null;
        int right = Integer.numberOfTrailingZeros(occupied);
        int width = 32 - Integer.numberOfLeadingZeros(occupied) - right;
        boolean[] mask = new boolean[16 * width];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < width; x++) {
                mask[y * width + x] = (page[offset + y] & (1 << (right + width - 1 - x))) != 0;
            }
        }
        // Keep the 16 original rows. Dilation would fill the cutouts in ❶–❿.
        return new CanvasFontRenderer.GlyphBitmap(width, 16, (width + 1) / 2 + 1, mask, 2);
    }
}
