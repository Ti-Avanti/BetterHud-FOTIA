package kr.toxicity.hud.bootstrap.bukkit;

import kr.toxicity.hud.bootstrap.bukkit.manager.CompatibilityManager;
import kr.toxicity.hud.bootstrap.bukkit.manager.ModuleManager;

/** 同时支持源码构建与复用已验证的集成类；调用不依赖 Kotlin 元数据或反射。 */
final class BukkitIntegrations {
    private BukkitIntegrations() {}
    static void start() {
        ModuleManager.INSTANCE.start();
        CompatibilityManager.INSTANCE.start();
    }
}
