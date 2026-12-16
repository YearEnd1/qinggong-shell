package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test
import com.google.zxing.BarcodeFormat
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeWriter
import java.time.LocalDate
import java.time.LocalDateTime

class Release86Test {
    @Test fun webVpnImageRoundTrip() {
        val path = "/cas/openAuth?uuid=0123456789abcdef"
        val url = "https://webvpn.zzuli.edu.cn/http/" + "a".repeat(64) + path
        val pixels = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 320, 320)
        val source = RGBLuminanceSource(320, 320, IntArray(320 * 320) {
            if (pixels[it % 320, it / 320]) 0 else 0xffffff
        })
        for (image in listOf(source, source.invert())) {
            assertEquals("https://kys.zzuli.edu.cn$path", schoolConfirmation(decodeLoginImage(image)!!))
        }
    }

    @Test fun balanceRedirectOnlyDuringEntry() {
        val origin = "https://h5cloud.17wanxiao.com:18443"
        val landing = "$origin/CloudPayment/user/pay.do"
        assertTrue(queryPage(landing, true))
        assertFalse(queryPage(landing))
        assertTrue(queryPage("$origin/CloudPayment/bill/selectPayProject.do"))
        assertFalse(queryPage("$origin/CloudPayment/bill/pay.do", true))
        assertFalse(queryPage(landing.replace("https:", "http:"), true))
        assertFalse(queryPage(landing.replace(".com:", ".com.example.org:"), true))
    }

    @Test fun webVpnOnlyForSchoolConfirmation() {
        val path = "/cas/openAuth?uuid=0123456789abcdef"
        val vpn = "https://webvpn.zzuli.edu.cn"
        val confirmation = "https://kys.zzuli.edu.cn$path"
        assertEquals(confirmation, schoolConfirmation(vpn + path))
        assertEquals(confirmation, schoolConfirmation(vpn + "/http/" + "a".repeat(64) + path))
        for (invalid in listOf(vpn + ".example.org" + path, vpn + path + "&redirect=x",
            vpn + "/foo" + path, "http://webvpn.zzuli.edu.cn$path", vpn + path + "#")) {
            assertNull(schoolConfirmation(invalid))
        }
    }

    @Test fun walletTargetsAreScoped() {
        val site = "https://zzzh.net.cn/index/pay/index"
        val url = "alipays://platformapi/startApp?value={}"
        assertEquals("com.eg.android.AlipayGphone", walletLink(site, url)?.pkg)
        assertEquals("支付宝", walletLink("https://mapi.alipay.com/", "alipay://alipayclient/?test=1")?.name)
        assertNull(walletLink("https://mapi.alipay.com.evil.test/", url))
        assertNull(walletLink(site, "weixin://wap@evil.test/pay?test=1"))
        assertNull(walletLink(site, "intent://platformapi/startapp?test=1"))
        assertFalse(queryPage(CAS))
        assertFalse(queryPage("https://h5cloud.17wanxiao.com:18443/checkout"))
        assertTrue(queryPage(CLOUD_BILLS))
    }

    @Test fun accountNavigationUsesSelfService() {
        assertTrue(accountPage("userinfo").endsWith("%2Fuserinfo%2Fuserinfo.html"))
        assertTrue(accountPage("password").endsWith("%2Fuserinfo%2Fpassword.html"))
    }

    @Test fun templateNeverOverwritesACompleteLink() {
        val url = "https://hub.17wanxiao.com/bsacs/light.action?flag=iqinggongda_ecardh5&ecardFunc=index&username=fixture"
        val json = """{"portalCommonApplicationName":"校园卡","portalAppApplicationUrl":"$url",
            "portalPcApplicationUrl":"https://example.org"}"""
        val result = service(parseResponse(json)!!)!!
        assertEquals("", result.url)
        assertEquals("", service(parseResponse(json.replace("fixture", "{memberAesEncrypt}"))!!)!!.url)
        val merged = combinedCatalog(listOf(Category("学生事务/创业/就业", listOf(result))))
        assertEquals("", merged.flatMap { it.services }.first { it.name == "校园卡" }.url)
    }

    @Test fun mergeContinuousPeriodsWithoutMergingLunch() {
        val monday = LocalDate.parse("2026-12-14")
        fun item(name: String, period: Int) = Course(name, "", "", listOf(period), setOf(1), "", null)
        val table = Timetable(1, 2, monday,
            listOf(listOf(item("A", 3), item("B", 4), item("C", 5))) + List(6) { emptyList<Course>() },
            emptyMap(), 10)
        val morning = LocalDateTime.parse("2026-12-14T08:00:00")
        val alert = nextAlert(table, morning, 25, true)!!
        assertEquals(monday.atTime(9, 35), alert.at)
        assertEquals(listOf("A","B"), alert.names)
        assertEquals(listOf("B"), nextAlert(table, alert.at, 25, false)!!.names)
        assertEquals(listOf("C"), nextAlert(table, alert.at, 25, true)!!.names)
        assertNull(nextAlert(table.copy(sample = true), morning, 20, true))
        assertNull(nextAlert(null, morning, 20, false))
        assertNull(nextAlert(table, morning.plusWeeks(1), 0, false))
    }
}
