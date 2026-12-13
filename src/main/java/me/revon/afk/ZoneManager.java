package me.revon.afk;

import org.bukkit.Location;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class ZoneManager {

    private final RevonAFK plugin;
    private final File dir;
    private final Map<String, AfkZone> zones = new LinkedHashMap<>();
    private final Map<String, List<AfkZone>> byWorld = new HashMap<>();

    public ZoneManager(RevonAFK plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "zones");
    }

    public void load() {
        zones.clear();
        if (!dir.exists()) dir.mkdirs();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (files != null) {
            for (File f : files) {
                AfkZone z = AfkZone.load(f);
                if (z != null) zones.put(z.getName().toLowerCase(Locale.ROOT), z);
                else plugin.getLogger().warning("Invalid zone file: " + f.getName());
            }
        }
        rebuildIndex();
    }

    private void rebuildIndex() {
        byWorld.clear();
        for (AfkZone z : zones.values()) {
            byWorld.computeIfAbsent(z.getWorld(), k -> new ArrayList<>()).add(z);
        }
    }

    private File fileOf(AfkZone z) {
        return new File(dir, z.getName().toLowerCase(Locale.ROOT) + ".yml");
    }

    public AfkZone get(String name) {
        return zones.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<AfkZone> all() { return zones.values(); }
    public boolean isEmpty() { return zones.isEmpty(); }

    public AfkZone create(String name, Location a, Location b) {
        int time = plugin.getConfig().getInt("default-time-seconds", 600);
        AfkZone z = new AfkZone(name, a.getWorld().getName(),
                a.getBlockX(), a.getBlockY(), a.getBlockZ(),
                b.getBlockX(), b.getBlockY(), b.getBlockZ(), time);
        zones.put(name.toLowerCase(Locale.ROOT), z);
        rebuildIndex();
        save(z);
        return z;
    }

    public void delete(AfkZone z) {
        zones.remove(z.getName().toLowerCase(Locale.ROOT));
        rebuildIndex();
        File f = fileOf(z);
        if (f.exists()) f.delete();
    }

    public void save(AfkZone z) {
        if (!dir.exists()) dir.mkdirs();
        try {
            z.save(fileOf(z));
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save zone " + z.getName() + ": " + e.getMessage());
        }
    }

    public AfkZone find(Location l) {
        if (l.getWorld() == null) return null;
        List<AfkZone> list = byWorld.get(l.getWorld().getName());
        if (list == null) return null;
        int x = l.getBlockX(), y = l.getBlockY(), z = l.getBlockZ();
        for (AfkZone zone : list) {
            if (zone.contains(x, y, z)) return zone;
        }
        return null;
    }
}
