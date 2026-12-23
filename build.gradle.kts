plugins {
    base
    // Share one Kotlin plugin classloader across projects with different Loom plugins.
    id("org.jetbrains.kotlin.jvm") apply false
}
