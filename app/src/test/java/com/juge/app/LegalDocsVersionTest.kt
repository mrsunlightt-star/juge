package com.juge.app

import com.juge.app.data.AppPrefs
import com.juge.app.data.LegalDocs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 合规文案与当前同意版本、产品实际权益保持一致。 */
class LegalDocsVersionTest {

    @Test
    fun `隐私政策生效日期与当前同意版本一致且覆盖导入说明`() {
        assertEquals("2026-12-17", AppPrefs.CURRENT_PRIVACY_VERSION)
        assertTrue(
            LegalDocs.PRIVACY_POLICY.contains("生效日期：${AppPrefs.CURRENT_PRIVACY_VERSION}"),
        )
        assertTrue(LegalDocs.PRIVACY_POLICY.contains("导入金句"))
    }

    @Test
    fun `用户协议不再把 Markdown 导出写成 PRO 专属权益`() {
        assertTrue(LegalDocs.USER_AGREEMENT.contains("生效日期：2026-12-17"))
        assertFalse(LegalDocs.USER_AGREEMENT.contains("并可将全部金句按分类导出"))
        assertTrue(LegalDocs.USER_AGREEMENT.contains("导入/导出为免费功能"))
    }
}
