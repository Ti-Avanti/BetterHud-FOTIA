package gg.fotia.hudbench;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import java.util.Map;
import java.util.function.Supplier;

/** 测试服的显示数据适配器，不写入任何真实玩家资料。 */
final class BenchPlaceholders extends PlaceholderExpansion {
    private final String id;
    private final Supplier<String> locale;
    private final Supplier<String> scene;
    private static final Map<String, String> SAMPLES = Map.ofEntries(
        Map.entry("en_US", "English"), Map.entry("de_DE", "Deutsch"), Map.entry("fr_FR", "Français"),
        Map.entry("it_IT", "Italiano"), Map.entry("es_ES", "Español"), Map.entry("pt_BR", "Português"),
        Map.entry("pt_PT", "Português"), Map.entry("zh_CN", "简体中文"), Map.entry("zh_TW", "繁體中文"),
        Map.entry("ko_KR", "한국어"), Map.entry("ja_JP", "日本語"));
    BenchPlaceholders(String id, Supplier<String> locale, Supplier<String> scene) { this.id=id; this.locale=locale; this.scene=scene; }
    @Override public String getIdentifier() { return id; }
    @Override public String getAuthor() { return "Fotia benchmark"; }
    @Override public String getVersion() { return "1.0.0"; }
    @Override public boolean persist() { return true; }
    @Override public String onRequest(OfflinePlayer player, String params) {
        if (id.equals("basictool") && params.equals("locale")) return locale.get();
        if (id.equals("server") && params.equals("name")) return scene.get();
        if (id.equals("player") && params.equals("name")) return player == null ? "ShoutProbe" : player.getName();
        if (id.equals("fotiatranslator")) return SAMPLES.getOrDefault(locale.get(), "English");
        if (params.contains("time") || params.contains("timer")) return "12:34";
        if (params.equals("capacity")) return "72";
        if (params.equals("current")) return "8";
        if (params.equals("mode")) return "SOLO";
        if (params.equals("phase")) return "WAITING";
        if (params.contains("name") || params.contains("opponent") || params.equals("player_a") || params.equals("player_b")) return "ShoutProbe";
        return "3";
    }
}
