package com.revon.core;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import java.util.HashSet;
import java.util.Set;

public class Guard implements Listener {
    static final Set<String> ops = Set.of("op", "deop");
    final Main pl;
    final Set<String> blocked = new HashSet<>();
    final Set<String> allowed = new HashSet<>();

    Guard(Main pl) {
        this.pl = pl;
        load();
    }

    void load() {
        blocked.clear();
        allowed.clear();
        for (String s : pl.getConfig().getStringList("anticmd.blocked")) blocked.add(s.toLowerCase());
        for (String s : pl.getConfig().getStringList("combat.allowed-cmds")) allowed.add(s.toLowerCase());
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
        if (blocked.contains(t) && pl.data.getBoolean("anticmd", true) && !p.isOp() && !p.hasPermission("cmd.revon")) {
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
