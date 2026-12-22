package me.cairoxxx.cxemoji;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class CxEmoji extends JavaPlugin implements Listener {
    private static final UUID ID = UUID.nameUUIDFromBytes("cxEmoji".getBytes());
    private static final Key KEY = Key.key("cxemoji", "web");

    private volatile Map<String, String> map = Map.of();
    private volatile byte[] pack;
    private byte[] hash;
    private Pattern tag;
    private final Map<String, String> flags = new HashMap<>();
    private Class<?> holder;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var dir = new File(getDataFolder(), "emoji");
        if (!dir.exists()) {
            saveResource("emoji/hahaha.png", false);
            saveResource("emoji/smile.png", false);
        }
        try {
            build();
            hook();
        } catch (Exception e) {
            getLogger().severe(e.toString());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        if (holder == null) return;
        try {
            holder.getMethod("removeListener", Key.class).invoke(null, KEY);
        } catch (Exception ignored) {
        }
    }

    private void hook() throws Exception {
        holder = Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder");
        var type = Class.forName("io.papermc.paper.network.ChannelInitializeListener");
        var listener = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, m, args) -> switch (m.getName()) {
            case "afterInitChannel" -> {
                ((Channel) args[0]).pipeline().addFirst("cxemoji", new Web());
                yield null;
            }
            case "equals" -> self == args[0];
            case "hashCode" -> System.identityHashCode(self);
            default -> "cxEmoji";
        });
        holder.getMethod("addListener", Key.class, type).invoke(null, KEY, listener);
    }

    private class Web extends ChannelInboundHandlerAdapter {
        private boolean done;

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            var buf = (ByteBuf) msg;
            if (done) {
                buf.release();
                return;
            }
            if (buf.readableBytes() < 4 || buf.getInt(buf.readerIndex()) != 0x47455420) {
                ctx.pipeline().remove(this);
                ctx.fireChannelRead(msg);
                return;
            }
            done = true;
            buf.release();
            var data = pack;
            var head = "HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Length: " + data.length
                    + "\r\nConnection: close\r\n\r\n";
            ctx.writeAndFlush(Unpooled.wrappedBuffer(text(head), data)).addListener(ChannelFutureListener.CLOSE);
        }
    }

    private void build() throws Exception {
        var files = new File(getDataFolder(), "emoji").listFiles();
        if (files == null) files = new File[0];
        Arrays.sort(files);

        var next = new LinkedHashMap<String, String>();
        var list = new ArrayList<String>();
        var bytes = new ByteArrayOutputStream();

        var rows = new String(getResource("atlas.txt").readAllBytes(), StandardCharsets.UTF_8).split("\n");
        var chars = new ArrayList<String>();
        var pairs = new String(getResource("flags.txt").readAllBytes(), StandardCharsets.UTF_8).split("\n");
        for (int i = 0; i < pairs.length; i++) flags.put(pairs[i], String.valueOf((char) (0xE800 + i)));
        var codes = new StringBuilder();
        for (var row : rows) {
            var line = new StringBuilder();
            row.codePoints().forEach(cp -> {
                for (char u : Character.toChars(cp)) line.append(String.format("\\u%04x", (int) u));
                if (cp != 0) codes.append(String.format("\\x{%x}", cp));
            });
            chars.add("\"" + line + "\"");
        }
        list.add("{\"type\":\"bitmap\",\"file\":\"cxemoji:font/atlas.png\",\"height\":9,\"ascent\":8,\"chars\":["
                + String.join(",", chars) + "]}");

        try (var zip = new ZipOutputStream(bytes)) {
            add(zip, "assets/cxemoji/textures/font/atlas.png", getResource("atlas.png").readAllBytes());
            char c = '\uE000';
            for (var f : files) {
                var name = f.getName().toLowerCase(Locale.ROOT);
                if (!name.matches("[a-z0-9_]+\\.png") || name.equals("atlas.png")) continue;
                var img = ImageIO.read(f);
                if (img == null) continue;

                var icon = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
                var g = icon.createGraphics();
                g.drawImage(img, 0, 0, 64, 64, null);
                g.dispose();

                var png = new ByteArrayOutputStream();
                ImageIO.write(icon, "png", png);
                add(zip, "assets/cxemoji/textures/font/" + name, png.toByteArray());

                list.add("{\"type\":\"bitmap\",\"file\":\"cxemoji:font/" + name
                        + "\",\"height\":9,\"ascent\":8,\"chars\":[\"" + c + "\"]}");
                next.put(name.substring(0, name.length() - 4), String.valueOf(c++));
            }
            add(zip, "assets/minecraft/font/default.json", text("{\"providers\":[" + String.join(",", list) + "]}"));
            add(zip, "pack.mcmeta", text("{\"pack\":{\"description\":\"cxEmoji\",\"pack_format\":46,"
                    + "\"supported_formats\":[46,999],\"min_format\":46,\"max_format\":999}}"));
        }

        pack = bytes.toByteArray();
        java.nio.file.Files.write(new File(getDataFolder(), "pack.zip").toPath(), pack);
        hash = MessageDigest.getInstance("SHA-1").digest(pack);
        map = next;
        tag = Pattern.compile(":([A-Za-z0-9_]+):|[\\x{1f1e6}-\\x{1f1ff}]{2}|[\\x{fe0f}\\x{1f3fb}-\\x{1f3ff}]|[" + codes + "]");
    }

    private byte[] text(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private void add(ZipOutputStream zip, String path, byte[] data) throws IOException {
        var e = new ZipEntry(path);
        e.setTime(0);
        zip.putNextEntry(e);
        zip.write(data);
        zip.closeEntry();
    }

    private void send(Player p) {
        var url = getConfig().getString("url", "");
        if (url.isEmpty()) {
            var host = p.getVirtualHost();
            if (host == null) return;
            var ip = host.getHostString().split("\0")[0].replaceAll("\\.$", "");
            url = "http://" + ip + ":" + host.getPort() + "/pack.zip?h=" + HexFormat.of().formatHex(hash);
        }
        getLogger().info(p.getName() + " " + url);
        p.addResourcePack(ID, url, hash, "cxEmoji", getConfig().getBoolean("force"));
    }

    @EventHandler
    public void onPack(PlayerResourcePackStatusEvent e) {
        if (!ID.equals(e.getID())) return;
        var msg = e.getPlayer().getName() + " pack: " + e.getStatus();
        getLogger().info(msg);
        e.getPlayer().sendMessage("§7" + msg);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        send(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        var cfg = TextReplacementConfig.builder()
                .match(tag)
                .replacement((m, b) -> {
                    var name = m.group(1);
                    if (name != null) {
                        var ch = map.get(name.toLowerCase(Locale.ROOT));
                        return ch == null ? b : Component.text(ch, NamedTextColor.WHITE);
                    }
                    int cp = m.group().codePointAt(0);
                    if (cp >= 0x1F1E6 && cp <= 0x1F1FF) {
                        var flag = flags.get(m.group());
                        return flag == null ? b : Component.text(flag, NamedTextColor.WHITE);
                    }
                    if (cp == 0xFE0F || (cp >= 0x1F3FB && cp <= 0x1F3FF)) return Component.empty();
                    return Component.text(m.group(), NamedTextColor.WHITE);
                })
                .build();
        e.message(e.message().replaceText(cfg));
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload") && s.hasPermission("cxemoji.reload")) {
            reloadConfig();
            try {
                build();
            } catch (Exception e) {
                s.sendMessage("§cError: " + e.getMessage());
                return true;
            }
            getServer().getOnlinePlayers().forEach(this::send);
            s.sendMessage("§aReloaded " + map.size() + " emojis");
            return true;
        }
        map.forEach((name, ch) -> s.sendMessage("§f" + ch + " §7:" + name + ":"));
        return true;
    }
}
