
plugins {
    alias(libs.plugins.conventions.standard)
    alias(libs.plugins.shadow)
}

dependencies {
    implementation(project(":api"))
    compileOnly(libs.bundles.adventure)
    compileOnly(libs.bundles.library)

    testImplementation(libs.bundles.library)
    testImplementation(libs.adventure.api)

    compileOnly("me.lucko:jar-relocator:1.7")
}

// 完整打包全部已有版本适配器和新增兼容代码，避免补丁 JAR 漏掉版本分支与着色器。
tasks.register("optimizedBukkitJar") {
    group = "build"
    description = "Builds the complete Fotia memory-optimized multi-version Bukkit plugin."
    dependsOn(":bootstrap:bukkit:shadowJar")
}
