package com.juge.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.juge.app.data.DbHelper
import com.juge.app.data.ThemeMode
import com.juge.app.data.TrialManager
import com.juge.app.pay.ProProduct
import com.juge.app.ui.main.MineTabContent
import com.juge.app.ui.main.ProActivationDialog
import com.juge.app.ui.main.formatActivationTime
import com.juge.app.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 会员入口的三个落点：「我的」页两态、付费墙、找回入口。
 *
 * 产品规则（2026-12 合并付费墙信息后）：
 * - **未激活**：「我的」页会员卡直接展示权益与付款说明，支付按钮直接拉起支付宝；
 *   付费墙仍保留给「选中会员风格」和浏览器回跳等入口；
 * - **已激活**：卡片默认收起为一行头部，点开查看购买时间、授权范围与找回入口，
 *   不再出现支付按钮；
 * - **付费墙**：主按钮是「支付宝支付」，次要入口是「已购买过？用支付宝找回」。
 *
 * 只断言语义节点，不做截图基线：整屏截图由 [MainUiBaselineTest] 覆盖主界面本身。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProEntryUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    private fun setMinePage(
        isActivated: Boolean,
        onOpenPro: () -> Unit,
        onRecover: () -> Unit = {},
        onOpenRedeem: (() -> Unit)? = null,
        onImportQuotes: () -> Unit = {},
        onExportQuotes: () -> Unit = {},
        onDebugMembershipChange: ((Boolean) -> Unit)? = null,
    ) {
        compose.setContent {
            MyApplicationTheme {
                // 2026-12 定案：激活入口从页签行收进「我的」，会员卡是第一块内容。
                MineTabContent(
                    isActivated = isActivated,
                    themeMode = ThemeMode.LIGHT,
                    activationRecord = TrialManager.ActivationRecord(
                        activatedAt = 1_767_000_000_000L,
                        payMethod = "支付宝",
                    ).takeIf { isActivated },
                    isRecovering = false,
                    isExportingQuotes = false,
                    onThemeModeChange = {},
                    onActivate = onOpenPro,
                    onRecover = onRecover,
                    onOpenRedeem = onOpenRedeem,
                    onImportQuotes = onImportQuotes,
                    onExportQuotes = onExportQuotes,
                    onOpenDoc = {},
                    onDebugMembershipChange = onDebugMembershipChange,
                )
            }
        }
    }

    private fun setDialog(
        isActivated: Boolean = false,
        isRecovering: Boolean = false,
        onActivate: () -> Unit = {},
        onRecover: () -> Unit = {},
        onOpenRedeem: () -> Unit = {},
    ) {
        compose.setContent {
            MyApplicationTheme {
                ProActivationDialog(
                    show = true,
                    isActivated = isActivated,
                    isRecovering = isRecovering,
                    onActivate = onActivate,
                    onRecover = onRecover,
                    onDismiss = {},
                    onOpenRedeem = onOpenRedeem,
                )
            }
        }
    }

    @Test
    fun `未激活时我的页显示待激活与支付按钮`() {
        var openedPro = false
        setMinePage(isActivated = false, onOpenPro = { openedPro = true })

        compose.onNodeWithText("免费版").assertIsDisplayed()
        compose.onNodeWithText("待激活").assertIsDisplayed()
        compose.onNodeWithText("支付宝支付 ${ProProduct.PRICE_TEXT}").performClick()
        assertTrue(openedPro)
    }

    @Test
    fun `未激活会员卡展示权益与付款说明`() {
        setMinePage(isActivated = false, onOpenPro = {})

        compose.onNodeWithText("✓ 解锁全部内置卡片风格，后续新增免费更新").assertIsDisplayed()
        // 导出属于本机数据的通用能力，已从 PRO 权益里移出
        compose.onNodeWithText("✓ 导出全部金句为 Markdown 文件").assertDoesNotExist()
        // 付款会跳出 App，卡片上必须提前说清楚（原先写在付费墙里）
        compose.onNodeWithText("打开浏览器付款", substring = true).assertIsDisplayed()
    }

    @Test
    fun `未激活时我的页提供激活码直达入口`() {
        var openedRedeem = false
        setMinePage(
            isActivated = false,
            onOpenPro = {},
            onOpenRedeem = { openedRedeem = true },
        )

        compose.onNodeWithText("已有激活码？去激活").assertIsDisplayed().performClick()
        assertTrue("会员区应能直接打开激活码兑换弹窗", openedRedeem)
    }

    @Test
    fun `已激活时我的页展示永久会员与购买信息`() {
        setMinePage(isActivated = true, onOpenPro = {}, onOpenRedeem = {})

        compose.onNodeWithText("永久会员").assertIsDisplayed()
        compose.onNodeWithText("PRO 永久会员").assertDoesNotExist()
        compose.onNodeWithText("已激活").assertIsDisplayed()
        // 明细默认收起：头部只留名称、状态与箭头，点开后才展示购买信息
        compose.onNodeWithText("购买时间").assertDoesNotExist()
        compose.onNodeWithText("永久，无订阅费用").assertDoesNotExist()
        compose.onNodeWithText("永久会员").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("购买时间").assertIsDisplayed()
        compose.onNodeWithText("永久，无订阅费用").assertIsDisplayed()
        compose.onNodeWithText("授权范围").assertIsDisplayed()
        compose.onNodeWithText("支付宝支付 ${ProProduct.PRICE_TEXT}").assertDoesNotExist()
        compose.onNodeWithText("已有激活码？去激活").assertDoesNotExist()
    }

    @Test
    fun `已激活会员卡明细可以收起再展开`() {
        setMinePage(isActivated = true, onOpenPro = {})

        compose.onNodeWithText("购买时间").assertDoesNotExist()
        compose.onNodeWithText("永久会员").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("购买时间").assertIsDisplayed()

        compose.onNodeWithText("永久会员").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("购买时间").assertDoesNotExist()
    }

    @Test
    fun `付费墙同时提供购买与找回两个动作`() {
        var activated = false
        var recovered = false
        setDialog(onActivate = { activated = true }, onRecover = { recovered = true })

        compose.onNodeWithText("支付宝支付 ${ProProduct.PRICE_TEXT}").assertIsDisplayed()
        compose.onNodeWithText("已购买过？用支付宝找回").assertIsDisplayed()
        compose.onNodeWithText("✓ 导出全部金句为 Markdown 文件").assertDoesNotExist()

        compose.onNodeWithText("已购买过？用支付宝找回").performClick()
        assertTrue(recovered)
        assertFalse("点找回不应同时触发购买", activated)
    }

    @Test
    fun `付费墙给出自动回跳失败时的激活码兜底入口`() {
        var openedRedeem = false
        setDialog(onOpenRedeem = { openedRedeem = true })

        // 文案必须点明失败场景（「付完没自动回来」）：
        // 只写「已有激活码」，刚付完款却没生效的用户不会意识到这是自己的路
        compose.onNodeWithText("付完没自动回来？用激活码激活").assertIsDisplayed()
        compose.onNodeWithText("付完没自动回来？用激活码激活").performClick()
        assertTrue("兜底入口必须能打开激活码弹窗", openedRedeem)
    }

    @Test
    fun `已激活时付费墙只显示会员状态`() {
        setDialog(isActivated = true)

        compose.onNodeWithText("✨ 您已是 PRO 会员，感谢支持！").assertIsDisplayed()
        compose.onNodeWithText("支付宝支付 ${ProProduct.PRICE_TEXT}").assertDoesNotExist()
        compose.onNodeWithText("已购买过？用支付宝找回").assertDoesNotExist()
        // 已是会员还展示「付完没自动回来」只会让人以为自己没买成功
        compose.onNodeWithText("付完没自动回来？用激活码激活").assertDoesNotExist()
    }

    @Test
    fun `找回进行中按钮置忙且不可重复点击`() {
        var recovered = false
        setDialog(isRecovering = true, onRecover = { recovered = true })

        compose.onNodeWithText("正在核验…").assertIsDisplayed()
        compose.onNodeWithText("正在核验…").performClick()
        assertFalse(recovered)
    }

    // ==================== 「我的」页：已激活状态 ====================

    @Test
    fun `已激活会员卡展示购买时间与激活方式`() {
        val activatedAt = 1_767_000_000_000L
        setMinePage(isActivated = true, onOpenPro = {})

        compose.onNodeWithText("永久会员").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("已激活").assertIsDisplayed()
        compose.onNodeWithText("永久，无订阅费用").assertIsDisplayed()
        // 标签必须是「购买时间」：换机找回时它显示的是当初付款的时间，不是找回的时间
        compose.onNodeWithText("购买时间").assertIsDisplayed()
        compose.onNodeWithText(formatActivationTime(activatedAt)).assertIsDisplayed()
        compose.onNodeWithText("支付宝").assertIsDisplayed()
        compose.onNodeWithText("一台设备，换机可用支付宝找回迁移").assertIsDisplayed()
    }

    @Test
    fun `会员卡提供真正的支付宝找回按钮`() {
        var recovered = false
        setMinePage(isActivated = true, onOpenPro = {}, onRecover = { recovered = true })

        compose.onNodeWithText("永久会员").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("已购买过？用支付宝找回").assertIsDisplayed()
        compose.onNodeWithText("已购买过？用支付宝找回").performClick()
        assertTrue("提示旁边的找回按钮必须可点", recovered)
    }

    @Test
    fun `会员卡找回进行中时置忙`() {
        var recovered = false
        compose.setContent {
            MyApplicationTheme {
                MineTabContent(
                    isActivated = true,
                    themeMode = ThemeMode.LIGHT,
                    activationRecord = TrialManager.ActivationRecord(
                        activatedAt = 1_767_000_000_000L,
                        payMethod = "支付宝",
                    ),
                    isRecovering = true,
                    isExportingQuotes = false,
                    onThemeModeChange = {},
                    onActivate = {},
                    onRecover = { recovered = true },
                    onExportQuotes = {},
                    onOpenDoc = {},
                )
            }
        }

        compose.onNodeWithText("永久会员").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("正在核验…").assertIsDisplayed()
        compose.onNodeWithText("正在核验…").performClick()
        assertFalse("核验中不能重复发起找回", recovered)
    }

    @Test
    fun `金句导入导出不依赖 PRO 激活并从同一个入口进入`() {
        var imported = false
        var exported = false
        setMinePage(
            isActivated = false,
            onOpenPro = {},
            onImportQuotes = { imported = true },
            onExportQuotes = { exported = true },
        )

        compose.onNodeWithText("金句导入/导出").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Markdown / 文本文件").assertIsDisplayed()
        compose.onNodeWithText("金句导入/导出").performClick()
        compose.onNodeWithText("导入金句").performClick()
        assertTrue("免费用户也应能导入本机金句", imported)

        compose.onNodeWithText("金句导入/导出").performClick()
        compose.onNodeWithText("导出金句").performClick()
        assertTrue("免费用户也应能导出本机金句", exported)
    }

    @Test
    fun `更早版本激活没有记录时给出说明而不是空白`() {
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
                )
            }
        }

        compose.onNodeWithText("永久会员").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("已激活").assertIsDisplayed()
        compose.onNodeWithText("更早版本激活，未记录").assertIsDisplayed()
    }

    @Test
    fun `调试会员状态开关仅在提供回调时出现并回传切换`() {
        setMinePage(isActivated = true, onOpenPro = {})
        compose.onNodeWithText("会员状态").assertDoesNotExist()
    }

    @Test
    fun `调试会员状态开关可切到非会员界面`() {
        var changed: Boolean? = null
        setMinePage(
            isActivated = true,
            onOpenPro = {},
            onDebugMembershipChange = { changed = it },
        )

        compose.onNodeWithText("会员状态").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("会员").assertIsDisplayed()
        compose.onNodeWithText("会员状态").performClick()
        assertFalse("开关应回传切到非会员", changed ?: true)
    }
}
