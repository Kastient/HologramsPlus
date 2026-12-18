package io.github.kastient.hologramsplus;

import cn.nukkit.Player;
import io.github.kastient.hologramsplus.runtime.PanelPackets;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.scheduler.TaskHandler;
import io.github.kastient.hologramsplus.commands.DisplayCommand;
import io.github.kastient.hologramsplus.config.*;
import io.github.kastient.hologramsplus.render.CanvasFontRenderer;
import io.github.kastient.hologramsplus.runtime.DisplayEngine;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class HologramsPlus extends PluginBase {
    private final ScheduledExecutorService io = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r,"HologramsPlus-io");
        t.setDaemon(true);
        return t;
    });
    private final Queue<Runnable> results = new ConcurrentLinkedQueue<>();
    private volatile Map<String,Hologram> items = Map.of();
    private DisplayCommand command;
    private DisplayEngine engine;
    private HologramFiles files;
    private File packs;
    private WatchService watcher;
    private TaskHandler task;
    private volatile boolean autoReload;
    private volatile boolean stopping;
    private ScheduledFuture<?> pendingReload;

    public Map<String,Hologram> items() { return items; }

    @Override public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(),"placeholders.txt").exists()) saveResource("placeholders.txt",false);
        if (!new File(getDataFolder(),"holograms").exists())
            saveResource("holograms/balance.yml",false);
        packs = new File(getServer().getFilePath(),"resource_packs");
        files = new HologramFiles(getDataFolder().toPath());
        try {
            if (!PanelPackets.register(getServer()))
                getLogger().warning("Backgrounds disabled. Check HologramsPlus.mcpack in resource_packs.");
            else getLogger().info("Background pack loaded.");
            engine = new DisplayEngine(getServer(),io,getLogger()::warning);
            var fonts = fonts();
            HologramFiles.Snapshot data;
            try { data = files.load(); }
            catch (Exception e) {
                getLogger().error("Invalid YAML. "+e.getMessage());
                data = new HologramFiles.Snapshot(20,Map.of());
            }
            items = data.items();
            engine.apply(data,fonts);
            command = new DisplayCommand(this);
            getServer().getCommandMap().register("hologramsplus",command);
            task = getServer().getScheduler().scheduleRepeatingTask(this, () -> {
                for (Runnable action; (action = results.poll()) != null;) action.run();
                engine.tick();
            },1);
            try {
                watcher = files.watch();
                autoReload = data.autoReload();
                Thread thread = new Thread(this::watch,"HologramsPlus-watch");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException e) { getLogger().warning("File watching failed. Use /holo reload."); }
            getLogger().info("Holograms loaded = "+items.size()+", pack glyphs = "+fonts.rpGlyphCount());
        } catch (Exception e) {
            getLogger().error("Could not start HologramsPlus",e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private CanvasFontRenderer fonts() throws IOException {
        var renderer = new CanvasFontRenderer();
        try (var png = getClass().getResourceAsStream("/font.png");
             var metrics = getClass().getResourceAsStream("/font_metrics.csv")) {
            renderer.load(png,metrics);
        }
        renderer.loadResourcePackGlyphs(packs);
        return renderer;
    }

    // Block on directory notifications. Coalesce editor saves on the serial I/O executor.
    private void watch() {
        try {
            while (!stopping) {
                WatchKey key = watcher.take();
                boolean changed = files.changed(key);
                if (!key.reset()) break;
                if (autoReload && changed && !stopping) {
                    if (pendingReload != null) pendingReload.cancel(false);
                    pendingReload = io.schedule(() -> {
                        if (autoReload && !stopping) read(null,Action.AUTO,null,null);
                    },300,TimeUnit.MILLISECONDS);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ClosedWatchServiceException | RejectedExecutionException ignored) {
            // Plugin shutdown.
        }
    }

    private enum Action { AUTO, RELOAD, CREATE, DELETE, MOVE }

    public void reload(Player p) { io.execute(() -> read(p,Action.RELOAD,null,null)); }
    public void create(Player p,Hologram h) { io.execute(() -> read(p,Action.CREATE,h,h.id())); }
    public void move(Player p,Hologram h) { io.execute(() -> read(p,Action.MOVE,h,h.id())); }
    public void delete(Player p,String id) { io.execute(() -> read(p,Action.DELETE,null,id)); }

    private void read(Player p, Action action, Hologram target, String id) {
        try {
            var current = files.load();
            switch (action) {
                case CREATE -> files.create(target);
                case MOVE -> files.move(target);
                case DELETE -> files.delete(id);
                default -> {}
            }
            var data = switch (action) {
                case CREATE,MOVE,DELETE -> files.load();
                default -> current;
            };
            var fresh = action == Action.RELOAD ? fonts() : null;
            autoReload = data.autoReload();
            results.add(() -> {
                boolean changed = !List.copyOf(items.keySet()).equals(List.copyOf(data.items().keySet()));
                items = data.items();
                engine.apply(data,fresh);
                if (changed) command.refresh();
                if (p != null && p.isOnline()) p.sendMessage(switch (action) {
                    case CREATE -> "Created "+id;
                    case MOVE -> "Moved "+id;
                    case DELETE -> "Archived "+id;
                    default -> "Holograms loaded = "+items.size();
                });
            });
        } catch (Exception e) {
            results.add(() -> {
                getLogger().warning("Could not apply changes. "+e.getMessage());
                if (p != null && p.isOnline()) p.sendMessage(String.valueOf(e.getMessage()).split("\\R",2)[0]);
            });
        }
    }

    @Override public void onDisable() {
        if (task != null) task.cancel();
        if (command != null) {
            var map = getServer().getCommandMap();
            for (String name : List.of("holo","hologramsplus:holo"))
                if (map.getCommand(name) == command) map.unregister(name);
        }
        stopping = true;
        io.shutdownNow();
        if (watcher != null) try { watcher.close(); } catch (IOException ignored) {}
        if (engine != null) engine.close();
        results.clear();
    }
}
