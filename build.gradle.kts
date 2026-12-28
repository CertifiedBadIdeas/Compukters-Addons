plugins {
    base
    // Architectury inspects sibling projects during GameTest setup. They must share Loom types.
    id("dev.architectury.loom") apply false
    id("architectury-plugin") apply false
    id("org.jetbrains.kotlin.jvm") apply false
}
