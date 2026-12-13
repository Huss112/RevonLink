package me.revon.afk;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class AfkCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = List.of("wand", "create", "awards", "delete", "list", "reload");

    private final RevonAFK plugin;

    public AfkCommand(RevonAFK plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("revonafk.admin")) {
            sender.sendMessage(plugin.msg("no-permission"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(plugin.msg("usage"));
            return true;
        }

        ZoneManager zm = plugin.getZones();
        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "wand" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.msg("players-only")); return true; }
                p.getInventory().addItem(plugin.createWand());
                p.sendMessage(plugin.msg("wand-given"));
            }
            case "create" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.msg("players-only")); return true; }
                if (args.length < 2) { sender.sendMessage(plugin.msg("usage")); return true; }
                String name = args[1];
                if (!name.matches("[A-Za-z0-9_-]{1,32}")) { sender.sendMessage(plugin.msg("invalid-name")); return true; }
                if (zm.get(name) != null) { sender.sendMessage(plugin.msg("zone-exists")); return true; }
                Location[] sel = plugin.getSelections().get(p.getUniqueId());
                if (sel == null || sel[0] == null || sel[1] == null) {
                    sender.sendMessage(plugin.msg("need-selection"));
                    return true;
                }
                if (!sel[0].getWorld().equals(sel[1].getWorld())) {
                    sender.sendMessage(plugin.msg("different-worlds"));
                    return true;
                }
                AfkZone z = zm.create(name, sel[0], sel[1]);
                sender.sendMessage(plugin.msg("zone-created",
                        "{name}", z.getName(), "{time}", AfkTask.format(z.getTimeSeconds())));
            }
            case "awards" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.msg("players-only")); return true; }
                if (args.length < 2) { sender.sendMessage(plugin.msg("usage")); return true; }
                AfkZone z = zm.get(args[1]);
                if (z == null) { sender.sendMessage(plugin.msg("zone-not-found")); return true; }
                plugin.getAwardsGui().open(p, z);
            }
            case "delete" -> {
                if (args.length < 2) { sender.sendMessage(plugin.msg("usage")); return true; }
                AfkZone z = zm.get(args[1]);
                if (z == null) { sender.sendMessage(plugin.msg("zone-not-found")); return true; }
                zm.delete(z);
                sender.sendMessage(plugin.msg("zone-deleted", "{name}", z.getName()));
            }
            case "list" -> {
                if (zm.isEmpty()) { sender.sendMessage(plugin.msg("no-zones")); return true; }
                String list = zm.all().stream().map(AfkZone::getName).collect(Collectors.joining(", "));
                sender.sendMessage(plugin.msg("zone-list", "{list}", list));
            }
            case "reload" -> {
                plugin.reloadConfig();
                zm.load();
                plugin.getTask().clear();
                sender.sendMessage(plugin.msg("reloaded"));
            }
            default -> sender.sendMessage(plugin.msg("usage"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("revonafk.admin")) return List.of();
        if (args.length == 1) {
            String start = args[0].toLowerCase(Locale.ROOT);
            return SUBS.stream().filter(s -> s.startsWith(start)).collect(Collectors.toList());
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("awards") || args[0].equalsIgnoreCase("delete"))) {
            String start = args[1].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (AfkZone z : plugin.getZones().all()) {
                if (z.getName().toLowerCase(Locale.ROOT).startsWith(start)) out.add(z.getName());
            }
            return out;
        }
        return List.of();
    }
}
