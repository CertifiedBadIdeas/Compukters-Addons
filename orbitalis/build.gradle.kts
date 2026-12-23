/*
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import java.util.Properties

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("dev.architectury.loom")
    id("ru.lazyhat.compukters.addon")
}
apply(from = rootProject.file("gradle/addon.gradle.kts"))
group = "org.cbi.development"
base { archivesName.set("compukters-orbitalis") }
java { toolchain.languageVersion.set(JavaLanguageVersion.of(21)) }
kotlin { jvmToolchain(21) }
val sdkVersion = (gradle.extra["addonMetadata"] as Properties).getProperty("sdkVersion")
repositories {
    mavenCentral()
    maven("https://maven.neoforged.net/releases/")
    maven("https://api.modrinth.com/maven")
}
apply(from = rootProject.file("gradle/sable-libraries.gradle.kts"))
compuktersAddon { register("orbitalis", project.version.toString()) }
// Do not require Orbitalis while configuring unrelated projects.
val orbitalisDependency = if (gradle.extra.has("orbitalisCheckout")) {
    val source = File(gradle.extra["orbitalisCheckout"].toString())
    files(source.resolve("modules/minecraft/v1_21_1/v1_21_1-neoforge/build/devlibs/orbitalis-development-mod.jar"))
        .builtBy(gradle.includedBuild("Orbitalis").task(":v1_21_1-neoforge:developmentModJar"))
} else {
    files(providers.provider {
        val path = providers.gradleProperty("orbitalisDevJar").orNull
            ?: error("Supply -PorbitalisDevJar=/path/to/orbitalis-development-mod.jar or -PorbitalisCheckout=/path/to/Orbitalis")
        rootProject.file(path).also { require(it.isFile) { "Missing Orbitalis development JAR: $it" } }
    })
}
dependencies {
    minecraft(libs.minecraft)
    mappings(loom.officialMojangMappings())
    neoForge(libs.neoforge)
    modCompileOnly("maven.modrinth:sable:vmXpTRHT") { isTransitive = false }
    compileOnly(files(configurations.named("sableCompanion")))
    compileOnly("ru.lazyhat.compukters:compukters-addon-api:$sdkVersion")
    compileOnly("ru.lazyhat.compukters:compukters-addon-neoforge-1.21.1:$sdkVersion")
    compileOnly(orbitalisDependency)
}
tasks.register<Jar>("developmentModJar") {
    manifest.attributes["Fabric-Loom-Remap"] = "false"
    archiveFileName.set("compukters-orbitalis-development-mod.jar")
    destinationDirectory.set(layout.buildDirectory.dir("devlibs"))
    from(sourceSets.main.get().output)
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation(orbitalisDependency)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
tasks.test { useJUnitPlatform() }

tasks.processResources {
    inputs.property("addonVersion", project.version)
    filesMatching("META-INF/neoforge.mods.toml") { expand("addon_version" to project.version) }
}
