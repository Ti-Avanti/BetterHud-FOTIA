package gg.fotia.hudbench;

import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 仅用于隔离测试服：记录客户端真实资源包状态，HTTP 只监听本机。 */
public final class PackLoadProbe extends JavaPlugin implements Listener {
    private record Pack(byte[] bytes, byte[] hash) {}
    private final Map<String, Pack> packs = new ConcurrentHashMap<>();
    private final List<String> events = new CopyOnWriteArrayList<>();
    private HttpServer http;
    private ExecutorService executor;
    private String active;
    private int port;
    private volatile String locale = "en_US";
    private volatile String scene = "battleRoyale_lobby";
    private SmoothHudProbe smooth;

    @Override public void onEnable() {
        try {
            port = getConfig().getInt("http-port", 38889);
            active = getConfig().getString("auto-pack", "baseline");
            var folder = getDataFolder().toPath().resolve("packs");
            Files.createDirectories(folder);
            try (var stream = Files.list(folder)) {
                for (var path : stream.filter(p -> p.toString().endsWith(".zip")).toList()) {
                    var name = path.getFileName().toString().replaceFirst("\\.zip$", "");
                    var bytes = Files.readAllBytes(path);
                    packs.put(name, new Pack(bytes, MessageDigest.getInstance("SHA-1").digest(bytes)));
                }
            }
            http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
            executor = Executors.newVirtualThreadPerTaskExecutor();
            http.setExecutor(executor);
            http.createContext("/", exchange -> {
                var path = exchange.getRequestURI().getPath();
                byte[] body; int code = 200;
                if (path.equals("/status")) {
                    body = ("{\"events\":[" + String.join(",", events) + "]}").getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                } else {
                    var name = path.substring(1).replaceFirst("\\.zip$", "");
                    var pack = packs.get(name);
                    body = pack == null ? null : pack.bytes();
                    if (body == null) { body = new byte[0]; code = 404; }
                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                }
                exchange.sendResponseHeaders(code, body.length);
                try (var out = exchange.getResponseBody()) { out.write(body); }
            });
            http.start();
            Bukkit.getPluginManager().registerEvents(this, this);
            if (getConfig().getBoolean("smooth-animation-probe", false)) smooth = new SmoothHudProbe(this);
            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                for (var id : List.of("basictool", "server", "player", "br", "frost", "snowbyte", "fotiatranslator", "fotiaprofessions"))
                    new BenchPlaceholders(id, () -> locale, () -> scene).register();
            }
            getCommand("packbench").setExecutor((sender, command, label, args) -> {
                if (args.length == 2 && args[0].equals("animation") && sender instanceof Player player && smooth != null)
                    return smooth.command(player, args[1]);
                if (args.length == 1 && args[0].equals("refresh") && Bukkit.getOnlinePlayers().isEmpty()) {
                    Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                        try (var files = Files.list(folder)) {
                            for (var path : files.filter(p -> p.toString().endsWith(".zip")).toList()) {
                                var bytes = Files.readAllBytes(path);
                                packs.put(path.getFileName().toString().replaceFirst("\\.zip$", ""),
                                    new Pack(bytes, MessageDigest.getInstance("SHA-1").digest(bytes)));
                            }
                            getLogger().info("PACKBENCH refreshed packs");
                        } catch (Exception failure) { getLogger().severe(failure.toString()); }
                    });
                    return true;
                }
                if (args.length == 2 && args[0].equals("locale")) { locale = args[1]; sender.sendMessage(locale); return true; }
                if (args.length == 2 && args[0].equals("scene")) { scene = args[1]; sender.sendMessage(scene); return true; }
                if (args.length >= 2 && args[0].equals("shout")) {
                    var message = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)).replace("\\n", "\n");
                    for (var player : Bukkit.getOnlinePlayers()) {
                        var hudPlayer = kr.toxicity.hud.api.BetterHudAPI.inst().getPlayerManager().getHudPlayer(player.getUniqueId());
                        if (hudPlayer != null) {
                            var popup = kr.toxicity.hud.api.BetterHudAPI.inst().getPopupManager().getPopup("fotiachat_shout");
                            var event = new kr.toxicity.hud.api.bukkit.event.CustomPopupEvent(player, "fotiachat_shout");
                            event.getVariables().put("fotiachat_lines", message);
                            popup.hide(hudPlayer);
                            Bukkit.getScheduler().runTaskLater(this, () -> popup.show(
                                new kr.toxicity.hud.api.bukkit.update.BukkitEventUpdateEvent(event, UUID.randomUUID()), hudPlayer), 2);
                        }
                    }
                    return true;
                }
                if (args.length == 1 && packs.containsKey(args[0])) {
                    active = args[0];
                    for (var player : Bukkit.getOnlinePlayers()) send(player);
                }
                return true;
            });
        } catch (Exception failure) { throw new IllegalStateException(failure); }
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> send(event.getPlayer()), 20);
    }

    private void send(Player player) {
        var pack = packs.get(active);
        if (pack == null || !player.isOnline()) return;
        var hash = pack.hash();
        var id = UUID.nameUUIDFromBytes(hash);
        record(player.getName(), "PUSH", id);
        player.setResourcePack(id, "http://127.0.0.1:" + port + "/" + active + ".zip", hash, (String) null, true);
    }

    @EventHandler public void onStatus(PlayerResourcePackStatusEvent event) {
        record(event.getPlayer().getName(), event.getStatus().name(), event.getID());
    }

    private void record(String player, String status, UUID id) {
        var json = "{\"player\":\"" + player + "\",\"pack\":\"" + active + "\",\"id\":\"" + id
                + "\",\"status\":\"" + status + "\",\"time\":" + System.currentTimeMillis() + "}";
        events.add(json);
        getLogger().info("PACKBENCH " + json);
    }

    @Override public void onDisable() {
        if (smooth != null) smooth.stop();
        if (http != null) http.stop(0);
        if (executor != null) executor.close();
    }
}
