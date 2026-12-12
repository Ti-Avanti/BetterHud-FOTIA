package kr.toxicity.hud.bootstrap.bukkit.player

import kr.toxicity.hud.api.adapter.LocationWrapper
import kr.toxicity.hud.api.adapter.WorldWrapper
import kr.toxicity.hud.bootstrap.bukkit.BukkitBootstrapImpl
import kr.toxicity.hud.player.HudPlayerImpl
import kr.toxicity.hud.util.BOOTSTRAP
import kr.toxicity.hud.manager.PlayerManagerImpl
import net.kyori.adventure.audience.Audience
import org.bukkit.Bukkit
import org.bukkit.boss.BossBar
import org.bukkit.entity.Player
import java.util.*

class HudPlayerBukkit(
    private val player: Player,
    private val audience: Audience
) : HudPlayerImpl() {
    override fun uuid(): UUID = player.uniqueId
    override fun name(): String = player.name
    override fun handle(): Any = player
    override fun audience(): Audience = audience
    override fun world(): WorldWrapper = WorldWrapper(
        player.world.name
    )

    override fun locale(): Locale = player.locale.let {
        val split = it.split('_')
        if (split.size == 1) Locale.of(split[0].lowercase()) else Locale.of(split[0].lowercase(), split[1].uppercase())
    }

    override fun location(): LocationWrapper {

        val loc = player.location
        return LocationWrapper(
            world(),
            loc.x,
            loc.y,
            loc.z,
            loc.pitch,
            loc.yaw
        )
    }

    override fun updatePlaceholder() {
        (BOOTSTRAP as BukkitBootstrapImpl).update(this)
    }

    private val bootstrap get() = BOOTSTRAP as BukkitBootstrapImpl
    private fun connected() = player.isOnline && PlayerManagerImpl.getHudPlayer(player.uniqueId) === this

    fun schedulePlaceholders(action: () -> Unit) {
        bootstrap.onPlayer(player) { if (connected()) action() }
    }

    override fun reload() {
        bootstrap.onPlayer(player) {
            if (connected()) initBossBar { super.reload() }
        }
    }

    init {
        initBossBar { inject() }
    }

    private fun initBossBar(action: () -> Unit) {
        val bars = ArrayList<BossBar>()
        for (bossBar in Bukkit.getBossBars()) {
            if (bossBar.players.any { it.uniqueId == player.uniqueId }) {
                bossBar.removePlayer(player)
                bars += bossBar
            }
        }
        try {
            action()
        } finally {
            if (bars.isNotEmpty()) bootstrap.onPlayer(player, 20) {
                if (connected()) bars.forEach { it.addPlayer(player) }
            }
        }
    }

    override fun hasPermission(perm: String): Boolean = player.hasPermission(perm)
}