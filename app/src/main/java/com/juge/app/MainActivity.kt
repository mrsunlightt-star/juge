package com.juge.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.juge.app.ui.legal.PrivacyPolicyDialog
import com.juge.app.ui.main.MainAppScreen
import com.juge.app.ui.theme.AppPalette
import com.juge.app.ui.theme.LocalAppDarkThemeProgress
import com.juge.app.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.juge.app.data.AppFontSize
import com.juge.app.data.AppPrefs
import com.juge.app.data.DbHelper
import com.juge.app.data.ThemeMode
import com.juge.app.data.TrialManager
import com.juge.app.pay.WebCheckout

class MainActivity : ComponentActivity() {

    companion object {
        private var _dbHelper: DbHelper? = null
        private var _trialManager: TrialManager? = null

        /** 桌面快捷方式（长按图标弹出）的 Intent action */
        const val ACTION_ADD_WIDGET = "com.juge.app.action.ADD_WIDGET"

        /** 重建时带回来的「待固定组件」类型，避免把启动 Intent 再消费一遍 */
        private const val STATE_PENDING_PIN_KIND = "pending_pin_widget_kind"

        /**
         * API 26–28 的导航栏遮罩（系统只在这几个版本要求开启 edge-to-edge 时自行给底色）。
         * 取值与 androidx.activity 的默认 scrim 一致：浅色 90% 白、深色 50% 黑。
         * 必须按 App 持久化的主题（而不是系统日夜）选，否则「系统浅色 + App 深色」下
         * 会出现浅底 + 白色导航栏图标。
         */
        private val NAV_BAR_LIGHT_SCRIM = 0xE6FFFFFF.toInt()
        private val NAV_BAR_DARK_SCRIM = 0x801B1B1B.toInt()
    }

    /** 来自桌面快捷方式的待固定组件类型（big/compact），在 onResume 中消费 */
    private var pendingPinWidgetKind: String? = null

    /** 一键固定不可用时置 true：进 App 后自动切到「个性定制」并展开添加教程 */
    private var startOnAdjustTutorial = false

    /**
     * 网页付款完成后由深度链接带回的一次性 token，待兑换。
     *
     * 用 `mutableStateOf` 而不是普通字段：Compose 侧要观察它变化后触发兑换。
     * 冷启动（onCreate）与运行中（onNewIntent）两条路都会写它 ——
     * singleTask 下用户在浏览器付完款回来走的正是后者。
     */
    private var pendingWebToken by mutableStateOf<String?>(null)

    private val dbHelper: DbHelper get() = _dbHelper!!
    private val trialManager: TrialManager get() = _trialManager!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 所有受支持的 Android 版本统一走 edge-to-edge。
        // Android 15+ 对 targetSdk 35+ 本来就强制，但 Android 7–14 不会自动开启：
        // 不显式调用的话，旧系统上状态栏会盖一条不透明底色、插画不能延伸到状态栏后面，
        // 与 15+ 的视觉和 inset 行为都不一致。主界面顶部/底部安全区由
        // MainScreenBackground 的 Scaffold（systemBars）与各页签的 navigationBarsPadding 消费；
        // 全屏 Dialog 是独立窗口，自己设 decorFitsSystemWindows = false 并处理安全区。
        enableEdgeToEdge()
        if (_dbHelper == null) {
            _dbHelper = DbHelper.getInstance(this)
            _trialManager = TrialManager.getInstance(this)
        }
        // 清理上次编辑残留的临时背景图（超 24h 未提交的），避免孤儿文件长期堆积
        lifecycleScope.launch(Dispatchers.IO) { CropImageHelper.cleanupTempBackgrounds(this@MainActivity) }

        // 夜色模式冷启动防闪：Compose 接管前先按持久化偏好铺窗口底和系统栏图标
        applySettledTheme(AppPrefs.isDarkTheme(this))

        val goToActivate = intent.getBooleanExtra("go_to_activate", false)
        val editConfigId = intent.getLongExtra("config_id", -1L)

        // 网页付款完成后浏览器跳 juge://activate?token=…，冷启动时从这里取。
        // 只在首次创建时读 Intent：重建时系统会把同一个 Intent 原样再送进来，
        // 照读就会把上一轮兑换过的 token 再提交一遍（见 WebCheckout.pendingToken）。
        // 还没兑换完的那一枚靠 onSaveInstanceState 带过来。
        pendingWebToken = WebCheckout.pendingToken(intent, savedInstanceState)

        // 桌面长按图标的「添加组件」快捷方式入口：记下待固定组件，等 onResume 后再拉起系统确认框
        // （部分桌面在 Activity 尚未恢复时会忽略 requestPinAppWidget）
        // 同样只在首次创建时读：重建时系统会把同一个 Intent 再送进来，
        // 照读就会把已经消费过一次的「添加组件」再拉起一遍。
        // 尚未消费的那一条靠 onSaveInstanceState 带过来（见 onSaveInstanceState）。
        pendingPinWidgetKind = savedInstanceState?.getString(STATE_PENDING_PIN_KIND)
            ?: intent?.takeIf { it.action == ACTION_ADD_WIDGET }?.getStringExtra("widget_kind")

        setContent {
            // 主题三态：系统档在组合期解析，浅色/深色直接锁定；偏好落 user_prefs。
            // 系统日夜切换会触发 Activity 重建，这里重新读取生效值，不会停在旧模式。
            var themeMode by remember { mutableStateOf(AppPrefs.themeMode(this@MainActivity)) }
            val isDarkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val changeThemeMode: (ThemeMode) -> Unit = { mode ->
                themeMode = mode
                AppPrefs.setThemeMode(this@MainActivity, mode)
            }

            // 应用内字号三档：持久化在 user_prefs，组合期乘到 fontScale 上。
            // 只影响 sp 文字，dp 间距与触控热区不动；改档位不重建 Activity。
            var fontSizeMode by remember {
                mutableStateOf(AppPrefs.fontSize(this@MainActivity))
            }
            val changeFontSize: (AppFontSize) -> Unit = { size ->
                fontSizeMode = size
                AppPrefs.setFontSize(this@MainActivity, size)
            }

            MyApplicationTheme(darkTheme = isDarkTheme) {
                // 窗口底色和系统栏图标无法参与 Compose 的逐帧颜色动画。等调色板进度真正到终点后再同步，
                // 避免它们先跳到目标模式、内容层仍在渐变而出现一次明暗闪烁。
                val themeProgress = LocalAppDarkThemeProgress.current
                val targetProgress = if (isDarkTheme) 1f else 0f
                LaunchedEffect(isDarkTheme, themeProgress) {
                    if (themeProgress == targetProgress) applySettledTheme(isDarkTheme)
                }

                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = baseDensity.density,
                        // 系统字号缩放基础上再叠加用户三档，二者不互相覆盖。
                        fontScale = baseDensity.fontScale * AppPrefs.fontSizeScale(fontSizeMode),
                    )
                ) {
                    var isPrivacyAccepted by remember {
                        mutableStateOf(AppPrefs.isPrivacyAccepted(this@MainActivity))
                    }

                    PrivacyPolicyDialog(
                        show = !isPrivacyAccepted,
                        onAgree = {
                                AppPrefs.setPrivacyAccepted(this@MainActivity)
                                isPrivacyAccepted = true
                                // 刷新桌面小组件以恢复正常内容
                                ReminderWidgetProvider.triggerUpdateAllWidgets(this)
                            },
                        onReject = {
                            finish()
                        }
                    )
                    if (isPrivacyAccepted) {
                        MainAppScreen(
                            dbHelper = dbHelper,
                            trialManager = trialManager,
                            activity = this@MainActivity,
                            startOnActivate = goToActivate,
                            targetEditConfigId = editConfigId,
                            // 网页付款后浏览器唤起的 token。兑换完立即清空：
                            // 不清的话每次重组都会再发一次兑换请求，而这个接口按来源 IP 限流。
                            webToken = pendingWebToken,
                            onWebTokenConsumed = { pendingWebToken = null },
                            startOnAdjust = startOnAdjustTutorial,
                            startTutorialExpanded = startOnAdjustTutorial,
                            themeMode = themeMode,
                            onThemeModeChange = changeThemeMode,
                            fontSize = fontSizeMode,
                            onFontSizeChange = changeFontSize,
                        )
                    }
                }
            }
        }
    }

    /** 等主题过渡结束后同步窗口底和系统栏（themes.xml 的 windowBackground 是日间值） */
    private fun applySettledTheme(dark: Boolean) {
        val palette = if (dark) AppPalette.Dark else AppPalette.Light
        window.setBackgroundDrawable(
            ColorDrawable(palette.darkBg.toArgb())
        )
        WindowCompat.getInsetsController(window, window.decorView).apply {
            // 主界面状态栏始终压在顶部森林/蓝天插画上，固定使用白色图标保证可读；
            // 全屏 Dialog 的浅色纸面由 DialogSystemBarsFollowTheme 单独回落为深色图标。
            isAppearanceLightStatusBars = false
            // enableEdgeToEdge() 后所有版本的导航栏都是透明的；不显式跟随主题，
            // 深色模式下会留下一排深色图标压在本就深色的抽屉上。
            isAppearanceLightNavigationBars = !dark
        }
        // API 26–28 不能只用透明导航栏：系统不会自动垫对比度遮罩，按 App 实际主题补一层，
        // 与 enableEdgeToEdge() 的默认浅/深 scrim 保持一致。29+ 由系统负责对比度保护。
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            window.navigationBarColor = if (dark) NAV_BAR_DARK_SCRIM else NAV_BAR_LIGHT_SCRIM
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // 还没兑换完的 token 跨重建保留：进程在兑换途中被杀，回来时能接着兑换。
        // 兑换一结束（无论成败）pendingWebToken 就被清空，存进去的是 null，
        // 重建后不会再把用过的 token 提交一遍。
        outState.putString(WebCheckout.STATE_PENDING_TOKEN, pendingWebToken)
        outState.putString(STATE_PENDING_PIN_KIND, pendingPinWidgetKind)
    }

    /**
     * singleTask 下，App 已在后台时浏览器唤起的深度链接会走这里而不是 onCreate。
     *
     * 必须调 `setIntent`：不调的话 getIntent() 一直是旧的启动 Intent，
     * 而很多系统路径（以及后续可能的 onSaveInstanceState 恢复）会读它。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        val token = WebCheckout.extractToken(intent)
        if (token != null) {
            pendingWebToken = token
            return
        }
        // 桌面快捷方式的「添加组件」也可能在运行中到达，与 onCreate 的处理保持一致
        if (intent.action == ACTION_ADD_WIDGET) {
            pendingPinWidgetKind = intent.getStringExtra("widget_kind")
        }
    }

    override fun onResume() {
        super.onResume()
        val kind = pendingPinWidgetKind ?: return
        pendingPinWidgetKind = null
        if (tryRequestPinWidget(kind)) return
        // 一键固定不可用（如 ColorOS 对白名单外的应用会静默拒绝固定请求）：
        // 自动切到「个性定制」页并展开添加教程，引导用户手动添加
        startOnAdjustTutorial = true
        Toast.makeText(this, "当前系统不支持一键添加，已为你打开桌面组件添加教程", Toast.LENGTH_LONG).show()
    }

    /**
     * 尝试拉起系统的固定小组件确认框。返回 true 表示请求已被桌面受理（确认框会展示），
     * false 表示该设备/桌面不支持（需要走教程引导的降级路径）。
     */
    private fun tryRequestPinWidget(widgetKind: String): Boolean {
        // requestPinAppWidget 需要 API 26+
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        // ColorOS/OPPO 系桌面存在组件固定管控：仅系统应用、预装可卸载名单、
        // 持有 oplus.permission.OPLUS_COMPONENT_SAFE 特权或 RUS 云端白名单的应用可用，
        // 其它应用会被静默拒绝（连提示都不显示），因此直接走教程引导
        if (isOplusFamilyDevice()) return false
        val provider = if (widgetKind == "compact") {
            ComponentName(this, ReminderWidgetProviderCompact::class.java)
        } else {
            ComponentName(this, ReminderWidgetProvider::class.java)
        }
        return try {
            getSystemService(AppWidgetManager::class.java)?.requestPinAppWidget(provider, null, null) ?: false
        } catch (t: Throwable) {
            false
        }
    }

    /** 是否为 OPPO/OnePlus/realme 设备（共享同一套 OPlus 桌面与组件管控策略） */
    private fun isOplusFamilyDevice(): Boolean {
        val manufacturer = Build.MANUFACTURER ?: return false
        return manufacturer.contains("oppo", ignoreCase = true) ||
            manufacturer.contains("oneplus", ignoreCase = true) ||
            manufacturer.contains("realme", ignoreCase = true)
    }

}
