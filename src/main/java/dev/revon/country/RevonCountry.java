package dev.revon.country;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RevonCountry - shows each player's real country (from their connection IP) next to their name.
 * Lookups use an offline database, so there are no API limits. IP data by DB-IP.com (CC BY 4.0).
 */
public final class RevonCountry extends JavaPlugin implements Listener {

    public record Country(String code, String name) {}

    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("RevonCountry-flags".getBytes(StandardCharsets.UTF_8));
    private static final long MAX_DB_AGE_MS = 25L * 24 * 3600 * 1000;

    private final Map<UUID, Country> players = new ConcurrentHashMap<>();
    private final Properties glyphs = new Properties();
    private volatile GeoDb db;
    private volatile byte[] packHash;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadGlyphs();
        getServer().getPluginManager().registerEvents(this, this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new CountryExpansion(this).register();
            getLogger().info("Placeholders: %revoncountry_flag%, %revoncountry_code%, %revoncountry_country%");
        }
        getLogger().info("IP geolocation data by DB-IP.com (CC BY 4.0)");

        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            fetchPackHash();
            refreshDb(false);
        });
        long twelveHours = 20L * 3600 * 12;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> refreshDb(false), twelveHours, twelveHours);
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
        resolve(p);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) sendPack(p);
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        players.remove(e.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- lookup

    private void resolve(Player p) {
        GeoDb d = db;
        if (d == null || p.getAddress() == null) return; // players are resolved when the DB finishes loading
        Country c = lookup(d, p.getAddress().getAddress());
        if (c == null) {
            players.remove(p.getUniqueId());
            return;
        }
        players.put(p.getUniqueId(), c);
        applyTab(p);
    }

    private Country lookup(GeoDb d, InetAddress ip) {
        if (isLocal(ip)) {
            String fb = getConfig().getString("local-fallback", "").trim().toUpperCase();
            return fb.length() == 2 ? make(fb) : null;
        }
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

    // ---------------------------------------------------------------- database

    private void refreshDb(boolean force) {
        File file = new File(getDataFolder(), "dbip-country-lite.csv.gz");
        boolean stale = force || !file.exists() || System.currentTimeMillis() - file.lastModified() > MAX_DB_AGE_MS;

        if (stale) {
            File tmp = new File(getDataFolder(), "dbip-country-lite.csv.gz.tmp");
            if (download(tmp)) {
                try {
                    GeoDb fresh = GeoDb.load(tmp);
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    setDb(fresh);
                    return;
                } catch (Exception ex) {
                    getLogger().warning("Downloaded database is invalid: " + ex.getMessage());
                    tmp.delete();
                }
            }
        }
        if (db == null && file.exists()) {
            try {
                setDb(GeoDb.load(file));
            } catch (Exception ex) {
                getLogger().warning("Could not read " + file.getName() + ": " + ex.getMessage());
            }
        }
        if (db == null) getLogger().warning("No IP database available yet - flags are disabled until it downloads.");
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
        Bukkit.getScheduler().runTask(this, () -> Bukkit.getOnlinePlayers().forEach(this::resolve));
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

    // ---------------------------------------------------------------- command

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            s.sendMessage("§6/revoncountry §7<check <player>|reload|update>");
            return true;
        }
        switch (a[0].toLowerCase()) {
            case "reload" -> {
                reloadConfig();
                loadGlyphs();
                Bukkit.getScheduler().runTaskAsynchronously(this, this::fetchPackHash);
                Bukkit.getOnlinePlayers().forEach(this::resolve);
                s.sendMessage("§aRevonCountry reloaded.");
            }
            case "update" -> {
                s.sendMessage("§7Updating IP database in the background...");
                Bukkit.getScheduler().runTaskAsynchronously(this, () -> refreshDb(true));
            }
            case "check" -> {
                if (a.length < 2) { s.sendMessage("§cUsage: /revoncountry check <player>"); return true; }
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null || p.getAddress() == null) { s.sendMessage("§cPlayer not online."); return true; }
                GeoDb d = db;
                if (d == null) { s.sendMessage("§cIP database is not loaded yet."); return true; }
                InetAddress ip = p.getAddress().getAddress();
                Country c = lookup(d, ip);
                s.sendMessage("§6" + p.getName() + " §7IP: §f" + ip.getHostAddress()
                        + (isLocal(ip) ? " §8(local address)" : ""));
                s.sendMessage("§7Country: §f" + (c == null ? "unknown" : c.name() + " (" + c.code() + ")")
                        + " §8[offline DB, " + d.size() + " ranges]");
            }
            default -> s.sendMessage("§6/revoncountry §7<check <player>|reload|update>");
        }
        return true;
    }
}
