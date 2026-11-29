package kr.toxicity.hud.nms.v26_R3.entity

import kr.toxicity.hud.api.BetterHudAPI
import net.minecraft.world.entity.Entity
import org.bukkit.craftbukkit.entity.CraftEntity

val IS_PAPER by lazy {
    BetterHudAPI.inst().bootstrap().isPaper
}

val CraftEntity.unsafeHandle: Entity
    get() = if (IS_PAPER) handleRaw else handle