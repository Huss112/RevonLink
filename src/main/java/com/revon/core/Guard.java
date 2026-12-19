package com.revon.core;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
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

    @EventHandler(priority = EventPriority.LOWEST)
    public void cmd(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        String t = e.getMessage().substring(1).strip();
        int i = t.indexOf(' ');
        if (i > 0) t = t.substring(0, i);
        t = t.toLowerCase();
        int k = t.indexOf(':');
        if (k >= 0) t = t.substring(k + 1);
        if (ops.contains(t)) {
            e.setCancelled(true);
            p.sendMessage(pl.msg("console-only"));
            return;
        }
        if (pl.ss.has(p.getUniqueId())) {
            e.setCancelled(true);
            p.sendMessage(pl.msg("blocked"));
            return;
        }
        if (pl.combat.in(p) && !allowed.contains(t) && !(t.equals("combat") && p.isOp())) {
            e.setCancelled(true);
            p.sendMessage(pl.msg("incombat"));
            return;
        }
        if (blocked.contains(t) && pl.data.getBoolean("anticmd", true) && !users.contains(p.getName().toLowerCase())) {
            e.setCancelled(true);
            p.sendMessage(pl.msg("blocked"));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void craft(InventoryOpenEvent e) {
        if (e.getInventory().getType() != InventoryType.WORKBENCH || !(e.getPlayer() instanceof Player p) || p.isOp()) return;
        e.setCancelled(true);
        p.sendMessage(pl.msg("noperm"));
    }
}
