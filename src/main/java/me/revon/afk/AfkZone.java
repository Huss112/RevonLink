package me.revon.afk;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class AfkZone {

    private final String name;
    private final String world;
    private final int minX, minY, minZ, maxX, maxY, maxZ;
    private int timeSeconds;
    private List<ItemStack> rewards = new ArrayList<>();

    public AfkZone(String name, String world,
                   int x1, int y1, int z1, int x2, int y2, int z2, int timeSeconds) {
        this.name = name;
        this.world = world;
        this.minX = Math.min(x1, x2);
        this.minY = Math.min(y1, y2);
        this.minZ = Math.min(z1, z2);
        this.maxX = Math.max(x1, x2);
        this.maxY = Math.max(y1, y2);
        this.maxZ = Math.max(z1, z2);
        this.timeSeconds = Math.max(1, timeSeconds);
    }

    public String getName() { return name; }
    public String getWorld() { return world; }
    public int getTimeSeconds() { return timeSeconds; }
    public List<ItemStack> getRewards() { return rewards; }

    public void setRewards(List<ItemStack> rewards) {
        this.rewards = new ArrayList<>(rewards);
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    public void save(File file) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        y.set("name", name);
        y.set("world", world);
        y.set("min.x", minX);
        y.set("min.y", minY);
        y.set("min.z", minZ);
        y.set("max.x", maxX);
        y.set("max.y", maxY);
        y.set("max.z", maxZ);
        y.set("time-seconds", timeSeconds);
        y.set("rewards", rewards);
        y.save(file);
    }

    public static AfkZone load(File file) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        String name = y.getString("name");
        String world = y.getString("world");
        if (name == null || world == null) return null;
        AfkZone z = new AfkZone(name, world,
                y.getInt("min.x"), y.getInt("min.y"), y.getInt("min.z"),
                y.getInt("max.x"), y.getInt("max.y"), y.getInt("max.z"),
                y.getInt("time-seconds", 600));
        List<ItemStack> list = new ArrayList<>();
        for (Object o : y.getList("rewards", new ArrayList<>())) {
            if (o instanceof ItemStack is) list.add(is);
        }
        z.rewards = list;
        return z;
    }
}
