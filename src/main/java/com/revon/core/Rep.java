package com.revon.core;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class Rep implements CommandExecutor, Listener {
    final Main pl;
    final Map<UUID, Long> cd = new HashMap<>();
    HttpClient http;

    Rep(Main pl) {
        this.pl = pl;
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (!(s instanceof Player p)) return true;
        var cf = pl.getConfig();
        String url = cf.getString("report.webhook", "");
        if (url.isEmpty()) {
            p.sendMessage(pl.msg("report-off"));
            return true;
        }
        if (a.length != 1 || !a[0].matches("[A-Za-z0-9_.]{1,16}")) {
            p.sendMessage(pl.msg("report-usage"));
            return true;
        }
        if (a[0].equalsIgnoreCase(p.getName())) {
            p.sendMessage(pl.msg("report-self"));
            return true;
        }
        if (cf.getBoolean("report.require-known", true) && Bukkit.getPlayerExact(a[0]) == null && Bukkit.getOfflinePlayerIfCached(a[0]) == null) {
            p.sendMessage(pl.msg("report-unknown"));
            return true;
        }
        long now = System.currentTimeMillis();
        Long last = cd.get(p.getUniqueId());
        long wait = cf.getInt("report.cooldown", 60) * 1000L;
        if (last != null && now - last < wait) {
            p.sendMessage(pl.msg("report-cd", "%s%", String.valueOf((wait - (now - last) + 999) / 1000)));
            return true;
        }
        cd.put(p.getUniqueId(), now);
        String text = cf.getString("report.text", "").replace("%a%", p.getName()).replace("%t%", a[0]);
        String body = "{\"content\":\"" + esc(text) + "\",\"allowed_mentions\":{\"parse\":[]}}";
        if (http == null) http = HttpClient.newHttpClient();
        HttpRequest rq = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json; charset=utf-8")
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .build();
        http.sendAsync(rq, HttpResponse.BodyHandlers.discarding())
            .thenAccept(r -> {
                if (r.statusCode() >= 300) pl.getLogger().warning("Webhook status " + r.statusCode());
            })
            .exceptionally(x -> {
                pl.getLogger().warning("Webhook failed");
                return null;
            });
        Component sm = pl.msg("report-staff", "%a%", p.getName(), "%t%", a[0]);
        for (Player x : Bukkit.getOnlinePlayers()) {
            if (x.hasPermission("revoncore.staff")) x.sendMessage(sm);
        }
        p.sendMessage(pl.msg("report-sent"));
        return true;
    }

    String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '\\' -> b.append("\\\\");
                case '"' -> b.append("\\\"");
                case '\n' -> b.append("\\n");
                case '\r' -> {
                }
                default -> {
                    if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
                    else b.append(ch);
                }
            }
        }
        return b.toString();
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        cd.remove(e.getPlayer().getUniqueId());
    }
}
