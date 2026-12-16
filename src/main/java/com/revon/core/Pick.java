package com.revon.core;

import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;
import java.util.Map;

public class Pick implements Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        var it = e.getItems().iterator();
        while (it.hasNext()) {
            Item i = it.next();
            Map<Integer, ItemStack> left = p.getInventory().addItem(i.getItemStack());
            if (left.isEmpty()) it.remove();
            else i.setItemStack(left.values().iterator().next());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void xp(BlockBreakEvent e) {
        int x = e.getExpToDrop();
        if (x <= 0) return;
        e.getPlayer().giveExp(x);
        e.setExpToDrop(0);
    }
}
