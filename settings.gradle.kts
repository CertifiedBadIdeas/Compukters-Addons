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

check(JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_25)) {
    "Run Gradle with JDK 25; Minecraft uses a Java 21 toolchain."
}
apply(from = "gradle/compukters-sdk.settings.gradle.kts")
settings.pluginManagement.apply {
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.10"
        id("dev.architectury.loom") version "1.17.495"
    }
}

val orbitalisJar = providers.gradleProperty("orbitalisDevJar").orNull
if (orbitalisJar == null) {
    val orbitalis = file(providers.gradleProperty("orbitalisCheckout").get()).canonicalFile
    check(orbitalis.resolve("settings.gradle.kts").isFile) {
        "Supply -PorbitalisDevJar=/path/to/orbitalis-development-mod.jar or -PorbitalisCheckout=/path/to/Orbitalis"
    }
    gradle.extra["orbitalisCheckout"] = orbitalis.absolutePath
    includeBuild(orbitalis) { name = "Orbitalis" }
}
rootProject.name = "compukters-orbitalis"
