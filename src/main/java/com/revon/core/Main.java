package com.revon.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.IOException;
import java.time.Duration;

public class Main extends JavaPlugin {
    static final LegacyComponentSerializer ser = LegacyComponentSerializer.builder().character('&').hexColors().build();
    static final String SC = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
    static boolean caps = true;
    YamlConfiguration data;
    File df;
    Tele tele;
    Combat combat;
    Guard guard;
    Pick pick;
    Loot loot;
    Ss ss;
    Temp temp;
    Offhand off;
    Lag lag;

    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        caps = getConfig().getBoolean("smallcaps", true);
        df = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(df);
        tele = new Tele(this);
        combat = new Combat(this);
        pick = new Pick(this);
        loot = new Loot(this);
        ss = new Ss(this);
        temp = new Temp(this);
        off = new Offhand(this);
        guard = new Guard(this);
        Gui gui = new Gui(this);
        Cmds cmds = new Cmds(this);
        Rep rep = new Rep(this);
        Extra extra = new Extra(this);
        lag = new Lag(this);
        for (String k : Tele.keys) {
            reg(k, tele);
            reg("set" + k, tele);
        }
        reg("ta", cmds);
        reg("diacord", cmds);
        reg("keyall", cmds);
        reg("anticmd", cmds);
        reg("revoncore", cmds);
        reg("warps", gui);
        reg("report", rep);
        reg("irt", loot);
        reg("bypass", temp);
        reg("antioffhand", off);
        reg("gms", extra);
        reg("nv", extra);
        reg("antispam", extra);
        reg("clearchat", extra);
        reg("clearlag", lag);
        reg("combat", combat);
        reg("setss", ss);
        reg("ss", ss);
        reg("unss", ss);
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(gui, this);
        pm.registerEvents(pick, this);
        pm.registerEvents(combat, this);
        pm.registerEvents(guard, this);
        pm.registerEvents(rep, this);
        pm.registerEvents(loot, this);
        pm.registerEvents(ss, this);
        pm.registerEvents(temp, this);
        pm.registerEvents(off, this);
        pm.registerEvents(extra, this);
    }

    public void onDisable() {
        if (temp != null) temp.flush();
    }

    void reload() {
        reloadConfig();
        caps = getConfig().getBoolean("smallcaps", true);
        guard.load();
        pick.load();
        off.load();
    }

    void reg(String n, CommandExecutor e) {
        PluginCommand c = getCommand(n);
        c.setExecutor(e);
        if (e instanceof TabCompleter t) c.setTabCompleter(t);
    }

    void saveData() {
        try {
            data.save(df);
        } catch (IOException e) {
            getLogger().warning(e.getMessage());
        }
    }

    static String sc(String s) {
        if (!caps) return s;
        int n = s.length();
        StringBuilder b = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            char ch = s.charAt(i);
            if (ch == '&' && i + 1 < n) {
                if (s.charAt(i + 1) == '#' && i + 7 < n) {
                    b.append(s, i, i + 8);
                    i += 7;
                } else {
                    b.append(ch).append(s.charAt(i + 1));
                    i++;
                }
                continue;
            }
            if (ch == '%') {
                int e = s.indexOf('%', i + 1);
                if (e > 0) {
                    b.append(s, i, e + 1);
                    i = e;
                    continue;
                }
            }
            if (s.startsWith("RevonMC", i)) {
                b.append("RevonMC");
                i += 6;
                continue;
            }
            char lo = Character.toLowerCase(ch);
            if (lo >= 'a' && lo <= 'z') b.append(SC.charAt(lo - 'a'));
            else b.append(ch);
        }
        return b.toString();
    }

    static Component raw(String s) {
        return ser.deserialize(s == null ? "" : s);
    }

    static Component c(String s) {
        return ser.deserialize(sc(s == null ? "" : s));
    }

    static Component n(String s) {
        return c(s).decoration(TextDecoration.ITALIC, false);
    }

    Component msg(String k, String... r) {
        String s = getConfig().getString("prefix", "") + getConfig().getString("msg." + k, k);
        for (int i = 0; i + 1 < r.length; i += 2) s = s.replace(r[i], r[i + 1]);
        return c(s);
    }

    static void title(Player p, Component t, Component s, int in, int stay, int out) {
        p.showTitle(Title.title(t, s, Title.Times.times(Duration.ofMillis(in), Duration.ofMillis(stay), Duration.ofMillis(out))));
    }

    static void title(Player p, String t, String s, int in, int stay, int out) {
        title(p, c(t), c(s), in, stay, out);
    }
}
