package com.juge.app.data

import android.content.Context
import android.content.res.Configuration

/** 主题模式：跟随系统 / 强制浅色 / 强制深色。 */
enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(value: String?): ThemeMode? =
            entries.firstOrNull { it.storageValue == value }
    }
}

/**
 * 应用内字号三档。与鸿蒙版 `AppFontSize` 同名同值，两端偏好语义保持一致。
 *
 * 只缩放界面文字（sp），不改 dp 尺寸：图标、间距与触控热区仍按原设计档位走，
 * 避免大字号把固定高度的行撑破。
 */
enum class AppFontSize(val storageValue: String) {
    SMALL("small"),
    STANDARD("standard"),
    LARGE("large");

    companion object {
        fun fromStorage(value: String?): AppFontSize? =
            entries.firstOrNull { it.storageValue == value }
    }
}

/**
 * 本地偏好分区。
 *
 * 原先所有键都塞在 app_settings 一个文件里，导致「隐私同意状态不参与备份」只能整包排除，
 * 顺带把用户自定义颜色也一起排掉了。现在拆成两个文件：
 * - consent_prefs：隐私同意（含同意版本）、遗留迁移标记 —— 敏感，不随系统备份
 * - user_prefs：用户自定义字体色/背景色/文字背景色 —— 属于用户资产，随备份恢复
 *
 * 首次访问会把旧 app_settings 里的键搬迁过来：老用户不会丢颜色，也不会被重新弹隐私协议。
 */
object AppPrefs {

    private const val LEGACY_PREFS = "app_settings"
    private const val CONSENT_PREFS = "consent_prefs"
    private const val USER_PREFS = "user_prefs"

    /**
     * 当前隐私政策版本。政策文案有实质变更时更新此值，App 会重新向用户展示并征求同意。
     *
     * 2026-12-07：按代码实际行为重写——补上「设备标识」「OpenID 而非用户号」「VIBRATE 权限」
     * 「通知留档 / 备份 / 日志的保存期限」「Markdown 导出」，并修正「回跳凭据 10 分钟有效」。
     * 老用户升级后会重新看到一次隐私弹窗，这是预期的。
     *
     * 2026-12-17：新增「通过系统文件选择器读取用户明确选择的 Markdown/文本文件用于导入金句」
     * 的本地处理说明；同样需要让老用户重新看到并同意新版本。
     */
    const val CURRENT_PRIVACY_VERSION = "2026-12-17"

    /**
     * 拆分区（app_settings → consent_prefs）之前，用户实际同意过的最后一版政策。
     *
     * 迁移时**只能**沿用这个历史版本，不能写 [CURRENT_PRIVACY_VERSION]：
     * 从 1.0/1.1 直接升级到当前版本的用户，会跨过 2026-12-07 的实质性政策变更
     * （设备标识、OpenID、SDK 采集范围、保存期限），必须重新看到一次同意弹窗。
     * 早先这里写的是 CURRENT，导致这批用户被静默视为已同意新政策。
     */
    private const val PRIVACY_VERSION_BEFORE_SPLIT = "2026-10-02"

    private const val KEY_PRIVACY_VERSION = "privacy_accepted_version"
    private const val KEY_LEGACY_MIGRATION_DONE = "legacy_migration_done"
    private const val KEY_MIGRATED = "legacy_split_done"
    /** 拆分区时旧 app_settings 是否存在过任何键：区分「升级安装」与「全新安装」 */
    private const val KEY_HAD_LEGACY_DATA = "had_legacy_app_settings"
    /** 旧版夜色模式开关（false=日间）。仅用于迁移到 [KEY_THEME_MODE]，不再写入 */
    private const val KEY_THEME_DARK = "ui_theme_dark"
    /** 三段主题模式（system/light/dark）。用户外观偏好，与颜色预设同类，随备份恢复 */
    private const val KEY_THEME_MODE = "ui_theme_mode"
    /** 应用内字号三档（small/standard/large），与主题同属外观偏好，随备份恢复 */
    private const val KEY_FONT_SIZE = "ui_font_size"

    /**
     * 抽屉材质灰度开关（补丁 5）：true = 实底，false = 退回毛玻璃。
     *
     * 只服务 Design Lab 包真机对照；正式包读不到这个键也恒走实底。
     * 默认 true，与方案口径一致——毛玻璃每帧实时模糊整屏，低端机可感。
     */
    private const val KEY_SOLID_ADJUST_SHEET = "ui_solid_adjust_sheet"

    /** 实验期遗留的色板选择键：色板已定为单一方案，只做一次性清理 */
    private const val KEY_LEGACY_PALETTE_STYLE = "ui_palette_style"

    /**
     * 用户是否已经成功添加过桌面组件。
     *
     * 教程卡只在首次上手时出现；一旦检测到任何组件就永久收起，之后即使用户把组件
     * 全部删掉也不再回来——否则老用户会反复看到「怎么添加组件」，像第一次安装。
     */
    private const val KEY_WIDGET_TUTORIAL_DONE = "widget_tutorial_done"


    // 旧 app_settings 中属于「用户资产」的键，迁移到 user_prefs
    private val USER_KEYS = listOf(
        "user_font_color_presets",
        "user_background_color_presets",
        "hidden_font_color_presets",
        "hidden_background_color_presets"
    )

    fun consent(context: Context) =
        context.applicationContext.getSharedPreferences(CONSENT_PREFS, Context.MODE_PRIVATE)

    fun user(context: Context) =
        context.applicationContext.getSharedPreferences(USER_PREFS, Context.MODE_PRIVATE)

    /** 把旧 app_settings 的键搬迁到新分区，幂等。 */
    fun migrateLegacyIfNeeded(context: Context) {
        val app = context.applicationContext
        // 清掉实验分支遗留的色板键（ui_palette_style）：多套色板已下线，
        // 留着会让偏好文件里长期存一个没有任何代码读取的孤儿键。
        // 仅在键存在时写一次，避免每次启动都产生一次无意义的提交。
        val userPrefs = user(app)
        if (userPrefs.contains(KEY_LEGACY_PALETTE_STYLE)) {
            userPrefs.edit().remove(KEY_LEGACY_PALETTE_STYLE).apply()
        }
        val consent = consent(app)
        if (consent.getBoolean(KEY_MIGRATED, false)) return
        val legacy = app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)

        val consentEdit = consent.edit()
        // 老用户已同意过隐私政策：沿用其同意状态，但只能记为“当时那一版”。
        // 如果当前政策已经变更，isPrivacyAccepted 会为 false，重新弹窗；
        // 若当前政策与历史版本相同，则不会因为一次纯存储拆分而重复打扰。
        if (legacy.getBoolean("privacy_accepted", false)) {
            consentEdit.putString(KEY_PRIVACY_VERSION, PRIVACY_VERSION_BEFORE_SPLIT)
        }
        if (legacy.contains(KEY_LEGACY_MIGRATION_DONE)) {
            consentEdit.putBoolean(KEY_LEGACY_MIGRATION_DONE, legacy.getBoolean(KEY_LEGACY_MIGRATION_DONE, false))
        }
        // 旧 app_settings 存在过任何键 = 这次是升级安装、带着老版本的数据；
        // 全新安装这个文件根本不存在。老用户升级时 reminders 里才有「值得导入」的内容，
        // 全新安装只有种子数据（见 DbHelper.migrateLegacyDataIfNeeded）
        val hadLegacyData = legacyContainsAnyKey(legacy)
        consentEdit.putBoolean(KEY_HAD_LEGACY_DATA, hadLegacyData)
        consentEdit.putBoolean(KEY_MIGRATED, true).apply()

        val userEdit = user(app).edit()
        USER_KEYS.forEach { key ->
            legacy.getString(key, null)?.let { userEdit.putString(key, it) }
        }
        userEdit.apply()
    }

    /** 用户是否已同意「当前版本」的隐私政策。 */
    fun isPrivacyAccepted(context: Context): Boolean {
        migrateLegacyIfNeeded(context)
        return consent(context).getString(KEY_PRIVACY_VERSION, null) == CURRENT_PRIVACY_VERSION
    }

    fun setPrivacyAccepted(context: Context) {
        consent(context).edit().putString(KEY_PRIVACY_VERSION, CURRENT_PRIVACY_VERSION).apply()
    }

    fun isLegacyMigrationDone(context: Context): Boolean {
        migrateLegacyIfNeeded(context)
        return consent(context).getBoolean(KEY_LEGACY_MIGRATION_DONE, false)
    }

    /**
     * 装机时是否带着老版本的数据（升级安装）：由 [migrateLegacyIfNeeded] 在首次拆分时记下。
     * 用于把「老用户升级 → 导入 reminders」与「全新安装 → 只放默认卡片」区分开。
     */
    fun isLegacyInstall(context: Context): Boolean {
        migrateLegacyIfNeeded(context)
        return consent(context).getBoolean(KEY_HAD_LEGACY_DATA, false)
    }

    fun setLegacyMigrationDone(context: Context) {
        consent(context).edit().putBoolean(KEY_LEGACY_MIGRATION_DONE, true).apply()
    }

    /**
     * 当前主题模式。
     *
     * 默认浅色而不是跟随系统：老版本只有「日间 / 夜色」两态且默认日间，升级后
     * 不能因为新增了系统档就让深色设备用户突然整屏变黑。旧布尔键按 true→深色、
     * false→浅色迁移；用户主动选过系统档之后才真正跟随系统。
     */
    fun themeMode(context: Context): ThemeMode {
        val prefs = user(context)
        ThemeMode.fromStorage(prefs.getString(KEY_THEME_MODE, null))?.let { return it }
        if (prefs.contains(KEY_THEME_DARK)) {
            return if (prefs.getBoolean(KEY_THEME_DARK, false)) ThemeMode.DARK else ThemeMode.LIGHT
        }
        return ThemeMode.LIGHT
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        user(context).edit()
            .putString(KEY_THEME_MODE, mode.storageValue)
            .remove(KEY_THEME_DARK)
            .apply()
    }

    /** 当前应用内字号。默认「标准」，旧版本没有这个键也不会改变现有观感。 */
    fun fontSize(context: Context): AppFontSize =
        AppFontSize.fromStorage(user(context).getString(KEY_FONT_SIZE, null))
            ?: AppFontSize.STANDARD

    fun setFontSize(context: Context, size: AppFontSize) {
        user(context).edit().putString(KEY_FONT_SIZE, size.storageValue).apply()
    }

    /** 三档偏好换算成 Compose 的 fontScale 倍率（与鸿蒙版 0.9 / 1.0 / 1.15 对齐）。 */
    fun fontSizeScale(size: AppFontSize): Float = when (size) {
        AppFontSize.SMALL -> 0.9f
        AppFontSize.LARGE -> 1.15f
        AppFontSize.STANDARD -> 1f
    }

    /** 解析后的实际夜间状态：系统档读取当前 uiMode，其余两档直接对应。 */
    fun isDarkTheme(context: Context): Boolean = when (themeMode(context)) {
        ThemeMode.SYSTEM ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    /** 定制页抽屉是否为实底（默认是）。见 [KEY_SOLID_ADJUST_SHEET]。 */
    fun isSolidAdjustSheet(context: Context): Boolean =
        user(context).getBoolean(KEY_SOLID_ADJUST_SHEET, true)

    fun setSolidAdjustSheet(context: Context, solid: Boolean) {
        user(context).edit().putBoolean(KEY_SOLID_ADJUST_SHEET, solid).apply()
    }

    /** 是否已经完成过「添加桌面组件」这一步（检测到过至少一个组件即算完成）。 */
    fun isWidgetTutorialDone(context: Context): Boolean =
        user(context).getBoolean(KEY_WIDGET_TUTORIAL_DONE, false)

    fun setWidgetTutorialDone(context: Context) {
        user(context).edit().putBoolean(KEY_WIDGET_TUTORIAL_DONE, true).apply()
    }


    /** 旧 app_settings 里有没有任何键（隐私同意/迁移标记/颜色都算） */
    private fun legacyContainsAnyKey(legacy: android.content.SharedPreferences): Boolean {
        val keys = listOf("privacy_accepted", KEY_LEGACY_MIGRATION_DONE, *USER_KEYS.toTypedArray())
        return keys.any { legacy.contains(it) }
    }
}
