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
import java.util.ArrayList;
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
            case "revoncore" -> {
                if (a.length == 1 && a[0].equalsIgnoreCase("reload")) {
                    pl.reload();
                    s.sendMessage(pl.msg("reloaded"));
                } else if (a.length == 1 && a[0].equalsIgnoreCase("status")) {
                    status(s);
                }
            }
        }
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        String n = c.getName();
        if (n.equals("keyall") && a.length == 1) return f(pl.getConfig().getStringList("keyall.keys"), a[0]);
        if (n.equals("anticmd")) {
            if (a.length == 1) return f(List.of("on", "off", "add", "remove", "list", "user"), a[0]);
            if (a.length == 2 && a[0].equalsIgnoreCase("remove")) return f(pl.guard.blocked.stream().map(v -> "/" + v).toList(), a[1]);
            if (a.length == 2 && a[0].equalsIgnoreCase("user")) return f(List.of("add", "remove"), a[1]);
            if (a.length == 3 && a[0].equalsIgnoreCase("user") && a[1].equalsIgnoreCase("remove")) return f(new ArrayList<>(pl.guard.users), a[2]);
        }
        if (n.equals("revoncore") && a.length == 1) return f(List.of("reload", "status"), a[0]);
        return List.of();
    }

    List<String> f(List<String> l, String p) {
        return l.stream().filter(x -> x.toLowerCase().startsWith(p.toLowerCase())).toList();
    }

    void status(CommandSender s) {
        Runtime r = Runtime.getRuntime();
        double tps = Math.min(20.0, Bukkit.getTPS()[0]);
        String[] v = {
            "%used%", String.valueOf((r.totalMemory() - r.freeMemory()) >> 20),
            "%max%", String.valueOf(r.maxMemory() >> 20),
            "%tps%", String.format("%.1f", tps),
            "%players%", String.valueOf(Bukkit.getOnlinePlayers().size()),
            "%items%", String.valueOf(pl.lag.count(false)),
            "%combat%", String.valueOf(pl.combat.map.size()),
            "%ss%", String.valueOf(pl.ss.map.size()),
            "%lag%", String.valueOf(pl.lag.left),
            "%temp%", String.valueOf(pl.temp.q.size()),
            "%bypass%", String.valueOf(pl.temp.on.size())};
        for (String l : pl.getConfig().getStringList("status")) {
            String t = l;
            for (int i = 0; i + 1 < v.length; i += 2) t = t.replace(v[i], v[i + 1]);
            s.sendMessage(Main.c(t));
        }
    }

    void ta(CommandSender s, String[] a) {
        if (a.length == 0) {
            s.sendMessage(pl.msg("usage-ta"));
            return;
        }
        var cf = pl.getConfig();
        Component sub = Main.raw(cf.getString("ta.color", "") + String.join(" ", a));
        Component tt = Main.c(cf.getString("ta.name", ""));
        int stay = cf.getInt("ta.stay-ms", 3000);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Main.title(p, tt, sub, 300, stay, 500);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        }
        Bukkit.broadcast(Main.c(cf.getString("ta.chat", "")).replaceText(b -> b.matchLiteral("%text%").replacement(sub)));
    }

    void dis(CommandSender s) {
        var cf = pl.getConfig();
        List<String> l = cf.getStringList("dis.lines");
        int ci = cf.getInt("dis.click-line", 3);
        String u = cf.getString("dis.url", "");
        for (int i = 0; i < l.size(); i++) {
            Component x = Main.raw(l.get(i));
            if (i == ci) x = x.clickEvent(ClickEvent.openUrl(u)).hoverEvent(HoverEvent.showText(Main.raw("&7" + u)));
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
            int t = cf.getInt("keyall.time", 5);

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

    void anti(CommandSender s, String[] a) {
        Guard g = pl.guard;
        if (!g.can(s)) {
            s.sendMessage(pl.msg("blocked"));
            return;
        }
        String x = a.length > 0 ? a[0].toLowerCase() : "";
        if (a.length == 1 && (x.equals("on") || x.equals("off"))) {
            boolean on = x.equals("on");
            pl.data.set("anticmd", on);
            pl.saveData();
            s.sendMessage(pl.msg(on ? "anti-on" : "anti-off"));
        } else if (a.length == 2 && (x.equals("add") || x.equals("remove"))) {
            String c = g.norm(a[1]);
            boolean add = x.equals("add");
            if (add) g.blocked.add(c);
            else g.blocked.remove(c);
            g.save();
            s.sendMessage(Main.raw((add ? "&aBlocked &f/" : "&cUnblocked &f/") + c));
        } else if (a.length == 3 && x.equals("user") && (a[1].equalsIgnoreCase("add") || a[1].equalsIgnoreCase("remove"))) {
            boolean add = a[1].equalsIgnoreCase("add");
            if (add) g.users.add(a[2].toLowerCase());
            else g.users.remove(a[2].toLowerCase());
            g.save();
            s.sendMessage(Main.raw((add ? "&aAllowed user &f" : "&cRemoved user &f") + a[2]));
        } else if (a.length == 1 && x.equals("list")) {
            s.sendMessage(Main.raw("&7Blocked: &f" + String.join(" ", g.blocked.stream().sorted().map(v -> "/" + v).toList())));
            s.sendMessage(Main.raw("&7Allowed users: &f" + String.join(", ", g.users.stream().sorted().toList())));
        } else {
            s.sendMessage(pl.msg("usage-anti"));
        }
    }
}
