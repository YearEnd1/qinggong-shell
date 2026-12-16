package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test

class DeviceFeedbackTest {
    @Test fun mobileLoginOnlySwitchesTabs() {
        for (label in listOf("账号登录", "手机号登录")) {
            val script = loginTabScript(label)
            assertTrue(script.contains("loginChange"))
            assertTrue(script.contains(label))
            assertFalse(script.contains("passwordLogin"))
            assertFalse(script.contains("checked"))
            assertFalse(script.contains("localStorage"))
        }
    }

    @Test fun messageCodeIsSingleAndLinksFallBackToPc() {
        val body = """{"code":200,"count":1,"obj":[{"portalCommonMessageTitle":"测试",
            "portalCommonMessageCreatTime":"2026-12-15 12:00:00","memberNickname":"同学",
            "portalCommonMessageMobileUrl":"javascript:alert(1)",
            "portalCommonMessagePcUrl":"http://info.zzuli.edu.cn/read",
            "portalCommonMessageCode":"abc123","portalCommonMessageContent":"正文"}]}"""
        val detail = parseMessages(body)!!.rows.single().detail
        assertEquals(MessageDetail("abc123", "https://info.zzuli.edu.cn/read", "正文"), detail)
        assertEquals(detail, parseWorkPage(WorkKind.Messages, body)!!.rows.single().message)
        assertNull(parseMessages(body.replace("abc123","abc,123"))!!.rows.single().detail.code)
    }

    @Test fun profileOnlyShowsPersonalFields() {
        val body = """{"code":200,"obj":{"memberUsername":"123456789012","memberPhone":"15100001111",
            "collegeName":"学院","password":"private","access_token":"private"}}"""
        val fields = parseProfile(body, detailed = true)!!.fields
        assertTrue("学院" to "学院" in fields)
        assertTrue("手机号" to "15100001111" in fields)
        assertFalse(fields.any { it.second == "private" })
        assertFalse(parseProfile(body)!!.fields.any { it.second == "15100001111" })
        assertEquals("****", hiddenField("同学"))
    }

    @Test fun parseSectionsByArchiveAndValidateLinks() {
        val html = """<a href='/_t598/abc' title='第一条'>第...</a><td>2026-12-15</td></tr>
            <a href='https://other.example.org/' title='不展示'>链接</a>2026-12-15</tr>
            <div class="moret"><a href="http://info.zzuli.edu.cn/_t598/jwxx/list.htm">更多</a></div>"""
        val groups = parseInfo(html)
        assertEquals("第一条", groups.getValue("教学信息").single().title)
        assertEquals(5, infoServices.size)
        assertTrue(infoServices.all { allowedWebUrl(it.url) })
    }

    @Test fun paymentHandoffOnlyForExplicitWalletTargets() {
        val from = "https://zzzh.net.cn/index/pay/index"
        val wx = "weixin://wap/pay?test=1"
        assertEquals("com.tencent.mm", walletLink(from, wx)?.pkg)
        assertEquals("com.eg.android.AlipayGphone", walletLink(from, "alipays://platformapi/startapp?test=1")?.pkg)
        assertNull(walletLink("https://unknown.example/", wx))
        assertNull(walletLink(CAS, wx))
        assertNull(walletLink(from, "intent://wap/pay?test=1"))
        assertNull(walletLink(from, "weixin://wap/other?test=1"))
        assertTrue(walletGateway("https://wx.tenpay.com/cgi-bin/mmpayweb-bin/checkmweb"))
        assertFalse(walletGateway("https://wx.tenpay.com.example.org/"))
        assertFalse(walletGateway("http://wx.tenpay.com/"))
    }
}
