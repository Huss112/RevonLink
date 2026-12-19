package com.revon.core;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class Tele implements CommandExecutor {
    static final String[] keys = {"spawn", "afk", "crate", "shop", "mediaa", "revon", "revonplus", "revondplus"};
    final Main pl;
    final Map<UUID, BukkitTask> act = new HashMap<>();

    Tele(Main pl) {
        this.pl = pl;
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only");
            return true;
        }
        String n = c.getName();
        if (n.startsWith("set")) {
            String k = n.substring(3);
            pl.data.set("loc." + k, p.getLocation());
            pl.saveData();
            p.sendMessage(pl.msg("set", "%n%", k));
            return true;
        }
        go(p, n);
        return true;
    }

    void stop(Player p) {
        BukkitTask t = act.remove(p.getUniqueId());
        if (t != null) {
            t.cancel();
            p.clearTitle();
        }
    }

    boolean moved(Player p, Location o) {
        Location n = p.getLocation();
        return n.getBlockX() != o.getBlockX() || n.getBlockZ() != o.getBlockZ() || !n.getWorld().equals(o.getWorld());
    }

    void go(Player p, String k) {
        var cf = pl.getConfig();
        String perm = cf.getString("warps." + k + ".perm", "");
        if (!perm.isEmpty() && !p.hasPermission(perm)) {
            p.sendMessage(pl.msg("noperm"));
            return;
        }
        Location t = pl.data.getLocation("loc." + k);
        if (t == null) {
            p.sendMessage(pl.msg("notset"));
            return;
        }
        if (pl.combat.in(p)) {
            p.sendMessage(pl.msg("incombat"));
            return;
        }
        stop(p);
        int d = cf.getInt("warps." + k + ".delay", 0);
        if (d <= 0) {
            p.teleport(t);
            return;
        }
        Location o = p.getLocation();
        boolean mv = cf.getBoolean("cancel-on-move", true);
        String tt = cf.getString("tp.title", "");
        String sub = cf.getString("tp.sub", "");
        act.put(p.getUniqueId(), new BukkitRunnable() {
            int s = d;

            public void run() {
                if (!p.isOnline() || pl.combat.in(p) || (mv && moved(p, o))) {
                    act.remove(p.getUniqueId());
                    cancel();
                    if (p.isOnline()) {
                        p.clearTitle();
                        p.sendMessage(pl.msg("cancelled"));
                    }
                    return;
                }
                if (s <= 0) {
                    act.remove(p.getUniqueId());
                    cancel();
                    p.clearTitle();
                    p.teleport(t);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
                    return;
                }
                Main.title(p, tt, sub.replace("%t%", String.valueOf(s)), 0, 1100, 0);
                float pitch = Math.min(2f, 0.5f + 1.5f * (d - s) / Math.max(1, d - 1));
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, pitch);
                s--;
            }
        }.runTaskTimer(pl, 0L, 20L));
    }
}
