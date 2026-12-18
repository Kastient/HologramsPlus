package io.github.kastient.hologramsplus.runtime;

import cn.nukkit.network.protocol.*;
import java.util.function.Consumer;

// Only the server thread owns a view. Keep the active grid until its replacement is ready.
final class TileView {
    private final Consumer<DataPacket> send;
    private TilePackets[] visible = new TilePackets[0], staging;
    private Frame active, pending;
    private Pose last;
    private long started;
    private boolean spawned;

    private final int protocol;
    private final PanelPackets.View panels;

    TileView(Consumer<DataPacket> send, int protocol) {
        this.send = send;
        panels = new PanelPackets.View(send);
        this.protocol = protocol;
    }
    boolean busy() { return pending != null; }

    void submit(Frame frame, long tick) {
        if (busy()) throw new IllegalStateException("Frame in progress");
        pending = frame;
        if (frame.compatible(active)) return;
        started = tick;
        staging = new TilePackets[frame.size()];
        var entries = new PlayerListPacket.Entry[staging.length];
        for (int i = 0; i < staging.length; i++) {
            staging[i] = new TilePackets();
            entries[i] = staging[i].register(TilePackets.skin(frame,i));
        }
        send.accept(TilePackets.list(true,entries));
    }

    private void unlist() {
        var entries = new PlayerListPacket.Entry[staging.length];
        for (int i = 0; i < entries.length; i++) entries[i] = new PlayerListPacket.Entry(staging[i].uuid);
        send.accept(TilePackets.list(false,entries));
    }

    void cancelPending() {
        if (staging != null) {
            unlist();
            if (spawned) for (var tile : staging) send.accept(tile.remove());
        }
        staging = null;
        pending = null;
        spawned = false;
    }

    void clear() {
        cancelPending();
        panels.clear();
        for (var tile : visible) send.accept(tile.remove());
        visible = new TilePackets[0];
        active = null;
        last = null;
    }

    private Pose pose(Frame f, double x, double y, double z) {
        return Pose.forViewer(f.h(),x,y,z,last == null ? f.h().yaw() : last.yaw()).network();
    }

    void tick(long tick, double x, double eyeY, double z) {
        if (pending != null) {
            if (staging == null || (spawned && tick-started >= 5)) {
                commit(pose(pending,x,eyeY,z));
                return;
            }
            if (!spawned && tick > started) {
                Pose p = pose(pending,x,eyeY,z);
                var point = PanelPackets.text(pending,p);
                for (var tile : staging) send.accept(tile.spawn(pending,point,p,protocol));
                spawned = true;
            }
        }
        if (active == null || !active.follows()) return;
        Pose p = pose(active,x,eyeY,z);
        if (!p.closeTo(last)) {
            move(visible,active,p);
            panels.move(p);
        }
    }

    private void move(TilePackets[] tiles, Frame frame, Pose p) {
        var point = PanelPackets.text(frame,p);
        for (var tile : tiles) send.accept(tile.move(frame,point,p));
        last = p;
    }

    private void commit(Pose p) {
        Frame next = pending;
        if (staging != null) {
            // Same tick, in order: place all new tiles, reveal them, retire every old UUID.
            move(staging,next,p);
            for (var tile : staging) send.accept(tile.reveal(next,protocol));
            for (var tile : visible) send.accept(tile.remove());
            unlist();
            visible = staging;
            staging = null;
            spawned = false;
        } else {
            for (int i = 0; i < visible.length; i++) {
                if (!next.samePixels(active,i)) send.accept(visible[i].repaint(TilePackets.skin(next,i)));
            }
            if (!p.closeTo(last)) move(visible,next,p);
            if (next.h().scale() != active.h().scale())
                for (var tile : visible) send.accept(tile.reveal(next,protocol));
        }
        panels.apply(next,p);
        active = next;
        pending = null;
    }
}
