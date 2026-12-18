package com.revon.core;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import java.util.List;

public class Lag implements CommandExecutor, TabCompleter {
    final Main pl;
    int left;

    Lag(Main pl) {
        this.pl = pl;
        left = iv();
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L, 20L);
    }

    int iv() {
        return Math.max(10, pl.getConfig().getInt("clearlag.interval", 120));
    }

    int count(boolean remove) {
        int n = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Item i : w.getEntitiesByClass(Item.class)) {
                if (remove) i.remove();
                n++;
            }
        }
        return n;
    }

    void tick() {
        left--;
        int w = pl.getConfig().getInt("clearlag.warn", 5);
        if (left > 0 && left <= w) {
            float pitch = Math.min(2f, 0.5f + 1.5f * (w - left) / Math.max(1, w - 1));
            Component bar = Main.c(pl.getConfig().getString("clearlag.bar", "").replace("%t%", String.valueOf(left)));
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.sendActionBar(bar);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, pitch);
            }
            if (left == w) Bukkit.broadcast(pl.msg("lag-warn", "%t%", String.valueOf(w)));
        } else if (left <= 0) {
            left = iv();
            Bukkit.broadcast(pl.msg("lag-done", "%n%", String.valueOf(count(true))));
        }
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length == 1 && a[0].equalsIgnoreCase("check")) {
            s.sendMessage(pl.msg("lag-check", "%t%", String.valueOf(left), "%n%", String.valueOf(count(false))));
        } else if (a.length == 1 && a[0].equalsIgnoreCase("now")) {
            left = iv();
            Bukkit.broadcast(pl.msg("lag-done", "%n%", String.valueOf(count(true))));
        } else {
            s.sendMessage(pl.msg("usage-lag"));
        }
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        if (a.length != 1) return List.of();
        return List.of("check", "now").stream().filter(x -> x.startsWith(a[0].toLowerCase())).toList();
    }
}
