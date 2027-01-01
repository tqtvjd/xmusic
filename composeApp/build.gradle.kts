import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

/** 每个补丁版本预留 1000 个编号，正式版排在所有预发布之后。 */
fun versionCodeFor(name: String): Int {
    val parts = Regex("""(0|[1-9]\d{0,2})\.(0|[1-9]\d?)\.(0|[1-9]\d?)(?:-(alpha|beta|rc)(\d{1,2}))?""")
        .matchEntire(name)?.groupValues ?: error("版本名须类似 1.2.3 或 1.2.3-rc01")
    val major = parts[1].toInt()
    require(major <= 209) { "主版本号不能超过 209" }
    val serial = parts[5].toIntOrNull() ?: 0
    require(parts[4].isEmpty() || serial > 0) { "预发布序号须为 1 至 99" }
    val stage = when (parts[4]) {
        "alpha" -> serial
        "beta" -> 100 + serial
        "rc" -> 200 + serial
        else -> 999
    }
    return ((major * 100 + parts[2].toInt()) * 100 + parts[3].toInt()) * 1000 + stage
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

// 源码压缩包或无标签的浅克隆使用当前正式版。
val projectVersionName = providers.environmentVariable("XMUSIC_RELEASE_VERSION_NAME").orNull
    ?: gitTag?.removePrefix("v") ?: "1.4.3"

// 从环境变量或 local.properties 读取可选崩溃上报 DSN 与符号表 UUID（不把凭证硬编码进源码仓库）。
val localProps: Properties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use(::load)
    }
}
val sentryDsn: String = (
    providers.environmentVariable("XMUSIC_SENTRY_DSN").orNull
        ?: localProps.getProperty("xmusic.sentry.dsn")
        ?: ""
    ).trim()
val escapedSentryDsn: String = sentryDsn.replace("\\", "\\\\").replace("\"", "\\\"")
val sentryProguardUuid: String = (
    providers.environmentVariable("XMUSIC_SENTRY_PROGUARD_UUID").orNull
        ?: ""
    ).trim()
val escapedSentryProguardUuid: String = sentryProguardUuid.replace("\\", "\\\\").replace("\"", "\\\"")
val sentryEnableInDebug: Boolean = (
    providers.environmentVariable("XMUSIC_SENTRY_ENABLE_IN_DEBUG").orNull
        ?: localProps.getProperty("xmusic.sentry.enableInDebug")
        ?: "false"
    ).trim().equals("true", ignoreCase = true)

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            // 显式对齐至 1.1.0，覆盖 Compose 传递引入的旧版以修复 16 KB 内存页对齐告警
            implementation(libs.androidx.graphics.path)
            implementation(libs.sentry.android.core)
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
            implementation(projects.feature.mine)
            implementation(projects.feature.settings)
            implementation(projects.feature.sync)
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
            implementation(libs.kotlinx.coroutines.test)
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
        versionCode = versionCodeFor(projectVersionName)
        versionName = projectVersionName
        buildConfigField("String", "SENTRY_DSN", "\"$escapedSentryDsn\"")
        buildConfigField("String", "SENTRY_PROGUARD_UUID", "\"$escapedSentryProguardUuid\"")
        buildConfigField("boolean", "SENTRY_ENABLE_IN_DEBUG", sentryEnableInDebug.toString())
    }

    androidResources {
        localeFilters += listOf("zh", "zh-rCN", "en")
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/DebugProbesKt.bin"
            excludes += "/kotlin-tooling-metadata.json"
            excludes += "/META-INF/*.version"
            excludes += "/META-INF/proguard/**"
            excludes += "/META-INF/androidx/**"
            excludes += "/kotlin/**"
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            // Release 仅保留 arm64-v8a 减小安装包体积；Debug 保留全 ABI 以支持 x86_64 模拟器
            ndk {
                abiFilters += "arm64-v8a"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
