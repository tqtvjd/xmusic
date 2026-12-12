import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

/**
 * 从最近的 Git 标签解析 versionCode，标签形如 v0.1.0-alpha03。
 * 预发布标签取末尾序号（alpha03 -> 3），正式标签按主、次、修订号编码。
 */
fun versionCodeFromTag(tag: String): Int {
    val match = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:-[A-Za-z]+(\d+))?$""").matchEntire(tag)
        ?: return 1
    val (major, minor, patch) = match.destructured
    return match.groupValues[4].toIntOrNull()
        ?: (major.toInt() * 1_000_000 + minor.toInt() * 1_000 + patch.toInt())
}

/**
 * 最近一次 Git 标签；在无标签、浅克隆或非 Git 环境下返回 null，避免配置阶段构建失败。
 */
val gitTag: String? = runCatching {
    providers.exec {
        workingDir = rootDir
        commandLine("git", "describe", "--tags", "--abbrev=0")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
}.getOrNull()?.takeIf { it.isNotEmpty() }

val tagVersionName = gitTag?.removePrefix("v")
val tagVersionCode = gitTag?.let(::versionCodeFromTag)

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.koin.android)
        }
        commonMain.dependencies {
            implementation(projects.core.model)
            implementation(projects.core.designsystem)
            implementation(projects.core.network)
            implementation(projects.core.script)
            implementation(projects.core.source)
            implementation(projects.core.player)
            implementation(projects.feature.discover)
            implementation(projects.feature.search)
            implementation(projects.feature.player)
            implementation(projects.feature.source)
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

android {
    val releaseKeystorePath = providers.environmentVariable("XMUSIC_RELEASE_KEYSTORE_PATH").orNull
    val releaseSigning = releaseKeystorePath?.let { path ->
        signingConfigs.create("release") {
            storeFile = file(path)
            storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").get()
        }
    }

    namespace = "com.xmusic.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.xmusic.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = providers.environmentVariable("XMUSIC_RELEASE_VERSION_CODE").orNull?.toInt()
            ?: tagVersionCode
            ?: 1
        versionName = providers.environmentVariable("XMUSIC_RELEASE_VERSION_NAME").orNull
            ?: tagVersionName
            ?: "0.0.0-dev"

        // 仅保留 arm64-v8a 架构的原生库，减小安装包体积
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = releaseSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents.onVariants { variant ->
    val variantName = variant.name.replaceFirstChar(Char::uppercaseChar)
    val linkResources = tasks.matching { it.name == "process${variantName}Resources" }
    tasks.withType<KotlinCompile>().matching { it.name == "compile${variantName}KotlinAndroid" }.configureEach {
        // 当前 AGP/KMP 组合会生成应用资源类，需将该变体的资源类接入 Kotlin 编译。
        dependsOn(linkResources)
        libraries.from(providers.provider {
            linkResources.flatMap { task -> task.outputs.files.filter { it.name == "R.jar" }.files }
        })
    }
}
