package io.github.kastient.hologramsplus.runtime;

import io.github.kastient.hologramsplus.config.Hologram;
import io.github.kastient.hologramsplus.render.CanvasFontRenderer;
import io.github.kastient.hologramsplus.render.CanvasFontRenderer.RenderedCanvas;
import java.util.*;
import java.util.concurrent.*;

final class RenderCache implements AutoCloseable {
    record Key(Hologram.Style style,List<String> lines) {}
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r,"HologramsPlus-render");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<Key,CompletableFuture<RenderedCanvas>> jobs = new HashMap<>();
    private final Map<Key,RenderedCanvas> recent = new LinkedHashMap<>(16,0.75f,true);
    private int tiles;
    private final CanvasFontRenderer fonts;

    RenderCache(CanvasFontRenderer fonts) { this.fonts = fonts; }

    CompletableFuture<RenderedCanvas> request(Key key) {
        var cached = recent.get(key);
        if (cached != null) return CompletableFuture.completedFuture(cached);
        if (jobs.containsKey(key)) return jobs.get(key);
        if (jobs.size() >= 32) return null;
        var job = CompletableFuture.supplyAsync(() -> fonts.render(key.style,key.lines),worker);
        jobs.put(key,job);
        return job;
    }

    void collect() {
        var it = jobs.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!e.getValue().isDone()) continue;
            it.remove();
            if (e.getValue().isCompletedExceptionally()) continue;
            var canvas = e.getValue().join();
            tiles += canvas.tiles().size();
            recent.put(e.getKey(),canvas);
            while (tiles > 256) {
                var first = recent.values().iterator();
                tiles -= first.next().tiles().size();
                first.remove();
            }
        }
    }

    @Override public void close() { worker.shutdownNow(); }
}
