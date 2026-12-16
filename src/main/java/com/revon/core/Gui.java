package com.revon.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.Map;

public class Gui implements Listener, CommandExecutor {
    static final Map<String, Material> mat = Map.of(
        "spawn", Material.COMPASS,
        "afk", Material.CLOCK,
        "crate", Material.ENDER_CHEST,
        "shop", Material.EMERALD,
        "mediaa", Material.JUKEBOX,
        "revon", Material.DIAMOND,
        "revonplus", Material.NETHERITE_INGOT,
        "revondplus", Material.NETHER_STAR);
    static final String[] hub = {"spawn", "afk", "crate", "shop"};
    static final String[] rk = {"mediaa", "revon", "revonplus", "revondplus"};
    final Main pl;

    Gui(Main pl) {
        this.pl = pl;
    }

    static class H implements InventoryHolder {
        final String t;
        Inventory inv;

        H(String t) {
            this.t = t;
        }

        public Inventory getInventory() {
            return inv;
        }
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (s instanceof Player p) open(p, "main");
        return true;
    }

    ItemStack item(Material m, String name) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        im.displayName(Main.n(name));
        i.setItemMeta(im);
        return i;
    }

    void open(Player p, String t) {
        var cf = pl.getConfig();
        H h = new H(t);
        Inventory i = Bukkit.createInventory(h, 27, Main.c(cf.getString("gui.title." + t, "")));
        h.inv = i;
        if (t.equals("main")) {
            i.setItem(cf.getInt("gui.slots.hub", 12), item(Material.IRON_BLOCK, cf.getString("gui.names.hub")));
            i.setItem(cf.getInt("gui.slots.ranks", 16), item(Material.BEACON, cf.getString("gui.names.ranks")));
        } else {
            for (String k : t.equals("warps") ? hub : rk)
                i.setItem(cf.getInt("gui.slots." + k), item(mat.get(k), cf.getString("gui.names." + k)));
            i.setItem(cf.getInt("gui.slots.back", 22), item(Material.ARROW, cf.getString("gui.names.back")));
        }
        p.openInventory(i);
    }

    void later(Player p, String t) {
        Bukkit.getScheduler().runTask(pl, () -> open(p, t));
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof H h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        var cf = pl.getConfig();
        int s = e.getSlot();
        if (h.t.equals("main")) {
            if (s == cf.getInt("gui.slots.hub", 12)) later(p, "warps");
            else if (s == cf.getInt("gui.slots.ranks", 16)) later(p, "ranks");
            return;
        }
        if (s == cf.getInt("gui.slots.back", 22)) {
            later(p, "main");
            return;
        }
        for (String k : h.t.equals("warps") ? hub : rk) {
            if (s == cf.getInt("gui.slots." + k)) {
                p.closeInventory();
                pl.tele.go(p, k);
                return;
            }
        }
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof H) e.setCancelled(true);
    }
}
