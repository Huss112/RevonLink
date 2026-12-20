package me.rtp;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

public class RTP extends JavaPlugin implements Listener, TabExecutor {
    static final String DEV = "Cairoxxx";
    static final String DC = "https://discord.gg/WXQZPj2zmH";
    final Map<UUID, ScheduledTask> run = new ConcurrentHashMap<>();
    final Map<UUID, Location> pos = new ConcurrentHashMap<>();
    final Map<UUID, Long> cd = new ConcurrentHashMap<>();
    final Set<Material> bad = new HashSet<>();
    final LegacyComponentSerializer lc = LegacyComponentSerializer.builder().character('&').hexColors().build();

    static class H implements InventoryHolder {
        public Inventory getInventory() { return null; }
    }

    public void onEnable() {
        if (!getPluginMeta().getAuthors().contains(DEV) || !DC.equals(getPluginMeta().getWebsite())) {
            getLogger().severe("Credits were modified. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        getLogger().info("Developed by " + DEV);
        getLogger().info("Discord: " + DC);
        for (String n : List.of("LAVA", "WATER", "FIRE", "SOUL_FIRE", "CACTUS", "MAGMA_BLOCK", "POWDER_SNOW", "SWEET_BERRY_BUSH", "WITHER_ROSE", "CAMPFIRE", "SOUL_CAMPFIRE", "COBWEB", "POINTED_DRIPSTONE", "BEDROCK", "TNT", "BUBBLE_COLUMN", "KELP", "SEAGRASS", "TALL_SEAGRASS")) {
            Material m = Material.matchMaterial(n);
            if (m != null) bad.add(m);
        }
        getCommand("rtp").setExecutor(this);
        getServer().getPluginManager().registerEvents(this, this);
    }

    public void onDisable() {
        run.values().forEach(ScheduledTask::cancel);
        run.clear();
        pos.clear();
    }

    Component m(String k, String... kv) {
        String s = getConfig().getString(k, "");
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace(kv[i], kv[i + 1]);
        return lc.deserialize(s);
    }

    Component it(String s) { return lc.deserialize(s).decoration(TextDecoration.ITALIC, false); }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("credits")) {
            s.sendMessage(lc.deserialize("&fᴅᴇᴠᴇʟᴏᴘᴇʀ: &e" + DEV + " &7| &9" + DC));
            return true;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
            if (!s.hasPermission("rtp.admin")) { s.sendMessage(m("msg-perm")); return true; }
            reloadConfig();
            s.sendMessage(m("msg-reload"));
            return true;
        }
        if (s instanceof Player p) {
            if (!p.hasPermission("rtp.use")) { p.sendMessage(m("msg-perm")); return true; }
            open(p);
        }
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        if (a.length != 1) return List.of();
        return s.hasPermission("rtp.admin") ? List.of("reload", "credits") : List.of("credits");
    }

    void open(Player p) {
        Inventory inv = Bukkit.createInventory(new H(), 27, m("title"));
        ConfigurationSection its = getConfig().getConfigurationSection("items");
        for (String k : its.getKeys(false)) {
            ConfigurationSection s = its.getConfigurationSection(k);
            if (!s.getBoolean("enabled", true)) continue;
            Material mt = Material.matchMaterial(s.getString("mat", ""));
            int sl = s.getInt("slot");
            if (mt == null || sl < 0 || sl > 26) continue;
            ItemStack i = new ItemStack(mt);
            var mm = i.getItemMeta();
            mm.displayName(it(s.getString("name", "")));
            List<Component> lo = new ArrayList<>();
            for (String x : s.getStringList("lore")) lo.add(it(x.replace("%ping%", "" + p.getPing())));
            mm.lore(lo);
            mm.addItemFlags(ItemFlag.values());
            i.setItemMeta(mm);
            inv.setItem(sl, i);
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void clk(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof H)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != top || !(e.getWhoClicked() instanceof Player p)) return;
        if (!e.getClick().isLeftClick() && !e.getClick().isRightClick()) return;
        ConfigurationSection its = getConfig().getConfigurationSection("items");
        for (String k : its.getKeys(false)) {
            ConfigurationSection s = its.getConfigurationSection(k);
            if (s.getBoolean("enabled", true) && s.getInt("slot") == e.getSlot()) {
                go(p, s);
                return;
            }
        }
    }

    @EventHandler
    public void drg(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof H) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void mv(PlayerMoveEvent e) {
        if (!getConfig().getBoolean("cancel-move")) return;
        Location o = pos.get(e.getPlayer().getUniqueId());
        Location t = e.getTo();
        if (o == null || t == null) return;
        if (o.getBlockX() != t.getBlockX() || o.getBlockY() != t.getBlockY() || o.getBlockZ() != t.getBlockZ()) stop(e.getPlayer(), true);
    }

    @EventHandler(ignoreCancelled = true)
    public void dmg(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && getConfig().getBoolean("cancel-damage") && pos.containsKey(p.getUniqueId())) stop(p, true);
    }

    @EventHandler
    public void dth(PlayerDeathEvent e) { stop(e.getPlayer(), false); }

    @EventHandler
    public void qt(PlayerQuitEvent e) { stop(e.getPlayer(), false); }

    void stop(Player p, boolean msg) {
        UUID id = p.getUniqueId();
        pos.remove(id);
        ScheduledTask t = run.remove(id);
        if (t == null) return;
        t.cancel();
        if (msg) p.sendMessage(m("msg-cancel"));
    }

    void go(Player p, ConfigurationSection s) {
        UUID id = p.getUniqueId();
        String pm = s.getString("perm", "");
        if (!pm.isEmpty() && !p.hasPermission(pm)) { p.sendMessage(m("msg-perm")); return; }
        if (run.containsKey(id)) { p.sendMessage(m("msg-busy")); return; }
        long left = cd.getOrDefault(id, 0L) - System.currentTimeMillis();
        if (left > 0 && !p.hasPermission("rtp.bypass")) { p.sendMessage(m("msg-cool", "%s%", "" + (left / 1000 + 1))); return; }
        World w = null;
        String wn = s.getString("world", "");
        if (!wn.isEmpty()) w = Bukkit.getWorld(wn);
        else for (World x : Bukkit.getWorlds()) if (x.getEnvironment().name().equals(s.getString("env"))) { w = x; break; }
        p.closeInventory();
        if (w == null) { p.sendMessage(m("msg-world")); return; }
        World fw = w;
        pos.put(id, p.getLocation());
        int[] t = {Math.max(0, getConfig().getInt("time"))};
        ScheduledTask st = p.getScheduler().runAtFixedRate(this, tk -> {
            if (t[0] > 0) {
                p.sendActionBar(m("bar-count", "%time%", "" + t[0]));
                t[0]--;
                return;
            }
            tk.cancel();
            pos.remove(id);
            find(fw, getConfig().getInt("attempts", 25), l -> {
                if (run.remove(id) == null) return;
                if (l == null) { p.sendMessage(m("msg-fail")); return; }
                p.getScheduler().run(this, x -> {
                    if (!p.isOnline() || p.isDead()) return;
                    p.eject();
                    p.leaveVehicle();
                    Location pl = p.getLocation();
                    l.setYaw(pl.getYaw());
                    l.setPitch(pl.getPitch());
                    p.teleportAsync(l).thenAccept(ok -> {
                        if (!ok) { p.sendMessage(m("msg-fail")); return; }
                        cd.put(id, System.currentTimeMillis() + getConfig().getLong("cooldown") * 1000);
                        int[] n = {0};
                        p.getScheduler().runAtFixedRate(this, y -> {
                            if (n[0]++ >= 3) { y.cancel(); return; }
                            p.sendActionBar(m("bar-done", "%x%", "" + l.getBlockX(), "%y%", "" + l.getBlockY(), "%z%", "" + l.getBlockZ()));
                        }, null, 1, 20);
                    });
                }, null);
            });
        }, () -> { run.remove(id); pos.remove(id); }, 1, 20);
        if (st == null) { pos.remove(id); return; }
        run.put(id, st);
    }

    void find(World w, int n, Consumer<Location> cb) {
        if (n <= 0) { cb.accept(null); return; }
        String env = w.getEnvironment().name();
        int a = getConfig().getInt("range." + env + ".min"), b = getConfig().getInt("range." + env + ".max");
        int mn = Math.max(0, Math.min(a, b)), mx = Math.max(mn, Math.max(a, b));
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int x = (mn + r.nextInt(mx - mn + 1)) * (r.nextBoolean() ? 1 : -1);
        int z = (mn + r.nextInt(mx - mn + 1)) * (r.nextBoolean() ? 1 : -1);
        if (!w.getWorldBorder().isInside(new Location(w, x, 0, z))) { find(w, n - 1, cb); return; }
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(c -> {
            Location l = safe(w, x, z);
            if (l != null) cb.accept(l);
            else find(w, n - 1, cb);
        }).exceptionally(e -> { cb.accept(null); return null; });
    }

    boolean ok(Block b) { return !b.isLiquid() && !bad.contains(b.getType()) && b.isPassable(); }

    Location safe(World w, int x, int z) {
        int y = Integer.MIN_VALUE;
        if (w.getEnvironment() == World.Environment.NETHER) {
            for (int i = 120; i > 32; i--) {
                Block b = w.getBlockAt(x, i, z);
                if (b.getType().isSolid() && !bad.contains(b.getType()) && ok(b.getRelative(0, 1, 0)) && ok(b.getRelative(0, 2, 0))) { y = i; break; }
            }
        } else {
            int h = w.getHighestBlockYAt(x, z);
            Block b = w.getBlockAt(x, h, z);
            if (h > w.getMinHeight() && h < w.getMaxHeight() - 3 && b.getType().isSolid() && !bad.contains(b.getType()) && ok(b.getRelative(0, 1, 0)) && ok(b.getRelative(0, 2, 0))) y = h;
        }
        return y == Integer.MIN_VALUE ? null : new Location(w, x + 0.5, y + 1, z + 0.5);
    }
}
