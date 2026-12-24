package com.juge.app

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.juge.app.data.AppPrefs
import com.juge.app.data.ThemeMode
import com.juge.app.ui.AddColorPresetButton
import com.juge.app.ui.CheckChip
import com.juge.app.ui.ColorPickerDialog
import com.juge.app.ui.main.MineTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 无障碍语义回归（2026-12 UI 审查 P1-1 / P2-2）。
 *
 * 钉住几类读屏用户依赖、但纯视觉截图看不出来的语义：
 * - 自绘「+」添加颜色按钮必须同时有名称与 [Role.Button]（只有 onClickLabel 不够）；
 * - 取色弹窗的饱和度/明度取色板与色相条要能报当前值（stateDescription +
 *   progressBarRangeInfo），并能通过自定义动作调节——这是读屏用户的唯一操作通路；
 * - 复选胶囊、单选胶囊、开关分别报 [Role.Checkbox] / [Role.RadioButton] / [Role.Switch]
 *   及选中 / 开关状态。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccessibilitySemanticsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `添加颜色按钮暴露名称_按钮角色与点击动作`() {
        var clicks = 0
        compose.setContent {
            MyApplicationTheme {
                AddColorPresetButton(
                    onClick = { clicks++ },
                    contentDescription = "添加字体颜色",
                )
            }
        }

        val button = compose.onNodeWithContentDescription("添加字体颜色")
        button.assertIsDisplayed()
        button.assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        )
        button.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("添加字体颜色"),
            )
        )
        button.assertHasClickAction()
        assertEquals(
            "onClickLabel 应保留为动作提示",
            "添加字体颜色",
            button.fetchSemanticsNode().config[SemanticsActions.OnClick].label,
        )

        button.performClick()
        compose.waitForIdle()
        assertEquals("按钮点击应触发一次回调", 1, clicks)
    }

    @Test
    fun `取色板与色相条可由读屏读取当前值并通过自定义动作调节`() {
        compose.setContent {
            MyApplicationTheme {
                ColorPickerDialog(
                    show = true,
                    title = "添加字体颜色预设",
                    initialColor = 0xFF42B8EC.toInt(),
                    onDismiss = {},
                    onConfirm = {},
                )
            }
        }
        compose.waitForIdle()

        val panel = compose.onNodeWithContentDescription("饱和度与明度取色板")
        panel.assertIsDisplayed()
        val panelNode = panel.fetchSemanticsNode()
        val panelBefore = panelNode.config[SemanticsProperties.StateDescription]
        assertTrue("取色板应报饱和度/明度：$panelBefore", panelBefore.startsWith("饱和度 "))
        assertEquals(0f..1f, panelNode.config[SemanticsProperties.ProgressBarRangeInfo].range)
        val panelActions = panelNode.config[SemanticsActions.CustomActions]
        assertEquals(
            listOf("加大饱和度", "减小饱和度", "提高明度", "降低明度"),
            panelActions.map { it.label },
        )
        compose.runOnIdle {
            assertTrue(panelActions.first { it.label == "加大饱和度" }.action())
        }
        compose.waitForIdle()
        val panelAfter = compose.onNodeWithContentDescription("饱和度与明度取色板")
            .fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertNotEquals("自定义动作应改变饱和度描述", panelBefore, panelAfter)

        val hue = compose.onNodeWithContentDescription("色相")
        hue.assertIsDisplayed()
        val hueNode = hue.fetchSemanticsNode()
        val hueBefore = hueNode.config[SemanticsProperties.StateDescription]
        assertTrue("色相条应报当前度数：$hueBefore", hueBefore.startsWith("色相 "))
        assertEquals(0f..360f, hueNode.config[SemanticsProperties.ProgressBarRangeInfo].range)
        val hueActions = hueNode.config[SemanticsActions.CustomActions]
        assertEquals(
            listOf("色相增加 15 度", "色相减少 15 度"),
            hueActions.map { it.label },
        )
        compose.runOnIdle {
            assertTrue(hueActions.first { it.label == "色相增加 15 度" }.action())
        }
        compose.waitForIdle()
        val hueAfter = compose.onNodeWithContentDescription("色相")
            .fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertNotEquals("自定义动作应改变色相描述", hueBefore, hueAfter)
    }

    @Test
    fun `复选与单选胶囊分别报告角色与选中状态`() {
        var bold by mutableStateOf(false)
        compose.setContent {
            MyApplicationTheme {
                Column {
                    CheckChip(
                        checked = bold,
                        label = "加粗",
                        onClick = { bold = !bold },
                    )
                    CheckChip(
                        checked = false,
                        label = "金句字体",
                        onClick = {},
                        showCheckBox = false,
                    )
                }
            }
        }

        val checkbox = compose.onNode(
            hasText("加粗") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        )
        checkbox.assertIsDisplayed()
        checkbox.assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
        checkbox.performClick()
        compose.waitForIdle()
        checkbox.assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))

        val radio = compose.onNode(
            hasText("金句字体") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        )
        radio.assertIsDisplayed()
        radio.assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    @Test
    fun `开关控件报告 Switch 角色与开关状态`() {
        compose.setContent {
            MyApplicationTheme {
                MineTabContent(
                    isActivated = true,
                    themeMode = ThemeMode.LIGHT,
                    activationRecord = null,
                    isRecovering = false,
                    isExportingQuotes = false,
                    onThemeModeChange = {},
                    onActivate = {},
                    onRecover = {},
                    onExportQuotes = {},
                    onOpenDoc = {},
                    isSolidAdjustSheet = false,
                    onSolidAdjustSheetChange = {},
                )
            }
        }

        val toggle = compose.onNode(
            hasText("抽屉实底", substring = true) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        )
        toggle.performScrollTo()
        toggle.assertIsDisplayed()
        toggle.assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off)
        )
        toggle.assertIsOff()
    }
}

/**
 * 主界面三页签可点击节点名称审计。
 *
 * TalkBack 用户靠节点名称区分图标按钮；自定义控件漏挂 contentDescription 时，
 * 读屏只会念出一个没有名字的「按钮」（2026-12 审查：添加颜色「+」正是这样漏掉的）。
 * 这里遍历主界面三个页签的合并语义树：凡是带点击动作的节点，必须有文本或无障碍名称。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainClickableLabelAuditTest {

    @get:Rule(order = 0)
    val acceptPrivacy = object : ExternalResource() {
        override fun before() {
            AppPrefs.setPrivacyAccepted(RuntimeEnvironment.getApplication())
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun collectUnlabeledClickables(node: SemanticsNode, out: MutableList<String>) {
        val cfg = node.config
        val click = cfg.getOrNull(SemanticsActions.OnClick)
        if (click != null && click.action != null) {
            val texts = cfg.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()
            val descriptions = cfg.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList()
            if (texts.none { it.isNotBlank() } && descriptions.none { it.isNotBlank() }) {
                out += "id=${node.id} bounds=${node.boundsInRoot} role=${cfg.getOrNull(SemanticsProperties.Role)}"
            }
        }
        node.children.forEach { collectUnlabeledClickables(it, out) }
    }

    private fun audit(tab: String): List<String> {
        compose.waitForIdle()
        val out = mutableListOf<String>()
        collectUnlabeledClickables(compose.onRoot().fetchSemanticsNode(), out)
        return out.map { "[$tab] $it" }
    }

    /** 等金句库异步加载完成，避免把首帧的空列表当成「没有无名节点」 */
    private fun waitForLibraryLoaded() {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            compose.waitForIdle()
            val found = compose.onAllNodesWithText("life is hard", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
            if (found) return
            Thread.sleep(50)
        }
        error("等待金句库加载超时")
    }

    @Test
    fun `主界面三个页签的可点击节点都有文本或无障碍名称`() {
        waitForLibraryLoaded()
        val problems = mutableListOf<String>()
        problems += audit("跃然纸上")
        compose.onNodeWithText("个性定制").performClick()
        problems += audit("个性定制")
        compose.onNodeWithText("我的").performClick()
        problems += audit("我的")

        assertTrue(
            "存在没有名称的可点击节点：\n${problems.joinToString("\n")}",
            problems.isEmpty()
        )
    }
}
