package com.revon.core;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Extra implements Listener, CommandExecutor, TabCompleter {
    static final PotionEffect NV = new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 0, true, false, false);

    static class S {
        long t;
        String m = "";
        int c;
    }

    final Main pl;
    final Set<UUID> nv = new HashSet<>();
    final Map<UUID, S> chat = new ConcurrentHashMap<>();
    volatile boolean anti;
    BukkitTask auto;

    Extra(Main pl) {
        this.pl = pl;
        for (String s : pl.data.getStringList("nv")) nv.add(UUID.fromString(s));
        anti = pl.data.getBoolean("antispam", true);
        if (pl.data.getBoolean("autoclear", false)) startAuto();
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        switch (c.getName()) {
            case "nv" -> night(s);
            case "gms" -> gms(s);
            case "antispam" -> spam(s, a);
            case "clearchat" -> clr(s, a);
        }
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        if (a.length != 1) return List.of();
        String q = a[0].toLowerCase();
        List<String> o = switch (c.getName()) {
            case "antispam" -> List.of("on", "off");
            case "clearchat" -> List.of("auton", "autoff");
            default -> List.of();
        };
        return o.stream().filter(x -> x.startsWith(q)).toList();
    }

    void night(CommandSender s) {
        if (!(s instanceof Player p)) return;
        UUID id = p.getUniqueId();
        if (nv.remove(id)) {
            p.removePotionEffect(PotionEffectType.NIGHT_VISION);
            p.sendMessage(pl.msg("nv-off"));
        } else {
            nv.add(id);
            p.addPotionEffect(NV);
            p.sendMessage(pl.msg("nv-on"));
        }
        pl.data.set("nv", nv.stream().map(UUID::toString).toList());
        pl.saveData();
    }

    void gms(CommandSender s) {
        if (!(s instanceof Player p)) return;
        boolean sp = p.getGameMode() == GameMode.SPECTATOR;
        p.setGameMode(sp ? GameMode.SURVIVAL : GameMode.SPECTATOR);
        p.sendMessage(pl.msg(sp ? "gms-off" : "gms-on"));
    }

    void spam(CommandSender s, String[] a) {
        if (a.length != 1 || !(a[0].equalsIgnoreCase("on") || a[0].equalsIgnoreCase("off"))) {
            s.sendMessage(pl.msg("usage-antispam"));
            return;
        }
        anti = a[0].equalsIgnoreCase("on");
        pl.data.set("antispam", anti);
        pl.saveData();
        s.sendMessage(pl.msg(anti ? "antispam-on" : "antispam-off"));
    }

    void clr(CommandSender s, String[] a) {
        if (a.length == 0) {
            clear(s.getName());
            return;
        }
        if (a[0].equalsIgnoreCase("auton")) {
            startAuto();
            pl.data.set("autoclear", true);
            pl.saveData();
            s.sendMessage(pl.msg("clear-on"));
            return;
        }
        if (a[0].equalsIgnoreCase("autoff")) {
            if (auto != null) {
                auto.cancel();
                auto = null;
            }
            pl.data.set("autoclear", false);
            pl.saveData();
            s.sendMessage(pl.msg("clear-off"));
            return;
        }
        s.sendMessage(pl.msg("usage-clear"));
    }

    void startAuto() {
        if (auto == null) auto = Bukkit.getScheduler().runTaskTimer(pl, () -> clear("Auto"), 72000L, 72000L);
    }

    void clear(String by) {
        Component blank = Component.text(String.join("\n", Collections.nCopies(100, " ")));
        Component m = pl.msg("chat-cleared", "%name%", by);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(blank);
            p.sendMessage(m);
        }
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        e.joinMessage(Main.c(pl.getConfig().getString("join", "").replace("%name%", p.getName())));
        if (nv.contains(p.getUniqueId())) p.addPotionEffect(NV);
        Location sp = pl.data.getLocation("loc.spawn");
        if (sp != null && pl.getConfig().getBoolean("spawn.on-join", true)) Bukkit.getScheduler().runTask(pl, () -> p.teleport(sp));
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        chat.remove(p.getUniqueId());
        e.quitMessage(Main.c(pl.getConfig().getString("quit", "").replace("%name%", p.getName())));
    }

    @EventHandler
    public void respawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Location sp = pl.data.getLocation("loc.spawn");
        if (sp != null && pl.getConfig().getBoolean("spawn.on-respawn", true)) e.setRespawnLocation(sp);
        if (nv.contains(p.getUniqueId())) Bukkit.getScheduler().runTaskLater(pl, () -> p.addPotionEffect(NV), 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void fx(EntityPotionEffectEvent e) {
        if (e.getCause() != EntityPotionEffectEvent.Cause.MILK || !(e.getEntity() instanceof Player p) || !nv.contains(p.getUniqueId())) return;
        PotionEffect old = e.getOldEffect();
        if (old != null && old.getType().equals(PotionEffectType.NIGHT_VISION)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void chat(AsyncChatEvent e) {
        if (!anti) return;
        Player p = e.getPlayer();
        if (p.hasPermission("revoncore.antispam.bypass")) return;
        var cf = pl.getConfig();
        String raw = PlainTextComponentSerializer.plainText().serialize(e.message()).trim().toLowerCase();
        String m = raw.replaceAll("[^\\p{L}\\p{N}]", "").replaceAll("(.)\\1+", "$1");
        if (m.isEmpty()) m = raw;
        long now = System.currentTimeMillis();
        S st = chat.computeIfAbsent(p.getUniqueId(), k -> new S());
        long wait = cf.getInt("antispam.delay", 3) * 1000L - (now - st.t);
        if (wait > 0) {
            e.setCancelled(true);
            p.sendMessage(pl.msg("spam-wait", "%s%", String.valueOf((wait + 999) / 1000)));
            return;
        }
        if (m.equals(st.m)) {
            if (st.c >= cf.getInt("antispam.repeat", 2)) {
                e.setCancelled(true);
                p.sendMessage(pl.msg("spam-repeat"));
                return;
            }
            st.c++;
        } else {
            st.m = m;
            st.c = 1;
        }
        st.t = now;
    }
}
