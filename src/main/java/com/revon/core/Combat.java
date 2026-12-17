package com.revon.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Combat implements Listener {
    final Main pl;
    final Map<UUID, Long> map = new HashMap<>();
    final Map<UUID, UUID> opp = new HashMap<>();
    final Set<UUID> logout = new HashSet<>();
    final Set<UUID> kick = new HashSet<>();
    BukkitTask task;

    Combat(Main pl) {
        this.pl = pl;
    }

    boolean in(Player p) {
        Long t = map.get(p.getUniqueId());
        return t != null && t > System.currentTimeMillis();
    }

    void tick() {
        if (map.isEmpty()) {
            task.cancel();
            task = null;
            return;
        }
        long now = System.currentTimeMillis();
        var cf = pl.getConfig();
        String f = cf.getString("combat.bar", "");
        var it = map.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            Player p = Bukkit.getPlayer(en.getKey());
            long left = en.getValue() - now;
            if (p == null) {
                it.remove();
                opp.remove(en.getKey());
                continue;
            }
            if (left <= 0) {
                it.remove();
                opp.remove(en.getKey());
                p.sendActionBar(Main.c(cf.getString("combat.end-bar", "")));
                p.sendMessage(pl.msg("combat-end"));
                continue;
            }
            p.sendActionBar(Main.c(f.replace("%t%", String.valueOf((left + 999) / 1000))));
        }
    }

    void tag(Player p) {
        if (!in(p)) {
            p.sendMessage(pl.msg("combat-start"));
            pl.tele.stop(p);
        }
        if (p.isFlying() && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) p.setFlying(false);
        map.put(p.getUniqueId(), System.currentTimeMillis() + pl.getConfig().getInt("combat.time", 15) * 1000L);
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L, 20L);
    }

    Player who(Entity d) {
        if (d instanceof Player p) return p;
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player s) return s;
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void hit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Player a = who(e.getDamager());
        if (a == null || a.equals(v) || a.hasMetadata("NPC") || v.hasMetadata("NPC")) return;
        tag(a);
        tag(v);
        opp.put(a.getUniqueId(), v.getUniqueId());
        opp.put(v.getUniqueId(), a.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void kick(PlayerKickEvent e) {
        kick.add(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        Long t = map.remove(id);
        UUID o = opp.remove(id);
        boolean kicked = kick.remove(id);
        if (t == null || t <= System.currentTimeMillis() || Bukkit.isStopping()) return;
        Player op = o == null ? null : Bukkit.getPlayer(o);
        p.closeInventory();
        pl.loot.record(p, kicked ? "KICKED" : "COMBAT_LOG", op == null ? "-" : op.getName(), "COMBAT", Loot.snap(p));
        logout.add(id);
        Location l = p.getLocation();
        PlayerInventory inv = p.getInventory();
        for (ItemStack i : inv.getContents()) {
            if (i != null && !i.getType().isAir()) l.getWorld().dropItemNaturally(l, i);
        }
        inv.clear();
        p.setHealth(0);
    }

    Component using(Player k) {
        ItemStack it = k.getInventory().getItemInMainHand();
        if (it.getType().isAir()) return Component.text(Main.sc("fist"), NamedTextColor.GRAY);
        return it.displayName();
    }

    String cause(Player v) {
        EntityDamageEvent d = v.getLastDamageCause();
        return d == null ? "UNKNOWN" : d.getCause().name();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void death(PlayerDeathEvent e) {
        Player v = e.getEntity();
        UUID id = v.getUniqueId();
        map.remove(id);
        opp.remove(id);
        Player k = v.getKiller();
        if (k != null) {
            map.remove(k.getUniqueId());
            opp.remove(k.getUniqueId());
        }
        if (logout.remove(id)) {
            e.deathMessage(Main.c(pl.getConfig().getString("death.logout", ""))
                .replaceText(b -> b.matchLiteral("%name%").replacement(Component.text(Main.sc(v.getName())))));
            return;
        }
        if (!e.getKeepInventory()) {
            pl.loot.record(v, k != null ? "KILLED" : "DIED", k != null ? k.getName() : "-", k != null ? "PVP" : cause(v), Loot.snap(v));
        }
        if (k != null && !k.equals(v)) {
            Component u = using(k);
            e.deathMessage(Main.c(pl.getConfig().getString("death.pvp", ""))
                .replaceText(b -> b.matchLiteral("%name1%").replacement(Component.text(Main.sc(v.getName()))))
                .replaceText(b -> b.matchLiteral("%name2%").replacement(Component.text(Main.sc(k.getName()))))
                .replaceText(b -> b.matchLiteral("%using%").replacement(u)));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void gm(PlayerGameModeChangeEvent e) {
        if (in(e.getPlayer()) && e.getCause() != PlayerGameModeChangeEvent.Cause.PLUGIN) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void fly(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();
        if (e.isFlying() && in(p) && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void glide(EntityToggleGlideEvent e) {
        if (e.isGliding() && e.getEntity() instanceof Player p && in(p)) e.setCancelled(true);
    }
}
