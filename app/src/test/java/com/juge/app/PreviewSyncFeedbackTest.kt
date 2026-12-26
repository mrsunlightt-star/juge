package com.juge.app

import android.app.Application
import android.content.Context
import com.juge.app.data.DbHelper
import com.juge.app.ui.main.installPullToSync
import com.juge.app.ui.main.syncResultMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * 预览区「同步」按钮成功后的回执。
 *
 * 回归背景：同步按钮以前成功时没有任何提示，用户点完不知道有没有生效；
 * 而「已同步到桌面组件」与「需先在桌面添加组件」必须如实区分——桌面上还没有组件时
 * 不能给出「已上桌」的假回执（与保存条的「已保存 / 已同步到桌面」同一套口径）。
 *
 * 回执不走底部 Toast（按钮在顶部、提示在底部容易错过），由预览区内的提示胶囊展示，
 * 所以这里只验证成功回调被触发、且不再弹 Toast；显示位置由 PreviewSyncButtonTest 守住。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class PreviewSyncFeedbackTest {

    private lateinit var context: Context
    private lateinit var db: DbHelper

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        DbHelper::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        db = DbHelper.getInstance(context)
        ShadowToast.reset()
    }

    @Test
    fun `组件已在桌面时提示设置已同步到桌面组件`() {
        assertEquals("设置已同步到桌面组件", syncResultMessage(hasDesktopWidget = true))
    }

    @Test
    fun `组件未在桌面时提示需先在桌面添加组件`() {
        assertEquals("需先在桌面添加组件", syncResultMessage(hasDesktopWidget = false))
    }

    @Test
    fun `同步成功且传入回执回调时触发一次且不弹底部 Toast`() = runBlocking {
        val settled = CompletableDeferred<Unit>()
        var synced = 0
        installPullToSync(
            context = context,
            dbHelper = db,
            onReloaded = { _, _, _ -> },
            onSettled = { settled.complete(Unit) },
            onSynced = { synced++ },
        )
        settled.await()
        assertEquals("同步成功应触发一次预览区回执", 1, synced)
        assertEquals("回执不再走底部 Toast", 0, ShadowToast.shownToastCount())
    }

    @Test
    fun `下拉刷新不传回执回调时不提示`() = runBlocking {
        val settled = CompletableDeferred<Unit>()
        installPullToSync(
            context = context,
            dbHelper = db,
            onReloaded = { _, _, _ -> },
            onSettled = { settled.complete(Unit) },
        )
        settled.await()
        assertEquals(0, ShadowToast.shownToastCount())
    }
}
