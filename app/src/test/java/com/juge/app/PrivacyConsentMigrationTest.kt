package com.juge.app

import android.content.Context
import com.juge.app.data.AppPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 隐私同意状态跨分区迁移。
 *
 * 背景：早期版本把 `privacy_accepted` 存在 `app_settings`，拆分区时迁到
 * `consent_prefs` 并只保留布尔值。迁移代码不能把“当年同意过”直接改写成
 * “同意当前版本”——否则从 1.0/1.1 直接升级、跨过 2026-12-07 政策变更的用户
 * 会永远看不到新的告知弹窗。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrivacyConsentMigrationTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPrefs() {
        listOf("app_settings", "consent_prefs", "user_prefs").forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun seedLegacyAccepted() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("privacy_accepted", true)
            .commit()
    }

    @Test
    fun `跨过拆分区升级会重新展示当前政策`() {
        seedLegacyAccepted()

        assertFalse(
            "旧版同意过不等于同意 2026-12-07 版政策，必须重新弹窗",
            AppPrefs.isPrivacyAccepted(context),
        )
    }

    @Test
    fun `重新同意后只认当前版本`() {
        seedLegacyAccepted()
        assertFalse(AppPrefs.isPrivacyAccepted(context))

        AppPrefs.setPrivacyAccepted(context)
        assertTrue(AppPrefs.isPrivacyAccepted(context))
    }

    @Test
    fun `已迁移过的用户不会被第二次迁移改写`() {
        seedLegacyAccepted()
        assertFalse(AppPrefs.isPrivacyAccepted(context))
        AppPrefs.setPrivacyAccepted(context)

        // 再跑一次迁移：KEY_MIGRATED 已置位，不得把当前同意降回历史版本
        AppPrefs.migrateLegacyIfNeeded(context)

        assertTrue(AppPrefs.isPrivacyAccepted(context))
    }

    @Test
    fun `同意过 2026-12-07 旧版政策的用户会重新看到弹窗`() {
        context.getSharedPreferences("consent_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("legacy_split_done", true)
            .putString("privacy_accepted_version", "2026-12-07")
            .commit()

        assertFalse(
            "政策新增导入文件读取说明后，旧版同意记录不能视为同意当前版本",
            AppPrefs.isPrivacyAccepted(context),
        )

        AppPrefs.setPrivacyAccepted(context)
        assertTrue(AppPrefs.isPrivacyAccepted(context))
    }
}
