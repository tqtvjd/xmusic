import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.network)
    implementation(projects.core.script)
    implementation(projects.core.source)
    implementation(projects.core.player)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.register<JavaExec>("runPlaybackBench") {
    group = "verification"
    description = "在 Windows/JVM 上执行纯逻辑换源基准压测（读取 -Dxmusic.bench.config）"
    workingDir = rootProject.projectDir
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.xmusic.bench.PlaybackBenchMainKt")
    System.getProperties().forEach { (key, value) ->
        val k = key.toString()
        if (k.startsWith("xmusic.bench.")) {
            systemProperty(k, value.toString())
        }
    }
}
