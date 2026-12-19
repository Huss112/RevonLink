package com.revon.core;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Loot implements Listener, CommandExecutor, TabCompleter {
    static final int MAX = 50;
    static final Map<String, Material> icon = Map.of(
        "KILLED", Material.IRON_SWORD,
        "DIED", Material.BONE,
        "COMBAT_LOG", Material.BARRIER,
        "KICKED", Material.LEATHER_BOOTS,
        "JOIN", Material.OAK_DOOR);
    final Main pl;
    final File dir;
    final Object lock = new Object();
    final SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy HH:mm");

    Loot(Main pl) {
        this.pl = pl;
        dir = new File(pl.getDataFolder(), "loot");
        dir.mkdirs();
    }

    static class H implements InventoryHolder {
        final String k;
        final UUID t;
        final int pg;
        String sec = "deaths";
        int pages;
        List<UUID> ids = new ArrayList<>();
        List<File> files = new ArrayList<>();
        File f;
        Inventory inv;

        H(String k, UUID t, int pg) {
            this.k = k;
            this.t = t;
            this.pg = pg;
        }

        public Inventory getInventory() {
            return inv;
        }
    }

    static ItemStack cl(ItemStack i) {
        return i == null || i.getType().isAir() ? null : i.clone();
    }

    static ItemStack[] snap(Player p) {
        PlayerInventory inv = p.getInventory();
        ItemStack[] r = new ItemStack[41];
        for (int i = 0; i < 36; i++) r[i] = cl(inv.getItem(i));
        ItemStack[] ar = inv.getArmorContents();
        for (int i = 0; i < 4; i++) r[36 + i] = cl(ar[i]);
        r[40] = cl(inv.getItemInOffHand());
        return r;
    }

    static int slotOf(int i) {
        if (i < 9) return 27 + i;
        if (i < 36) return i - 9;
        if (i < 40) return 75 - i;
        return 40;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void join(PlayerJoinEvent e) {
        if (!pl.getConfig().getBoolean("loot.record-join", true)) return;
        Player p = e.getPlayer();
        record(p, "JOIN", "-", "JOIN", "-", snap(p));
    }

    void record(Player p, String type, String killer, String cause, String weapon, ItemStack[] items) {
        boolean any = false;
        for (ItemStack i : items) {
            if (i != null) {
                any = true;
                break;
            }
        }
        if (!any) return;
        YamlConfiguration yi = new YamlConfiguration();
        yi.set("items", Arrays.asList(items));
        String hash = Integer.toHexString(yi.saveToString().hashCode());
        long now = System.currentTimeMillis();
        YamlConfiguration y = new YamlConfiguration();
        y.set("time", now);
        y.set("type", type);
        y.set("killer", killer);
        y.set("cause", cause);
        y.set("weapon", weapon);
        Location lc = p.getLocation();
        y.set("world", lc.getWorld().getName());
        y.set("x", lc.getX());
        y.set("y", lc.getY());
        y.set("z", lc.getZ());
        y.set("level", p.getLevel());
        y.set("times", 0);
        y.set("items", Arrays.asList(items));
        String s = y.saveToString();
        File d = new File(dir, p.getUniqueId().toString());
        File f = new File(d, now + "~" + type + "~" + killer + "~" + hash + ".yml");
        Runnable w = () -> write(d, f, s, hash);
        if (Bukkit.isStopping()) w.run();
        else Bukkit.getScheduler().runTaskAsynchronously(pl, w);
    }

    void write(File d, File f, String s, String key) {
        synchronized (lock) {
            d.mkdirs();
            File[] a = d.listFiles((x, n) -> n.endsWith(".yml"));
            if (a != null) {
                boolean j = f.getName().contains("~JOIN~");
                File last = null;
                for (File x : a) {
                    if (x.getName().contains("~JOIN~") == j && (last == null || x.getName().compareTo(last.getName()) > 0)) last = x;
                }
                if (last != null && meta(last)[3].equals(key)) return;
            }
            try {
                Files.writeString(f.toPath(), s, StandardCharsets.UTF_8);
            } catch (IOException e) {
                pl.getLogger().warning(e.getMessage());
                return;
            }
            a = d.listFiles((x, n) -> n.endsWith(".yml"));
            if (a == null) return;
            Arrays.sort(a);
            List<File> dl = new ArrayList<>();
            List<File> jl = new ArrayList<>();
            for (File x : a) (x.getName().contains("~JOIN~") ? jl : dl).add(x);
            trim(dl);
            trim(jl);
        }
    }

    void trim(List<File> l) {
        for (int i = 0; i < l.size() - MAX; i++) l.get(i).delete();
    }

    List<File> files(UUID id, String sec) {
        File[] a = new File(dir, id.toString()).listFiles((x, n) -> n.endsWith(".yml"));
        List<File> l = new ArrayList<>();
        if (a == null) return l;
        boolean j = sec.equals("joins");
        for (File x : a) if (x.getName().contains("~JOIN~") == j) l.add(x);
        l.sort(Comparator.reverseOrder());
        return l;
    }

    String[] meta(File f) {
        String n = f.getName();
        String[] x = n.substring(0, n.length() - 4).split("~", 4);
        String[] r = {"0", "DIED", "-", ""};
        for (int i = 0; i < x.length; i++) r[i] = x[i];
        if (x.length == 3 && r[1].equals("JOIN")) r[3] = r[2];
        return r;
    }

    String date(String ms) {
        return fmt.format(new Date(Long.parseLong(ms)));
    }

    String label(String type, String killer, String cause) {
        return switch (type) {
            case "KILLED" -> "&cKilled by &f" + killer;
            case "COMBAT_LOG" -> "&cLeft in combat";
            case "KICKED" -> "&cKicked in combat";
            case "JOIN" -> "&aJoined the server";
            default -> cause.isEmpty() ? "&eDied" : "&eDied &7(" + cause.toLowerCase() + ")";
        };
    }

    ItemStack it(Material m, String name, String... lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        im.displayName(Main.n(name));
        if (lore.length > 0) im.lore(Arrays.stream(lore).map(Main::n).toList());
        i.setItemMeta(im);
        return i;
    }

    ItemStack bar() {
        return it(Material.BLACK_STAINED_GLASS_PANE, " ");
    }

    String color(String type) {
        return switch (type) {
            case "KILLED" -> "&c";
            case "COMBAT_LOG" -> "&4";
            case "KICKED" -> "&6";
            case "JOIN" -> "&a";
            default -> "&e";
        };
    }

    String ago(String ms) {
        long s = Math.max(0, (System.currentTimeMillis() - Long.parseLong(ms)) / 1000);
        if (s < 60) return s + "s";
        if (s < 3600) return s / 60 + "m";
        if (s < 86400) return s / 3600 + "h";
        return s / 86400 + "d";
    }

    ItemStack head(UUID id, String name, String... lore) {
        ItemStack i = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) i.getItemMeta();
        sm.setOwningPlayer(Bukkit.getOfflinePlayer(id));
        sm.displayName(Main.n(name));
        sm.lore(Arrays.stream(lore).map(Main::n).toList());
        i.setItemMeta(sm);
        return i;
    }

    void nav(Inventory inv, int pg, int pages) {
        ItemStack b = bar();
        for (int s = 45; s < 54; s++) inv.setItem(s, b);
        if (pg > 0) inv.setItem(45, it(Material.ARROW, "&ePage Back"));
        if (pg < pages - 1) inv.setItem(53, it(Material.ARROW, "&ePage Next"));
        inv.setItem(49, it(Material.PAPER, "&7Page &f" + (pg + 1) + "&7/&f" + pages));
    }

    String nameOf(UUID id) {
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (!(s instanceof Player p)) return true;
        if (a.length == 0 || !a[0].equalsIgnoreCase("loot")) {
            p.sendMessage(pl.msg("usage-ren"));
            return true;
        }
        if (a.length == 1) {
            heads(p, 0);
            return true;
        }
        OfflinePlayer t = Bukkit.getPlayerExact(a[1]);
        if (t == null) t = Bukkit.getOfflinePlayerIfCached(a[1]);
        if (t == null) {
            p.sendMessage(pl.msg("loot-notfound"));
            return true;
        }
        menu(p, t.getUniqueId());
        return true;
    }

    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        if (a.length == 1) return List.of("loot");
        if (a.length == 2) {
            String q = a[1].toLowerCase();
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(x -> x.toLowerCase().startsWith(q)).toList();
        }
        return List.of();
    }

    void menu(Player p, UUID t) {
        H h = new H("menu", t, 0);
        Inventory inv = Bukkit.createInventory(h, 9, Main.c(pl.getConfig().getString("loot.title.menu", "").replace("%name%", nameOf(t))));
        h.inv = inv;
        int d = files(t, "deaths").size();
        int j = files(t, "joins").size();
        inv.setItem(0, head(t, "&6" + nameOf(t), "&7Deaths: &f" + d, "&7Joins: &f" + j));
        inv.setItem(2, it(Material.SKELETON_SKULL, "&cDeaths", "&7Records: &f" + d, "&8Click to open"));
        inv.setItem(3, it(Material.OAK_DOOR, "&aJoins", "&7Records: &f" + j, "&8Click to open"));
        inv.setItem(8, it(Material.ARROW, "&ePlayers"));
        p.openInventory(inv);
    }

    void heads(Player p, int pg0) {
        File[] ds = dir.listFiles(File::isDirectory);
        List<File> l = new ArrayList<>();
        if (ds != null) {
            for (File d : ds) if (d.getName().length() == 36) l.add(d);
        }
        l.sort((x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        int pages = Math.max(1, (l.size() + 44) / 45);
        int pg = Math.max(0, Math.min(pg0, pages - 1));
        H h = new H("heads", null, pg);
        h.pages = pages;
        Inventory inv = Bukkit.createInventory(h, 54, Main.c(pl.getConfig().getString("loot.title.heads", "")));
        h.inv = inv;
        for (int i = 0; i < 45 && pg * 45 + i < l.size(); i++) {
            File d = l.get(pg * 45 + i);
            UUID id = UUID.fromString(d.getName());
            String[] fl = d.list();
            inv.setItem(i, head(id, "&6" + nameOf(id), "&7Records: &f" + (fl == null ? 0 : fl.length), "&8Click to open"));
            h.ids.add(id);
        }
        nav(inv, pg, pages);
        p.openInventory(inv);
    }

    void openList(Player p, UUID t, int pg0, String sec) {
        List<File> fs = files(t, sec);
        int pages = Math.max(1, (fs.size() + 44) / 45);
        int pg = Math.max(0, Math.min(pg0, pages - 1));
        H h = new H("list", t, pg);
        h.pages = pages;
        h.files = fs;
        h.sec = sec;
        String title = pl.getConfig().getString("loot.title.list", "").replace("%name%", nameOf(t));
        Inventory inv = Bukkit.createInventory(h, 54, Main.c(title));
        h.inv = inv;
        for (int i = 0; i < 45 && pg * 45 + i < fs.size(); i++) {
            String[] m = meta(fs.get(pg * 45 + i));
            inv.setItem(i, it(icon.getOrDefault(m[1], Material.PAPER), color(m[1]) + date(m[0]), label(m[1], m[2], ""), "&7" + ago(m[0]) + " ago", "&8Click to view"));
        }
        nav(inv, pg, pages);
        inv.setItem(46, it(Material.SKELETON_SKULL, sec.equals("deaths") ? "&a&lDeaths" : "&7Deaths"));
        inv.setItem(47, it(Material.ARROW, "&eBack"));
        inv.setItem(48, it(Material.OAK_DOOR, sec.equals("joins") ? "&a&lJoins" : "&7Joins"));
        p.openInventory(inv);
    }

    ItemStack[] items(YamlConfiguration y) {
        ItemStack[] r = new ItemStack[41];
        List<?> l = y.getList("items");
        if (l != null) {
            for (int i = 0; i < l.size() && i < 41; i++) if (l.get(i) instanceof ItemStack s) r[i] = s;
        }
        return r;
    }

    void openEntry(Player p, UUID t, File f, int lp, String sec) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        String[] m = meta(f);
        H h = new H("entry", t, lp);
        h.f = f;
        h.sec = sec;
        h.pages = 1;
        String title = pl.getConfig().getString("loot.title.entry", "").replace("%date%", date(m[0]));
        Inventory inv = Bukkit.createInventory(h, 54, Main.c(title));
        h.inv = inv;
        ItemStack[] items = items(y);
        for (int i = 0; i < 41; i++) if (items[i] != null) inv.setItem(slotOf(i), items[i]);
        ItemStack pane = bar();
        for (int s : new int[]{41, 42, 43, 44, 46, 48, 50, 52}) inv.setItem(s, pane);
        String cause = y.getString("cause", "-");
        int cnt = 0;
        for (ItemStack i : items) if (i != null) cnt++;
        String loc = y.getString("world", "?") + " " + (int) y.getDouble("x") + " " + (int) y.getDouble("y") + " " + (int) y.getDouble("z");
        inv.setItem(45, it(Material.ARROW, "&ePage Back"));
        inv.setItem(47, it(Material.ENDER_PEARL, "&bTeleport", "&7" + loc, "&8Click to teleport"));
        inv.setItem(49, it(Material.BEACON, "&aReturn Loot", "&7Give this loot back to the player", "&7Can be used many times", "&7Returned: &f" + y.getInt("times", 0), Bukkit.getPlayer(t) != null ? "&aPlayer is online" : "&cPlayer is offline"));
        inv.setItem(51, it(Material.CHEST, "&bTake All", "&7Copy all items to you", "&8Items: &f" + cnt));
        inv.setItem(53, head(t, color(m[1]) + date(m[0]), "&7" + ago(m[0]) + " ago", label(m[1], m[2], cause), "&7Cause: &f" + cause, "&7Weapon: &f" + y.getString("weapon", "-"), "&7Level: &f" + y.getInt("level", 0), "&7Items: &f" + cnt));
        p.openInventory(inv);
    }

    boolean save(YamlConfiguration y, File f) {
        try {
            y.save(f);
            return true;
        } catch (IOException e) {
            pl.getLogger().warning(e.getMessage());
            return false;
        }
    }

    void restore(Player p, H h) {
        Player t = Bukkit.getPlayer(h.t);
        if (t == null) {
            p.sendMessage(pl.msg("loot-offline"));
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(h.f);
        y.set("times", y.getInt("times", 0) + 1);
        if (!save(y, h.f)) return;
        for (ItemStack i : items(y)) {
            if (i == null) continue;
            for (ItemStack r : t.getInventory().addItem(i.clone()).values()) t.getWorld().dropItemNaturally(t.getLocation(), r);
        }
        p.sendMessage(pl.msg("loot-restored", "%name%", t.getName()));
        t.sendMessage(pl.msg("loot-got"));
        later(() -> openEntry(p, h.t, h.f, h.pg, h.sec));
    }

    void tp(Player p, H h) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(h.f);
        World w = Bukkit.getWorld(y.getString("world", ""));
        if (w == null || !p.hasPermission("revoncore.loot.tp")) {
            p.sendMessage(pl.msg(w == null ? "loot-noloc" : "noperm"));
            return;
        }
        p.closeInventory();
        p.teleport(new Location(w, y.getDouble("x"), y.getDouble("y"), y.getDouble("z")));
    }

    void all(Player p, H h) {
        if (!p.hasPermission("revoncore.loot.take")) {
            p.sendMessage(pl.msg("noperm"));
            return;
        }
        for (ItemStack i : items(YamlConfiguration.loadConfiguration(h.f))) {
            if (i == null) continue;
            for (ItemStack r : p.getInventory().addItem(i.clone()).values()) p.getWorld().dropItemNaturally(p.getLocation(), r);
        }
        p.sendMessage(pl.msg("loot-taken"));
    }

    void later(Runnable r) {
        Bukkit.getScheduler().runTask(pl, r);
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof H h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int s = e.getSlot();
        switch (h.k) {
            case "heads" -> {
                if (s < 45 && s < h.ids.size()) later(() -> menu(p, h.ids.get(s)));
                else if (s == 45 && h.pg > 0) later(() -> heads(p, h.pg - 1));
                else if (s == 53 && h.pg < h.pages - 1) later(() -> heads(p, h.pg + 1));
            }
            case "menu" -> {
                if (s == 2) later(() -> openList(p, h.t, 0, "deaths"));
                else if (s == 3) later(() -> openList(p, h.t, 0, "joins"));
                else if (s == 8) later(() -> heads(p, 0));
            }
            case "list" -> {
                int idx = h.pg * 45 + s;
                if (s < 45 && idx < h.files.size()) later(() -> openEntry(p, h.t, h.files.get(idx), h.pg, h.sec));
                else if (s == 45 && h.pg > 0) later(() -> openList(p, h.t, h.pg - 1, h.sec));
                else if (s == 53 && h.pg < h.pages - 1) later(() -> openList(p, h.t, h.pg + 1, h.sec));
                else if (s == 46) later(() -> openList(p, h.t, 0, "deaths"));
                else if (s == 48) later(() -> openList(p, h.t, 0, "joins"));
                else if (s == 47) later(() -> menu(p, h.t));
            }
            default -> {
                if (s == 45) later(() -> openList(p, h.t, h.pg, h.sec));
                else if (s == 49) restore(p, h);
                else if (s == 47) tp(p, h);
                else if (s == 51) all(p, h);
                else if (s <= 40) {
                    ItemStack cur = e.getCurrentItem();
                    if (cur == null || cur.getType().isAir() || !p.hasPermission("revoncore.loot.take")) return;
                    for (ItemStack r : p.getInventory().addItem(cur.clone()).values()) p.getWorld().dropItemNaturally(p.getLocation(), r);
                    p.sendMessage(pl.msg("loot-taken"));
                }
            }
        }
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof H) e.setCancelled(true);
    }
}
