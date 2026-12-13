package me.revon.afk;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class WandListener implements Listener {

    private final RevonAFK plugin;

    public WandListener(RevonAFK plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.LEFT_CLICK_BLOCK && a != Action.RIGHT_CLICK_BLOCK) return;
        if (!plugin.isWand(e.getItem())) return;

        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("revonafk.admin")) return;

        Block b = e.getClickedBlock();
        if (b == null) return;
        Location loc = b.getLocation();
        Location[] sel = plugin.getSelections().computeIfAbsent(p.getUniqueId(), k -> new Location[2]);

        String key;
        if (a == Action.LEFT_CLICK_BLOCK) {
            sel[0] = loc;
            key = "pos1-set";
        } else {
            sel[1] = loc;
            key = "pos2-set";
        }
        p.sendMessage(plugin.msg(key,
                "{x}", String.valueOf(loc.getBlockX()),
                "{y}", String.valueOf(loc.getBlockY()),
                "{z}", String.valueOf(loc.getBlockZ())));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.getSelections().remove(e.getPlayer().getUniqueId());
        plugin.getTask().remove(e.getPlayer().getUniqueId());
    }
}
