package io.github.kastient.hologramsplus;
import io.github.kastient.hologramsplus.render.*;
import io.github.kastient.hologramsplus.config.*;

import java.awt.image.BufferedImage;
import java.awt.Color;
import java.awt.Graphics2D;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import javax.imageio.ImageIO;

public final class RenderTest {
    private static final CanvasFontRenderer renderer = new CanvasFontRenderer();
    private static Hologram.Style model = new Hologram.Style(1.35f, false);

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static BufferedImage assemble(CanvasFontRenderer.RenderedCanvas canvas) {
        BufferedImage img = new BufferedImage(canvas.totalW(), canvas.totalH(), BufferedImage.TYPE_INT_ARGB);
        for (var tile : canvas.tiles()) {
            int left = Math.round(tile.offsetXFromCenterPx() + (canvas.totalW() - tile.usedW()) / 2f);
            int top = Math.round(-tile.offsetYFromCenterPx() + (canvas.totalH() - tile.usedH()) / 2f);
            byte[] data = tile.image().data;
            for (int y = 0; y < tile.usedH(); y++) for (int x = 0; x < tile.usedW(); x++) {
                int i = (y * 128 + x) * 4;
                img.setRGB(left + x, top + y, (data[i+3] << 24) | ((data[i] & 255) << 16)
                        | ((data[i+1] & 255) << 8) | (data[i+2] & 255));
            }
        }
        return img;
    }

    private static String mask(String text) {
        var canvas = renderer.render(model, List.of("&#FFBF32" + text));
        var img = assemble(canvas);
        StringBuilder bits = new StringBuilder();
        for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) {
            int pixel = img.getRGB(x, y);
            if (pixel == 0) continue;
            check(pixel == 0xffffbf32, "HEX mismatch");
            bits.append(x).append(',').append(y).append(' ');
        }
        check(!bits.isEmpty(), "empty glyph " + text);
        return bits.toString();
    }

    private static BufferedImage crop(BufferedImage image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            if ((image.getRGB(x,y) >>> 24) == 0) continue;
            left = Math.min(left, x); top = Math.min(top, y);
            right = Math.max(right, x); bottom = Math.max(bottom, y);
        }
        check(right >= left, "empty image");
        return image.getSubimage(left, top, right - left + 1, bottom - top + 1);
    }

    private static void compare(String glyph, BufferedImage source) {
        var actual = crop(assemble(renderer.render(model, List.of(glyph))));
        var expected = crop(source);
        check(actual.getWidth() == expected.getWidth() && actual.getHeight() == expected.getHeight(),
                "unexpected dimensions for " + glyph);
        for (int y = 0; y < expected.getHeight(); y++) for (int x = 0; x < expected.getWidth(); x++)
            check(actual.getRGB(x,y) == expected.getRGB(x,y), "pixel mismatch for " + glyph);
    }

    private static void verifyRows(String glyph, String hex) {
        var source = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            int bits = Integer.parseInt(hex.substring(y * 4, y * 4 + 4), 16);
            for (int x = 0; x < 16; x++)
                if ((bits & (0x8000 >>> x)) != 0) source.setRGB(x,y,0xffffffff);
        }
        compare(glyph, source);
    }

    private static void testPacks(Path root) throws Exception {
        Path dir = Files.createDirectories(root.resolve("sample/font"));
        var atlas = new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
        var cell = atlas.getSubimage(32 * 13, 32 * 10, 32, 32);
        for (int y = 0; y < 8; y++) for (int x = 0; x < 28; x++)
            cell.setRGB(x + 2, y + 12, 0xffc00001 | x << 8 | y);
        Path page = dir.resolve("glyph_E4.png");
        ImageIO.write(atlas, "png", page.toFile());
        check(renderer.loadResourcePackGlyphs(root.toFile()) == 1, "folder");
        compare("\uE4AD", cell);
        Files.delete(page);
        for (String extension : List.of("zip", "mcpack")) {
            Path pack = root.resolve("custom." + extension);
            cell.setRGB(7, 13, 0xff2211dd);
            try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(pack))) {
                zip.putNextEntry(new java.util.zip.ZipEntry("nested/font/glyph_f7.png"));
                ImageIO.write(atlas, "png", zip);
                zip.closeEntry();
            }
            check(renderer.loadResourcePackGlyphs(root.toFile()) == 1, "archive " + extension);
            compare("\uF7AD", cell);
            check(mask("\uE4AD").equals(mask("?")), "removed page still cached");
            Files.delete(pack);
        }
        check(renderer.loadResourcePackGlyphs(root.toFile()) == 0, "reload empty folder");
    }

    private static void plates() {
        var lines = List.of("WWWWW","","I");
        int rgb = 0xff241832;
        var full = Hologram.Panel.FULL;
        var square = Hologram.Corners.SQUARE;
        var cut = Hologram.Corners.CUT;
        var bg = new Hologram.Background(true,full,rgb,100,square);
        var plain = crop(assemble(renderer.render(new Hologram.Style(1.35f,true,bg),lines)));
        int end = plain.getWidth()-1, bottom = plain.getHeight()-1;
        var clipped = crop(assemble(renderer.render(new Hologram.Style(1.35f,true,
                new Hologram.Background(true,full,rgb,100,cut)),lines)));
        for(int x : new int[]{0,end}) for(int y : new int[]{0,bottom}) {
            check(plain.getRGB(x,y)==rgb && clipped.getRGB(x,y)==0,"corner");
            check(clipped.getRGB(x==0?1:end-1,y)==rgb,"single pixel");
        }
        var rows = crop(assemble(renderer.render(new Hologram.Style(1.35f,true,
                new Hologram.Background(true,Hologram.Panel.LINES,rgb,100,square)),lines)));
        check(rows.getRGB(0,0)==rgb && rows.getRGB(0,rows.getHeight()-1)==0,"line width");
        for (int x=0;x<rows.getWidth();x++) check(rows.getRGB(x,rows.getHeight()/2)==0,"empty line");
        check(plain.getRGB(0,bottom/2)==rgb,"continuous plate");
        for (int percent=1;percent<100;percent++) {
            var half = renderer.render(new Hologram.Style(1.35f,true,
                    new Hologram.Background(true,full,rgb,percent,cut)),List.of("W".repeat(34),"","","W"));
            check(half.panels().size()==1,"single translucent panel");
            var layer=half.panels().getFirst();
            check(layer.opacity()==percent && layer.cut() && layer.rgb()==(rgb&0xffffff),"alpha "+percent);
            var pixels=assemble(half);
            for (int x=0;x<pixels.getWidth();x++)
                check(pixels.getRGB(x,pixels.getHeight()/2)==0,"no dither in player skins");
        }
        for (var mode : List.of(full,Hologram.Panel.LINES)) {
            var hidden = new Hologram.Style(1.35f,false,new Hologram.Background(true,mode,rgb,100,square),
                    List.of(),Hologram.Table.DEFAULT,List.of(1));
            var custom = assemble(renderer.render(hidden,List.of("WWW","WWW","<no-bg>WWW")));
            int[] counts = new int[3];
            for(int y=0;y<custom.getHeight();y++) for (int x=0;x<custom.getWidth();x++) {
                if (custom.getRGB(x,y)!=rgb) continue;
                int dy = y-custom.getHeight()/2;
                counts[dy< -7 ? 0 : dy>=7 ? 2 : 1]++;
            }
            check(counts[0]==0 && counts[2]==0 && counts[1]>0,"selective background");
        }
        var off = renderer.render(new Hologram.Style(1.35f,false,new Hologram.Background(true,full,rgb,0,cut)),lines);
        check(off.tiles().getFirst().textureId().equals(renderer.render(model,lines).tiles().getFirst().textureId()),"disabled");
    }

    private static void tablePreview(Path output) throws Exception {
        var dir = Files.createTempDirectory(output.getParent(),"table");
        var folder = Files.createDirectories(dir.resolve("holograms"));
        try (var in=RenderTest.class.getResourceAsStream("/holograms/balance.yml")) {
            Files.copy(in,folder.resolve("balance.yml"));
        }
        Files.writeString(dir.resolve("config.yml"),"update-ticks: 20\n");
        var table = new HologramFiles(dir).load().items().get("balance");
        List<String> names=List.of("Scarlet","Blaze","Frost","Raven","Atlas","Cinder","Violet","Ember","Nova","Flint");
        var demo = new ArrayList<String>();
        for (String line : table.lines()) {
            for(int i=1;i<=10;i++) line=line.replace("%bal_top_name_"+i+"%",names.get(i-1))
                    .replace("%bal_top_short_"+i+"%",String.valueOf(679/(i+1)));
            demo.add(line.replace("%player_balance_short%","42").replace("%player_bal_rank%","12"));
        }
        var sourceStyle=table.style();
        var original=sourceStyle.background();
        var cutStyle=new Hologram.Style(sourceStyle.spacing(),sourceStyle.shadow(),
                new Hologram.Background(true,original.mode(),original.rgb(),100,Hologram.Corners.CUT),
                sourceStyle.columns(),sourceStyle.table(),sourceStyle.noBackground());
        // Test a legacy opaque backing separately from the live alpha template.
        var source=folder.resolve("balance.yml");
        var solid=Files.readString(source).replace("padding: 0","backing: '#30231F'\n  padding: 16")
                .replace("header-opacity: 60","header-opacity: 58").replace("body-opacity: 35","body-opacity: 20");
        Files.writeString(source,solid);
        table=new HologramFiles(dir).load().items().get("balance");
        var canvas = renderer.render(table.style(),demo);
        var split=renderer.render(cutStyle,demo);
        check(split.panels().size()==9,"expected 3 header, 3 body, 3 footer");
        check(split.panels().stream().allMatch(PanelLayer::cut),"cut corners");
        check(split.panels().stream().filter(a->a.opacity()==60).count()==3,"header 60");
        check(split.panels().stream().filter(a->a.opacity()==35).count()==6,"body 35");
        var flat=assemble(split);
        for(int y=0;y<flat.getHeight();y++) for(int x=0;x<flat.getWidth();x++)
            check(flat.getRGB(x,y)!=0xff000000,"black dots in text layer");
        System.out.println("True alpha overlays: 3 x 60%, 6 x 35%, no dots");
        var img = crop(assemble(canvas));
        check(img.getWidth()/canvas.density()==286,"shared column widths");
        // The entire middle column shares a single black overlay, from #1 to #10.
        int board = 0xff30231f, body = 0xff261c19;
        check(img.getRGB(16,16)==board && img.getRGB(16,39)==board,"title without plates");
        int first = table.style().table().padding()+49;
        for (int y=first;y<first+110;y++) check(img.getRGB(42,y)==body,"continuous column "+y);
        check(img.getRGB(41,first+5)==board && img.getRGB(42,first+111)==board && img.getRGB(42,first+122)==body,"gaps and footer");
        var hidden = new ArrayList<>(demo);
        hidden.set(4,hidden.get(4).replace("| &#E0C8FF","| <no-bg>&#E0C8FF"));
        var subset = crop(assemble(renderer.render(table.style(),hidden)));
        check(subset.getRGB(42,first+13)==board && subset.getRGB(16,first+13)==body && subset.getRGB(42,first+24)==body,
                "hide just one cell");
        var preview = new BufferedImage(img.getWidth()*3+48,img.getHeight()*3+48,BufferedImage.TYPE_INT_RGB);
        var g=preview.createGraphics();
        g.setColor(new Color(0x190F13));
        g.fillRect(0,0,preview.getWidth(),preview.getHeight());
        g.drawImage(img,24,24,img.getWidth()*3,img.getHeight()*3,null);
        g.dispose();
        ImageIO.write(preview,"png",output.toFile());
        System.out.println("Balance preview: "+canvas.tiles().size()+" tiles");
    }

    public static void main(String[] args) throws Exception {
        try (var png = RenderTest.class.getResourceAsStream("/font.png");
             var csv = RenderTest.class.getResourceAsStream("/font_metrics.csv")) {
            renderer.load(png, csv);
        }
        check(renderer.render(model, List.of("Баланс 123")).density() == 1, "plain density");
        var parsed = StyledTextParser.parse("<gradient:#FF0000:#0000FF>❶😀⛁️</gradient>");
        check(parsed.size() == 3 && parsed.get(1).ch() == 0x1f600 && parsed.get(1).r() == 128
                && parsed.get(2).b() == 255, "code points in gradient");
        var styled = StyledTextParser.parse("&l❶ &#FFF0BDq");
        check(styled.getFirst().bold() && !styled.getLast().bold(), "HEX must reset legacy bold");
        plates();
        verifyRows("⛁", "0000000007E0181821842184381C2FF42A543A5C2FF42A541A5807E000000000");
        verifyRows("&l❶", "07C01FF03FF87EFC7CFCFAFEFEFEFEFEFEFEFEFE7EFC783C3FF81FF007C00000");
        var masks = new HashSet<String>();
        masks.add(mask("?"));
        for (int cp : "⛁❶❷❸❹❺❻❼❽❾❿✦▎•😀".codePoints().toArray()) {
            String glyph = Character.toString(cp);
            check(masks.add(mask(glyph)), "duplicate glyph " + glyph);
            check(!mask("&l" + glyph).equals(mask("&l?")), "missing bold " + glyph);
        }
        check(mask("⛁").equals(mask("⛁️")), "variation selector");
        testPacks(Path.of(args[0]).resolveSibling("test-packs"));
        System.out.println("Folder, nested ZIP, MCPACK and reload passed");
        var lines = new ArrayList<>(List.of("&#FFBF32⛁ ❶❷❸❹❺❻❼❽❾❿", "&#DCACFF✦ Баланс • 84.2M"));
        tablePreview(Path.of(args[0]).resolveSibling("balance.png"));
        model = new Hologram.Style(1.35f, true);
        var canvas = renderer.render(model, lines);
        check(canvas.density() == 2, "native Unifont resolution");
        var img = assemble(canvas);
        System.out.printf("%d glyphs; %dx%d; %d tiles%n", renderer.glyphCount(), img.getWidth(), img.getHeight(), canvas.tiles().size());
        var preview = new BufferedImage(img.getWidth()*3, img.getHeight()*3, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = preview.createGraphics();
        g.setColor(new Color(0x191624));
        g.fillRect(0, 0, preview.getWidth(), preview.getHeight());
        g.drawImage(img, 0, 0, preview.getWidth(), preview.getHeight(), null);
        g.dispose();
        ImageIO.write(preview, "png", new File(args[0]));
    }
}
