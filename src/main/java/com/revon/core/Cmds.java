package com.revon.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.List;

public class Cmds implements CommandExecutor, TabCompleter {
    final Main pl;
    boolean busy;

    Cmds(Main pl) {
        this.pl = pl;
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        switch (c.getName()) {
            case "ta" -> ta(s, a);
            case "diacord" -> dis(s);
            case "keyall" -> key(s, a);
            case "anticmd" -> anti(s, a);
            case "revoncore" -> rl(s);
        }
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        String n = c.getName();
        if (n.equals("keyall") && a.length == 1) return f(pl.getConfig().getStringList("keyall.keys"), a[0]);
        if (n.equals("anticmd") && a.length == 1) return f(List.of("on", "off"), a[0]);
        return List.of();
    }

    List<String> f(List<String> l, String p) {
        return l.stream().filter(x -> x.toLowerCase().startsWith(p.toLowerCase())).toList();
    }

    void ta(CommandSender s, String[] a) {
        if (a.length == 0) {
            s.sendMessage(pl.msg("usage-ta"));
            return;
        }
        var cf = pl.getConfig();
        String t = cf.getString("ta.color", "") + String.join(" ", a);
        String name = cf.getString("ta.name", "");
        int stay = cf.getInt("ta.stay-ms", 3000);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Main.title(p, name, t, 300, stay, 500);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        }
    }

    void dis(CommandSender s) {
        var cf = pl.getConfig();
        List<String> l = cf.getStringList("dis.lines");
        int ci = cf.getInt("dis.click-line", 3);
        String u = cf.getString("dis.url", "");
        for (int i = 0; i < l.size(); i++) {
            Component x = Main.c(l.get(i));
            if (i == ci) x = x.clickEvent(ClickEvent.openUrl(u)).hoverEvent(HoverEvent.showText(Main.c("&7" + u)));
            s.sendMessage(x);
        }
    }

    void key(CommandSender s, String[] a) {
        var cf = pl.getConfig();
        boolean bad = a.length < 1 || a.length > 2 || !cf.getStringList("keyall.keys").contains(a[0]);
        int n = 1;
        if (!bad && a.length == 2) {
            bad = !a[1].matches("[0-9]{1,6}");
            if (!bad) n = Integer.parseInt(a[1]);
        }
        if (bad || n < 1) {
            s.sendMessage(pl.msg("usage-keyall"));
            return;
        }
        if (busy) {
            s.sendMessage(pl.msg("busy"));
            return;
        }
        busy = true;
        String cmd = cf.getString("keyall.cmd", "").replace("%k%", a[0]).replace("%n%", String.valueOf(n));
        String tt = cf.getString("keyall.title", "");
        String sub = cf.getString("keyall.sub", "");
        String done = cf.getString("keyall.done", "");
        new BukkitRunnable() {
            int t = cf.getInt("keyall.time", 3);

            public void run() {
                if (t > 0) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        Main.title(p, tt, sub.replace("%t%", String.valueOf(t)), 0, 1100, 0);
                        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
                    }
                    t--;
                    return;
                }
                cancel();
                busy = false;
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    Main.title(p, done, "", 200, 2000, 500);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
                }
            }
        }.runTaskTimer(pl, 0L, 20L);
    }

    void rl(CommandSender s) {
        pl.reloadConfig();
        pl.guard.load();
        s.sendMessage(pl.msg("reloaded"));
    }

    void anti(CommandSender s, String[] a) {
        if (a.length != 1 || !(a[0].equalsIgnoreCase("on") || a[0].equalsIgnoreCase("off"))) {
            s.sendMessage(pl.msg("usage-anti"));
            return;
        }
        boolean on = a[0].equalsIgnoreCase("on");
        pl.data.set("anticmd", on);
        pl.saveData();
        s.sendMessage(pl.msg(on ? "anti-on" : "anti-off"));
    }
}
