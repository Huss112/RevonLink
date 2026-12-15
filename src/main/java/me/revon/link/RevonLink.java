package me.revon.link;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public class RevonLink extends JavaPlugin {
  static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,32}");
  static final Pattern RANK = Pattern.compile("[A-Za-z0-9_.+-]{1,32}");
  static final Pattern TIME = Pattern.compile("(\\d{1,6}(y|mo|w|d|h|m|s))+", Pattern.CASE_INSENSITIVE);
  static final Set<String> PUN = new HashSet<>(Arrays.asList("ban", "tempban", "ipban", "tempipban", "mute", "tempmute", "unban", "unmute"));
  static final Set<String> NOREASON = new HashSet<>(Arrays.asList("unban", "unmute"));
  static final Set<String> LPT = new HashSet<>(Arrays.asList("rank", "temp", "clear"));
  static final JsonParser PARSER = new JsonParser();

  String url, key;
  volatile boolean down;
  volatile boolean alive = true;
  final Map<UUID, Long> last = new ConcurrentHashMap<>();
  AutoLogin auto;
  Thread poller;
  ExecutorService pool;

  @Override
  public void onEnable() {
    saveDefaultConfig();
    url = getConfig().getString("url");
    key = getConfig().getString("key");
    if ("change-me".equals(key)) getLogger().warning("Change the key in config.yml");
    getCommand("link").setExecutor(this);
    auto = new AutoLogin(this);
    auto.start();
    int w = Math.max(1, Math.min(4, getConfig().getInt("workers", 2)));
    pool = Executors.newFixedThreadPool(w, r -> {
      Thread t = new Thread(r, "RevonLink-Worker");
      t.setDaemon(true);
      return t;
    });
    poller = new Thread(this::loop, "RevonLink-Poll");
    poller.setDaemon(true);
    poller.start();
  }

  @Override
  public void onDisable() {
    alive = false;
    if (poller != null) poller.interrupt();
    if (pool != null) pool.shutdownNow();
    if (auto != null && auto.active) auto.flushNow();
  }

  JsonObject call(String m, String p, JsonObject body) {
    return call(m, p, body, 15000);
  }

  JsonObject call(String m, String p, JsonObject body, int readMs) {
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(url + p).openConnection();
      c.setRequestMethod(m);
      c.setConnectTimeout(5000);
      c.setReadTimeout(readMs);
      c.setRequestProperty("key", key);
      c.setRequestProperty("Content-Type", "application/json");
      if (body != null) {
        c.setDoOutput(true);
        OutputStream o = c.getOutputStream();
        o.write(body.toString().getBytes(StandardCharsets.UTF_8));
        o.close();
      }
      BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
      StringBuilder b = new StringBuilder();
      String l;
      while ((l = r.readLine()) != null) b.append(l);
      r.close();
      return PARSER.parse(b.toString()).getAsJsonObject();
    } catch (Exception e) {
      return null;
    }
  }

  String t(String k) {
    return ChatColor.translateAlternateColorCodes('&', getConfig().getString("messages." + k, ""));
  }

  void add(List<String> out, String s) {
    if (s == null) return;
    s = ChatColor.stripColor(s).trim();
    if (!s.isEmpty() && out.size() < 10) out.add(s);
  }

  String plain(Object o) {
    try {
      Class<?> s = Class.forName("net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer");
      Class<?> c = Class.forName("net.kyori.adventure.text.Component");
      Object ser = s.getMethod("plainText").invoke(null);
      return (String) s.getMethod("serialize", c).invoke(ser, o);
    } catch (Exception e) {
      return null;
    }
  }

  void grab(List<String> out, Object o) {
    if (o instanceof String) add(out, (String) o);
    else if (o instanceof String[]) for (String s : (String[]) o) add(out, s);
    else if (o != null && o.getClass().getName().startsWith("net.kyori")) add(out, plain(o));
  }

  ConsoleCommandSender capture(List<String> out) {
    ConsoleCommandSender real = Bukkit.getConsoleSender();
    return (ConsoleCommandSender) Proxy.newProxyInstance(getClassLoader(), new Class<?>[] {ConsoleCommandSender.class}, (px, m, a) -> {
      if (a != null && m.getName().equals("sendMessage")) for (Object o : a) grab(out, o);
      try {
        return m.invoke(real, a);
      } catch (InvocationTargetException e) {
        throw e.getCause();
      }
    });
  }

  void pause(long ms) {
    try {
      Thread.sleep(ms);
    } catch (InterruptedException e) {
      alive = false;
    }
  }

  void loop() {
    long wait = 1000L;
    while (alive) {
      JsonObject r = call("GET", "/jobs", null, 40000);
      if (!alive) return;
      if (r == null || !r.has("jobs")) {
        if (!down) {
          down = true;
          getLogger().warning("Bot unreachable or key mismatch");
        }
        pause(wait);
        wait = Math.min(wait * 2L, 30000L);
        continue;
      }
      if (down) {
        down = false;
        getLogger().info("Bot connected");
      }
      wait = 1000L;
      for (JsonElement e : r.getAsJsonArray("jobs")) {
        JsonObject j = e.getAsJsonObject();
        try {
          pool.execute(() -> job(j));
        } catch (Exception x) {
          return;
        }
      }
    }
  }

  String str(JsonObject j, String k) {
    return j.has(k) && !j.get(k).isJsonNull() ? j.get(k).getAsString() : null;
  }

  void finish(String id, boolean ok, String cmd, List<String> out, String err, long exp) {
    JsonObject d = new JsonObject();
    d.addProperty("id", id);
    d.addProperty("ok", ok);
    if (cmd != null) d.addProperty("cmd", cmd);
    if (err != null) d.addProperty("err", err);
    if (exp > 0) d.addProperty("exp", exp);
    JsonArray a = new JsonArray();
    synchronized (out) {
      for (String s : out) a.add(s);
    }
    d.add("out", a);
    call("POST", "/done", d);
  }

  void job(JsonObject j) {
    String id = str(j, "id");
    List<String> out = Collections.synchronizedList(new ArrayList<String>());
    try {
      run(j, id, out);
    } catch (Exception e) {
      finish(id, false, null, out, "خطأ داخلي: " + e.getClass().getSimpleName(), 0L);
    }
  }

  boolean failed(List<String> out) {
    List<String> fw = getConfig().getStringList("fail-words");
    synchronized (out) {
      for (String s : out) {
        String l = s.toLowerCase(Locale.ROOT);
        for (String w : fw) {
          if (!w.isEmpty() && l.contains(w.toLowerCase(Locale.ROOT))) return true;
        }
      }
    }
    return false;
  }

  void run(JsonObject j, String id, List<String> out) throws Exception {
    String type = str(j, "type");
    String name = str(j, "name");
    String rank = str(j, "rank");
    String time = str(j, "time");
    String uid = str(j, "uuid");
    String reason = str(j, "reason");
    boolean lp = type != null && LPT.contains(type);
    boolean pun = type != null && PUN.contains(type);
    boolean unreg = "unregister".equals(type);
    String tpl = lp || pun || unreg ? getConfig().getString("commands." + type) : null;
    if (reason != null) {
      reason = reason.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
      if (reason.length() > 200) reason = reason.substring(0, 200);
    }
    boolean bad = tpl == null || name == null || !NAME.matcher(name).matches();
    if (!bad && lp) bad = rank == null || !RANK.matcher(rank).matches();
    if (!bad && pun && !NOREASON.contains(type)) bad = reason == null || reason.isEmpty();
    if (!bad && type.startsWith("temp")) bad = time == null || !TIME.matcher(time).matches();
    if (bad) {
      finish(id, false, null, out, "بيانات غير صالحة", 0L);
      return;
    }
    int tries = Math.max(1, getConfig().getInt("verify-tries", 4));
    UUID u = null;
    Lp.State before = null;
    if (lp) {
      if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
        finish(id, false, null, out, "LuckPerms غير مثبت على السيرفر", 0L);
        return;
      }
      if (uid != null) {
        try {
          u = UUID.fromString(uid);
        } catch (Exception e) {
          finish(id, false, null, out, "بيانات غير صالحة", 0L);
          return;
        }
      } else {
        u = Lp.uuid(name);
        if (u == null) {
          finish(id, false, null, out, "اللاعب غير معروف في LuckPerms", 0L);
          return;
        }
      }
      if (!type.equals("clear") && !Lp.group(rank)) {
        finish(id, false, null, out, "الرتبة غير موجودة في LuckPerms", 0L);
        return;
      }
      before = Lp.state(u, rank);
    }
    String cmd = tpl.replace("%name%", name).replace("%rank%", rank == null ? "" : rank).replace("%time%", time == null ? "" : time).replace("%reason%", reason == null ? "" : reason).trim();
    boolean cap = getConfig().getBoolean("capture-output", true);
    Callable<Boolean> task = () -> Bukkit.dispatchCommand(cap ? capture(out) : Bukkit.getConsoleSender(), cmd);
    Future<Boolean> fut = Bukkit.getScheduler().callSyncMethod(this, task);
    boolean sent = fut.get(10, TimeUnit.SECONDS);
    Thread.sleep(getConfig().getLong("capture-wait-ticks", 20L) * 50L);
    if (!lp) {
      boolean ok = sent;
      String why = sent ? null : "لم يتم تنفيذ الأمر";
      if (pun && ok && failed(out)) {
        ok = false;
        why = "رد الكونسل يدل على فشل التنفيذ";
      }
      if (unreg && sent && getConfig().getBoolean("verify-unregister", true)) {
        Boolean reg = auto.registered(name);
        for (int i = 1; reg != null && reg && i < tries; i++) {
          Thread.sleep(1000L);
          reg = auto.registered(name);
        }
        if (reg != null && reg) {
          ok = false;
          why = "الحساب ما زال مسجلا في nLogin";
        }
      }
      if (unreg && ok) auto.forget(name);
      finish(id, ok, cmd, out, why, 0L);
      return;
    }
    Lp.State s = null;
    boolean ok = false;
    for (int i = 0; i < tries && !ok; i++) {
      if (i > 0) Thread.sleep(1000L);
      s = Lp.state(u, rank);
      if (type.equals("clear")) ok = !s.perm && !s.temp;
      else if (type.equals("temp")) ok = s.temp && (!before.temp || s.exp != before.exp);
      else ok = s.perm;
    }
    String why = null;
    if (!ok) why = sent ? "لم تتغير حالة الرتبة، راجع رد الكونسل" : "لم يتم تنفيذ الأمر";
    finish(id, ok, cmd, out, why, ok && s != null && s.temp ? s.exp : 0L);
  }

  @Override
  public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
    if (!(s instanceof Player)) return true;
    Player p = (Player) s;
    if (a.length != 1) {
      p.sendMessage(t("usage"));
      return true;
    }
    long now = System.currentTimeMillis();
    Long old = last.get(p.getUniqueId());
    if (old != null && now - old < getConfig().getLong("cooldown-seconds", 3L) * 1000L) {
      p.sendMessage(t("cooldown"));
      return true;
    }
    if (last.size() > 200) last.values().removeIf(v -> now - v > 60000L);
    last.put(p.getUniqueId(), now);
    JsonObject b = new JsonObject();
    b.addProperty("code", a[0].toUpperCase(Locale.ROOT));
    b.addProperty("uuid", p.getUniqueId().toString());
    b.addProperty("name", p.getName());
    Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
      JsonObject r = call("POST", "/verify", b);
      String m;
      if (r == null) m = t("offline");
      else if (r.has("err")) m = ChatColor.translateAlternateColorCodes('&', "&c" + r.get("err").getAsString());
      else if (r.has("dm") && !r.get("dm").getAsBoolean()) m = t("dm-failed");
      else m = t("success");
      Bukkit.getScheduler().runTask(this, () -> {
        if (p.isOnline()) p.sendMessage(m);
      });
    });
    return true;
  }
}
