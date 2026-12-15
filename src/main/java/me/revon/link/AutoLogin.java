package me.revon.link;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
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
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

final class AutoLogin implements Listener {
  static final class Ent {
    final String ip;
    final long ts;

    Ent(String ip, long ts) {
      this.ip = ip;
      this.ts = ts;
    }
  }

  final RevonLink pl;
  final File file;
  final Map<String, Ent> store = new ConcurrentHashMap<>();
  final Map<UUID, Long> pending = new ConcurrentHashMap<>();
  final Set<UUID> auto = ConcurrentHashMap.newKeySet();
  final AtomicBoolean dirty = new AtomicBoolean();
  final ThreadLocal<Mac> mac = new ThreadLocal<Mac>() {
    @Override
    protected Mac initialValue() {
      try {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(secret, "HmacSHA256"));
        return m;
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }
  };
  volatile byte[] secret;
  Object api;
  Method isAuth, isReg, force;
  boolean forcePlayer, active;
  Set<String> loginCmds = Collections.emptySet(), resetCmds = Collections.emptySet();
  long ttl = 30L * 86400L, window = 30000L, delay = 10L;

  AutoLogin(RevonLink pl) {
    this.pl = pl;
    this.file = new File(pl.getDataFolder(), "trusted.dat");
  }

  Set<String> set(String k) {
    Set<String> s = new HashSet<>();
    for (String v : pl.getConfig().getStringList(k)) s.add(v.toLowerCase(Locale.ROOT));
    return s;
  }

  void cfg() {
    loginCmds = set("autologin.login-commands");
    resetCmds = set("autologin.reset-commands");
    ttl = Math.max(1L, pl.getConfig().getLong("autologin.days", 30L)) * 86400L;
    window = Math.max(5L, pl.getConfig().getLong("autologin.login-window-seconds", 30L)) * 1000L;
    delay = Math.max(1L, pl.getConfig().getLong("autologin.delay-ticks", 10L));
  }

  void start() {
    resolve();
    if (!pl.getConfig().getBoolean("autologin.enabled", true)) return;
    if (isAuth == null || force == null) return;
    cfg();
    load();
    Bukkit.getPluginManager().registerEvents(this, pl);
    Bukkit.getScheduler().runTaskTimer(pl, this::scan, 40L, 10L);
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
    List<String> lines = Collections.emptyList();
    try {
      if (file.exists()) lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
    } catch (Exception e) {
      pl.getLogger().warning("trusted.dat unreadable, starting empty");
    }
    byte[] k = null;
    if (!lines.isEmpty() && lines.get(0).startsWith("S ")) {
      try {
        k = Base64.getDecoder().decode(lines.get(0).substring(2).trim());
      } catch (IllegalArgumentException e) {
        k = null;
      }
    }
    store.clear();
    if (k == null || k.length != 32) {
      k = new byte[32];
      new SecureRandom().nextBytes(k);
      secret = k;
      flushNow();
      return;
    }
    secret = k;
    long min = now() - ttl;
    for (int i = 1; i < lines.size(); i++) {
      String[] p = lines.get(i).split(" ");
      if (p.length != 3) continue;
      try {
        long t = Long.parseLong(p[2]);
        if (t >= min) store.put(p[0], new Ent(p[1], t));
      } catch (NumberFormatException e) {
        continue;
      }
    }
  }

  void touch() {
    if (!dirty.compareAndSet(false, true)) return;
    try {
      Bukkit.getScheduler().runTaskLaterAsynchronously(pl, this::flushNow, 100L);
    } catch (Exception e) {
      flushNow();
    }
  }

  synchronized void flushNow() {
    dirty.set(false);
    try {
      StringBuilder b = new StringBuilder("S ").append(Base64.getEncoder().encodeToString(secret)).append('\n');
      for (Map.Entry<String, Ent> e : store.entrySet()) {
        b.append(e.getKey()).append(' ').append(e.getValue().ip).append(' ').append(e.getValue().ts).append('\n');
      }
      File tmp = new File(file.getParentFile(), "trusted.dat.tmp");
      Files.write(tmp.toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
      try {
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (Exception e) {
      pl.getLogger().warning("could not save trusted.dat");
    }
  }

  String h(String s) {
    byte[] r = mac.get().doFinal(s.getBytes(StandardCharsets.UTF_8));
    StringBuilder b = new StringBuilder(32);
    for (int i = 0; i < 16; i++) b.append(Character.forDigit((r[i] >> 4) & 15, 16)).append(Character.forDigit(r[i] & 15, 16));
    return b.toString();
  }

  String user(String n) {
    return h("n:" + n);
  }

  String dev(String n, String ip) {
    return h("i:" + n + "|" + ip);
  }

  long now() {
    return System.currentTimeMillis() / 1000L;
  }

  boolean trusted(String n, String ip) {
    Ent e = store.get(user(n));
    return e != null && now() - e.ts < ttl && e.ip.equals(dev(n, ip));
  }

  void trust(String n, String ip) {
    store.put(user(n), new Ent(dev(n, ip), now()));
    touch();
  }

  void refresh(String n, String ip) {
    Ent e = store.get(user(n));
    if (e == null || now() - e.ts > 86400L) trust(n, ip);
  }

  void forget(String n) {
    if (!active) return;
    if (store.remove(user(n)) != null) touch();
  }

  String ip(Player p) {
    InetSocketAddress a = p.getAddress();
    return a == null || a.getAddress() == null ? null : a.getAddress().getHostAddress();
  }

  @EventHandler
  public void join(PlayerJoinEvent e) {
    Player p = e.getPlayer();
    Bukkit.getScheduler().runTaskLater(pl, () -> attempt(p), delay);
  }

  @EventHandler
  public void quit(PlayerQuitEvent e) {
    pending.remove(e.getPlayer().getUniqueId());
    auto.remove(e.getPlayer().getUniqueId());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void cmd(PlayerCommandPreprocessEvent e) {
    String m = e.getMessage();
    if (m.length() < 2 || m.charAt(0) != '/') return;
    int sp = m.indexOf(' ');
    String c = (sp < 0 ? m.substring(1) : m.substring(1, sp)).toLowerCase(Locale.ROOT);
    int k = c.indexOf(':');
    if (k >= 0) c = c.substring(k + 1);
    boolean login = loginCmds.contains(c);
    if (!login && !resetCmds.contains(c)) return;
    Player p = e.getPlayer();
    if (login) {
      if (!authed(p.getName())) pending.put(p.getUniqueId(), System.currentTimeMillis());
      return;
    }
    forget(p.getName());
    pending.remove(p.getUniqueId());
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
        refresh(p.getName(), ip);
        pl.getLogger().info("autologin: " + p.getName());
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', pl.getConfig().getString("messages.autologin", "")));
      } else {
        auto.remove(p.getUniqueId());
        pl.getLogger().warning("autologin: forceLogin did not authenticate " + p.getName());
      }
    }, 5L);
  }

  void scan() {
    if (pending.isEmpty()) return;
    long now = System.currentTimeMillis();
    for (Map.Entry<UUID, Long> en : pending.entrySet()) {
      UUID id = en.getKey();
      if (now - en.getValue() > window) {
        pending.remove(id);
        continue;
      }
      Player p = Bukkit.getPlayer(id);
      if (p == null) {
        pending.remove(id);
        continue;
      }
      if (auto.contains(id) || !authed(p.getName())) continue;
      pending.remove(id);
      String ip = ip(p);
      if (ip == null) continue;
      trust(p.getName(), ip);
      pl.getLogger().info("autologin: trusted device saved for " + p.getName());
    }
  }
}
