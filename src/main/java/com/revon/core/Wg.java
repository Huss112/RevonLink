package com.revon.core;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import java.util.List;

final class Wg {
    static boolean ok(Player p, Location l, List<String> allow) {
        LocalPlayer lp = WorldGuardPlugin.inst().wrapPlayer(p);
        var pf = WorldGuard.getInstance().getPlatform();
        if (pf.getSessionManager().hasBypass(lp, BukkitAdapter.adapt(l.getWorld()))) return true;
        var loc = BukkitAdapter.adapt(l);
        RegionQuery q = pf.getRegionContainer().createQuery();
        if (q.testBuild(loc, lp, Flags.BLOCK_BREAK)) return true;
        if (allow.isEmpty()) return false;
        for (ProtectedRegion r : q.getApplicableRegions(loc)) {
            String id = r.getId();
            for (String a : allow) {
                if (a.endsWith("*") ? id.startsWith(a.substring(0, a.length() - 1)) : id.equalsIgnoreCase(a)) return true;
            }
        }
        return false;
    }
}
