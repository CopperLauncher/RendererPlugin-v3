plugins {
    `java-gradle-plugin`
    `maven-publish`
    alias(libs.plugins.jetbrains.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

group = "com.launchers_plugin.renderer"
version = "3.0.0"

java {
    withSourcesJar()
    withJavadocJar()
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
}

gradlePlugin {
    plugins {
        create("rendererPluginV3Dsl") {
            id = "com.launchers_plugin.renderer.dsl"
            implementationClass = "com.launchers_plugin.renderer.buildscript.RendererPlugin"
            displayName = "Renderer Plugin V3 DSL"
            description = "Gradle configuration DSL for Android Minecraft Java Edition launcher renderer plugins"
        }
    }
}
