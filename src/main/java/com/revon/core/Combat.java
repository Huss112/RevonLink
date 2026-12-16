package com.revon.core;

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
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class Combat implements Listener {
    final Main pl;
    final Map<UUID, Long> map = new HashMap<>();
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
                continue;
            }
            if (left <= 0) {
                it.remove();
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
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Long t = map.remove(p.getUniqueId());
        if (t == null || t <= System.currentTimeMillis() || Bukkit.isStopping()) return;
        p.closeInventory();
        Location l = p.getLocation();
        PlayerInventory inv = p.getInventory();
        for (ItemStack i : inv.getContents()) {
            if (i != null && !i.getType().isAir()) l.getWorld().dropItemNaturally(l, i);
        }
        inv.clear();
        p.setHealth(0);
    }

    @EventHandler
    public void death(PlayerDeathEvent e) {
        map.remove(e.getEntity().getUniqueId());
        Player k = e.getEntity().getKiller();
        if (k != null) map.remove(k.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void gm(PlayerGameModeChangeEvent e) {
        if (in(e.getPlayer()) && e.getCause() != PlayerGameModeChangeEvent.Cause.PLUGIN) e.setCancelled(true);
    }
}
