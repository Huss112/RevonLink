package me.rtp;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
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

import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class RTP extends JavaPlugin implements Listener, TabExecutor {
    static final String DEV = "Cairoxxx";
    static final String DC = "https://discord.gg/WXQZPj2zmH";

    final Map<UUID, ScheduledTask> run = new ConcurrentHashMap<>();
    final Map<UUID, Location> pos = new ConcurrentHashMap<>();
    final Map<UUID, Long> cd = new ConcurrentHashMap<>();
    final Map<String, Queue<Location>> q = new ConcurrentHashMap<>();
    final AtomicInteger inf = new AtomicInteger();
    final Set<Material> bad = new HashSet<>();
    final LegacyComponentSerializer lc = LegacyComponentSerializer.builder().character('&').hexColors().build();
    ScheduledTask refill;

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
        long per = Math.max(20, getConfig().getLong("refill-ticks", 40));
        refill = Bukkit.getGlobalRegionScheduler().runAtFixedRate(this, t -> fill(), 100, per);
    }

    public void onDisable() {
        if (refill != null) refill.cancel();
        run.values().forEach(ScheduledTask::cancel);
        run.clear();
        pos.clear();
        q.clear();
    }

    Component m(String k, String... kv) {
        String s = getConfig().getString(k, "");
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace(kv[i], kv[i + 1]);
        return lc.deserialize(s);
    }

    Component it(String s) { return lc.deserialize(s).decoration(TextDecoration.ITALIC, false); }

    void title(Player p, String a, String b, int ms, String... kv) {
        p.showTitle(Title.title(m(a, kv), m(b, kv), Title.Times.times(Duration.ZERO, Duration.ofMillis(ms), Duration.ofMillis(250))));
    }

    void snd(Player p, String k) {
        String n = getConfig().getString("sounds." + k, "");
        if (!n.isEmpty()) p.playSound(p.getLocation(), n, 1f, 1f);
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("credits")) {
            s.sendMessage(lc.deserialize("&fᴅᴇᴠᴇʟᴏᴘᴇʀ: &e" + DEV + " &7| &9" + DC));
            return true;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
            if (!s.hasPermission("rtp.admin")) { s.sendMessage(m("msg-perm")); return true; }
            reloadConfig();
            q.clear();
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

    int size() {
        int n = getConfig().getInt("size", 27);
        return n >= 9 && n <= 54 && n % 9 == 0 ? n : 27;
    }

    World world(ConfigurationSection s) {
        String n = s.getString("world", "");
        if (!n.isEmpty()) return Bukkit.getWorld(n);
        for (World x : Bukkit.getWorlds()) if (x.getEnvironment().name().equals(s.getString("env"))) return x;
        return null;
    }

    void open(Player p) {
        int sz = size();
        Inventory inv = Bukkit.createInventory(new H(), sz, m("title"));
        ConfigurationSection its = getConfig().getConfigurationSection("items");
        for (String k : its.getKeys(false)) {
            ConfigurationSection s = its.getConfigurationSection(k);
            if (!s.getBoolean("enabled", true)) continue;
            Material mt = Material.matchMaterial(s.getString("mat", ""));
            int sl = s.getInt("slot") - 1;
            if (mt == null || sl < 0 || sl >= sz) continue;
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
            if (s.getBoolean("enabled", true) && s.getInt("slot") - 1 == e.getSlot()) {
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
        if (msg) {
            p.sendMessage(m("msg-cancel"));
            snd(p, "cancel");
        }
    }

    void go(Player p, ConfigurationSection s) {
        UUID id = p.getUniqueId();
        String pm = s.getString("perm", "");
        if (!pm.isEmpty() && !p.hasPermission(pm)) { p.sendMessage(m("msg-perm")); return; }
        if (run.containsKey(id)) { p.sendMessage(m("msg-busy")); return; }
        long left = cd.getOrDefault(id, 0L) - System.currentTimeMillis();
        if (left > 0 && !p.hasPermission("rtp.bypass")) { p.sendMessage(m("msg-cool", "%s%", "" + (left / 1000 + 1))); return; }
        World w = world(s);
        p.closeInventory();
        if (w == null) { p.sendMessage(m("msg-world")); return; }
        snd(p, "click");
        CompletableFuture<Location> f = new CompletableFuture<>();
        Queue<Location> d = q.get(w.getName());
        Location pre = d == null ? null : d.poll();
        if (pre != null && w.getWorldBorder().isInside(pre)) f.complete(pre);
        else find(w, getConfig().getInt("attempts", 25), f::complete);
        pos.put(id, p.getLocation());
        int[] t = {Math.max(0, getConfig().getInt("time"))};
        ScheduledTask st = p.getScheduler().runAtFixedRate(this, tk -> {
            if (t[0] > 0) {
                title(p, "t-count", "t-count-sub", 1100, "%time%", "" + t[0]);
                snd(p, "tick");
                t[0]--;
                return;
            }
            tk.cancel();
            pos.remove(id);
            if (!f.isDone()) title(p, "t-count", "t-search-sub", 3000);
            f.thenAccept(l -> {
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
                        p.getScheduler().run(this, y -> {
                            snd(p, "success");
                            title(p, "t-done", "t-done-sub", 3000, "%x%", "" + l.getBlockX(), "%y%", "" + l.getBlockY(), "%z%", "" + l.getBlockZ());
                        }, null);
                    });
                }, null);
            });
        }, () -> { run.remove(id); pos.remove(id); }, 1, 20);
        if (st == null) { pos.remove(id); return; }
        run.put(id, st);
    }

    void fill() {
        if (Bukkit.getOnlinePlayers().isEmpty()) return;
        int tg = getConfig().getInt("queue-size", 5), par = Math.max(1, getConfig().getInt("parallel", 1));
        ConfigurationSection its = getConfig().getConfigurationSection("items");
        for (String k : its.getKeys(false)) {
            ConfigurationSection s = its.getConfigurationSection(k);
            if (!s.getBoolean("enabled", true)) continue;
            World w = world(s);
            if (w == null) continue;
            Queue<Location> d = q.computeIfAbsent(w.getName(), x -> new ConcurrentLinkedQueue<>());
            if (d.size() >= tg) continue;
            if (inf.get() >= par) return;
            inf.incrementAndGet();
            find(w, 10, l -> {
                inf.decrementAndGet();
                if (l != null) d.add(l);
            });
        }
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
        w.getChunkAtAsync(x >> 4, z >> 4).whenComplete((c, e) -> {
            if (e != null) { cb.accept(null); return; }
            Location l = safe(w, x, z);
            if (l != null) cb.accept(l);
            else find(w, n - 1, cb);
        });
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
