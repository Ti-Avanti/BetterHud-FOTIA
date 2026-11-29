package gg.fotia.hudbench;

import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.placeholder.HudPlaceholder;
import kr.toxicity.hud.api.popup.PopupUpdater;
import kr.toxicity.hud.api.update.UpdateEvent;
import kr.toxicity.hud.api.update.UpdateReason;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.HashSet;
import java.util.function.Function;

/** Uses the real exported cooldown/airdrop layouts on the isolated QA server. */
final class SmoothHudProbe {
    private final Plugin plugin;
    private final List<PopupUpdater> active = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private BukkitTask task;
    private long tick;

    private static final class Row implements UpdateEvent {
        final UUID key = UUID.randomUUID();
        final long started = System.nanoTime();
        final boolean airdrop;
        final int ordinal;
        final boolean frozen;
        volatile int index;
        volatile String text = "";
        volatile double progress;
        Row(boolean airdrop, int ordinal, boolean frozen) {
            this.airdrop = airdrop; this.ordinal = ordinal; this.frozen = frozen; index = ordinal * 8;
            text = "12.3s"; progress = 0.5;
        }
        @Override public UpdateReason getType() { return UpdateReason.OTHER; }
        @Override public Object getKey() { return key; }
    }

    SmoothHudProbe(Plugin plugin) {
        this.plugin = plugin;
        number("fci_cd_index", row -> row.index);
        number("fbr_airdrop_position", row -> row.index);
        number("fci_cd_progress", row -> row.frozen ? row.progress : (System.nanoTime() - row.started) / 20_000_000_000.0);
        number("fbr_airdrop_progress", row -> row.progress);
        string("fci_cd_icon", row -> "fci_cd_icon_" + row.ordinal);
        string("fci_cd_text", row -> "<!i><#DDE5EF>" + row.text);
        string("fbr_airdrop_title", row -> "<!i><#FFE0A0>空投 " + (row.ordinal + 1));
        string("fbr_airdrop_detail", row -> "<!i><#C4CDD8>" + row.text);
        string("fbr_airdrop_number", row -> Integer.toString(row.ordinal + 1));
        string("fbr_airdrop_icon", row -> "descending");
        string("fbr_airdrop_nearest", row -> row.ordinal == 0 ? "1" : "0");
    }

    private static Row row(UpdateEvent event) { return event.source() instanceof Row row ? row : null; }
    private void number(String name, Function<Row, Number> value) {
        BetterHudAPI.inst().getPlaceholderManager().getNumberContainer().addPlaceholder(name,
            HudPlaceholder.of((args, event) -> player -> row(event) == null ? 0 : value.apply(row(event))));
    }
    private void string(String name, Function<Row, String> value) {
        BetterHudAPI.inst().getPlaceholderManager().getStringContainer().addPlaceholder(name,
            HudPlaceholder.of((args, event) -> player -> row(event) == null ? "0" : value.apply(row(event))));
    }

    boolean command(Player player, String mode) {
        stop();
        if (mode.equals("stop")) return true;
        var hud = BetterHudAPI.inst().getPlayerManager().getHudPlayer(player.getUniqueId());
        if (hud == null) return false;
        for (boolean airdrop : new boolean[]{false, true}) {
            for (int i = 0; i < 3; i++) {
                var row = new Row(airdrop, i, List.of("freeze", "zero", "full").contains(mode));
                if (mode.equals("zero")) row.progress = 0;
                if (mode.equals("full")) row.progress = 1;
                rows.add(row);
                var popup = BetterHudAPI.inst().getPopupManager().getPopup(airdrop ? "fotia_airdrop_rows" : "fotiacustomitems_cooldowns");
                var updater = popup.show(row, hud);
                if (updater != null) { updater.setIndex(row.index); active.add(updater); }
            }
        }
        tick = 0;
        var components = new HashSet<Integer>();
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tick++;
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                if (!row.frozen && (!row.airdrop || tick % 4 == 0)) {
                    double elapsed = (System.nanoTime() - row.started) / 1_000_000_000.0;
                    row.progress = Math.min(1, elapsed / 20);
                    row.text = String.format(Locale.ROOT, "%.1fs", Math.max(0, 20 - elapsed));
                }
                if (mode.equals("reorder") && tick >= 80 && tick < 88) {
                    double t = (tick - 80) / 7.0;
                    int destination = 2 - row.ordinal;
                    row.index = (int)Math.round((row.ordinal + (destination - row.ordinal) * t * t * (3 - 2 * t)) * 8);
                    active.get(i).setIndex(row.index);
                }
            }
            if (mode.equals("freeze") && tick >= 3 && tick <= 12) components.add(hud.getHudComponent().component().build().hashCode());
            if (mode.equals("freeze") && tick == 12) plugin.getLogger().info("SMOOTH_PROBE entry ticks=12 distinctComponents=" + components.size());
            if (tick == 380) {
                active.forEach(PopupUpdater::remove);
                active.clear();
                for (var row : rows) {
                    var exit = BetterHudAPI.inst().getPopupManager().getPopup(row.airdrop ? "fotia_airdrop_rows_exit" : "fotiacustomitems_cooldowns_exit").show(row, hud);
                    if (exit != null) { exit.setIndex(row.index); active.add(exit); }
                }
            }
            if (tick >= 390) stop();
        }, 1, 1);
        return true;
    }

    void stop() {
        if (task != null) { task.cancel(); task = null; }
        active.forEach(PopupUpdater::remove);
        active.clear();
        rows.clear();
    }
}
