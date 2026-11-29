package kr.toxicity.hud.bootstrap.bukkit;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Publishes main-thread world time without accessing Bukkit from the HUD worker. */
public final class BukkitShaderClock implements AutoCloseable {
    private record Snapshot(long capturedAt, Map<UUID, Long> times) {}
    private volatile Snapshot snapshot = new Snapshot(0, Map.of());
    private BukkitTask task;

    public void start(Plugin plugin) {
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            var worlds = new HashMap<UUID, Long>();
            var players = new HashMap<UUID, Long>();
            for (var player : Bukkit.getOnlinePlayers()) {
                var world = player.getWorld();
                players.put(player.getUniqueId(), worlds.computeIfAbsent(world.getUID(), ignored -> world.getGameTime()));
            }
            snapshot = new Snapshot(System.nanoTime(), Map.copyOf(players));
        }, 1, 1);
    }

    public long time(UUID player) {
        var current = snapshot;
        if (System.nanoTime() - current.capturedAt() > 250_000_000L) return -1;
        return current.times().getOrDefault(player, -1L);
    }

    @Override
    public void close() {
        if (task != null) task.cancel();
        snapshot = new Snapshot(0, Map.of());
    }
}
