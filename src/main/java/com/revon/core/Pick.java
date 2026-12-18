package com.revon.core;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Pick implements Listener {
    final Main pl;
    final boolean wg;
    List<String> allow = new ArrayList<>();
    boolean creative = true;

    Pick(Main pl) {
        this.pl = pl;
        wg = Bukkit.getPluginManager().getPlugin("WorldGuard") != null;
        load();
    }

    void load() {
        allow = pl.getConfig().getStringList("pick.allow-regions");
        creative = pl.getConfig().getBoolean("pick.creative", true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        if (wg && !Wg.ok(p, e.getBlock().getLocation(), allow)) return;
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
        if (wg && !Wg.ok(e.getPlayer(), e.getBlock().getLocation(), allow)) return;
        e.getPlayer().giveExp(x);
        e.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void cre(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (!creative || p.getGameMode() != GameMode.CREATIVE || !e.isDropItems()) return;
        if (wg && !Wg.ok(p, e.getBlock().getLocation(), allow)) return;
        ItemStack h = p.getInventory().getItemInMainHand();
        var l = h.getType().isAir() ? e.getBlock().getDrops() : e.getBlock().getDrops(h, p);
        for (ItemStack i : l) p.getInventory().addItem(i);
    }
}
