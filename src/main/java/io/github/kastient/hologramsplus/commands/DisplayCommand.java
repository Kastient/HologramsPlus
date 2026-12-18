package io.github.kastient.hologramsplus.commands;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.command.data.*;
import cn.nukkit.level.Location;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.UpdateSoftEnumPacket;
import io.github.kastient.hologramsplus.HologramsPlus;
import io.github.kastient.hologramsplus.config.Hologram;
import io.github.kastient.hologramsplus.config.HologramFiles;

import java.util.*;

public final class DisplayCommand extends Command {
    private static final String HELP = "/holo create <id> · move <id> · delete <id> · tp <id> · list · reload";
    private final HologramsPlus plugin;
    private final CommandEnum ids;

    public DisplayCommand(HologramsPlus plugin) {
        super("holo","Manage holograms",HELP);
        this.plugin = plugin;
        ids = new CommandEnum("HologramsPlusIds", () -> plugin.items().keySet());
        var params = new LinkedHashMap<String,CommandParameter[]>();
        for (String action : List.of("create","move","delete","tp","list","reload")) {
            var verb = CommandParameter.newEnum("action",new CommandEnum("HologramsPlus_"+action,action));
            params.put(action, switch (action) {
                case "create" -> new CommandParameter[]{verb,CommandParameter.newType("id",CommandParamType.STRING)};
                case "move","delete","tp" -> new CommandParameter[]{verb,CommandParameter.newEnum("id",ids)};
                default -> new CommandParameter[]{verb};
            });
        }
        setCommandParameters(params);
    }

    @Override public boolean testPermissionSilent(CommandSender sender) {
        return sender instanceof Player p && p.isOp();
    }
    @Override public boolean testPermission(CommandSender sender) { return testPermissionSilent(sender); }

    @Override public CommandDataVersions generateCustomCommandData(Player player) {
        return player.isOp() ? super.generateCustomCommandData(player) : null;
    }

    public void refresh() {
        for (Player p : plugin.getServer().getOnlinePlayers().values()) {
            if (!p.isOp() || !p.spawned) continue;
            var pk = new UpdateSoftEnumPacket();
            pk.name = ids.getName();
            pk.type = UpdateSoftEnumPacket.Type.SET;
            pk.values = plugin.items().keySet().toArray(String[]::new);
            p.dataPacket(pk);
        }
    }

    @Override public boolean execute(CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player p) || !p.isOp() || !plugin.isEnabled()) return true;
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1 && action.equals("list")) {
            p.sendMessage(plugin.items().isEmpty() ? "No holograms found." : String.join(", ",plugin.items().keySet()));
        } else if (args.length == 1 && action.equals("reload")) {
            plugin.reload(p);
        } else if (args.length == 2 && (action.equals("create") || action.equals("move"))) {
            try {
                String id = HologramFiles.validId(args[1]);
                var h = Hologram.atPlayer(id,p.getLevel().getFolderName(),p.x,p.y+p.getEyeHeight(),p.z,p.getYaw());
                if (action.equals("move")) plugin.move(p,h);
                else plugin.create(p,h);
            } catch (IllegalArgumentException ex) { p.sendMessage(ex.getMessage()); }
        } else if (args.length == 2 && (action.equals("delete") || action.equals("tp"))) {
            var h = plugin.items().get(args[1]);
            if (h == null) p.sendMessage("Unknown hologram " + args[1]);
            else if (action.equals("delete")) plugin.delete(p,h.id());
            else teleport(p,h);
        } else p.sendMessage(HELP);
        return true;
    }

    private void teleport(Player p, Hologram h) {
        var world = plugin.getServer().getLevelByName(h.world());
        if (world == null) { p.sendMessage("World is not loaded."); return; }
        double a = Math.toRadians(h.yaw());
        var target = new Vector3(h.x()-3*Math.sin(a), h.y()-p.getEyeHeight(), h.z()+3*Math.cos(a));
        var safe = world.getSafeSpawn(target);
        if (safe == null || safe.distanceSquared(target) > 256) {
            p.sendMessage("No safe spot nearby.");
            return;
        }
        double dx = h.x()-safe.x, dz = h.z()-safe.z;
        double yaw = Math.toDegrees(Math.atan2(-dx,dz));
        double pitch = -Math.toDegrees(Math.atan2(h.y()-safe.y-p.getEyeHeight(),Math.hypot(dx,dz)));
        if (!p.teleport(new Location(safe.x,safe.y,safe.z,yaw,pitch,world))) p.sendMessage("Teleport cancelled.");
    }
}
