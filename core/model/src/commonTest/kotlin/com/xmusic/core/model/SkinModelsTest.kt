package com.xmusic.core.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkinModelsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun 语义化版本权重比较兼容预发布后缀() {
        val alpha = SkinVersionComparator.parseVersionWeight("1.4.0-alpha01")
        val beta = SkinVersionComparator.parseVersionWeight("1.4.0-beta01")
        val rc = SkinVersionComparator.parseVersionWeight("1.4.0-rc01")
        val release = SkinVersionComparator.parseVersionWeight("1.4.0")

        assertNotNull(alpha)
        assertNotNull(beta)
        assertNotNull(rc)
        assertNotNull(release)
        assertTrue(alpha < beta)
        assertTrue(beta < rc)
        assertTrue(rc < release)

        assertNull(SkinVersionComparator.parseVersionWeight("1.4"))
        assertNull(SkinVersionComparator.parseVersionWeight("1.4.0-alpha0"))
        assertNull(SkinVersionComparator.parseVersionWeight("invalid"))

        assertTrue(SkinVersionComparator.isAppVersionSupported("1.4.0", "1.4.0-rc01"))
        assertFalse(SkinVersionComparator.isAppVersionSupported("1.3.3", "1.4.0-alpha01"))
        assertTrue(SkinVersionComparator.isAppVersionSupported("1.4.0", null))

        // 边界版本校验
        assertNotNull(SkinVersionComparator.parseVersionWeight("209.99.99"))
        assertNull(SkinVersionComparator.parseVersionWeight("210.0.0"))
        assertEquals(
            SkinVersionComparator.parseVersionWeight("1.4.0-alpha1"),
            SkinVersionComparator.parseVersionWeight("1.4.0-alpha01")
        )
    }

    @Test
    fun 清单校验器严格拦截非法playerPalette与越界字段() {
        val valid = SkinManifest(
            schemaVersion = 1,
            id = "spring-2027",
            version = 5,
            playerPalette = PlayerPalettePolicy(
                mode = "blended",
                baseColor = "#850F1C",
                accentColor = "#FFD889",
                themeWeight = PlayerPaletteWeight(mini = 0.8, fullscreen = 0.6)
            )
        )
        assertTrue(SkinManifestValidator.validate(valid, "spring-2027", 5).isSuccess)
        assertTrue(SkinManifestValidator.validate(valid, "other", 5).isFailure)

        // blended 缺 baseColor、含透明通道或权重越界均拒绝
        assertTrue(SkinManifestValidator.validate(valid.copy(playerPalette = PlayerPalettePolicy(mode = "blended"))).isFailure)
        assertTrue(
            SkinManifestValidator.validate(
                valid.copy(
                    playerPalette = valid.playerPalette!!.copy(baseColor = "#850F1CFF")
                )
            ).isFailure
        )
        assertTrue(
            SkinManifestValidator.validate(
                valid.copy(
                    playerPalette = valid.playerPalette.copy(themeWeight = PlayerPaletteWeight(mini = 1.2, fullscreen = 0.5))
                )
            ).isFailure
        )
        assertTrue(
            SkinManifestValidator.validate(
                valid.copy(components = SkinComponents(player = SkinPlayerComponent(coverRatio = 2.0f)))
            ).isFailure
        )
        assertTrue(
            SkinManifestValidator.validate(
                valid.copy(materials = mapOf("header" to SkinMaterial(type = "linearGradient", angle = Double.NaN, colors = listOf("#111111", "#222222"))))
            ).isFailure
        )
    }

    @Test
    fun 图片魔数校验器拒绝伪装文件与WebP动图() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00)
        assertTrue(SkinImageHeaderValidator.isValidStaticImage(pngHeader, "png"))
        assertFalse(SkinImageHeaderValidator.isValidStaticImage("not a png".encodeToByteArray(), "png"))

        // 静态 WebP (VP8X flags = 0x00)
        val staticWebp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8X\u000A\u0000\u0000\u0000\u0000".encodeToByteArray()
        assertTrue(SkinImageHeaderValidator.isValidStaticImage(staticWebp, "webp"))

        // 动图 WebP (VP8X flags = 0x02, Animation bit set)
        val animWebp = staticWebp.copyOf()
        animWebp[20] = 0x02
        assertFalse(SkinImageHeaderValidator.isValidStaticImage(animWebp, "webp"))
    }

    @Test
    fun 皮肤清单与索引反序列化支持缺省可选字段() {
        val manifestText = """
            {
              "schemaVersion": 1,
              "id": "pure-color",
              "version": 1,
              "colors": { "light": { "primary": "#006699" } }
            }
        """.trimIndent()
        val manifest = json.decodeFromString<SkinManifest>(manifestText)
        assertEquals("pure-color", manifest.id)
        assertEquals("#006699", manifest.colors.light["primary"])
        assertTrue(manifest.assets.isEmpty())
        assertTrue(manifest.materials.isEmpty())
        assertNull(manifest.playerPalette)

        val indexText = """
            {
              "schemaVersion": 1,
              "skins": [
                { "id": "default", "name": "默认主题", "builtin": true },
                {
                  "id": "spring-2027",
                  "name": "新春版",
                  "version": 5,
                  "minAppVersion": "1.4.0",
                  "downloadUrl": "https://cdn.xmusic.app/spring.zip",
                  "sha256": "${"a".repeat(64)}",
                  "sizeBytes": 524905
                }
              ]
            }
        """.trimIndent()
        val index = json.decodeFromString<SkinIndex>(indexText)
        assertEquals(2, index.skins.size)
        assertEquals(5, index.skins[1].version)
        assertEquals(524905L, index.skins[1].sizeBytes)
    }

    @Test
    fun 场景模板协议支持正常解析与向后兼容并拦截非法枚举与色值() {
        val fullScenes = SkinScenesPolicy(
            home = SkinHomeScenePolicy(
                preset = "spring",
                immersiveStatusBar = true,
                discoverSky = listOf("#F4431E", "#5B0925A6"),
                chartSky = listOf("#D02E22", "#540E30", "#941327"),
                mineSky = listOf("#DC3925", "#6F0C24"),
                accentColor = "#FFEFAE"
            ),
            ambientOverlay = SkinAmbientOverlayPolicy(
                preset = "snowfall",
                color = "#FFFFFF",
                targets = listOf("minePinned", "playlistDetail")
            ),
            player = SkinPlayerScenePolicy(
                preset = "spring",
                backdropMode = "independent",
                ambientPreset = "warm_glow",
                ringPreset = "golden_pulse",
                favoriteBurst = "firework",
                accentColor = "#FFD78A"
            )
        )
        val valid = SkinManifest(
            schemaVersion = 1,
            id = "custom-festival",
            version = 1,
            components = SkinComponents(scenes = fullScenes),
            assets = mapOf(
                "sceneChartHanging" to "assets/hanging_chart.webp",
                "sceneMineHanging" to "assets/hanging_mine.webp"
            )
        )
        assertTrue(SkinManifestValidator.validate(valid).isSuccess)

        // 旧版缺省 scenes 向后兼容
        val legacy = SkinManifest(schemaVersion = 1, id = "legacy-skin", version = 1)
        assertTrue(SkinManifestValidator.validate(legacy).isSuccess)
        assertNull(legacy.components.scenes)

        // 非法枚举、单色天空数组、非法色值、非法 target、路径穿越均被拒绝
        val invalidCases = listOf(
            fullScenes.copy(home = fullScenes.home.copy(preset = "unknown")),
            fullScenes.copy(home = fullScenes.home.copy(discoverSky = listOf("#FF0000"))),
            fullScenes.copy(home = fullScenes.home.copy(chartSky = listOf("#FF0000", "red"))),
            fullScenes.copy(home = fullScenes.home.copy(accentColor = "url(x)")),
            fullScenes.copy(ambientOverlay = fullScenes.ambientOverlay.copy(preset = "rain")),
            fullScenes.copy(ambientOverlay = fullScenes.ambientOverlay.copy(color = "bad")),
            fullScenes.copy(ambientOverlay = fullScenes.ambientOverlay.copy(targets = listOf("settings"))),
            fullScenes.copy(player = fullScenes.player.copy(preset = "neon")),
            fullScenes.copy(player = fullScenes.player.copy(backdropMode = "floating")),
            fullScenes.copy(player = fullScenes.player.copy(ambientPreset = "aurora")),
            fullScenes.copy(player = fullScenes.player.copy(ringPreset = "rainbow")),
            fullScenes.copy(player = fullScenes.player.copy(favoriteBurst = "confetti")),
            fullScenes.copy(player = fullScenes.player.copy(accentColor = "#12345"))
        )
        for (badScenes in invalidCases) {
            assertTrue(
                SkinManifestValidator.validate(valid.copy(components = SkinComponents(scenes = badScenes))).isFailure
            )
        }
        assertTrue(
            SkinManifestValidator.validate(
                valid.copy(assets = mapOf("sceneChartHanging" to "../outside.webp"))
            ).isFailure
        )

        val legacyPrefs = json.decodeFromString<DisplayPreferences>("""{"playlistColumns":2,"skinId":"spring-2027"}""")
        assertEquals(MiniPlayerTexture.PLAIN, legacyPrefs.miniPlayerTexture)
        assertFalse(legacyPrefs.miniFloatingNotes)
    }

    @Test
    fun 场景扩展限制槽位路径和动画预算() {
        val layer = SceneLayer("repeater", "sceneMoon", points = listOf(ScenePoint(.1f, .2f)))
        fun valid(item: SceneLayer, path: String = "assets/moon.webp") =
            SkinManifestValidator.validate(SkinManifest(
                schemaVersion = 1, id = "moon", version = 1, assets = mapOf("sceneMoon" to path),
                components = SkinComponents(scenes = SkinScenesPolicy(layers = mapOf("mine" to listOf(item))))
            )).isSuccess
        assertTrue(valid(layer))
        assertTrue(!valid(layer, "../moon.webp"))
        assertTrue(!valid(layer.copy(points = List(17) { layer.points.first() })))
        assertTrue(!valid(layer.copy(motion = LayerMotion("spin", 0f))))
        assertTrue(!valid(layer.copy(opacity = Float.NaN)))
        assertTrue(!valid(layer.copy(asset = "scene_bad")))
    }
}
