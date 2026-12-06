package com.juge.app

import com.juge.app.ui.theme.AppHaptics

/**
 * 测试用触感记录器：把界面里发出的每一个触感动作按顺序记下来。
 *
 * 全 App 只有数值步进器会震（见 `AppHaptics` 的取舍说明），所以记录器只需区分
 * 「走了几格」。写这些用例之前，步进器的触感挂在 `onClick` 上、且每次点击都震，
 * 在 Robolectric 里翻 ShadowView 的计数器既难写稳（Compose 的宿主 View 藏在测试
 * Activity 里）又说不清语义；有了 `LocalAppHaptics` 这个接管点，「走了几格、震了几下」
 * 就是可以断言的普通值。
 */
internal class RecordingHaptics : AppHaptics {

    /** 触感次数（步进器 = 走格数；颜色添加按钮 = 点击数） */
    var ticks = 0
        private set

    override fun tick() {
        ticks++
    }
}
