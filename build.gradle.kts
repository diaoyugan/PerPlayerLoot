plugins {
    id("java-library")
    alias(libs.plugins.run.paper)
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

val legacy by sourceSets.creating
val modern by sourceSets.creating

dependencies {
    compileOnly(libs.paper.api)
    compileOnly(libs.protocollib)

    for (adapter in listOf(legacy, modern)) {
        add(adapter.compileOnlyConfigurationName, sourceSets.main.get().output)
        testRuntimeOnly(adapter.output)
    }
    add(legacy.compileOnlyConfigurationName, libs.paper.api)
    add(modern.compileOnlyConfigurationName, libs.modern.paper)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.paper.api)
    testImplementation(libs.sqlite.jdbc)
    testRuntimeOnly(libs.sqlite.mc)
    testImplementation(libs.mockito.core)
    testRuntimeOnly(libs.junit.platform.launcher)
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

// The default test suite deliberately runs with only the 26.2 API.
val modernTest = testing.suites.register<JvmTestSuite>("modernTest") {
    useJUnitJupiter(libs.versions.junit.get())
    dependencies {
        implementation(sourceSets.main.get().output)
        implementation(libs.modern.paper)
        implementation(libs.mockito.core)
        runtimeOnly(modern.output)
    }
}

tasks {
    check {
        dependsOn(modernTest)
    }

    jar {
        from(legacy.output, modern.output)
    }

    runServer {
        minecraftVersion(libs.versions.minecraft.get())
        jvmArgs("-Xms2G", "-Xmx2G", "-Dcom.mojang.eula.agree=true")
    }

    processResources {
        val pluginVersion = project.version.toString()
        inputs.property("pluginVersion", pluginVersion)
        filesMatching("paper-plugin.yml") {
            expand("version" to pluginVersion)
        }
    }

    test {
        useJUnitPlatform {
            excludeTags("stress")
        }
        jvmArgs("--enable-native-access=ALL-UNNAMED")
    }

    register<Test>("stressTest") {
        description = "Runs the high-volume item-frame claim stress test."
        group = "verification"
        testClassesDirs = sourceSets["test"].output.classesDirs
        classpath = sourceSets["test"].runtimeClasspath
        useJUnitPlatform {
            includeTags("stress")
        }
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        systemProperty(
            "ppl.stress.frames",
            providers.gradleProperty("stressFrames").getOrElse("10000")
        )
        systemProperty(
            "ppl.stress.replays",
            providers.gradleProperty("stressReplays").getOrElse("8")
        )
        systemProperty(
            "ppl.stress.seed",
            providers.gradleProperty("stressSeed").getOrElse(System.nanoTime().toString())
        )
        testLogging {
            events("passed", "failed", "skipped")
            showStandardStreams = true
        }
    }
}
