package com.revon.core;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.List;

public class Offhand implements Listener, CommandExecutor, TabCompleter {
    final Main pl;
    final List<String> ok = new ArrayList<>();
    boolean on;
    BukkitTask task;

    Offhand(Main pl) {
        this.pl = pl;
        load();
    }

    void load() {
        ok.clear();
        for (String s : pl.getConfig().getStringList("antioffhand.allowed")) ok.add(s.toUpperCase());
        on = pl.data.getBoolean("antioffhand", pl.getConfig().getBoolean("antioffhand.enabled", true));
        apply();
    }

    void apply() {
        if (on && task == null) task = Bukkit.getScheduler().runTaskTimer(pl, this::sweep, 40L, 40L);
        if (!on && task != null) {
            task.cancel();
            task = null;
        }
    }

    void sweep() {
        for (Player p : Bukkit.getOnlinePlayers()) clean(p);
    }

    boolean allowed(ItemStack i) {
        if (i == null || i.getType().isAir()) return true;
        String n = i.getType().name();
        for (String a : ok) {
            if (a.startsWith("*") ? n.endsWith(a.substring(1)) : n.equals(a)) return true;
        }
        return false;
    }

    void clean(Player p) {
        ItemStack o = p.getInventory().getItemInOffHand();
        if (allowed(o)) return;
        ItemStack c = o.clone();
        p.getInventory().setItemInOffHand(null);
        for (ItemStack r : p.getInventory().addItem(c).values()) p.getWorld().dropItemNaturally(p.getLocation(), r);
        p.sendMessage(pl.msg("offhand-denied"));
    }

    void later(Player p) {
        Bukkit.getScheduler().runTask(pl, () -> {
            if (p.isOnline()) clean(p);
        });
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length != 1 || !(a[0].equalsIgnoreCase("on") || a[0].equalsIgnoreCase("off"))) {
            s.sendMessage(pl.msg("usage-offhand"));
            return true;
        }
        on = a[0].equalsIgnoreCase("on");
        pl.data.set("antioffhand", on);
        pl.saveData();
        apply();
        if (on) sweep();
        s.sendMessage(pl.msg(on ? "offhand-on" : "offhand-off"));
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        return a.length == 1 ? List.of("on", "off") : List.of();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void swap(PlayerSwapHandItemsEvent e) {
        if (!on) return;
        if (!allowed(e.getOffHandItem())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(pl.msg("offhand-denied"));
        }
        later(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void click(InventoryClickEvent e) {
        if (!on || !(e.getWhoClicked() instanceof Player p)) return;
        ClickType c = e.getClick();
        boolean slot = e.getClickedInventory() instanceof PlayerInventory && e.getSlot() == 40;
        ItemStack in = null;
        if (c == ClickType.SWAP_OFFHAND) in = e.getCurrentItem();
        else if (slot) in = c == ClickType.NUMBER_KEY ? p.getInventory().getItem(e.getHotbarButton()) : e.getCursor();
        if (in != null && !allowed(in)) {
            e.setCancelled(true);
            p.sendMessage(pl.msg("offhand-denied"));
        }
        later(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent e) {
        if (!on || !(e.getWhoClicked() instanceof Player p)) return;
        if (e.getInventorySlots().contains(40) && !allowed(e.getOldCursor())) {
            e.setCancelled(true);
            p.sendMessage(pl.msg("offhand-denied"));
        }
        later(p);
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        if (on) later(e.getPlayer());
    }

    @EventHandler
    public void respawn(PlayerRespawnEvent e) {
        if (on) later(e.getPlayer());
    }
}
