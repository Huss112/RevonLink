package dev.revon.country;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RevonCountry - shows each player's real country (from their connection IP) next to their name.
 * The first detected country is locked per player. Lookups use an offline database (no API limits).
 * IP data by DB-IP.com (CC BY 4.0).
 */
public final class RevonCountry extends JavaPlugin implements Listener {

    public record Country(String code, String name) {}

    private record Lock(String code, String playerName, long since) {}

    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("RevonCountry-flags".getBytes(StandardCharsets.UTF_8));
    private static final long MAX_DB_AGE_MS = 25L * 24 * 3600 * 1000;
    private static final Set<String> ISO = Set.of(Locale.getISOCountries());
    private static final List<String> SUBS = List.of("check", "set", "reset", "stats", "reload", "update");

    private final Map<UUID, Country> players = new ConcurrentHashMap<>(); // what is displayed
    private final Map<UUID, Lock> locks = new ConcurrentHashMap<>();       // permanent, saved in data.yml
    private final Object saveMutex = new Object();
    private final Properties glyphs = new Properties();
    private volatile GeoDb db;
    private volatile byte[] packHash;

    // ---------------------------------------------------------------- lifecycle

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadGlyphs();
        loadLocks();
        getServer().getPluginManager().registerEvents(this, this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new CountryExpansion(this).register();
            getLogger().info("Placeholders: %revoncountry_flag%, %revoncountry_code%, %revoncountry_country%");
        }
        getLogger().info("IP geolocation data by DB-IP.com (CC BY 4.0)");

        // locked players are shown immediately, even before the database is ready
        Bukkit.getOnlinePlayers().forEach(p -> resolve(p, false));

        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            fetchPackHash();
            refreshDb(false);
        });
        long twelveHours = 20L * 3600 * 12;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> refreshDb(false), twelveHours, twelveHours);
    }

    @Override
    public void onDisable() {
        writeLocks();
    }

    // ---------------------------------------------------------------- public API

    public Country get(Player p) {
        return players.get(p.getUniqueId());
    }

    /** Flag text with color codes translated: glyph if a flag image exists, otherwise [CODE]. */
    public String flagText(Country c) {
        String raw;
        if (c == null) {
            raw = getConfig().getString("unknown-text", "");
        } else {
            String g = glyphs.getProperty(c.code());
            boolean useGlyph = g != null && getConfig().getBoolean("use-glyphs", true);
            raw = useGlyph
                    ? getConfig().getString("flag-format", "&f{glyph}&r").replace("{glyph}", g)
                    : getConfig().getString("text-format", "&7[&f{code}&7]");
            raw = raw.replace("{code}", c.code()).replace("{name}", c.name());
        }
        return ChatColor.translateAlternateColorCodes('&', raw);
    }

    // ---------------------------------------------------------------- events

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        resolve(p, true);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) sendPack(p);
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        players.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent e) {
        if (getConfig().getBoolean("debug", false)) {
            getLogger().info(e.getPlayer().getName() + " resource pack: " + e.getStatus());
        }
    }

    // ---------------------------------------------------------------- core logic

    private void resolve(Player p, boolean announce) {
        UUID id = p.getUniqueId();
        InetAddress ip = p.getAddress() == null ? null : p.getAddress().getAddress();
        boolean lockOn = getConfig().getBoolean("lock-flag", true);
        Lock lock = lockOn ? locks.get(id) : null;

        GeoDb d = db;
        boolean local = ip != null && isLocal(ip);
        Country detected = (d == null || ip == null || local) ? null : detect(d, ip);

        Country show;
        if (lock != null) {
            show = make(lock.code());
            if (announce && detected != null && !detected.code().equals(lock.code())) {
                alert(p, show, detected);
            }
        } else if (detected != null) {
            show = detected;
            if (lockOn) {
                locks.put(id, new Lock(detected.code(), p.getName(), System.currentTimeMillis()));
                saveLocks();
            }
        } else if (local) {
            String fb = getConfig().getString("local-fallback", "").trim().toUpperCase();
            show = ISO.contains(fb) ? make(fb) : null;
        } else {
            show = null;
        }

        if (show == null) players.remove(id);
        else players.put(id, show);
        applyTab(p);
    }

    private void alert(Player p, Country locked, Country now) {
        if (!getConfig().getBoolean("alerts.enabled", true)) return;
        String msg = "§6[RevonCountry] §e" + p.getName() + " §7connected from §f" + now.name() + " (" + now.code()
                + ") §7but is locked to §f" + locked.name() + " (" + locked.code() + ") §8- possible VPN";
        getLogger().warning(ChatColor.stripColor(msg));
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("revoncountry.notify")) staff.sendMessage(msg);
        }
    }

    private Country detect(GeoDb d, InetAddress ip) {
        String code = d.country(ip);
        return code == null || code.equals("ZZ") ? null : make(code);
    }

    private static Country make(String code) {
        return new Country(code, new Locale("", code).getDisplayCountry(Locale.ENGLISH));
    }

    private static boolean isLocal(InetAddress ip) {
        if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ip.isLinkLocalAddress()) {
            return true;
        }
        byte[] b = ip.getAddress();
        if (b.length == 4) return (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64; // 100.64.0.0/10 (CGNAT)
        return (b[0] & 0xFE) == 0xFC;                                          // fc00::/7
    }

    private void applyTab(Player p) {
        if (!getConfig().getBoolean("tab-list.enabled", false)) return;
        String line = getConfig().getString("tab-list.format", "{flag} {player}")
                .replace("{flag}", flagText(players.get(p.getUniqueId())))
                .replace("{player}", p.getName());
        p.playerListName(LegacyComponentSerializer.legacyAmpersand().deserialize(line));
    }

    // ---------------------------------------------------------------- locked flags storage

    private void loadLocks() {
        locks.clear();
        File f = new File(getDataFolder(), "data.yml");
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection sec = y.getConfigurationSection("players");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            try {
                String code = sec.getString(key + ".code", "").toUpperCase();
                if (!ISO.contains(code)) continue;
                locks.put(UUID.fromString(key), new Lock(code, sec.getString(key + ".name", ""), sec.getLong(key + ".since", 0L)));
            } catch (IllegalArgumentException ignored) {
                // bad UUID key: skip
            }
        }
        getLogger().info("Loaded " + locks.size() + " locked flags");
    }

    private void saveLocks() {
        Bukkit.getScheduler().runTaskAsynchronously(this, this::writeLocks);
    }

    private void writeLocks() {
        synchronized (saveMutex) {
            YamlConfiguration y = new YamlConfiguration();
            for (Map.Entry<UUID, Lock> en : locks.entrySet()) {
                String k = "players." + en.getKey();
                y.set(k + ".name", en.getValue().playerName());
                y.set(k + ".code", en.getValue().code());
                y.set(k + ".since", en.getValue().since());
            }
            try {
                File f = new File(getDataFolder(), "data.yml");
                File tmp = new File(getDataFolder(), "data.yml.tmp");
                y.save(tmp);
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                getLogger().warning("Could not save data.yml: " + ex.getMessage());
            }
        }
    }

    // ---------------------------------------------------------------- IP database

    private void refreshDb(boolean force) {
        File file = new File(getDataFolder(), "dbip-country-lite.csv.gz");
        File bak = new File(getDataFolder(), "dbip-country-lite.csv.gz.bak");
        boolean stale = force || !file.exists() || System.currentTimeMillis() - file.lastModified() > MAX_DB_AGE_MS;

        if (stale) {
            File tmp = new File(getDataFolder(), "dbip-country-lite.csv.gz.tmp");
            if (download(tmp)) {
                try {
                    GeoDb fresh = GeoDb.load(tmp); // fully validated before it replaces anything
                    if (file.exists()) Files.copy(file.toPath(), bak.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    setDb(fresh);
                    return;
                } catch (Exception ex) {
                    getLogger().warning("Downloaded database rejected: " + ex.getMessage());
                    tmp.delete();
                }
            }
        }
        if (db == null) {
            GeoDb d = tryLoad(file);
            if (d == null) d = tryLoad(bak);
            if (d != null) setDb(d);
            else getLogger().warning("No valid IP database yet - new players are not located until it downloads.");
        }
    }

    private GeoDb tryLoad(File f) {
        if (!f.exists()) return null;
        try {
            return GeoDb.load(f);
        } catch (Exception ex) {
            getLogger().warning("Could not use " + f.getName() + ": " + ex.getMessage());
            return null;
        }
    }

    private boolean download(File target) {
        LocalDate now = LocalDate.now(ZoneOffset.UTC);
        for (int i = 0; i < 3; i++) { // current month, falling back to previous months
            LocalDate d = now.minusMonths(i);
            String url = String.format("https://download.db-ip.com/free/dbip-country-lite-%04d-%02d.csv.gz",
                    d.getYear(), d.getMonthValue());
            try {
                HttpURLConnection con = open(url);
                if (con.getResponseCode() != 200) continue;
                try (InputStream in = con.getInputStream()) {
                    Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                getLogger().info("Downloaded IP database " + url);
                return true;
            } catch (IOException ex) {
                getLogger().warning("Download failed (" + url + "): " + ex.getMessage());
            }
        }
        return false;
    }

    private void setDb(GeoDb fresh) {
        db = fresh;
        getLogger().info("IP database loaded: " + fresh.size() + " ranges");
        try {
            String c = fresh.country(InetAddress.getByName("8.8.8.8"));
            if (!"US".equals(c)) getLogger().warning("Sanity check: 8.8.8.8 resolved to " + c + " (expected US)");
        } catch (Exception ignored) {
            // literal address, cannot fail in practice
        }
        Bukkit.getScheduler().runTask(this, () -> Bukkit.getOnlinePlayers().forEach(p -> resolve(p, false)));
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(10000);
        con.setReadTimeout(60000);
        con.setRequestProperty("User-Agent", "RevonCountry");
        return con;
    }

    // ---------------------------------------------------------------- flags & resource pack

    private void loadGlyphs() {
        glyphs.clear();
        try (InputStream in = getResource("glyphs.properties")) {
            if (in == null) {
                getLogger().warning("glyphs.properties missing (not built by GitHub Actions) - using [CODE] text");
                return;
            }
            glyphs.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            getLogger().info("Loaded " + glyphs.size() + " flag glyphs");
        } catch (IOException ex) {
            getLogger().warning("Could not read glyphs: " + ex.getMessage());
        }
    }

    private void fetchPackHash() {
        String url = getConfig().getString("resource-pack.sha1-url", "");
        if (url.isBlank() || url.contains("OWNER/REPO")) return;
        try {
            HttpURLConnection con = open(url);
            if (con.getResponseCode() != 200) {
                getLogger().warning("Pack hash not available (HTTP " + con.getResponseCode() + ")");
                return;
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), StandardCharsets.UTF_8))) {
                String hex = r.readLine();
                if (hex == null || !hex.trim().matches("[0-9a-fA-F]{40}")) {
                    getLogger().warning("Pack hash file is not a SHA-1");
                    return;
                }
                hex = hex.trim();
                byte[] out = new byte[20];
                for (int i = 0; i < 20; i++) out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
                packHash = out;
            }
        } catch (IOException ex) {
            getLogger().warning("Could not fetch pack hash: " + ex.getMessage());
        }
    }

    private void sendPack(Player p) {
        if (!getConfig().getBoolean("resource-pack.enabled", true)) return;
        String url = getConfig().getString("resource-pack.url", "");
        byte[] hash = packHash;
        if (url.isBlank() || url.contains("OWNER/REPO") || hash == null) return;
        String prompt = getConfig().getString("resource-pack.prompt", "");
        p.setResourcePack(PACK_ID, url, hash,
                LegacyComponentSerializer.legacyAmpersand().deserialize(prompt),
                getConfig().getBoolean("resource-pack.force", false));
    }

    // ---------------------------------------------------------------- commands

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) return usage(s);
        switch (a[0].toLowerCase()) {
            case "reload" -> {
                reloadConfig();
                loadGlyphs();
                loadLocks();
                Bukkit.getScheduler().runTaskAsynchronously(this, this::fetchPackHash);
                Bukkit.getOnlinePlayers().forEach(p -> resolve(p, false));
                s.sendMessage("§aRevonCountry reloaded.");
            }
            case "update" -> {
                s.sendMessage("§7Updating IP database in the background...");
                Bukkit.getScheduler().runTaskAsynchronously(this, () -> refreshDb(true));
            }
            case "check" -> {
                if (a.length < 2) return usage(s);
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null || p.getAddress() == null) { s.sendMessage("§cPlayer not online."); return true; }
                check(s, p);
            }
            case "set" -> {
                if (a.length < 3) return usage(s);
                OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(a[1]);
                String cc = a[2].toUpperCase();
                if (op == null) { s.sendMessage("§cUnknown player (must have joined before)."); return true; }
                if (!ISO.contains(cc)) { s.sendMessage("§cInvalid country code: " + cc); return true; }
                locks.put(op.getUniqueId(), new Lock(cc, a[1], System.currentTimeMillis()));
                saveLocks();
                Player online = op.getPlayer();
                if (online != null) resolve(online, false);
                s.sendMessage("§a" + a[1] + " is now locked to " + make(cc).name() + " (" + cc + ").");
            }
            case "reset" -> {
                if (a.length < 2) return usage(s);
                OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(a[1]);
                if (op == null || locks.remove(op.getUniqueId()) == null) {
                    s.sendMessage("§cNo locked flag for that player.");
                    return true;
                }
                saveLocks();
                Player online = op.getPlayer();
                if (online != null) resolve(online, false); // detects again from the current IP and locks that
                s.sendMessage("§aFlag reset for " + a[1] + ". It will be detected again from their IP.");
            }
            case "stats" -> {
                Map<String, Integer> count = new TreeMap<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    Country c = players.get(p.getUniqueId());
                    count.merge(c == null ? "??" : c.code(), 1, Integer::sum);
                }
                List<Map.Entry<String, Integer>> rows = new ArrayList<>(count.entrySet());
                rows.sort((x, y) -> y.getValue() - x.getValue());
                s.sendMessage("§6Online players by country §7(" + Bukkit.getOnlinePlayers().size() + "):");
                for (Map.Entry<String, Integer> r : rows) s.sendMessage(" §f" + r.getKey() + " §7- " + r.getValue());
                s.sendMessage("§7Locked flags stored: §f" + locks.size());
            }
            default -> { return usage(s); }
        }
        return true;
    }

    private void check(CommandSender s, Player p) {
        GeoDb d = db;
        InetAddress ip = p.getAddress().getAddress();
        boolean local = isLocal(ip);
        Lock lock = locks.get(p.getUniqueId());
        Country now = (d == null || local) ? null : detect(d, ip);
        Country shown = players.get(p.getUniqueId());

        s.sendMessage("§6" + p.getName() + " §7IP: §f" + ip.getHostAddress() + (local ? " §8(local address)" : ""));
        s.sendMessage("§7Current IP country: §f" + (now != null ? now.name() + " (" + now.code() + ")"
                : d == null ? "database not loaded" : "unknown"));
        s.sendMessage("§7Locked country: §f" + (lock == null ? "none"
                : make(lock.code()).name() + " (" + lock.code() + ") §8since " + Instant.ofEpochMilli(lock.since())));
        s.sendMessage("§7Displayed: §f" + (shown == null ? "nothing" : shown.name() + " (" + shown.code() + ")"));
        if (lock != null && now != null && !now.code().equals(lock.code())) {
            s.sendMessage("§cMismatch: connecting from a different country than the locked one (possible VPN).");
        }
        if (d != null) {
            File f = new File(getDataFolder(), "dbip-country-lite.csv.gz");
            s.sendMessage("§8Database: " + d.size() + " ranges, file updated " + Instant.ofEpochMilli(f.lastModified()));
        }
    }

    private boolean usage(CommandSender s) {
        s.sendMessage("§6/revoncountry §7check <player> | set <player> <CC> | reset <player> | stats | reload | update");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        if (a.length == 1) {
            List<String> out = new ArrayList<>();
            for (String sub : SUBS) if (sub.startsWith(a[0].toLowerCase())) out.add(sub);
            return out;
        }
        if (a.length == 2 && List.of("check", "set", "reset").contains(a[0].toLowerCase())) return null; // player names
        return List.of();
    }
}
