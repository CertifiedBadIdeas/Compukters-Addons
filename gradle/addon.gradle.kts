/*
 * The Compukters Developers
 *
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
import java.util.zip.ZipFile
import org.gradle.jvm.tasks.Jar

// Read from the module to keep each release version independent of root Gradle properties.
version = Properties().apply {
    file("gradle.properties").inputStream().use { load(it) }
}.getProperty("addonVersion") ?: error("Missing addonVersion in $projectDir")

// Source builds use explicit task dependencies; release builds keep the downloaded SDK coordinates.
val sdkDirectory = File(gradle.extra["compuktersSdkDirectory"].toString())
repositories {
    exclusiveContent {
        forRepository { maven { url = uri(sdkDirectory.resolve("repository")) } }
        filter { includeGroup("ru.lazyhat.compukters") }
    }
}
if (gradle.extra["compuktersWorkspaceMode"] == true) {
    val workspace = rootProject.file(gradle.extra["compuktersCheckout"].toString())
    val mainBuild = gradle.includedBuild("Compukters")
    configurations.named("compuktersAddonTooling") {
        withDependencies {
            clear()
            add(project.dependencies.create(files(workspace.resolve(
                "modules/common/compiler-k2-engine/build/devlibs/compukters-addon-tooling-development.jar",
            )).builtBy(mainBuild.task(":compiler-k2-engine:developmentAddonToolingJar"))))
        }
    }
    configurations.named("compuktersAddonPlatform") {
        withDependencies {
            clear()
            add(project.dependencies.create(files(workspace.resolve(
                "modules/common/guest-platform/build/platform/compukters-platform.cpb",
            )).builtBy(mainBuild.task(":guest-platform:assemblePlatformBundle"))))
        }
    }
}

// A project rename must not silently change the bundle loaded by Compukters.
val verifyGuestBundle = tasks.register("verifyGuestBundle") {
    group = "verification"
    val module = project.name
    val jar = tasks.named<Jar>("remapJar").flatMap { it.archiveFile }
    val bundle = layout.buildDirectory.file("compukters-addon/$module.cagb")
    dependsOn("assembleCompuktersAddon", "remapJar")
    inputs.files(jar, bundle)
    doLast {
        ZipFile(jar.get().asFile).use { zip ->
            val path = "META-INF/compukters/addons/$module.cagb"
            val entry = checkNotNull(zip.getEntry(path)) { "Missing $path in ${zip.name}" }
            val packaged = zip.getInputStream(entry).use { it.readBytes() }
            check(packaged.isNotEmpty() && packaged.contentEquals(bundle.get().asFile.readBytes())) {
                "Guest bundle differs from $path in ${zip.name}"
            }
        }
    }
}
tasks.named("check") { dependsOn(verifyGuestBundle) }
