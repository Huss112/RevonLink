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
    YamlConfiguration data;
    File df;
    Tele tele;
    Combat combat;
    Guard guard;

    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        df = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(df);
        tele = new Tele(this);
        combat = new Combat(this);
        Pick pick = new Pick();
        Gui gui = new Gui(this);
        Cmds cmds = new Cmds(this);
        guard = new Guard(this);
        Rep rep = new Rep(this);
        for (String k : Tele.keys) {
            reg(k, tele);
            reg("set" + k, tele);
        }
        reg("ta", cmds);
        reg("diacord", cmds);
        reg("keyall", cmds);
        reg("anticmd", cmds);
        reg("warps", gui);
        reg("revoncore", cmds);
        reg("report", rep);
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(gui, this);
        pm.registerEvents(pick, this);
        pm.registerEvents(combat, this);
        pm.registerEvents(guard, this);
        pm.registerEvents(rep, this);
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

    static Component c(String s) {
        return ser.deserialize(s == null ? "" : s);
    }

    static Component n(String s) {
        return c(s).decoration(TextDecoration.ITALIC, false);
    }

    Component msg(String k, String... r) {
        String s = getConfig().getString("prefix", "") + getConfig().getString("msg." + k, k);
        for (int i = 0; i + 1 < r.length; i += 2) s = s.replace(r[i], r[i + 1]);
        return c(s);
    }

    static void title(Player p, String t, String s, int in, int stay, int out) {
        p.showTitle(Title.title(c(t), c(s), Title.Times.times(Duration.ofMillis(in), Duration.ofMillis(stay), Duration.ofMillis(out))));
    }
}
