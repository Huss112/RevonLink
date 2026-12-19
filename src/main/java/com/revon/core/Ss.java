package com.revon.core;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Ss implements Listener, CommandExecutor, TabCompleter {
    static class S {
        UUID t;
        UUID st;
        Location to;
        Location so;
        int left;
    }

    final Main pl;
    final Map<UUID, S> map = new HashMap<>();
    BukkitTask task;

    Ss(Main pl) {
        this.pl = pl;
    }

    boolean has(UUID id) {
        return map.containsKey(id);
    }

    PotionEffect blind() {
        return new PotionEffect(PotionEffectType.BLINDNESS, (pl.getConfig().getInt("ss.time", 300) + 10) * 20, 0, false, false, false);
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        switch (c.getName()) {
            case "setss" -> set(s);
            case "ss" -> start(s, a);
            case "unss" -> stop(s, a);
        }
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        if (a.length != 1 || c.getName().equals("setss")) return List.of();
        String q = a[0].toLowerCase();
        return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(x -> x.toLowerCase().startsWith(q)).toList();
    }

    void set(CommandSender s) {
        if (!(s instanceof Player p)) return;
        pl.data.set("loc.ss", p.getLocation());
        pl.saveData();
        p.sendMessage(pl.msg("set", "%n%", "ss"));
    }

    void start(CommandSender s, String[] a) {
        if (!(s instanceof Player st)) return;
        if (a.length != 1) {
            st.sendMessage(pl.msg("usage-ss"));
            return;
        }
        Location dest = pl.data.getLocation("loc.ss");
        if (dest == null) {
            st.sendMessage(pl.msg("notset"));
            return;
        }
        Player t = Bukkit.getPlayerExact(a[0]);
        if (t == null) {
            st.sendMessage(pl.msg("ss-offline"));
            return;
        }
        if (t.equals(st)) {
            st.sendMessage(pl.msg("ss-self"));
            return;
        }
        if (map.containsKey(t.getUniqueId())) {
            st.sendMessage(pl.msg("ss-busy"));
            return;
        }
        S x = new S();
        x.t = t.getUniqueId();
        x.st = st.getUniqueId();
        x.to = t.getLocation();
        x.so = st.getLocation();
        x.left = pl.getConfig().getInt("ss.time", 300);
        pl.tele.stop(t);
        pl.tele.stop(st);
        pl.combat.map.remove(x.t);
        pl.combat.opp.remove(x.t);
        t.closeInventory();
        st.teleport(dest);
        t.teleport(dest);
        t.addPotionEffect(blind());
        map.put(x.t, x);
        show(t, x.left);
        st.sendMessage(pl.msg("ss-start", "%name%", t.getName()));
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L, 20L);
    }

    void stop(CommandSender s, String[] a) {
        List<S> l = new ArrayList<>();
        if (a.length == 1) {
            Player t = Bukkit.getPlayerExact(a[0]);
            S x = t == null ? null : map.get(t.getUniqueId());
            if (x != null) l.add(x);
        } else {
            for (S y : map.values()) {
                if (!(s instanceof Player p) || y.st.equals(p.getUniqueId())) l.add(y);
            }
        }
        if (l.isEmpty()) {
            s.sendMessage(pl.msg("ss-none"));
            return;
        }
        for (S x : l) end(x);
        s.sendMessage(pl.msg("ss-ended"));
    }

    void show(Player t, int left) {
        var cf = pl.getConfig();
        Main.title(t, Main.raw(cf.getString("ss.title", "")), Main.raw(cf.getString("ss.sub", "")), 0, 1100, 0);
        t.sendActionBar(Main.raw(cf.getString("ss.bar", "").replace("%t%", String.valueOf(left))));
    }

    void end(S x) {
        map.remove(x.t);
        Player t = Bukkit.getPlayer(x.t);
        Player st = Bukkit.getPlayer(x.st);
        if (t != null) {
            t.removePotionEffect(PotionEffectType.BLINDNESS);
            t.clearTitle();
            t.sendActionBar(net.kyori.adventure.text.Component.empty());
            t.teleport(x.to);
        }
        if (st != null) st.teleport(x.so);
    }

    void tick() {
        if (map.isEmpty()) {
            task.cancel();
            task = null;
            return;
        }
        for (S x : new ArrayList<>(map.values())) {
            Player t = Bukkit.getPlayer(x.t);
            Player st = Bukkit.getPlayer(x.st);
            if (t == null || st == null) {
                end(x);
                continue;
            }
            x.left--;
            if (x.left <= 0) {
                String n = t.getName();
                end(x);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), pl.getConfig().getString("ss.kick", "").replace("%name%", n));
                continue;
            }
            if (!t.hasPotionEffect(PotionEffectType.BLINDNESS)) t.addPotionEffect(blind());
            show(t, x.left);
            st.sendActionBar(Main.raw("&6RevonSS &8¦ &f" + t.getName() + " &8¦ &f" + x.left));
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        S x = map.get(id);
        if (x != null) {
            Player st = Bukkit.getPlayer(x.st);
            if (st != null) st.sendMessage(pl.msg("ss-left", "%name%", p.getName()));
            end(x);
            return;
        }
        for (S y : new ArrayList<>(map.values())) if (y.st.equals(id)) end(y);
    }
}
