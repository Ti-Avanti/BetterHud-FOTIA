import java.util.jar.JarFile
import xyz.jpenilla.resourcefactory.bukkit.Permission

plugins {
    alias(libs.plugins.conventions.bootstrap)
    alias(libs.plugins.conventions.bukkit)
    alias(libs.plugins.resourcefactory.bukkit)
    alias(libs.plugins.shadow)
}

// 可复用已验证 JAR 中的旧版本适配器；新版本、核心与优化代码仍从源码构建。
val compatibilityBaseJar = providers.gradleProperty("compatibility-base-jar").orNull?.let { rootProject.file(it) }
val fotiaBukkitVersion = "${project.version}-fotia-smooth.6"
val previousAdapters = listOf("v1_21_R3", "v1_21_R4", "v1_21_R5",
    "v1_21_R6", "v1_21_R7", "v26_R1", "v26_R2")

if (compatibilityBaseJar != null) {
    JarFile(compatibilityBaseJar).use { base ->
        previousAdapters.forEach { adapter ->
            require(base.getJarEntry("kr/toxicity/hud/nms/$adapter/NMSImpl.class") != null) {
                "Compatibility base is missing $adapter"
            }
        }
        require(base.manifest.mainAttributes.getValue("Version").startsWith("2.1.0")) {
            "Compatibility base must use the 2.1.0 API"
        }
    }
}

val compileCompatibilityBase = tasks.register<Jar>("compileCompatibilityBase") {
    enabled = compatibilityBaseJar != null
    archiveFileName = "previous-adapters.jar"
    destinationDirectory = layout.buildDirectory.dir("compatibility")
    if (compatibilityBaseJar != null) {
        from(zipTree(compatibilityBaseJar)) {
            previousAdapters.forEach { include("kr/toxicity/hud/nms/$it/**") }
            include("kr/toxicity/hud/bootstrap/bukkit/**", "kr/toxicity/hud/bedrock/**")
            exclude("kr/toxicity/hud/bootstrap/bukkit/BukkitBootstrapImpl*.class",
                "kr/toxicity/hud/bootstrap/bukkit/BukkitShaderClock*.class",
                "kr/toxicity/hud/bootstrap/bukkit/player/HudPlayerBukkit*.class",
                "kr/toxicity/hud/bootstrap/bukkit/util/BukkitsKt*.class",
                "kr/toxicity/hud/bootstrap/bukkit/util/EventsKt*.class",
                "kr/toxicity/hud/bootstrap/bukkit/util/EntitiesKt*.class",
                "kr/toxicity/hud/bootstrap/bukkit/util/PlayersKt*.class")
        }
    }
}

dependencies {
    shade(project(":api:bukkit-api")) { isTransitive = false }

    if (compatibilityBaseJar == null) {
        shade(project(":bedrock:geyser")) { isTransitive = false }
        shade(project(":bedrock:floodgate")) { isTransitive = false }
    }

    shade(project(":scheduler:standard")) { isTransitive = false }
    shade(project(":scheduler:paper")) { isTransitive = false }

    if (compatibilityBaseJar != null) {
        compileOnly(files(compileCompatibilityBase.flatMap { it.archiveFile }))
    } else {
        shade(project(":nms:v1_21_R3", configuration = "reobf")) { isTransitive = false }
        shade(project(":nms:v1_21_R4", configuration = "reobf")) { isTransitive = false }
        shade(project(":nms:v1_21_R5", configuration = "reobf")) { isTransitive = false }
        shade(project(":nms:v1_21_R6", configuration = "reobf")) { isTransitive = false }
        shade(project(":nms:v1_21_R7", configuration = "reobf")) { isTransitive = false }
        shade(project(":nms:v26_R1")) { isTransitive = false }
        shade(project(":nms:v26_R2")) { isTransitive = false }
    }
    shade(project(":nms:v26_R3")) { isTransitive = false }

    shade(libs.bstats.bukkit)
    shade(libs.kotlinStdlib)

    compileOnly(libs.adventure.platform.bukkit) { isTransitive = false }
    compileOnly("io.github.toxicity188:adventure-platform-api:5.2.0") { isTransitive = false }
    compileOnly("me.clip:placeholderapi:2.12.3") { isTransitive = false }
    compileOnly(shade(fileTree("shaded"))!!)

    if (compatibilityBaseJar == null) {
    compileOnly("io.lumine:Mythic-Dist:5.13.0")
    compileOnly("io.lumine:MythicLib-dist:1.7.1-SNAPSHOT")
    compileOnly("net.Indyuce:MMOCore-API:1.13.1-SNAPSHOT")
    compileOnly("net.Indyuce:MMOItems-API:6.10.1-SNAPSHOT")
    compileOnly("com.sk89q.worldedit:worldedit-bukkit:7.4.5") {
        exclude("com.google.guava")
        exclude("com.google.code.gson")
        exclude("it.unimi.dsi")
        exclude("org.apache.logging.log4j")
    }
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.19") {
        exclude("com.google.guava")
        exclude("com.google.code.gson")
        exclude("it.unimi.dsi")
        exclude("org.apache.logging.log4j")
    }
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1")
    compileOnly("com.github.SkriptLang:Skript:2.16.2")
    compileOnly("net.skinsrestorer:skinsrestorer-api:15.12.6")
    compileOnly("com.alessiodp.parties:parties-bukkit:3.2.18")
    compileOnly("net.momirealms:craft-engine-core:26.9.1")
    compileOnly("net.momirealms:craft-engine-bukkit:26.9.1")
    compileOnly("com.nexomc:nexo:1.29.0")
    }
}

if (compatibilityBaseJar != null) {
    // 原样保留未修改的可选集成；仅重编译启动入口和它调用的工具函数。
    kotlin.sourceSets.getByName("main").kotlin.include(
        "**/player/HudPlayerBukkit.kt", "**/BukkitBootstrapImpl.kt", "**/util/Bukkits.kt", "**/util/Events.kt",
        "**/util/Entities.kt", "**/util/Players.kt")
}

bukkitPluginYaml {
    main = "$group.bootstrap.bukkit.BukkitBootstrapImpl"
    version = fotiaBukkitVersion
    name = rootProject.name
    apiVersion = "1.19"
    author = "toxicity"
    description = "A multiplatform server-side implementation of HUD in Minecraft."
    foliaSupported = true
    website = "https://www.spigotmc.org/resources/115559"
    softDepend = listOf(
        "MythicLib",
        "MythicMobs",
        "MMOCore",
        "MMOItems",
        "PlaceholderAPI",
        "WorldGuard",
        "Vault",
        "floodgate",
        "Geyser-Spigot",
        "Skript",
        "SkBee",
        "skript-placeholders",
        "skript-reflect",
        "SkinsRestorer",
        "Parties",
        "GPS",
        "BetterModel",
        "CraftEngine",
        "Nexo"
    )
    permissions {
        create("betterhud.help") {
            description = "Accesses to help command."
            default = Permission.Default.OP
        }
        create("betterhud.reload") {
            description = "Accesses to reload command."
            default = Permission.Default.OP
        }
        create("betterhud.parse") {
            description = "Accesses to parse command."
            default = Permission.Default.OP
        }
        create("betterhud.hud") {
            description = "Accesses to hud command."
            default = Permission.Default.OP
            children = mapOf(
                "betterhud.hud.add" to true,
                "betterhud.hud.remove" to true
            )
        }
        create("betterhud.compass") {
            description = "Accesses to compass command."
            default = Permission.Default.OP
            children = mapOf(
                "betterhud.compass.add" to true,
                "betterhud.compass.remove" to true
            )
        }
        create("betterhud.turn") {
            description = "Accesses to turn command."
            default = Permission.Default.OP
            children = mapOf(
                "betterhud.turn.on" to true,
                "betterhud.turn.off" to true,
                "betterhud.turn.on.admin" to true,
                "betterhud.turn.off.admin" to true
            )
        }
        create("betterhud.pointer") {
            description = "Accesses to pointer command."
            default = Permission.Default.OP
            children = mapOf(
                "betterhud.pointer.set" to true,
                "betterhud.pointer.clear" to true,
                "betterhud.pointer.remove" to true
            )
        }
        create("betterhud.popup") {
            description = "Accesses to popup command."
            default = Permission.Default.OP
            children = mapOf(
                "betterhud.popup.add" to true,
                "betterhud.popup.remove" to true,
                "betterhud.popup.show" to true,
                "betterhud.popup.hide" to true
            )
        }
    }
}

val shade = configurations.getByName("shade")
val targetAttribute = manifestAttribute + mapOf("paperweight-mappings-namespace" to "spigot",
    "Version" to fotiaBukkitVersion)
val groupString = group.toString()

tasks {
    jar {
        finalizedBy(shadowJar)
    }
    shadowJar {
        configurations = listOf(shade)
        if (compatibilityBaseJar != null) {
            inputs.file(compatibilityBaseJar)
            from(zipTree(compatibilityBaseJar)) {
                previousAdapters.forEach { include("kr/toxicity/hud/nms/$it/**") }
                include("kr/toxicity/hud/bootstrap/bukkit/**", "kr/toxicity/hud/bedrock/**")
                exclude("kr/toxicity/hud/bootstrap/bukkit/BukkitBootstrapImpl*.class",
                    "kr/toxicity/hud/bootstrap/bukkit/BukkitShaderClock*.class",
                "kr/toxicity/hud/bootstrap/bukkit/player/HudPlayerBukkit*.class",
                    "kr/toxicity/hud/bootstrap/bukkit/util/BukkitsKt*.class",
                    "kr/toxicity/hud/bootstrap/bukkit/util/EventsKt*.class",
                "kr/toxicity/hud/bootstrap/bukkit/util/EntitiesKt*.class",
                "kr/toxicity/hud/bootstrap/bukkit/util/PlayersKt*.class")
            }

        }
        archiveBaseName = "${rootProject.name}-bukkit"
        archiveClassifier = ""
        archiveVersion = fotiaBukkitVersion
        destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
        manifest {
            attributes(targetAttribute)
        }
        dependencies {
            exclude(dependency("org.jetbrains:annotations:13.0"))
        }
        fun prefix(pattern: String) {
            relocate(pattern, "$groupString.shaded.$pattern")
        }
        prefix("kotlin")
        prefix("kr.toxicity.command.impl")
        prefix("org.bstats")
        prefix("me.lucko.jarrelocator")
    }
}


modrinth {
    uploadFile.set(tasks.shadowJar)
    versionName = "BetterHud ${project.version} for Bukkit"
    gameVersions = SUPPORTED_MINECRAFT_VERSION
    loaders = listOf("bukkit", "spigot", "paper", "folia", "purpur")
}
