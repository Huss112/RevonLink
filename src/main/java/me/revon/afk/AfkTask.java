package me.revon.afk;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One lightweight task for all players (no per-player tasks). */
public final class AfkTask extends BukkitRunnable {

    private static final class State {
        AfkZone zone;
        long start;
        State(AfkZone zone, long start) { this.zone = zone; this.start = start; }
    }

    private final RevonAFK plugin;
    private final Map<UUID, State> states = new HashMap<>();

    public AfkTask(RevonAFK plugin) {
        this.plugin = plugin;
    }

    public void remove(UUID id) {
        states.remove(id);
    }

    public void clear() {
        states.clear();
    }

    public static String format(int seconds) {
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    @Override
    public void run() {
        ZoneManager zm = plugin.getZones();
        if (zm.isEmpty()) {
            if (!states.isEmpty()) states.clear();
            return;
        }
        long now = System.currentTimeMillis();
        boolean bar = plugin.getConfig().getBoolean("show-actionbar", true);

        for (Player p : Bukkit.getOnlinePlayers()) {
            AfkZone zone = zm.find(p.getLocation());
            State st = states.get(p.getUniqueId());

            if (zone == null) {
                if (st != null) {
                    states.remove(p.getUniqueId());
                    p.sendMessage(plugin.msg("left"));
                }
                continue;
            }

            if (st == null || st.zone != zone) {
                states.put(p.getUniqueId(), new State(zone, now));
                p.sendMessage(plugin.msg("entered", "{time}", format(zone.getTimeSeconds())));
                continue;
            }

            long elapsed = (now - st.start) / 1000L;
            int remaining = (int) (zone.getTimeSeconds() - elapsed);

            if (remaining <= 0) {
                giveRewards(p, zone);
                st.start = now;
                p.sendMessage(plugin.msg("reward"));
            } else if (bar) {
                p.sendActionBar(plugin.color(plugin.getConfig()
                        .getString("messages.actionbar", "&6AFK &8» &e{time}")
                        .replace("{time}", format(remaining))));
            }
        }
    }

    private void giveRewards(Player p, AfkZone zone) {
        for (ItemStack item : zone.getRewards()) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(item.clone());
            for (ItemStack rest : left.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), rest);
            }
        }
    }
}
