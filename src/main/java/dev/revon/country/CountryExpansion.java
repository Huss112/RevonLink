package dev.revon.country;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class CountryExpansion extends PlaceholderExpansion {

    private final RevonCountry plugin;

    public CountryExpansion(RevonCountry plugin) {
        this.plugin = plugin;
    }

    @Override public @NotNull String getIdentifier() { return "revoncountry"; }
    @Override public @NotNull String getAuthor() { return "Revon"; }
    @Override public @NotNull String getVersion() { return plugin.getDescription().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer offline, @NotNull String params) {
        if (!(offline instanceof Player p)) return "";
        RevonCountry.Country c = plugin.get(p);
        return switch (params.toLowerCase()) {
            case "flag" -> plugin.flagText(c);
            case "code" -> c == null ? "" : c.code();
            case "country" -> c == null ? "" : c.name();
            default -> null;
        };
    }
}
