package io.github.kastient.hologramsplus.runtime;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.level.Level;
import io.github.kastient.hologramsplus.config.Hologram;
import io.github.kastient.hologramsplus.config.HologramFiles.Snapshot;
import io.github.kastient.hologramsplus.render.CanvasFontRenderer;
import io.github.kastient.hologramsplus.render.CanvasFontRenderer.RenderedCanvas;
import io.github.kastient.hologramsplus.text.PlaceholderEngine;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class DisplayEngine implements AutoCloseable {
    private final Server server;
    private final Consumer<String> warn;
    private final PlaceholderEngine text;
    private final Map<String,Group> groups = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private RenderCache cache;
    private int interval, remaining;
    private long tick;
    private boolean scan;

    public DisplayEngine(Server server, Executor worker, Consumer<String> warn) {
        this.server = server;
        this.warn = warn;
        text = new PlaceholderEngine(server,worker);
    }

    private static final class Viewer {
        final Player player;
        final TileView view;
        CompletableFuture<RenderedCanvas> job;
        RenderCache.Key requested, shown;
        long next;
        Viewer(Player player) {
            this.player = player;
            view = new TileView(player::dataPacket,player.protocol);
        }
        void reset() {
            view.cancelPending();
            job = null;
            shown = requested = null;
            next = 0;
        }
    }

    private final class Group {
        Hologram h;
        boolean personal, dynamic;
        final Map<UUID,Viewer> viewers = new LinkedHashMap<>();
        RenderCache.Key shared;
        long expires;

        void configure(Hologram model, boolean force) {
            if (!force && model.equals(h)) return;
            h = model;
            personal = text.usesPlayerPlaceholders(h.lines());
            dynamic = text.hasPlaceholders(h.lines());
            shared = null;
            viewers.values().forEach(Viewer::reset);
        }

        boolean inRange(Player p, Level level) {
            if (level == null || p.getLevel() != level || !p.isOnline() || !p.spawned) return false;
            double dx = p.x-h.x(), dy = p.y+p.getEyeHeight()-h.y(), dz = p.z-h.z();
            return dx*dx+dy*dy+dz*dz <= h.distance()*h.distance();
        }

        void scan() {
            Level level = server.getLevelByName(h.world());
            viewers.values().removeIf(v -> {
                if (inRange(v.player,level)) return false;
                if (v.player.isOnline()) v.view.clear();
                return true;
            });
            if (level == null) return;
            for (var p : level.getPlayers().values()) {
                if (inRange(p,level)) viewers.computeIfAbsent(p.getUniqueId(),id -> new Viewer(p));
            }
        }

        void update(Viewer v) {
            Player p = v.player;
            if (v.view.busy()) return;
            if (v.job == null && tick >= v.next) {
                if (v.requested == null) {
                    if (personal || shared == null || tick >= expires) {
                        var lines = dynamic ? text.resolveAll(h.lines(),p) : h.lines();
                        v.requested = new RenderCache.Key(h.style(),lines);
                        if (!personal) {
                            shared = v.requested;
                            expires = dynamic ? tick+interval : Long.MAX_VALUE;
                        }
                    } else v.requested = shared;
                    v.next = dynamic ? tick+interval : Long.MAX_VALUE;
                    if (v.requested.equals(v.shown)) { v.requested = null; return; }
                }
                v.job = cache.request(v.requested);
                if (v.job == null) { v.next = tick+1; return; }
            }
            if (v.job != null && v.job.isDone() && remaining > 0) {
                try {
                    var canvas = v.job.join();
                    remaining -= canvas.tiles().size();
                    v.view.submit(new Frame(h,canvas),tick);
                    v.shown = v.requested;
                } catch (CompletionException e) {
                    warn.accept(h.id()+" — "+e.getCause().getMessage());
                    v.shown = v.requested;
                } finally {
                    v.job = null;
                    v.requested = null;
                }
            }
        }

        void clear() {
            for (var v : viewers.values()) if (v.player.isOnline()) v.view.clear();
            viewers.clear();
        }
    }

    public void apply(Snapshot data, CanvasFontRenderer fonts) {
        boolean force = fonts != null || interval != data.ticks();
        if (fonts != null) {
            if (cache != null) cache.close();
            cache = new RenderCache(fonts);
        }
        interval = data.ticks();
        groups.entrySet().removeIf(e -> {
            var h = data.items().get(e.getKey());
            if (h != null && h.enabled() && h.world().equals(e.getValue().h.world())) return false;
            e.getValue().clear();
            return true;
        });
        for (var h : data.items().values()) {
            if (h.enabled()) groups.computeIfAbsent(h.id(),id -> new Group()).configure(h,force);
        }
        scan = true;
    }

    public void tick() {
        tick++;
        cache.collect();
        boolean changed = text.collect();
        remaining = 48;
        boolean check = scan || tick % 4 == 0;
        scan = false;
        for (var group : groups.values()) {
            if (check) group.scan();
            if (group.viewers.isEmpty()) continue;
            if (changed && group.dynamic) group.shared = null;
            for (var v : group.viewers.values()) {
                var player = v.player;
                if (!player.isOnline() || !player.spawned) continue;
                if (changed && group.dynamic) v.next = 0;
                group.update(v);
                v.view.tick(tick,player.x,player.y+player.getEyeHeight(),player.z);
            }
        }
    }

    @Override public void close() {
        groups.values().forEach(Group::clear);
        groups.clear();
        if (cache != null) cache.close();
    }
}
