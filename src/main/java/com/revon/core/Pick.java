package com.revon.core;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Pick implements Listener {
    final Main pl;
    final boolean wg;
    List<String> allow = new ArrayList<>();
    boolean creative = true;
    boolean mobs = false;

    Pick(Main pl) {
        this.pl = pl;
        wg = Bukkit.getPluginManager().getPlugin("WorldGuard") != null;
        load();
    }

    void load() {
        var cf = pl.getConfig();
        allow = cf.getStringList("pick.allow-regions");
        creative = cf.getBoolean("pick.creative", true);
        mobs = cf.getBoolean("pick.mobs", false);
    }

    boolean ok(Player p, Block b) {
        return !wg || Wg.ok(p, b.getLocation(), allow);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        if (!ok(p, e.getBlock())) return;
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
        if (x <= 0 || !ok(e.getPlayer(), e.getBlock())) return;
        e.getPlayer().giveExp(x);
        e.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void box(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (p.getGameMode() != GameMode.SURVIVAL || !e.isDropItems()) return;
        BlockState st = e.getBlock().getState();
        if (!(st instanceof Container c) || st instanceof ShulkerBox || !ok(p, e.getBlock())) return;
        Inventory inv = c instanceof Chest ch ? ch.getBlockInventory() : c.getInventory();
        ItemStack[] a = inv.getContents();
        for (int i = 0; i < a.length; i++) {
            if (a[i] == null || a[i].getType().isAir()) continue;
            Map<Integer, ItemStack> left = p.getInventory().addItem(a[i].clone());
            inv.setItem(i, left.isEmpty() ? null : left.values().iterator().next());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void cre(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (!creative || p.getGameMode() != GameMode.CREATIVE || !e.isDropItems() || !ok(p, e.getBlock())) return;
        ItemStack h = p.getInventory().getItemInMainHand();
        var l = h.getType().isAir() ? e.getBlock().getDrops() : e.getBlock().getDrops(h, p);
        for (ItemStack i : l) p.getInventory().addItem(i);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void mob(EntityDeathEvent e) {
        if (!mobs || e.getEntity() instanceof Player) return;
        Player p = e.getEntity().getKiller();
        if (p == null) return;
        List<ItemStack> d = e.getDrops();
        for (int i = d.size() - 1; i >= 0; i--) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(d.get(i).clone());
            if (left.isEmpty()) d.remove(i);
            else d.set(i, left.values().iterator().next());
        }
        int x = e.getDroppedExp();
        if (x > 0) {
            p.giveExp(x);
            e.setDroppedExp(0);
        }
    }
}
