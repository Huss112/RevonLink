package me.revon.afk;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class AwardsGui implements Listener {

    public static final class Holder implements InventoryHolder {
        private final String zone;
        private Inventory inventory;

        Holder(String zone) { this.zone = zone; }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private final RevonAFK plugin;

    public AwardsGui(RevonAFK plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, AfkZone zone) {
        Holder holder = new Holder(zone.getName());
        Component title = Component.text(SmallCaps.convert("Awards - " + zone.getName()),
                NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;
        int slot = 0;
        for (ItemStack item : zone.getRewards()) {
            if (slot >= 54) break;
            inv.setItem(slot++, item.clone());
        }
        player.openInventory(inv);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder holder)) return;
        AfkZone zone = plugin.getZones().get(holder.zone);
        if (zone == null) return;

        List<ItemStack> list = new ArrayList<>();
        for (ItemStack it : e.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) list.add(it.clone());
        }
        zone.setRewards(list);
        plugin.getZones().save(zone);
        e.getPlayer().sendMessage(plugin.msg("awards-saved",
                "{name}", zone.getName(), "{count}", String.valueOf(list.size())));
    }
}
