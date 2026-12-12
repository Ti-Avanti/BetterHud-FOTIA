package kr.toxicity.hud.bootstrap.bukkit

import kr.toxicity.hud.BetterHudImpl
import kr.toxicity.hud.api.BetterHud
import kr.toxicity.hud.api.BetterHudAPI
import kr.toxicity.hud.api.BetterHudLogger
import kr.toxicity.hud.api.adapter.WorldWrapper
import kr.toxicity.hud.api.bukkit.BukkitBootstrap
import kr.toxicity.hud.api.bukkit.bedrock.BedrockAdapter
import kr.toxicity.hud.api.bukkit.event.HudPlayerJoinEvent
import kr.toxicity.hud.api.bukkit.event.HudPlayerQuitEvent
import kr.toxicity.hud.api.bukkit.event.PluginReloadStartEvent
import kr.toxicity.hud.api.bukkit.event.PluginReloadedEvent
import kr.toxicity.hud.api.bukkit.nms.NMS
import kr.toxicity.hud.api.manager.ConfigManager
import kr.toxicity.hud.api.placeholder.HudPlaceholder
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.scheduler.HudScheduler
import kr.toxicity.hud.api.version.MinecraftVersion
import kr.toxicity.hud.bedrock.FloodgateAdapter
import kr.toxicity.hud.bedrock.GeyserAdapter
import kr.toxicity.hud.bootstrap.bukkit.manager.CompatibilityManager
import kr.toxicity.hud.bootstrap.bukkit.manager.ModuleManager
import kr.toxicity.hud.bootstrap.bukkit.player.HudPlayerBukkit
import kr.toxicity.hud.bootstrap.bukkit.player.head.SkinsRestorerSkinProvider
import kr.toxicity.hud.bootstrap.bukkit.player.location.GPSLocationProvider
import kr.toxicity.hud.bootstrap.bukkit.util.bukkitPlayer
import kr.toxicity.hud.bootstrap.bukkit.util.call
import kr.toxicity.hud.bootstrap.bukkit.util.registerListener
import kr.toxicity.hud.manager.*
import kr.toxicity.hud.pack.PackUploader
import kr.toxicity.hud.placeholder.PlaceholderTask
import kr.toxicity.hud.player.head.HttpSkinProvider
import kr.toxicity.hud.player.head.MineToolsProvider
import kr.toxicity.hud.scheduler.BukkitScheduler
import kr.toxicity.hud.scheduler.PaperScheduler
import kr.toxicity.hud.util.*
import me.clip.placeholderapi.PlaceholderAPI
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.platform.bukkit.BukkitAudiences
import net.kyori.adventure.text.Component
import org.bstats.bukkit.Metrics
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.server.ServerLoadEvent
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.io.InputStream
import java.net.URLClassLoader
import java.util.function.Function

@Suppress("UNUSED")
class BukkitBootstrapImpl : BukkitBootstrap, JavaPlugin() {

    private val listener = object : Listener {}

    private val isFolia = runCatching {
        Class.forName("io.papermc.paper.threadedregions.RegionizedServer")
        true
    }.getOrDefault(false)
    private val isPaper = isFolia || runCatching {
        Class.forName("io.papermc.paper.configuration.PaperConfigurations")
        true
    }.getOrDefault(false)

    private val scheduler = if (isFolia) PaperScheduler(this) else BukkitScheduler(this)
    @Volatile private var updateTask = emptyList<PlaceholderTask>()
    private val shaderClock = BukkitShaderClock()
    private val minecraftVersion by lazy {
        Bukkit.getBukkitVersion()
            .substringBefore('-')
            .toMinecraftVersion()
    }

    private val log = object : BetterHudLogger {
        override fun info(vararg message: String) {
            val l = logger
            synchronized(l) {
                message.forEach {
                    l.info(it)
                }
            }
        }
        override fun warn(vararg message: String) {
            val l = logger
            synchronized(l) {
                message.forEach {
                    l.warning(it)
                }
            }
        }
    }

    private val core = BetterHudImpl(this).apply {
        BetterHudAPI.inst(this)
        addReloadStartTask {
            scheduler.asyncTask {
                PluginReloadStartEvent().call()
            }
        }
        addReloadEndTask {
            scheduler.asyncTask {
                PluginReloadedEvent(it).call()
            }
        }
        addReloadStartTask {
            HandlerList.unregisterAll(listener)
        }
        addReloadEndTask {
            if (it !is kr.toxicity.hud.api.plugin.ReloadState.Success) return@addReloadEndTask
            val nextTasks = ArrayList<PlaceholderTask>()
            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                DATA_FOLDER.subFolder("placeholders").forEachAllYaml(CONSOLE) { file, s, yamlObject ->
                    runCatching {
                        val variable = yamlObject["variable"]?.asString().ifNull { "variable not set." }
                        val placeholder = yamlObject["placeholder"]?.asString().ifNull { "placeholder not set." }
                        val update = yamlObject.getAsInt("update", 1).coerceAtLeast(1)
                        val async = yamlObject.getAsBoolean("async", false)
                        nextTasks.add(object : PlaceholderTask {
                            override val tick: Int = update
                            override val async: Boolean = async

                            override fun invoke(p1: HudPlayer) {
                                runCatching {
                                    p1.variableMap[variable] = PlaceholderAPI.setPlaceholders(p1.bukkitPlayer, placeholder)
                                }
                            }
                        })
                    }.getOrElse {
                        it.handle("Unable to read this placeholder task: $s in ${file.name}")
                    }
                }
            }
            updateTask = nextTasks.toList()
        }
    }

    fun update(player: HudPlayer) {
        val tasks = updateTask
        val stable = ConfigManagerImpl.papiFrameCache
        if (tasks.isEmpty() && stable.isEmpty()) return
        val tick = player.tick
        var sync = false
        for (job in tasks) {
            if (tick % job.tick != 0L) continue
            if (job.async) job(player) else sync = true
        }
        val hud = player as? HudPlayerBukkit ?: return
        if (!sync && stable.isEmpty()) return
        hud.schedulePlaceholders {
            if (tasks !== updateTask || stable !== ConfigManagerImpl.papiFrameCache || core.isOnReload) return@schedulePlaceholders
            if (stable.isNotEmpty() && server.pluginManager.isPluginEnabled("PlaceholderAPI")) {
                val next = stable.associateWith { key ->
                    runCatching { PlaceholderAPI.setPlaceholders(player.bukkitPlayer, "%$key%") }.getOrDefault("<error>")
                }
                hud.publishPlaceholders(next)
            }
            for (job in tasks) if (!job.async && tick % job.tick == 0L) job(player)
        }
    }

    fun onPlayer(player: Player, delay: Long = 1, action: () -> Unit) {
        if (scheduler is PaperScheduler) scheduler.forPlayer(player, delay, Runnable(action))
        else taskLater(delay, action)
    }

    private lateinit var nms: NMS

    private val bedrockAdapter by lazy {
        Bukkit.getPluginManager().run {
            if (isPluginEnabled("Geyser-Spigot")) {
                GeyserAdapter()
            } else if (isPluginEnabled("floodgate")) {
                FloodgateAdapter()
            } else BedrockAdapter { false }
        }
    }
    private val audiences by lazy {
        BukkitAudiences.create(this)
    }

    override fun isFolia(): Boolean = isFolia
    override fun volatileCode(): NMS = nms
    override fun bedrockAdapter(): BedrockAdapter = bedrockAdapter

    override fun isPaper(): Boolean = isPaper
    override fun scheduler(): HudScheduler = scheduler
    override fun jarFile(): File = file
    override fun core(): BetterHud = core
    override fun version(): String = description.version
    override fun shaderGameTime(player: HudPlayer): Long = shaderClock.time(player.uuid())

    var skipInitialReload = false

    override fun onLoad() {
        val pluginManager = Bukkit.getPluginManager()
        nms = when (minecraftVersion) {
            MinecraftVersion.V26_3 -> kr.toxicity.hud.nms.v26_R3.NMSImpl()
            MinecraftVersion.V26_2 -> kr.toxicity.hud.nms.v26_R2.NMSImpl()
            MinecraftVersion.V26_1, MinecraftVersion.V26_1_1, MinecraftVersion.V26_1_2 -> kr.toxicity.hud.nms.v26_R1.NMSImpl()
            MinecraftVersion.V1_21_11 -> kr.toxicity.hud.nms.v1_21_R7.NMSImpl()
            MinecraftVersion.V1_21_9, MinecraftVersion.V1_21_10 -> kr.toxicity.hud.nms.v1_21_R6.NMSImpl()
            MinecraftVersion.V1_21_6, MinecraftVersion.V1_21_7, MinecraftVersion.V1_21_8 -> kr.toxicity.hud.nms.v1_21_R5.NMSImpl()
            MinecraftVersion.V1_21_5 -> kr.toxicity.hud.nms.v1_21_R4.NMSImpl()
            MinecraftVersion.V1_21_4 -> kr.toxicity.hud.nms.v1_21_R3.NMSImpl()
            else -> {
                logger.warning("Unsupported minecraft version: $minecraftVersion")
                pluginManager.disablePlugin(this)
                return
            }
        }
        nms.registerCommand(CommandManager.module)
    }

    @Volatile private var latest = emptyList<Component>()

    override fun onEnable() {
        if (!::nms.isInitialized) {
            server.pluginManager.disablePlugin(this)
            return
        }
        nms.handleReloadCommand(CommandManager.module)
        if (!isFolia) shaderClock.start(this)
        val pluginManager = Bukkit.getPluginManager()
        audiences
        if (pluginManager.isPluginEnabled("GPS")) PlayerManagerImpl.addLocationProvider(GPSLocationProvider())
        pluginManager.registerEvents(object : Listener {
            @EventHandler(priority = EventPriority.HIGHEST)
            fun PlayerJoinEvent.join() {
                register(player)
            }
            @EventHandler
            fun PlayerQuitEvent.quit() {
                val player = player
                PlayerManagerImpl.removeHudPlayer(player.uniqueId)?.let {
                    it.cancel()
                    HudPlayerQuitEvent(it).call()
                    asyncTask {
                        it.save()
                    }
                }
            }
        }, this)
        if (Bukkit.getPluginManager().isPluginEnabled("SkinsRestorer")) {
            PlayerHeadManager.addSkinProvider(SkinsRestorerSkinProvider())
        }
        if (!Bukkit.getServer().onlineMode) {
            PlayerHeadManager.addSkinProvider(MineToolsProvider())
            PlayerHeadManager.addSkinProvider(HttpSkinProvider())
        }
        if (pluginManager.isPluginEnabled("PlaceholderAPI")) {
            PlaceholderManagerImpl.stringContainer.addPlaceholder("papi", HudPlaceholder.builder<String>()
                .requiredArgsLength(1)
                .function { args, _ ->
                    val key = args.joinToString(",")
                    val format = "%$key%"
                    Function { player ->
                        fun resolve() = runCatching {
                            PlaceholderAPI.setPlaceholders(player.bukkitPlayer, format)
                        }.getOrDefault("<error>")
                        if (key in ConfigManagerImpl.papiFrameCache)
                            kr.toxicity.hud.player.HudRenderFrame.placeholder(player, key) {
                                if (isFolia || !Bukkit.isPrimaryThread()) format else resolve()
                            }
                        else resolve()
                    }
                }
                .build())
        }
        BukkitIntegrations.start()
        Bukkit.getOnlinePlayers().forEach {
            register(it)
        }
        core.start()
        if (ConfigManagerImpl.versionCheck) asyncTask { latest = handleLatestVersion() }
        registerListener(object : Listener {
            @EventHandler
            fun ServerLoadEvent.load() {
                debug(ConfigManager.DebugLevel.MANAGER,"Initialized: $type")
                if (!skipInitialReload) {
                    core.reload()
                }
                log.info(
                    "Minecraft version: $minecraftVersion, NMS version: ${nms.version}",
                    "Platform: ${when {
                        isFolia -> "Folia"
                        isPaper -> "Paper"
                        else -> "Bukkit"
                    }}",
                    "Plugin enabled."
                )
            }
        })
    }

    override fun onDisable() {
        if (!::nms.isInitialized) return
        shaderClock.close()
        core.end()
        audiences.close()
        metrics?.shutdown()
        log.info("Plugin disabled.")
    }

    fun register(player: Player) {
        if (!player.isOnline) return
        if (ConfigManagerImpl.disableToBedrockPlayer && bedrockAdapter.isBedrockPlayer(player.uniqueId)) return
        val adaptedPlayer = if (isFolia) nms.getFoliaAdaptedPlayer(player) else player
        val audience = PlayerManagerImpl.addHudPlayer(adaptedPlayer.uniqueId) {
            val impl = HudPlayerBukkit(adaptedPlayer, if (player is Audience) player else audiences.player(player))
            asyncTask {
                DatabaseManagerImpl.currentDatabase.load(impl)
                task {
                    sendResourcePack(impl)
                    player.updateCommands()
                    HudPlayerJoinEvent(impl).call()
                }
            }
            impl
        }
        if (player.hasPermission(VERSION_CHECK_PERMISSION) && ConfigManagerImpl.versionCheck) latest.forEach(audience::info)
    }

    override fun resource(path: String): InputStream? = getResource(path)
    override fun logger(): BetterHudLogger = log
    override fun dataFolder(): File = dataFolder
    override fun console(): Audience = Bukkit.getConsoleSender().let {
        if (it is Audience) it else audiences.sender(it)
    }

    private var metrics: Metrics? = null
    override fun startMetrics() {
        if (metrics == null) metrics = Metrics(this, BetterHud.BSTATS_ID_BUKKIT)
    }

    override fun endMetrics() {
        metrics?.shutdown()
        metrics = null
    }

    override fun sendResourcePack(player: HudPlayer) {
        PackUploader.server?.let {
            (player.handle() as Player).setResourcePack(it.uuid, it.url, it.digest, null, false)
        }
    }
    override fun sendResourcePack() {
        PackUploader.server?.let {
            Bukkit.getOnlinePlayers().forEach { player ->
                player.setResourcePack(it.uuid, it.url, it.digest, null, false)
            }
        }
    }

    override fun minecraftVersion(): MinecraftVersion = minecraftVersion
    override fun mcmetaVersion(): Int = nms.version.metaVersion
    override fun mcmetaMinorVersion(): Int = nms.version.metaMinorVersion
    override fun triggerListener(): Listener = listener

    override fun world(name: String): WorldWrapper? {
        return Bukkit.getWorld(name)?.let {
            WorldWrapper(it.name)
        }
    }

    override fun worlds(): List<WorldWrapper> = Bukkit.getWorlds().map {
        WorldWrapper(it.name)
    }

    override fun classloader(): URLClassLoader {
        return javaClass.classLoader as URLClassLoader
    }
}
