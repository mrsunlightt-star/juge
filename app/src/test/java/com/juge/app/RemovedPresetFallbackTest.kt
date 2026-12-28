package com.juge.app

import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 已下架预设的读档回退回归测试（WidgetStyle.REMOVED_PRESET_FALLBACKS）。
 *
 * 2026-10-24 与 2026-11-16 多批下架风格：已保存、已落桌面的
 * 旧样式副本还拿着旧 presetId，引用的素材文件也已随下架删除——若不做迁移，
 * 萌宠猫咪趴的存档（形状枚举已删、底色透明）会被 safeEnum 兜成 RECTANGLE，
 * 渲染成「隐形卡片 + 悬浮文字」。读档时必须整份换成替代预设，
 * 只保留用户可调的圆角与背景不透明度。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemovedPresetFallbackTest {

    /** 模拟一份下架前的萌宠猫咪趴存档：形状枚举与素材名都已不存在 */
    private val legacyCatNapJson = """
        {
          "presetId": "p_pet_cat_nap",
          "shape": "PET_CAT_NAP",
          "cornerRadiusDp": 16.0,
          "backgroundOpacity": 0.7,
          "backgroundColor": 0,
          "presetImageResName": "cute_cat_lying"
        }
    """.trimIndent()

    @Test
    fun `下架的萌宠猫咪趴读档后换成毛绒小狗`() {
        val migrated = WidgetStyle.fromJsonString(legacyCatNapJson)
        assertEquals("p_fluffy_dog", migrated.presetId)
        assertEquals(WidgetShape.SPLIT_CARD_HORIZONTAL, migrated.shape)
        // 替代预设的素材整份生效，不再引用已删除的 cute_cat_lying
        assertEquals("fluffy_dog", migrated.presetImageResName)
        // 用户可调项保留
        assertEquals(16f, migrated.cornerRadiusDp)
        assertEquals(0.7f, migrated.backgroundOpacity)
    }

    @Test
    fun `下架的可爱猫咪读档后换成毛绒小狗`() {
        val json = """
            {"presetId":"p_cute_cat","shape":"SPLIT_CARD_HORIZONTAL","presetImageResName":"cute_cat"}
        """.trimIndent()
        val migrated = WidgetStyle.fromJsonString(json)
        assertEquals("p_fluffy_dog", migrated.presetId)
        assertEquals("fluffy_dog", migrated.presetImageResName)
    }

    @Test
    fun `下架的天空蓝读档后换成纯色圆角`() {
        val json = """{"presetId":"p_sky_blue","shape":"RECTANGLE"}"""
        val migrated = WidgetStyle.fromJsonString(json)
        assertEquals("p_pure_round", migrated.presetId)
    }

    @Test
    fun `2026-11-16 下架的八款风格读档后全部迁移到在售替代款`() {
        val fallbacks = mapOf(
            "p_giant_sword" to "p_spring_dog",
            "p_texture_landscape" to "p_pure_round",
            "p_happy_dog" to "p_fluffy_dog",
            "p_panda_bamboo" to "p_pet_park",
            "p_boy_room" to "p_weather_box",
            "p_postcard_note" to "p_bookshelf",
            "p_v_for_vendetta" to "p_fight_club",
            "p_la_la_land" to "p_fight_club",
        )
        fallbacks.forEach { (removedId, replacementId) ->
            val json = """
                {"presetId":"$removedId","shape":"RECTANGLE","presetImageResName":"removed_asset"}
            """.trimIndent()
            val migrated = WidgetStyle.fromJsonString(json)
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertNotEquals("迁移后不应继续引用已删除素材", "removed_asset", migrated.presetImageResName)
        }
    }

    @Test
    fun `2026-11-17 下架的三款风格读档后迁移到在售替代款`() {
        val fallbacks = mapOf(
            "p_fluffy_cat" to "p_fluffy_dog",
            "p_keep_smiling" to "p_pure_round",
            "p_after_school" to "p_weather_box",
        )
        fallbacks.forEach { (removedId, replacementId) ->
            val json = """
                {"presetId":"$removedId","shape":"RECTANGLE","presetImageResName":"removed_asset"}
            """.trimIndent()
            val migrated = WidgetStyle.fromJsonString(json)
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertNotEquals("迁移后不应继续引用已删除素材", "removed_asset", migrated.presetImageResName)
        }
    }

    @Test
    fun `2026-11-25 下架的青年雕塑读档后换成免费款天气盒子`() {
        val json = """
            {
              "presetId": "p_youth_sculpture",
              "shape": "YOUTH_SCULPTURE",
              "cornerRadiusDp": 8.0,
              "backgroundOpacity": 0.85,
              "presetImageResName": "youth_sculpture"
            }
        """.trimIndent()
        val migrated = WidgetStyle.fromJsonString(json)
        // 免费身份一并转给天气盒子：老用户不会因为这款下架突然被要求买 PRO
        assertEquals("p_weather_box", migrated.presetId)
        assertEquals(WidgetShape.WEATHER_BOX, migrated.shape)
        assertNotEquals("迁移后不应继续引用已删除素材", "youth_sculpture", migrated.presetImageResName)
        assertEquals("weather_box_cavity", migrated.presetImageResName)
        // 用户可调项保留
        assertEquals(8f, migrated.cornerRadiusDp)
        assertEquals(0.85f, migrated.backgroundOpacity)
    }

    @Test
    fun `下架的信纸读档后换成纯色圆角`() {
        val json = """{"presetId":"p_ruled_paper","shape":"RECTANGLE","backgroundOpacity":0.8}"""
        val migrated = WidgetStyle.fromJsonString(json)
        assertEquals("p_pure_round", migrated.presetId)
        assertEquals(0.8f, migrated.backgroundOpacity)
    }

    @Test
    fun `2026-12-19 下架的液态玻璃读档后换成纯色圆角且不带材质浓度`() {
        // 液态玻璃的 0.1 是设计稿的材质定义而非用户偏好：整款下架后迁到纯色圆角，
        // 不透明度回到替代预设自己的 1.0，否则新卡几乎全透、看起来像没渲染。
        val json = """
            {
              "presetId": "p_liquid_glass",
              "shape": "LIQUID_GLASS",
              "cornerRadiusDp": 5.0,
              "backgroundColor": -1,
              "backgroundOpacity": 0.1
            }
        """.trimIndent()
        val migrated = WidgetStyle.fromJsonString(json)
        assertEquals("p_pure_round", migrated.presetId)
        assertEquals(WidgetShape.RECTANGLE, migrated.shape)
        // 用户可调的圆角保留
        assertEquals(5f, migrated.cornerRadiusDp)
        assertEquals(1f, migrated.backgroundOpacity, 0.0001f)
    }

    @Test
    fun `下架的时序天空读档后换成纯色圆角`() {
        val json = """
            {
              "presetId": "p_time_sky",
              "shape": "TIME_SKY",
              "cornerRadiusDp": 18.0,
              "backgroundColor": -3866383
            }
        """.trimIndent()
        val migrated = WidgetStyle.fromJsonString(json)
        assertEquals("p_pure_round", migrated.presetId)
        assertEquals(WidgetShape.RECTANGLE, migrated.shape)
        assertEquals(18f, migrated.cornerRadiusDp)
    }

    @Test
    fun `2026-11-27 下架的四款风格读档后迁移到在售替代款`() {
        val fallbacks = mapOf(
            "p_pixel_retro" to "p_classroom_blackboard",
            "p_crayon_frame" to "p_pure_round",
            "p_subor_console" to "p_weather_box",
            "p_cute_doro" to "p_pet_park",
        )
        fallbacks.forEach { (removedId, replacementId) ->
            // 形状枚举已随风格一起删除：存档里的 shape 名必然读不成枚举值
            val json = """
                {
                  "presetId": "$removedId",
                  "shape": "${removedId.removePrefix("p_").uppercase()}",
                  "cornerRadiusDp": 14.0,
                  "backgroundOpacity": 0.9,
                  "presetImageResName": "$removedId"
                }
            """.trimIndent()
            val migrated = WidgetStyle.fromJsonString(json)
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertNotEquals("迁移后不应继续引用已删除素材", "$removedId", migrated.presetImageResName)
            // 用户可调项保留
            assertEquals("$removedId 迁移后圆角应保留", 14f, migrated.cornerRadiusDp)
            assertEquals("$removedId 迁移后不透明度应保留", 0.9f, migrated.backgroundOpacity)
            // 替代预设带素材时，迁移后必须换成那份素材；纯代码款（纯色圆角）没有素材名
            val replacementAsset = WidgetStyle.PRESETS
                .first { it.presetId == replacementId }
                .presetImageResName
            assertEquals(
                "$removedId 迁移后应使用 $replacementId 的素材",
                replacementAsset,
                migrated.presetImageResName,
            )
        }
    }

    @Test
    fun `2026-11-29 下架的纸条读档后换成同为纸笔的拟真报纸风`() {
        // 纸条的形状 NOTE_SLIP、素材 note_slip 与预设一起删除。
        // 旧存档里形状名已非法（safeEnum 会兜成 RECTANGLE），若不整份迁移，
        // 桌面上那条组件会变成一张透明底的空卡 + 悬浮文字。
        val legacy = """
            {
              "presetId": "p_note_slip",
              "shape": "NOTE_SLIP",
              "cornerRadiusDp": 0.0,
              "backgroundOpacity": 0.85,
              "backgroundColor": 0,
              "presetImageResName": "note_slip",
              "fontSizeSp": 21.0
            }
        """.trimIndent()
        val migrated = WidgetStyle.fromJsonString(legacy)
        assertEquals("p_newspaper", migrated.presetId)
        assertEquals(WidgetShape.NEWSPAPER, migrated.shape)
        assertEquals("newspaper", migrated.presetImageResName)
        // 用户可调项保留
        assertEquals(0.85f, migrated.backgroundOpacity)
    }

    @Test
    fun `下架的太空小狗、Q萌海盗团和绿色便签迁移到相近在售款`() {
        val spaceDog = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_space_dog",
              "shape": "SPACE_DOG",
              "backgroundOpacity": 0.8,
              "presetImageResName": "space_dog"
            }
            """.trimIndent()
        )
        assertEquals("p_pet_park", spaceDog.presetId)
        assertEquals(WidgetShape.PET_PARK, spaceDog.shape)
        assertEquals("pet_park", spaceDog.presetImageResName)
        assertEquals(0.8f, spaceDog.backgroundOpacity)

        val pirateCrew = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_q_pirate_crew",
              "shape": "Q_PIRATE_CREW",
              "backgroundOpacity": 0.85,
              "presetImageResName": "q_pirate_crew"
            }
            """.trimIndent()
        )
        assertEquals("p_pet_park", pirateCrew.presetId)
        assertEquals(WidgetShape.PET_PARK, pirateCrew.shape)
        assertEquals("pet_park", pirateCrew.presetImageResName)
        assertEquals(0.85f, pirateCrew.backgroundOpacity)

        val greenNote = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_green_note",
              "shape": "GREEN_NOTE",
              "backgroundOpacity": 0.75
            }
            """.trimIndent()
        )
        assertEquals("p_tear_photo", greenNote.presetId)
        assertEquals(WidgetShape.TEAR_PHOTO, greenNote.shape)
        assertEquals("tear_photo", greenNote.presetImageResName)
        assertEquals(0.75f, greenNote.backgroundOpacity)
    }

    @Test
    fun `2026-12-19 下架的蓝色便签明信片与卡片分享迁移到相近在售款`() {
        val removedToReplacement = mapOf(
            "p_blue_postcard" to "p_tear_photo",
            "p_share_card" to "p_tear_photo",
        )
        removedToReplacement.forEach { (removedId, replacementId) ->
            val migrated = WidgetStyle.fromJsonString(
                """
                {
                  "presetId": "$removedId",
                  "shape": "REMOVED_SHAPE",
                  "cornerRadiusDp": 9.0,
                  "backgroundOpacity": 0.8,
                  "presetImageResName": "removed_asset"
                }
                """.trimIndent()
            )
            val replacement = WidgetStyle.PRESETS.first { it.presetId == replacementId }
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertEquals("$removedId 应使用替代预设的形状", replacement.shape, migrated.shape)
            assertEquals(
                "$removedId 应使用替代预设的素材",
                replacement.presetImageResName,
                migrated.presetImageResName,
            )
            assertEquals(9f, migrated.cornerRadiusDp)
            assertEquals(0.8f, migrated.backgroundOpacity)
        }
    }

    @Test
    fun `2026-12-19 下架的信纸读档后换成拟真报纸风`() {
        // 信纸的形状 RULED_LETTER、RuledLetterRenderer 与素材 ruled_letter 随预设一并删除。
        // 旧存档整份迁到同为纸面贴图、文字落在纸上的拟真报纸风，保留用户可调项。
        val migrated = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_ruled_letter",
              "shape": "RULED_LETTER",
              "cornerRadiusDp": 0.0,
              "backgroundOpacity": 0.85,
              "backgroundColor": 0,
              "presetImageResName": "ruled_letter",
              "textAlign": "LEFT"
            }
            """.trimIndent()
        )
        val replacement = WidgetStyle.PRESETS.first { it.presetId == "p_newspaper" }
        assertEquals("p_newspaper", migrated.presetId)
        assertEquals(replacement.shape, migrated.shape)
        assertEquals(replacement.presetImageResName, migrated.presetImageResName)
        assertNotEquals("ruled_letter", migrated.presetImageResName)
        // 用户可调项保留
        assertEquals(0.0f, migrated.cornerRadiusDp)
        assertEquals(0.85f, migrated.backgroundOpacity)
    }

    @Test
    fun `2026-12-23 下架的胆小者读档后换成拟真报纸风`() {
        // 胆小者的形状 TIMID_ONE、专属安全区与素材 timid_one 随预设一并删除。
        // 旧存档整份迁到同为经典行、4×2 整幅贴图的拟真报纸风，保留用户可调项。
        val migrated = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_timid_one",
              "shape": "TIMID_ONE",
              "cornerRadiusDp": 0.0,
              "backgroundOpacity": 0.9,
              "backgroundColor": 0,
              "presetImageResName": "timid_one"
            }
            """.trimIndent()
        )
        val replacement = WidgetStyle.PRESETS.first { it.presetId == "p_newspaper" }
        assertEquals("p_newspaper", migrated.presetId)
        assertEquals(replacement.shape, migrated.shape)
        assertEquals(replacement.presetImageResName, migrated.presetImageResName)
        assertNotEquals("timid_one", migrated.presetImageResName)
        assertEquals(0.0f, migrated.cornerRadiusDp)
        assertEquals(0.9f, migrated.backgroundOpacity)
    }

    @Test
    fun `2026-12-23 下架的 1 号卡片读档后换成 2 号卡片`() {
        // 1 号卡片的形状 CARD_NO1、CardNo1Renderer 与素材 card_no1 随预设一并删除。
        // 旧存档整份迁到同为经典行、4×2、卡面嵌左侧竖版图片容器 + 右侧正文区的 2 号卡片，
        // 保留用户可调项。
        val migrated = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_card_no1",
              "shape": "CARD_NO1",
              "cornerRadiusDp": 6.0,
              "backgroundOpacity": 0.9,
              "backgroundColor": -1,
              "presetImageResName": "card_no1"
            }
            """.trimIndent()
        )
        val replacement = WidgetStyle.PRESETS.first { it.presetId == "p_card_no2" }
        assertEquals("p_card_no2", migrated.presetId)
        assertEquals(replacement.shape, migrated.shape)
        assertEquals(replacement.presetImageResName, migrated.presetImageResName)
        assertNotEquals("card_no1", migrated.presetImageResName)
        assertEquals(6.0f, migrated.cornerRadiusDp)
        assertEquals(0.9f, migrated.backgroundOpacity)
    }

    @Test
    fun `2026-12-03 下架的图嵌分栏和四款旧明信片迁移到在售款`() {
        val removedToReplacement = mapOf(
            "p_split_image" to "p_card_no2",
            "p_dawn_sunrise" to "p_fight_club",
            "p_healing_sunset" to "p_fight_club",
            "p_starry_forest" to "p_fight_club",
            "p_breaking_bad" to "p_fight_club",
        )
        removedToReplacement.forEach { (removedId, replacementId) ->
            val migrated = WidgetStyle.fromJsonString(
                """
                {
                  "presetId": "$removedId",
                  "shape": "REMOVED_SHAPE",
                  "cornerRadiusDp": 14.0,
                  "backgroundOpacity": 0.85,
                  "presetImageResName": "removed_asset"
                }
                """.trimIndent()
            )
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertEquals(
                "$removedId 应使用替代预设的形状",
                WidgetStyle.PRESETS.first { it.presetId == replacementId }.shape,
                migrated.shape,
            )
            assertEquals(
                "$removedId 应使用替代预设的素材",
                WidgetStyle.PRESETS.first { it.presetId == replacementId }.presetImageResName,
                migrated.presetImageResName,
            )
            assertEquals(14f, migrated.cornerRadiusDp)
            assertEquals(0.85f, migrated.backgroundOpacity)
        }
    }

    @Test
    fun `2026-12-05 下架的便签波浪得意doro迁移到在售替代款`() {
        val removedToReplacement = mapOf(
            "p_sticky_note" to "p_newspaper",
            "p_wave_photo" to "p_card_no3",
            "p_deyi_doro" to "p_fluffy_dog",
        )
        removedToReplacement.forEach { (removedId, replacementId) ->
            val migrated = WidgetStyle.fromJsonString(
                """
                {
                  "presetId": "$removedId",
                  "shape": "REMOVED_SHAPE",
                  "cornerRadiusDp": 9.0,
                  "backgroundOpacity": 0.8,
                  "presetImageResName": "removed_asset"
                }
                """.trimIndent()
            )
            val replacement = WidgetStyle.PRESETS.first { it.presetId == replacementId }
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertEquals("$removedId 应使用替代预设的形状", replacement.shape, migrated.shape)
            assertEquals(
                "$removedId 应使用替代预设的素材",
                replacement.presetImageResName,
                migrated.presetImageResName,
            )
            // 用户可调项保留
            assertEquals(9f, migrated.cornerRadiusDp)
            assertEquals(0.8f, migrated.backgroundOpacity)
        }
    }

    @Test
    fun `2026-12-19 与鸿蒙同步下架的九款风格迁移到在售替代款`() {
        val removedToReplacement = mapOf(
            "p_liquid_glass" to "p_pure_round",
            "p_yellowed_paper" to "p_newspaper",
            "p_retro_paper" to "p_newspaper",
            "p_niupi_shouzhang" to "p_handbook_tape",
            "p_summer_sea" to "p_deep_sea",
            "p_summer_lotus" to "p_winter_palace",
            "p_cute_four_kids" to "p_spring_dog",
            "p_spring_arrival" to "p_pet_park",
            "p_hurdle_boy" to "p_tear_photo",
        )
        removedToReplacement.forEach { (removedId, replacementId) ->
            val migrated = WidgetStyle.fromJsonString(
                """
                {
                  "presetId": "$removedId",
                  "shape": "REMOVED_SHAPE",
                  "cornerRadiusDp": 9.0,
                  "backgroundOpacity": 0.8,
                  "presetImageResName": "removed_asset"
                }
                """.trimIndent()
            )
            val replacement = WidgetStyle.PRESETS.first { it.presetId == replacementId }
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertEquals("$removedId 应使用替代预设的形状", replacement.shape, migrated.shape)
            assertEquals(
                "$removedId 应使用替代预设的素材",
                replacement.presetImageResName,
                migrated.presetImageResName,
            )
            // 用户可调项保留；液态玻璃的 0.1 是材质定义，迁移时不带过去
            assertEquals(9f, migrated.cornerRadiusDp)
            if (removedId == "p_liquid_glass") {
                assertEquals(replacement.backgroundOpacity, migrated.backgroundOpacity, 0.0001f)
            } else {
                assertEquals(0.8f, migrated.backgroundOpacity)
            }
        }
    }

    @Test
    fun `中华田园犬的旧存档读档后补上白色底板`() {
        // 底板是 2026-11-27 加的：此前这款风格的窗口完全透壁纸，存档里 backgroundColor = 透明。
        // 读档时若不补齐，桌面上的老组件会继续让正文压在壁纸上。
        val legacy = """
            {
              "presetId": "p_chinese_rural_dog",
              "shape": "CHINESE_RURAL_DOG",
              "backgroundColor": 0,
              "backgroundOpacity": 1.0
            }
        """.trimIndent()
        val migrated = WidgetStyle.fromJsonString(legacy)
        assertEquals("p_chinese_rural_dog", migrated.presetId)
        assertEquals(WidgetShape.CHINESE_RURAL_DOG, migrated.shape)
        assertEquals("旧存档应补成默认白色底板", android.graphics.Color.WHITE, migrated.backgroundColor)

        // 用户自己选过的实色不动（迁移只在底色是全透明时兜底）
        val tinted = legacy.replace("\"backgroundColor\": 0", "\"backgroundColor\": ${android.graphics.Color.rgb(255, 243, 214)}")
        assertEquals(
            "用户选过的底板色不应被覆盖",
            android.graphics.Color.rgb(255, 243, 214),
            WidgetStyle.fromJsonString(tinted).backgroundColor,
        )
    }

    @Test
    fun `在售预设与自定义样式不受回退影响`() {
        // 在售预设原样读回，presetId 不变
        val live = WidgetStyle.fromJsonString(WidgetStyle.DEFAULT.toJsonString())
        assertEquals("p_pure_round", live.presetId)
        // 自定义样式（无 presetId）跳过迁移，字段保持解析值
        val custom = WidgetStyle.fromJsonString("""{"shape":"RECTANGLE","backgroundColor":-1}""")
        assertNull("自定义样式不应被强行赋予预设 id", custom.presetId)
    }
    @Test
    fun `2026-12-24 下架的九款风格读档后迁移到在售替代款`() {
        val removedToReplacement = mapOf(
            "p_plush_forest" to "p_pet_park",
            "p_dream_book" to "p_tear_photo",
            "p_modern_city" to "p_kite_girl",
            "p_romantic" to "p_deep_sea",
            "p_magazine_split" to "p_picture_world",
            "p_dino_dream" to "p_kite_girl",
            "p_seven_days" to "p_hello_penguin",
            "p_popup_reminder" to "p_color_note",
            "p_floating_photo" to "p_card_no2",
        )
        removedToReplacement.forEach { (removedId, replacementId) ->
            val migrated = WidgetStyle.fromJsonString(
                """
                {
                  "presetId": "$removedId",
                  "shape": "REMOVED_SHAPE",
                  "cornerRadiusDp": 9.0,
                  "backgroundOpacity": 0.8,
                  "presetImageResName": "removed_asset"
                }
                """.trimIndent()
            )
            val replacement = WidgetStyle.PRESETS.first { it.presetId == replacementId }
            assertEquals("$removedId 未迁移到 $replacementId", replacementId, migrated.presetId)
            assertEquals("$removedId 应使用替代预设的形状", replacement.shape, migrated.shape)
            assertEquals(
                "$removedId 应使用替代预设的素材",
                replacement.presetImageResName,
                migrated.presetImageResName,
            )
            assertNotEquals("迁移后不应继续引用已删除素材", "removed_asset", migrated.presetImageResName)
            assertEquals(9f, migrated.cornerRadiusDp)
            assertEquals(0.8f, migrated.backgroundOpacity)
        }
    }

    @Test
    fun `2026-12-27 下架的云朵小羊读档后换成小猫咪`() {
        val migrated = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_cloud_sheep",
              "shape": "REMOVED_SHAPE",
              "cornerRadiusDp": 5.0,
              "backgroundOpacity": 0.9,
              "presetImageResName": "cloud_sheep"
            }
            """.trimIndent()
        )
        assertEquals("p_little_kitten", migrated.presetId)
        assertEquals(WidgetShape.LITTLE_KITTEN, migrated.shape)
        assertEquals("little_kitten", migrated.presetImageResName)
        assertNotEquals("迁移后不应继续引用已删除素材", "cloud_sheep", migrated.presetImageResName)
        assertEquals(5f, migrated.cornerRadiusDp)
        assertEquals(0.9f, migrated.backgroundOpacity)
    }

    @Test
    fun `2026-12-28 下架的小黑读档后换成免费款纯色圆角`() {
        val migrated = WidgetStyle.fromJsonString(
            """
            {
              "presetId": "p_xiaohei",
              "shape": "REMOVED_SHAPE",
              "cornerRadiusDp": 5.0,
              "backgroundOpacity": 0.85,
              "presetImageResName": "xiaohei"
            }
            """.trimIndent()
        )
        assertEquals("p_pure_round", migrated.presetId)
        assertEquals(WidgetShape.RECTANGLE, migrated.shape)
        assertNull("迁移后不应继续引用已删除素材", migrated.presetImageResName)
        assertTrue("替代款保持免费", !WidgetStyle.isProPreset(migrated))
        assertEquals(5f, migrated.cornerRadiusDp)
        assertEquals(0.85f, migrated.backgroundOpacity)
    }

}
