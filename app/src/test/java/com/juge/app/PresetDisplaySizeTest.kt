package com.juge.app

import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetStyle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 「最佳显示尺寸」的回归测试（产品规则，2026-10-08）。
 *
 * 规则：App 内预览按每款风格**自己的**最佳显示尺寸出图——4×4 款始终方形、4×3 款 250×180、
 * 4×2 款始终长条，不跟桌面组件的入口/实时尺寸走（尺寸声明在 `WidgetStyle.bestDisplaySize` 上，
 * 每条预设一份；依据是 docs/component-style-guide.md §0.1「一款风格，一个尺寸，一份素材」）。
 *
 * 这里只钉**有外部依据**的取值（文档写明尺寸的 / 方版素材已交付的 / 产品点名的），
 * 其余按素材画布推断的取值不重复一遍——改表时先看这里的失败信息，再改数据。
 */
class PresetDisplaySizeTest {

    private fun sizeOf(presetId: String): WidgetDisplaySize =
        WidgetStyle.PRESETS.firstOrNull { it.presetId == presetId }
            ?.bestDisplaySize
            ?: error("预设 $presetId 不存在")

    @Test
    fun `文档写明尺寸的风格按文档定`() {
        val expected = linkedMapOf(
            // 已下架风格的尺寸条目随之删除，这里只列仍在售的预设。
            // 产品点名：蓝色鲸鱼归类为可爱活泼风格，默认 4:2（设计稿 250×110）
            "p_blue_whale" to WidgetDisplaySize.WIDE_4X2,
            // 4×3 推荐尺寸：书架（设计即 4×3）+ 天气盒子（腔体与正文比例适合 4×3）
            "p_bookshelf" to WidgetDisplaySize.WIDE_4X3,
            "p_weather_box" to WidgetDisplaySize.WIDE_4X3,
            // 明信片行按 4×4 设计：画框卡片族
            "p_winter_palace" to WidgetDisplaySize.SQUARE_4X4,
            "p_deep_sea" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：萌宠乐园的最佳显示尺寸是 4:4
            "p_pet_park" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：中华田园犬 / 熊猫宝宝归类可爱活泼风格，素材原生 2176×1088，默认 4:2
            "p_chinese_rural_dog" to WidgetDisplaySize.WIDE_4X2,
            "p_panda_baby" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：新版春天与小狗归类可爱活泼风格，素材原生 2176×1088，默认 4:2
            "p_spring_dog" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：大眼猫咪归类可爱活泼风格，素材原生 2176×1088，默认 4:2
            "p_big_eye_cat" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：极速归类经典风格，素材原生 2176×1088，默认 4:2
            "p_speed" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：极速机车归类经典风格，素材原生 2172×1086，默认 4:2
            "p_speed_motorcycle" to WidgetDisplaySize.WIDE_4X2,
            // 纸条（p_note_slip）2026-11-29、便签（p_sticky_note）2026-12-05 下架，条目随之删除
            // 产品点名：拟真报纸风归类经典风格，素材原生 2880×1440（2:1），默认 4:2
            "p_newspaper" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：画中世界归类明信片风格，设计稿 250×250、默认 4:4
            "p_picture_world" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：对话归类经典风格，入库后素材 2048×1024、默认 4:2
            "p_dialogue" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：3 号卡片归类明信片风格，设计稿 250×250（`3 号卡片.svg`）、默认 4:4
            "p_card_no3" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：2 号卡片归类经典风格，设计稿 250×120（`2 号卡片.svg`）、默认 4:2
            "p_card_no2" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：你好企鹅归类可爱活泼风格，素材原生 2048×2048、默认 4:4
            "p_hello_penguin" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：彩色便签归类经典风格，设计稿 258×133（`彩色便签.svg`）、默认 4:2
            "p_color_note" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：撕边照片卡归类明信片风格，设计稿 1000×1000（`句阁 · 撕纸图片卡 4×4`）、默认 4:4
            "p_tear_photo" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：放风筝的小女孩归类明信片风格，设计稿 250×250、默认 4:4
            "p_kite_girl" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：帖文归类明信片风格，设计稿 244×254（`帖文.svg`）、默认 4:4
            "p_post" to WidgetDisplaySize.SQUARE_4X4,
            // 产品点名：悬浮直角归类经典风格，设计稿 249×124（`悬浮直角.svg`）、默认 4:2
            "p_floating_right_angle" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：福归类经典风格，设计稿 258×133（`福.svg`）、默认 4:2
            "p_fu" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：花归类经典风格，设计稿 250×121（`花.svg`）、默认 4:2
            "p_flower" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：小猫咪 / 暗夜精灵归类可爱活泼风格，素材 2048×1024、默认 4:2
            "p_little_kitten" to WidgetDisplaySize.WIDE_4X2,
            "p_night_elf" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：奶油闹钟归类经典风格，左侧 38% 时钟栏 + 右侧正文、默认 4:2
            "p_cream_clock" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：5 号卡片归类经典风格，设计稿 250×125（`5 号卡片.svg`）、默认 4:2
            "p_card_no5" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：钉钉归类经典风格，设计稿 252×145（`钉钉 1226.svg`）、默认 4:2
            "p_dingding" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：便签归类经典风格，设计稿 254×129（`便签.svg`）、默认 4:2
            "p_note" to WidgetDisplaySize.WIDE_4X2,
            // 产品点名：落霞与孤鹜齐飞归类明信片风格，设计稿 235×235（`落霞与孤鹜齐飞.svg`）、默认 4:4
            "p_sunset_postcard" to WidgetDisplaySize.SQUARE_4X4,
        )
        for ((presetId, size) in expected) {
            assertEquals("$presetId 的最佳显示尺寸与既定依据不符", size, sizeOf(presetId))
        }
    }

    @Test
    fun `带方版素材的风格一律按 4×4 预览`() {
        // 萌宠乐园（方版是单独的 presetImageResNameSquare 素材）
        val withSquareAsset = WidgetStyle.PRESETS.filter { it.presetImageResNameSquare != null }
        assertEquals("带方版素材的风格数变了，检查尺寸与素材是否配对", 1, withSquareAsset.size)
        withSquareAsset.forEach {
            assertEquals(
                "${it.presetId} 已交付方版素材，最佳显示尺寸应为 4×4",
                WidgetDisplaySize.SQUARE_4X4,
                it.bestDisplaySize,
            )
        }
    }

    @Test
    fun `尺寸不落 JSON：读档时按 presetId 取当前定义`() {
        val petPark = WidgetStyle.PRESETS.first { it.presetId == "p_pet_park" }
        assertFalse(
            "bestDisplaySize 是派生属性，不应写进 JSON",
            petPark.toJsonString().contains("bestDisplaySize"),
        )

        // 老存档（JSON 里没有这个字段）读出来也要是 4×4，老组件不必重新套用预设
        val legacyJson = JSONObject(petPark.toJsonString()).toString()
        assertEquals(WidgetDisplaySize.SQUARE_4X4, WidgetStyle.fromJsonString(legacyJson).bestDisplaySize)
    }

    @Test
    fun `用户微调风格不影响最佳显示尺寸`() {
        val petPark = WidgetStyle.PRESETS.first { it.presetId == "p_pet_park" }
        val tweaked = petPark.copy(fontSizeSp = 30f, cornerRadiusDp = 4f, fontBold = true)
        assertEquals(WidgetDisplaySize.SQUARE_4X4, tweaked.bestDisplaySize)
        assertEquals(
            "微调并往返 JSON 后仍应为 4×4",
            WidgetDisplaySize.SQUARE_4X4,
            WidgetStyle.fromJsonString(tweaked.toJsonString()).bestDisplaySize,
        )
    }

    @Test
    fun `没有 presetId 的样式按 4×2 兜底`() {
        assertEquals(WidgetDisplaySize.WIDE_4X2, WidgetStyle().bestDisplaySize)
        val legacy = WidgetStyle.fromJsonString("""{"shape":"RECTANGLE","fontSizeSp":30}""")
        assertEquals(WidgetDisplaySize.WIDE_4X2, legacy.bestDisplaySize)
    }

    @Test
    fun `尺寸枚举与组件入口声明一致`() {
        // 4×2 / 4×4 预览位图按这两个尺寸渲染，必须与 widget_info*.xml 的 minWidth/minHeight 对得上；
        // 4×3 只作为部分代码/矢量风格的推荐尺寸，没有独立桌面入口。
        assertEquals(250 to 110, WidgetDisplaySize.WIDE_4X2.widthDp to WidgetDisplaySize.WIDE_4X2.heightDp)
        assertEquals(250 to 180, WidgetDisplaySize.WIDE_4X3.widthDp to WidgetDisplaySize.WIDE_4X3.heightDp)
        assertEquals(250 to 250, WidgetDisplaySize.SQUARE_4X4.widthDp to WidgetDisplaySize.SQUARE_4X4.heightDp)
    }
}
