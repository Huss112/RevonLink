package com.revon.core;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public class Guard implements Listener {
    static final Set<String> ops = Set.of("op", "deop");
    final Main pl;
    final Set<String> blocked = new HashSet<>();
    final Set<String> users = new HashSet<>();
    final Set<String> allowed = new HashSet<>();

    Guard(Main pl) {
        this.pl = pl;
        load();
    }

    void load() {
        blocked.clear();
        users.clear();
        allowed.clear();
        var cf = pl.getConfig();
        for (String s : pl.data.contains("anticmd-cmds") ? pl.data.getStringList("anticmd-cmds") : cf.getStringList("anticmd.cmds")) blocked.add(s.toLowerCase());
        for (String s : pl.data.contains("anticmd-users") ? pl.data.getStringList("anticmd-users") : cf.getStringList("anticmd.users")) users.add(s.toLowerCase());
        for (String s : cf.getStringList("combat.allowed-cmds")) allowed.add(s.toLowerCase());
    }

    void save() {
        pl.data.set("anticmd-cmds", new ArrayList<>(blocked));
        pl.data.set("anticmd-users", new ArrayList<>(users));
        pl.saveData();
    }

    boolean can(CommandSender s) {
        return !(s instanceof Player p) || users.contains(p.getName().toLowerCase());
    }

    String norm(String c) {
        c = c.toLowerCase();
        return c.startsWith("/") ? c.substring(1) : c;
    }

    String first(String m) {
        String t = m.strip().toLowerCase();
        int i = t.indexOf(' ');
        if (i > 0) t = t.substring(0, i);
        int k = t.indexOf(':');
        return k >= 0 ? t.substring(k + 1) : t;
    }

    String verdict(Player p, String msg) {
        String m = msg.substring(1);
        String t = first(m);
        String in = null;
        if (t.equals("execute")) {
            String l = m.toLowerCase();
            int i = l.lastIndexOf(" run ");
            if (i >= 0) in = first(l.substring(i + 5));
        }
        if (ops.contains(t) || (in != null && ops.contains(in))) return "console-only";
        if (pl.ss.has(p.getUniqueId())) return "blocked";
        if (pl.combat.in(p) && !allowed.contains(t) && !(t.equals("combat") && p.isOp())) return "incombat";
        if (pl.data.getBoolean("anticmd", true) && !users.contains(p.getName().toLowerCase())) {
            if (blocked.contains(t) || (in != null && blocked.contains(in))) return "blocked";
        }
        return null;
    }

    void alert(Player p, String msg) {
        if (!pl.getConfig().getBoolean("anticmd.alert", true)) return;
        pl.getLogger().warning(p.getName() + " tried: " + msg);
        Component c = Main.raw("&c" + p.getName() + " &7tried &f").append(Component.text(msg));
        for (Player x : Bukkit.getOnlinePlayers()) if (users.contains(x.getName().toLowerCase())) x.sendMessage(c);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void cmd(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        String v = verdict(p, e.getMessage());
        if (v == null) return;
        e.setCancelled(true);
        p.sendMessage(pl.msg(v));
        if (v.equals("blocked") && !pl.ss.has(p.getUniqueId())) alert(p, e.getMessage());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void recheck(PlayerCommandPreprocessEvent e) {
        if (!e.isCancelled() && verdict(e.getPlayer(), e.getMessage()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void send(PlayerCommandSendEvent e) {
        boolean mine = users.contains(e.getPlayer().getName().toLowerCase());
        e.getCommands().removeIf(c -> {
            String t = c.toLowerCase();
            int k = t.indexOf(':');
            if (k >= 0) t = t.substring(k + 1);
            if (ops.contains(t)) return true;
            return !mine && (blocked.contains(t) || t.equals("anticmd"));
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void craft(InventoryOpenEvent e) {
        if (e.getInventory().getType() != InventoryType.WORKBENCH || !(e.getPlayer() instanceof Player p) || p.isOp()) return;
        e.setCancelled(true);
        p.sendMessage(pl.msg("noperm"));
    }
}
