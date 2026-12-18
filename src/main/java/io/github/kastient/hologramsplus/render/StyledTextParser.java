package io.github.kastient.hologramsplus.render;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Minecraft color codes (&0-&f, §0-§f), bold (&l), reset (&r),
 * 24-bit HEX colors (&#RRGGBB / <#RRGGBB>), and smooth gradients
 * (<gradient:#RRGGBB:#RRGGBB[:...]>text</gradient>) into per-character RGB + bold state.
 */
public final class StyledTextParser {

    public record StyledChar(int ch, int r, int g, int b, boolean bold) {}

    private static final Pattern GRADIENT_PATTERN = Pattern.compile(
            "<gradient:((?:#[0-9a-fA-F]{6})(?::#[0-9a-fA-F]{6})+?)>(.*?)</gradient>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private StyledTextParser() {}

    public static List<StyledChar> parse(String input) {
        List<StyledChar> result = new ArrayList<>();
        if (input == null || input.isEmpty()) {
            return result;
        }

        Matcher matcher = GRADIENT_PATTERN.matcher(input);
        int lastEnd = 0;
        int[] curColor = new int[]{255, 255, 255};
        boolean[] curBold = new boolean[]{false};

        while (matcher.find()) {
            if (matcher.start() > lastEnd) {
                parseSegment(input.substring(lastEnd, matcher.start()), curColor, curBold, result);
            }
            parseGradient(matcher.group(1), matcher.group(2), curColor, curBold, result);
            lastEnd = matcher.end();
        }
        if (lastEnd < input.length()) {
            parseSegment(input.substring(lastEnd), curColor, curBold, result);
        }
        return result;
    }

    private static void parseGradient(
            String stopsRaw,
            String innerText,
            int[] curColor,
            boolean[] curBold,
            List<StyledChar> out
    ) {
        String[] hexStops = stopsRaw.split(":");
        int[][] colors = new int[hexStops.length][3];
        for (int i = 0; i < hexStops.length; i++) {
            colors[i] = parseHexRgb(hexStops[i], new int[]{255, 255, 255});
        }

        List<StyledChar> temp = new ArrayList<>();
        parseSegment(innerText, curColor, curBold, temp);

        int count = temp.size();
        if (count == 0) {
            return;
        }
        for (int i = 0; i < count; i++) {
            StyledChar sc = temp.get(i);
            float t = (count == 1) ? 0.0f : (float) i / (float) (count - 1);
            int[] rgb = sampleGradient(colors, t);
            out.add(new StyledChar(sc.ch(), rgb[0], rgb[1], rgb[2], sc.bold()));
        }
        int[] last = colors[colors.length - 1];
        curColor[0] = last[0];
        curColor[1] = last[1];
        curColor[2] = last[2];
    }

    private static int[] sampleGradient(int[][] stops, float t) {
        if (stops.length == 1) {
            return stops[0];
        }
        float scaled = t * (stops.length - 1);
        int idx = Math.min(stops.length - 2, Math.max(0, (int) Math.floor(scaled)));
        float localT = scaled - idx;
        int[] a = stops[idx];
        int[] b = stops[idx + 1];
        return new int[]{
                Math.round(a[0] + (b[0] - a[0]) * localT),
                Math.round(a[1] + (b[1] - a[1]) * localT),
                Math.round(a[2] + (b[2] - a[2]) * localT)
        };
    }

    private static void parseSegment(String text, int[] curColor, boolean[] curBold, List<StyledChar> out) {
        int len = text.length();
        for (int i = 0; i < len; i++) {
            int c = text.codePointAt(i);

            if (c == '<' && i + 8 < len && text.charAt(i + 1) == '#' && text.charAt(i + 8) == '>') {
                String hex = text.substring(i + 1, i + 8);
                if (isHex(hex)) {
                    int[] rgb = parseHexRgb(hex, curColor);
                    curColor[0] = rgb[0];
                    curColor[1] = rgb[1];
                    curColor[2] = rgb[2];
                    i += 8;
                    continue;
                }
            }

            if ((c == '&' || c == '§') && i + 7 < len && text.charAt(i + 1) == '#') {
                String hex = text.substring(i + 1, i + 8);
                if (isHex(hex)) {
                    int[] rgb = parseHexRgb(hex, curColor);
                    curColor[0] = rgb[0];
                    curColor[1] = rgb[1];
                    curColor[2] = rgb[2];
                    curBold[0] = false; // Legacy HEX resets formatting like &0..&f.
                    i += 7;
                    continue;
                }
            }

            if ((c == '&' || c == '§') && i + 1 < len) {
                char code = Character.toLowerCase(text.charAt(i + 1));
                if (applyLegacyCode(code, curColor, curBold)) {
                    i++;
                    continue;
                }
            }

            i += Character.charCount(c) - 1;
            // Presentation selectors and joiners are not standalone glyphs.
            if (c == 0x200D || c == 0x200C || (c >= 0xFE00 && c <= 0xFE0F)
                    || (c >= 0xE0100 && c <= 0xE01EF)) continue;
            out.add(new StyledChar(c, curColor[0], curColor[1], curColor[2], curBold[0]));
        }
    }

    private static boolean applyLegacyCode(char code, int[] color, boolean[] bold) {
        switch (code) {
            case '0' -> { setRgb(color, 0x000000); bold[0] = false; }
            case '1' -> { setRgb(color, 0x0000AA); bold[0] = false; }
            case '2' -> { setRgb(color, 0x00AA00); bold[0] = false; }
            case '3' -> { setRgb(color, 0x00AAAA); bold[0] = false; }
            case '4' -> { setRgb(color, 0xAA0000); bold[0] = false; }
            case '5' -> { setRgb(color, 0xAA00AA); bold[0] = false; }
            case '6' -> { setRgb(color, 0xFFAA00); bold[0] = false; }
            case '7' -> { setRgb(color, 0xAAAAAA); bold[0] = false; }
            case '8' -> { setRgb(color, 0x555555); bold[0] = false; }
            case '9' -> { setRgb(color, 0x5555FF); bold[0] = false; }
            case 'a' -> { setRgb(color, 0x55FF55); bold[0] = false; }
            case 'b' -> { setRgb(color, 0x55FFFF); bold[0] = false; }
            case 'c' -> { setRgb(color, 0xFF5555); bold[0] = false; }
            case 'd' -> { setRgb(color, 0xFF55FF); bold[0] = false; }
            case 'e' -> { setRgb(color, 0xFFFF55); bold[0] = false; }
            case 'f' -> { setRgb(color, 0xFFFFFF); bold[0] = false; }
            case 'l' -> bold[0] = true;
            case 'r' -> {
                setRgb(color, 0xFFFFFF);
                bold[0] = false;
            }
            case 'k', 'm', 'n', 'o' -> {}
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void setRgb(int[] out, int hex) {
        out[0] = (hex >> 16) & 0xFF;
        out[1] = (hex >> 8) & 0xFF;
        out[2] = hex & 0xFF;
    }

    public static boolean isHex(String s) {
        if (s == null || s.length() != 7 || s.charAt(0) != '#') {
            return false;
        }
        for (int i = 1; i < 7; i++) {
            char ch = s.charAt(i);
            boolean ok = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
            if (!ok) return false;
        }
        return true;
    }

    public static int[] parseHexRgb(String s, int[] fallback) {
        if (s == null) return fallback;
        String clean = s.trim();
        if (!clean.startsWith("#")) clean = "#" + clean;
        if (!isHex(clean)) return fallback;
        int rgb = Integer.parseInt(clean.substring(1), 16);
        return new int[]{(rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF};
    }
}
