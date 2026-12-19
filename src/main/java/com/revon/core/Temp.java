package com.revon.core;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Temp implements Listener, CommandExecutor {
    record Pos(UUID w, int x, int y, int z) {}

    static class R {
        Pos p;
        Material m;
        long at;
        boolean dead;
    }

    final Main pl;
    final ArrayDeque<R> q = new ArrayDeque<>();
    final Map<Pos, R> idx = new HashMap<>();
    final Map<String, List<R>> late = new HashMap<>();
    final Map<UUID, Long> fall = new HashMap<>();
    final Set<UUID> on = new HashSet<>();
    BukkitTask task;

    Temp(Main pl) {
        this.pl = pl;
        for (String s : pl.data.getStringList("bypass")) on.add(UUID.fromString(s));
    }

    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (!(s instanceof Player p)) return true;
        UUID id = p.getUniqueId();
        boolean now = !on.remove(id);
        if (now) on.add(id);
        pl.data.set("bypass", on.stream().map(UUID::toString).toList());
        pl.saveData();
        p.sendMessage(pl.msg(now ? "bypass-on" : "bypass-off"));
        return true;
    }

    static Pos pos(Block b) {
        return new Pos(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ());
    }

    boolean active(World w) {
        var cf = pl.getConfig();
        if (!cf.getBoolean("temp.enabled", true)) return false;
        List<String> l = cf.getStringList("temp.worlds");
        return l.isEmpty() || l.contains(w.getName());
    }

    void add(Block b, Material m, long at) {
        Pos k = pos(b);
        R old = idx.get(k);
        if (old != null) old.dead = true;
        R r = new R();
        r.p = k;
        r.m = m;
        r.at = at;
        idx.put(k, r);
        q.add(r);
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(pl, this::tick, 10L, 10L);
    }

    void add(Block b, Material m) {
        add(b, m, System.currentTimeMillis() + pl.getConfig().getInt("temp.seconds", 60) * 1000L);
    }

    void untrack(Block b) {
        R r = idx.remove(pos(b));
        if (r != null) r.dead = true;
    }

    void tick() {
        long now = System.currentTimeMillis();
        int n = 0;
        while (!q.isEmpty() && n < 500 && q.peekFirst().at <= now) {
            kill(q.pollFirst());
            n++;
        }
        if (q.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    void kill(R r) {
        if (r.dead) return;
        World w = Bukkit.getWorld(r.p.w());
        if (w == null) {
            idx.remove(r.p, r);
            return;
        }
        int cx = r.p.x() >> 4;
        int cz = r.p.z() >> 4;
        if (!w.isChunkLoaded(cx, cz)) {
            late.computeIfAbsent(w.getUID() + ":" + cx + ":" + cz, k -> new ArrayList<>()).add(r);
            return;
        }
        remove(w, r);
    }

    void remove(World w, R r) {
        if (r.dead) return;
        idx.remove(r.p, r);
        Block b = w.getBlockAt(r.p.x(), r.p.y(), r.p.z());
        if (b.getType() != r.m) return;
        BlockState st = b.getState();
        if (st instanceof Container c) {
            Inventory inv = c instanceof Chest ch ? ch.getBlockInventory() : c.getInventory();
            Location l = b.getLocation().add(0.5, 0.5, 0.5);
            for (ItemStack i : inv.getContents()) {
                if (i != null && !i.getType().isAir()) w.dropItemNaturally(l, i.clone());
            }
            inv.clear();
        }
        boolean fl = r.m == Material.WATER || r.m == Material.LAVA || r.m == Material.POWDER_SNOW;
        b.setType(Material.AIR, fl);
    }

    void flush() {
        for (R r : q) {
            World w = Bukkit.getWorld(r.p.w());
            if (w != null && w.isChunkLoaded(r.p.x() >> 4, r.p.z() >> 4)) remove(w, r);
        }
        q.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void place(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        untrack(b);
        if (on.contains(e.getPlayer().getUniqueId()) || !active(b.getWorld())) return;
        add(b, b.getType());
        BlockData d = b.getBlockData();
        if (d instanceof Bed bed) {
            Block o = b.getRelative(bed.getPart() == Bed.Part.FOOT ? bed.getFacing() : bed.getFacing().getOppositeFace());
            if (o.getType() == b.getType()) add(o, o.getType());
        } else if (d instanceof Bisected bi && !(d instanceof Stairs) && !(d instanceof TrapDoor)) {
            Block o = b.getRelative(bi.getHalf() == Bisected.Half.BOTTOM ? BlockFace.UP : BlockFace.DOWN);
            if (o.getType() == b.getType()) add(o, o.getType());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void bucket(PlayerBucketEmptyEvent e) {
        Block b = e.getBlock();
        untrack(b);
        if (on.contains(e.getPlayer().getUniqueId()) || !active(b.getWorld())) return;
        Material m = switch (e.getBucket()) {
            case WATER_BUCKET -> Material.WATER;
            case LAVA_BUCKET -> Material.LAVA;
            case POWDER_SNOW_BUCKET -> Material.POWDER_SNOW;
            default -> null;
        };
        if (m != null) add(b, m);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void brk(BlockBreakEvent e) {
        if (!idx.isEmpty()) untrack(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void gravity(EntityChangeBlockEvent e) {
        if (idx.isEmpty() && fall.isEmpty()) return;
        if (!(e.getEntity() instanceof FallingBlock fb)) return;
        Block b = e.getBlock();
        if (e.getTo() == Material.AIR) {
            R r = idx.get(pos(b));
            if (r == null || r.dead) return;
            if (fall.size() > 2000) fall.clear();
            fall.put(fb.getUniqueId(), r.at);
            untrack(b);
        } else {
            Long at = fall.remove(fb.getUniqueId());
            if (at != null) add(b, e.getTo(), at);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void pistonOut(BlockPistonExtendEvent e) {
        if (!idx.isEmpty()) for (Block b : e.getBlocks()) if (idx.containsKey(pos(b))) {
            e.setCancelled(true);
            return;
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void pistonIn(BlockPistonRetractEvent e) {
        if (!idx.isEmpty()) for (Block b : e.getBlocks()) if (idx.containsKey(pos(b))) {
            e.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void chunk(ChunkLoadEvent e) {
        if (late.isEmpty()) return;
        World w = e.getWorld();
        List<R> l = late.remove(w.getUID() + ":" + e.getChunk().getX() + ":" + e.getChunk().getZ());
        if (l == null) return;
        Bukkit.getScheduler().runTask(pl, () -> {
            for (R r : l) remove(w, r);
        });
    }
}
