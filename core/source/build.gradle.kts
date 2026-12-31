import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvmCommon") {
                withAndroidTarget()
                withJvm()
            }
        }
    }

    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.model)
            implementation(projects.core.network)
            implementation(projects.core.script)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.core)
        }
        val jvmTest by getting {
            resources.srcDir("src/commonTest/resources")
        }
    }
}

val quickJsVersion = libs.versions.quickjs.kt.get()
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("io.github.dokar3:quickjs-kt-android"))
            .using(module("io.github.dokar3:quickjs-kt-jvm:$quickJsVersion"))
    }
}

tasks.withType<Test>().configureEach {
    System.getProperties().forEach { (key, value) ->
        val keyStr = key.toString()
        if (keyStr.startsWith("xmusic.verify.") || keyStr.startsWith("xmusic.apiTest")) {
            systemProperty(keyStr, value.toString())
        }
    }
    systemProperty(
        "xmusic.apiTest.reportDir",
        layout.buildDirectory.dir("reports/api-contract").get().asFile.absolutePath
    )
    val apiTestEnabled = System.getProperty("xmusic.apiTest").equals("true", ignoreCase = true)
    if (!System.getProperty("xmusic.verify.script").isNullOrBlank() ||
        !System.getProperty("xmusic.verify.config").isNullOrBlank() ||
        apiTestEnabled
    ) {
        testLogging {
            showStandardStreams = true
        }
    }
    if (apiTestEnabled) {
        // 在线接口测试结果受真实网络与远端接口状态影响，显式触发时禁止命中旧的成功缓存。
        outputs.upToDateWhen { false }
    }
}

android {
    namespace = "com.xmusic.core.source"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    sourceSets.named("test") {
        resources.srcDir("src/commonTest/resources")
    }

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
