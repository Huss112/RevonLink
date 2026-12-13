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
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RevonLink extends JavaPlugin {
  String url, key;
  volatile boolean down;
  final Map<UUID, Long> last = new ConcurrentHashMap<>();

  @Override
  public void onEnable() {
    saveDefaultConfig();
    url = getConfig().getString("url");
    key = getConfig().getString("key");
    if ("change-me".equals(key)) getLogger().warning("Change the key in config.yml");
    getCommand("link").setExecutor(this);
    long every = 20L * Math.max(1L, getConfig().getLong("poll-seconds", 1L));
    Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::poll, 40L, every);
  }

  JsonObject call(String m, String p, JsonObject body) {
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(url + p).openConnection();
      c.setRequestMethod(m);
      c.setConnectTimeout(5000);
      c.setReadTimeout(15000);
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
      return new JsonParser().parse(b.toString()).getAsJsonObject();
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

  void poll() {
    JsonObject r = call("GET", "/jobs", null);
    if (r == null) {
      if (!down) {
        down = true;
        getLogger().warning("Bot unreachable or key mismatch");
      }
      return;
    }
    if (down) {
      down = false;
      getLogger().info("Bot connected");
    }
    if (!r.has("jobs")) return;
    for (JsonElement e : r.getAsJsonArray("jobs")) {
      JsonObject j = e.getAsJsonObject();
      run(j.get("id").getAsString(), j.get("name").getAsString());
    }
  }

  void run(String id, String name) {
    Bukkit.getScheduler().runTask(this, () -> {
      List<String> out = Collections.synchronizedList(new ArrayList<String>());
      boolean ok = false;
      if (name.matches("[A-Za-z0-9_.]{1,32}")) {
        String cmd = getConfig().getString("unregister-command", "nlogin unregister %name%").replace("%name%", name);
        CommandSender cs = getConfig().getBoolean("capture-output", true) ? capture(out) : Bukkit.getConsoleSender();
        try {
          ok = Bukkit.dispatchCommand(cs, cmd);
        } catch (Exception x) {
          add(out, x.getClass().getSimpleName());
        }
      }
      final boolean res = ok;
      Bukkit.getScheduler().runTaskLater(this, () -> {
        JsonObject d = new JsonObject();
        d.addProperty("id", id);
        d.addProperty("ok", res);
        JsonArray a = new JsonArray();
        synchronized (out) {
          for (String s : out) a.add(s);
        }
        d.add("out", a);
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> call("POST", "/done", d));
      }, getConfig().getLong("capture-wait-ticks", 30L));
    });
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
