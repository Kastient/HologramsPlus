package io.github.kastient.hologramsplus;

import io.github.kastient.hologramsplus.config.*;
import java.nio.file.*;

public final class ConfigTest {
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory(Path.of("build"), "test-config");
        Path root = dir.resolve("config.yml");
        Files.writeString(root, """
                settings:
                  update-ticks: 12
                  tile-size: 256
                displays:
                  '1':
                    world: world
                    x: 23.125
                    y: 80
                    z: -13.6
                    billboard: vertical
                    lines:
                - "&8─── <gradient:#FFFF00:#FF0000>★</gradient>"
                - "&7Ваш баланс: &a%player_balance%"
                """);
        var files = new HologramFiles(dir);
        var data = files.load();
        var h = data.items().get("1");
        check(data.ticks()==12 && h.mode()==Hologram.Mode.HORIZONTAL && h.x()==23.125);
        check(h.lines().getLast().equals("&7Ваш баланс: &a%player_balance%"));
        check(!Files.readString(root).contains("tile-size"));
        Path first = dir.resolve("holograms/1.yml");
        String raw = Files.readString(first);
        check(!raw.contains("billboard") && raw.contains("background:") && !h.style().background().visible());
        Files.writeString(first,raw.substring(0,raw.indexOf("background:"))+raw.substring(raw.indexOf("# Blank")));
        check(files.load().items().get("1").equals(h));
        String enabled = raw.replace("enabled: false","enabled: true").replace("mode: full","mode: lines")
                .replace("corners: cut","corners: square").replace("#000000","#621F44");
        Files.writeString(first,enabled);
        var bg = files.load().items().get("1").style().background();
        check(bg.equals(new Hologram.Background(true,Hologram.Panel.LINES,0x621F44,65,Hologram.Corners.SQUARE)));
        for (String invalid : java.util.List.of(enabled.replace("65","101"),enabled.replace("621F44","FFFF"),
                enabled.replace("mode: lines","mode: row"),enabled.replace("corners: square","corners: circle"))) {
            Files.writeString(first,invalid);
            try { files.load(); throw new AssertionError(invalid); } catch(java.io.IOException expected) {}
        }
        try(var stream = ConfigTest.class.getResourceAsStream("/holograms/balance.yml")) {
            Files.write(first,stream.readAllBytes());
        }
        var table = files.load().items().get("balance");
        var tokens = new io.github.kastient.hologramsplus.text.PlaceholderEngine(null,Runnable::run);
        check(!table.enabled() && tokens.hasPlaceholders(table.lines()) && tokens.usesPlayerPlaceholders(table.lines()));
        check(!tokens.hasPlaceholders(java.util.List.of("%unknown%", "50%", "%bal_top_name_0%")));
        check(tokens.hasPlaceholders(java.util.List.of("%BAL_TOP_MONEY_42%")));
        check(!tokens.usesPlayerPlaceholders(java.util.List.of("%bal_top_short_5%")));
        check(table.style().columns().size()==3 && table.lines().size()==15);
        Files.writeString(first,HologramFiles.format(table));
        check(files.load().items().get("balance").equals(table));
        Files.writeString(first,Files.readString(first).replace("[24, 102, 122]","[26, 100]"));
        try { files.load(); throw new AssertionError("columns"); } catch(java.io.IOException expected) {}
        System.out.println("Background and table checks passed");
        String edited = raw.replace("id: '1'","id: 'Баланс'").replace("horizontal\n","full\n");
        String broken = edited.replace("\nlines:", "\n    lines:").replace("\n  - ", "\n- ");
        Files.writeString(first,broken);
        var renamed = files.load().items().get("баланс");
        check(renamed.mode()==Hologram.Mode.FULL && renamed.lines().equals(h.lines()));
        check(edited.equals(Files.readString(first)));
        Files.writeString(first,edited.replace("rotation: full","rotation: spin"));
        check(files.load().items().get("Баланс").mode()==Hologram.Mode.HORIZONTAL);
        var target = Hologram.atPlayer("баланс","world_test",17.25,79.62,48.6,87.6);
        check(Hologram.atPlayer("x","world",0,0,0,45).yaw()==225);
        check(Hologram.atPlayer("x","world",0,0,0,-135).yaw()==45);
        files.move(target);
        var moved=files.load().items().get("Баланс");
        check(moved.yaw()==270 && moved.world().equals("world_test") && moved.x()==17.25
                && moved.y()==79.62 && moved.z()==48.6 && moved.mode()==Hologram.Mode.HORIZONTAL);
        check(moved.lines().equals(h.lines()) && Files.readString(first).contains("# Yaw"));
        check(Hologram.atPlayer("x","world",0,0,0,-89).yaw()==90);
        check(Hologram.atPlayer("x","world",0,0,0,1.3).yaw()==180);
        check(Hologram.atPlayer("x","world",0,0,0,179.1).yaw()==0);
        Files.writeString(root,"update-ticks: 20\nauto-reload: false\n");
        check(!files.load().autoReload());
        files.create(h);
        check(files.load().items().size()==2);
        Files.writeString(first,raw);
        try { files.load(); throw new AssertionError("duplicate id"); } catch (java.io.IOException expected) {}
        Files.writeString(first,edited);
        files.load();
        files.delete("баланс");
        check(files.load().items().size()==1 && !Files.exists(first));
        files.delete("1");
        check(files.load().items().isEmpty());
        System.out.println("Migration, indentation, rename, duplicate ID and archive passed");
    }
}
