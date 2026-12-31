plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
}

/**
 * 自动化工程红线门禁（Windows 本地与 Linux CI 通用）：
 * 固化代码审查中暴露的 7 类高危反模式，防止后续迭代复发。
 */
tasks.register("checkCodeGuardrails") {
    group = "verification"
    description = "检查 KMP 纯净度、多模块分层、并发与安全红线"

    val rootDirFile = rootProject.projectDir
    doLast {
        val violations = mutableListOf<String>()

        fun File.relPath(): String = relativeTo(rootDirFile).path.replace('\\', '/')

        fun scanKtFiles(dir: File): List<File> =
            if (!dir.exists()) emptyList()
            else dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .filter { file ->
                    val p = file.path.replace('\\', '/')
                    !p.contains("/build/") && !p.contains("/.gradle/")
                }
                .toList()

        val allKt = scanKtFiles(rootDirFile)
        val prodKt = allKt.filter { file ->
            val p = file.path.replace('\\', '/')
            !p.contains("/commonTest/") && !p.contains("/androidUnitTest/") && !p.contains("/jvmTest/")
        }

        // 1. commonMain 跨平台洁癖红线（禁止 java.* / javax.* / android.* / 非 compose & lifecycle 的 androidx.*）
        val forbiddenImport = Regex("""^import\s+(java\.|javax\.|android\.|androidx\.(?!compose\.|lifecycle\.))""")
        prodKt.filter { it.path.replace('\\', '/').contains("/commonMain/") }.forEach { file ->
            file.readLines().forEachIndexed { idx, line ->
                if (forbiddenImport.containsMatchIn(line)) {
                    violations += "[KMP 红线] ${file.relPath()}:${idx + 1} 禁止在 commonMain 导入平台包: ${line.trim()}"
                }
            }
        }

        // 2. 禁止跨 feature 模块依赖
        val featureDir = File(rootDirFile, "feature")
        featureDir.listFiles()?.filter { it.isDirectory }?.forEach { modDir ->
            val gradleFile = File(modDir, "build.gradle.kts")
            if (gradleFile.exists()) {
                gradleFile.readLines().forEachIndexed { idx, line ->
                    if (line.contains("projects.feature.")) {
                        violations += "[架构红线] ${gradleFile.relPath()}:${idx + 1} 禁止跨 feature 依赖: ${line.trim()}"
                    }
                }
            }
            // 3. feature:* 生产代码禁止直接引用 QuickJsLxScriptEngine 具体实现类
            scanKtFiles(File(modDir, "src/commonMain")).plus(scanKtFiles(File(modDir, "src/androidMain"))).forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    if (line.contains("QuickJsLxScriptEngine")) {
                        violations += "[架构红线] ${file.relPath()}:${idx + 1} feature 模块禁止耦合具体引擎 QuickJsLxScriptEngine"
                    }
                }
            }
        }

        // 4. composeApp/src/commonMain 禁止新增 *Screen.kt 业务页面（防止应用壳重新膨胀）
        val composeAppCommon = File(rootDirFile, "composeApp/src/commonMain")
        scanKtFiles(composeAppCommon).filter { it.name.endsWith("Screen.kt") }.forEach { file ->
            violations += "[架构红线] ${file.relPath()} 业务页面应归属 feature:* 模块，禁止放进 composeApp"
        }

        // 5. 生产源码禁止 GlobalScope 与 runBlocking
        val runBlockingRegex = Regex("""\brunBlocking\b""")
        prodKt.forEach { file ->
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (trimmed.contains("GlobalScope")) {
                    violations += "[并发红线] ${file.relPath()}:${idx + 1} 禁止使用 GlobalScope"
                }
                if (runBlockingRegex.containsMatchIn(trimmed)) {
                    violations += "[并发红线] ${file.relPath()}:${idx + 1} 生产代码禁止使用 runBlocking"
                }
            }
        }

        // 6. Compose 性能红线：禁止在页面直接调用返回裸 Float 的 rememberSkeletonAlpha()
        val bareSkeletonRegex = Regex("""\brememberSkeletonAlpha\s*\(""")
        prodKt.filter { !it.name.equals("XMusicStateViews.kt", ignoreCase = true) }.forEach { file ->
            file.readLines().forEachIndexed { idx, line ->
                if (bareSkeletonRegex.containsMatchIn(line)) {
                    violations += "[性能红线] ${file.relPath()}:${idx + 1} 请改用 rememberSkeletonAlphaState() 并在 Draw 阶段读取"
                }
            }
        }

        // 7. 安全与 Release 配置红线
        val manifestFile = File(rootDirFile, "composeApp/src/androidMain/AndroidManifest.xml")
        if (manifestFile.exists() && manifestFile.readText().contains("""android:allowBackup="true"""")) {
            violations += "[安全红线] ${manifestFile.relPath()} 禁止开启 android:allowBackup=\"true\""
        }
        val proguardFile = File(rootDirFile, "composeApp/proguard-rules.pro")
        if (!proguardFile.exists()) {
            violations += "[构建红线] 缺失 composeApp/proguard-rules.pro 自定义混淆规则"
        }
        val appGradle = File(rootDirFile, "composeApp/build.gradle.kts")
        if (appGradle.exists() && !appGradle.readText().contains("proguard-rules.pro")) {
            violations += "[构建红线] composeApp/build.gradle.kts 未在 release 配置引用 proguard-rules.pro"
        }

        // 8. 单一播放通道出口红线：DefaultAudioPlayerController 仅允许在唯一出口 dispatchToEngine 调用底层起播
        val controllerFile = File(
            rootDirFile,
            "core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt"
        )
        if (controllerFile.exists()) {
            val codeLines = controllerFile.readLines().filter { line ->
                val t = line.trim()
                !t.startsWith("//") && !t.startsWith("*")
            }
            val prepareStreamCalls = codeLines.count { it.contains("engine.prepareAndPlay(") }
            val prepareCachedCalls = codeLines.count { it.contains("engine.prepareCachedAndPlay(") }
            if (prepareStreamCalls > 1 || prepareCachedCalls > 1) {
                violations += "[播放通道红线] ${controllerFile.relPath()} 仅允许在唯一出口 dispatchToEngine 调用 engine.prepare* " +
                    "(当前 prepareAndPlay=$prepareStreamCalls, prepareCachedAndPlay=$prepareCachedCalls)"
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "代码红线门禁未通过（共 ${violations.size} 项违规）：\n" +
                    violations.joinToString("\n") { "  - $it" }
            )
        }
        logger.lifecycle("checkCodeGuardrails: 全部 8 类代码红线检查通过。")
    }
}
