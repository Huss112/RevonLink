package me.revon.afk;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RevonAFK extends JavaPlugin {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final Map<UUID, Location[]> selections = new HashMap<>();
    private ZoneManager zones;
    private AfkTask task;
    private AwardsGui awardsGui;
    private NamespacedKey wandKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        wandKey = new NamespacedKey(this, "wand");

        zones = new ZoneManager(this);
        zones.load();

        awardsGui = new AwardsGui(this);
        getServer().getPluginManager().registerEvents(awardsGui, this);
        getServer().getPluginManager().registerEvents(new WandListener(this), this);

        AfkCommand command = new AfkCommand(this);
        getCommand("afk").setExecutor(command);
        getCommand("afk").setTabCompleter(command);

        long interval = Math.max(10L, getConfig().getLong("check-interval-ticks", 20L));
        task = new AfkTask(this);
        task.runTaskTimer(this, interval, interval);

        getLogger().info("RevonAFK enabled. Zones loaded: " + zones.all().size());
    }

    @Override
    public void onDisable() {
        if (task != null) task.cancel();
        selections.clear();
    }

    public ZoneManager getZones() { return zones; }
    public AfkTask getTask() { return task; }
    public AwardsGui getAwardsGui() { return awardsGui; }
    public Map<UUID, Location[]> getSelections() { return selections; }

    public Component color(String text) {
        return LEGACY.deserialize(text).decoration(TextDecoration.ITALIC, false);
    }

    /** Builds a prefixed message from config. Pairs: placeholder, value, placeholder, value... */
    public Component msg(String key, String... pairs) {
        String raw = getConfig().getString("messages." + key, key);
        String prefix = getConfig().getString("messages.prefix", "");
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            raw = raw.replace(pairs[i], pairs[i + 1]);
        }
        return color(prefix + raw);
    }

    public ItemStack createWand() {
        ItemStack item = new ItemStack(Material.DISC_FRAGMENT_5);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(SmallCaps.convert("Wand RevonAFK"), NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text(SmallCaps.convert("Left click = pos1"), NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text(SmallCaps.convert("Right click = pos2"), NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isWand(ItemStack item) {
        if (item == null || item.getType() != Material.DISC_FRAGMENT_5 || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }
}
