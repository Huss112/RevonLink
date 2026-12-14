package me.revon.link;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class AutoLogin implements Listener {
  final RevonLink pl;
  final File file;
  final YamlConfiguration yml = new YamlConfiguration();
  final Set<UUID> done = ConcurrentHashMap.newKeySet();
  final Set<UUID> auto = ConcurrentHashMap.newKeySet();
  byte[] secret;
  Object api;
  Method isAuth, isReg, force;
  boolean forcePlayer, active;

  AutoLogin(RevonLink pl) {
    this.pl = pl;
    this.file = new File(pl.getDataFolder(), "trusted.yml");
  }

  void start() {
    resolve();
    if (!pl.getConfig().getBoolean("autologin.enabled", true)) return;
    if (isAuth == null || force == null) return;
    load();
    Bukkit.getPluginManager().registerEvents(this, pl);
    Bukkit.getScheduler().runTaskTimer(pl, this::scan, 40L, 20L);
    active = true;
    pl.getLogger().info("autologin active");
  }

  void resolve() {
    try {
      Class<?> c = Class.forName("com.nickuc.login.api.nLoginAPI", true, pl.getClass().getClassLoader());
      try {
        api = c.getMethod("getApi").invoke(null);
      } catch (NoSuchMethodException e) {
        api = null;
      }
      isAuth = c.getMethod("isAuthenticated", String.class);
      try {
        isReg = c.getMethod("isRegistered", String.class);
      } catch (NoSuchMethodException e) {
        isReg = null;
      }
      for (Method m : c.getMethods()) {
        if (!m.getName().equals("forceLogin") || m.getParameterTypes().length != 1) continue;
        Class<?> t = m.getParameterTypes()[0];
        if (t == Player.class) {
          force = m;
          forcePlayer = true;
          break;
        }
        if (t == String.class && force == null) force = m;
      }
      if (force == null) {
        StringBuilder b = new StringBuilder();
        for (Method m : c.getMethods()) {
          if (m.getDeclaringClass() != Object.class) b.append(m.getName()).append(' ');
        }
        pl.getLogger().warning("autologin disabled: forceLogin not found. nLoginAPI methods: " + b);
      }
    } catch (Exception e) {
      isAuth = null;
      isReg = null;
      force = null;
      pl.getLogger().warning("autologin disabled: nLogin API not available (" + e.getClass().getSimpleName() + ")");
    }
  }

  Object call(Method m, Object arg) throws Exception {
    return m.invoke(Modifier.isStatic(m.getModifiers()) ? null : api, arg);
  }

  boolean authed(String n) {
    try {
      return Boolean.TRUE.equals(call(isAuth, n));
    } catch (Exception e) {
      return false;
    }
  }

  Boolean registered(String n) {
    if (isReg == null) return null;
    try {
      Object r = call(isReg, n);
      return r instanceof Boolean ? (Boolean) r : null;
    } catch (Exception e) {
      return null;
    }
  }

  void load() {
    try {
      if (file.exists()) yml.load(file);
    } catch (Exception e) {
      pl.getLogger().warning("trusted.yml unreadable, starting empty");
    }
    byte[] k = null;
    try {
      k = Base64.getDecoder().decode(yml.getString("secret", ""));
    } catch (IllegalArgumentException e) {
      k = null;
    }
    if (k == null || k.length != 32) {
      k = new byte[32];
      new SecureRandom().nextBytes(k);
      yml.set("secret", Base64.getEncoder().encodeToString(k));
      yml.set("users", null);
      save();
    }
    secret = k;
  }

  synchronized void save() {
    try {
      yml.save(file);
    } catch (Exception e) {
      pl.getLogger().warning("could not save trusted.yml");
    }
  }

  String h(String s) {
    try {
      Mac m = Mac.getInstance("HmacSHA256");
      m.init(new SecretKeySpec(secret, "HmacSHA256"));
      byte[] r = m.doFinal(s.getBytes(StandardCharsets.UTF_8));
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < 16; i++) b.append(String.format("%02x", r[i]));
      return b.toString();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  String user(String n) {
    return "users." + h("n:" + n);
  }

  String path(String n, String ip) {
    return user(n) + "." + h("i:" + n + "|" + ip);
  }

  long now() {
    return System.currentTimeMillis() / 1000L;
  }

  synchronized boolean trusted(String n, String ip) {
    long t = yml.getLong(path(n, ip), 0L);
    return t > 0 && now() - t < pl.getConfig().getLong("autologin.days", 30L) * 86400L;
  }

  synchronized void trust(String n, String ip) {
    yml.set(user(n), null);
    yml.set(path(n, ip), now());
    save();
  }

  synchronized void forget(String n) {
    if (!active) return;
    yml.set(user(n), null);
    save();
  }

  String ip(Player p) {
    InetSocketAddress a = p.getAddress();
    return a == null || a.getAddress() == null ? null : a.getAddress().getHostAddress();
  }

  @EventHandler
  public void join(PlayerJoinEvent e) {
    Player p = e.getPlayer();
    long d = Math.max(1L, pl.getConfig().getLong("autologin.delay-ticks", 10L));
    Bukkit.getScheduler().runTaskLater(pl, () -> attempt(p), d);
  }

  @EventHandler
  public void quit(PlayerQuitEvent e) {
    done.remove(e.getPlayer().getUniqueId());
    auto.remove(e.getPlayer().getUniqueId());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void cmd(PlayerCommandPreprocessEvent e) {
    String m = e.getMessage().toLowerCase(Locale.ROOT).trim();
    if (!m.startsWith("/")) return;
    String c = m.substring(1).split("\\s+")[0];
    int k = c.indexOf(':');
    if (k >= 0) c = c.substring(k + 1);
    if (!pl.getConfig().getStringList("autologin.reset-commands").contains(c)) return;
    forget(e.getPlayer().getName());
    done.remove(e.getPlayer().getUniqueId());
  }

  void attempt(Player p) {
    if (!p.isOnline() || authed(p.getName())) return;
    String ip = ip(p);
    if (ip == null || !trusted(p.getName(), ip)) return;
    Boolean reg = registered(p.getName());
    if (reg != null && !reg) {
      forget(p.getName());
      return;
    }
    auto.add(p.getUniqueId());
    try {
      call(force, forcePlayer ? (Object) p : (Object) p.getName());
    } catch (Exception e) {
      auto.remove(p.getUniqueId());
      pl.getLogger().warning("autologin failed for " + p.getName() + ": " + e.getClass().getSimpleName());
      return;
    }
    Bukkit.getScheduler().runTaskLater(pl, () -> {
      if (!p.isOnline()) return;
      if (authed(p.getName())) {
        done.add(p.getUniqueId());
        trust(p.getName(), ip);
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', pl.getConfig().getString("messages.autologin", "")));
      } else {
        auto.remove(p.getUniqueId());
        pl.getLogger().warning("autologin: forceLogin did not authenticate " + p.getName());
      }
    }, 5L);
  }

  void scan() {
    for (Player p : Bukkit.getOnlinePlayers()) {
      UUID id = p.getUniqueId();
      if (done.contains(id) || auto.contains(id) || !authed(p.getName())) continue;
      done.add(id);
      String ip = ip(p);
      if (ip != null) trust(p.getName(), ip);
    }
  }
}
