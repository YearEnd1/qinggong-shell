package org.miniworks.qinggong.kt

import com.google.zxing.BarcodeFormat
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.*
import org.junit.Test

class CampusToolsTest {
    private val link = "https://kys.zzuli.edu.cn/cas/openAuth?uuid=0123456789abcdef"

    @Test fun paymentLayoutIsScopedToTheServicePage() {
        val network = "https://zzzh.net.cn/index/pay/index"
        val card = "https://ecardh5.17wanxiao.com/"
        assertTrue(usesPaymentLayout("上网缴费", network))
        assertTrue(usesPaymentLayout("上网缴费", "$network/?lang=zh"))
        assertTrue(usesPaymentLayout("校园卡", card))
        assertFalse(usesPaymentLayout("上网缴费", "$network/checkout"))
        assertFalse(usesPaymentLayout("校园卡", network))
        assertFalse(usesPaymentLayout("宿舍购电", card))
        assertFalse(usesPaymentLayout("校园卡", CLOUD_BILLS))
        assertFalse(usesPaymentLayout("校园卡", card.replace(".com/", ".com.example.com/")))
        assertFalse(usesPaymentLayout("校园卡", card.replace(".com/", ".com:444/")))
        assertFalse(usesPaymentLayout("校园卡", card.replace("https", "http")))
        assertFalse(usesPaymentLayout("上网缴费", CAS))
    }

    @Test fun localQrRoundTrip() {
        val pixels = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 320, 320)
        val source = RGBLuminanceSource(320, 320, IntArray(320 * 320) {
            if (pixels[it % 320, it / 320]) 0 else 0xffffff
        })
        assertEquals(link, decodeLoginImage(source))
        assertTrue(isSchoolLogin(link))
    }

    @Test fun rejectOtherCodes() {
        for (bad in listOf(link + "&redirect=bad", link + "#", link.replace("https:", "http:"),
                link.replace("cn/", "cn.example.org/"), link.dropLast(1), link.replace("4567", "5567"))) {
            assertFalse(isSchoolLogin(bad))
        }
        assertFalse(trustedNavigation(CLOUD_BILLS, false))
        assertTrue(trustedNavigation(CAS, false))
    }

    @Test fun authorizationOnlyFinishesOnExplicitResults() {
        assertEquals(QrResult.Authorized, qrResult("\"authorized\""))
        assertEquals(QrResult.Cancelled, qrResult("\"cancelled\""))
        assertEquals(QrResult.Rejected, qrResult("\"rejected\""))
        assertEquals(QrResult.Expired, qrResult("\"expired\""))
        assertEquals(QrResult.Unknown, qrResult("\"unknown\""))
        for (value in listOf(null, "null", "true", "\"pending\"", "\"alreadyAuthorized\"")) {
            assertNull(qrResult(value))
        }
    }

    @Test fun electricityUsesExplicitUnits() {
        val value = reading("剩余电量：154.0度  缴费金额 20元", 10)!!
        assertEquals("154.0", value.kwh)
        assertNull(value.yuan)
        assertEquals("0", reading("剩余电量（千瓦时） 0", 10)?.kwh)
        assertEquals("5.1", reading("电费余额：￥5.1元", 10)?.yuan)
        assertNull(reading("剩余电量：20元", 10))
        assertNull(reading("剩余电量（度） 123 元", 10))
        assertNull(reading("余额（元） 1,500", 10))
        assertNull(reading("余额（元） 25 度", 10))
        assertEquals("12.34", reading("电费余额（元） 12.34", 10)?.yuan)
        assertNull(reading("缴费金额 20元 合计 0.00", 10))
        assertTrue("宿舍购电".matchesQuery("电费"))
    }

    @Test fun powerAmountAndRoom() {
        val sample = reading("房间：测试楼-房间403\n剩余电量 27.0 度", 10)!!
        assertEquals("测试楼-房间403", sample.room)
        assertEquals("约 15.34 元", sample.amount(DEFAULT_RATE))
        assertEquals("约 13.50 元", sample.amount("0.5"))
        assertEquals("14.90 元", sample.copy(yuan = "14.90").amount(DEFAULT_RATE))
        assertEquals("约 27.01 度", sample.copy(kwh = null, yuan = "15.34").energy(DEFAULT_RATE))
    }

    @Test fun profileOnlyIncludesDisplayFields() {
        val value = parseProfile("""{"code":200,"obj":{"memberUsername":"0001234567","memberNickname":"同学",
            "memberMailbox":"student@example.org","memberPhone":"12345678901","sysRoleList":[{"roleName":"学生"}]}}""")!!
        assertEquals("000****567", value.account)
        assertEquals(listOf("同学", "学生", "123****8901", "s***@example.org"), value.fields.map { it.second })
        assertNull(parseProfile("""{"code":403,"obj":{"memberUsername":"a"}}"""))
    }

    @Test fun individualLinksAreValidatedPerService() {
        val link = "https://hub.17wanxiao.com/bsacs/light.action?flag=iqinggongda_jiaofei&ecardFunc=index&username=fixture"
        assertEquals(link, paymentLink("  $link\n", false))
        assertNull(paymentLink(link, true))
        for (bad in listOf("", "memberAesEncrypt", "%7Btemplate%7D", "%257BmemberAesEncrypt%257D", "%0A",
            "x%26other", "x#fragment", "x&username=y", "x y", "x".repeat(4096))) {
            assertNull(paymentLink(link.replace("fixture", bad), false))
        }
        assertNull(paymentLink(link.replace("https://", "http://"), false))
        assertNull(paymentLink(link.replace("hub.", "untrusted."), false))
        assertNull(paymentLink(link.replace(".com/", ".com:444/"), false))
        assertNull(paymentLink(link.replace("hub.", "u@hub."), false))
    }

    @Test fun oldConfigOnlyAcceptsDedicatedEntry() {
        val url = "https://hub.17wanxiao.com/bsacs/light.action?flag=iqinggongda_jiaofei&ecardFunc=index&username=fixture"
        fun config(value: String) = """{"electricity":"$value"}"""
        assertEquals(url, powerEntry(config(url)))
        val card = url.replace("jiaofei", "ecardh5")
        val both = "\uFEFF" + """{"card":"$card","electricity":"$url","unit":"Both","network":""}"""
        assertEquals(mapOf(true to card, false to url), paymentEntries(both))
        assertEquals(mapOf(false to url), paymentEntries(both.replace(card, "bad")))
        assertTrue(paymentEntries("not JSON").isEmpty())
        assertEquals(card, powerEntry("""{"card":"$card"}""", true))
        assertNull(powerEntry("""{"card":"$url"}""", true))
        assertNull(powerEntry(config(card)))
        assertNull(powerEntry(config(url.replace("fixture", "{memberAesEncrypt}"))))
        assertNull(powerEntry(config(url + "&redirect=x")))
        assertNull(powerEntry(config(url.replace("com/", "com.example.org/"))))
        assertTrue(trustedNavigation(CLOUD_BILLS, true))
        assertTrue(trustedNavigation("https://open.17wanxiao.com/", true))
        assertFalse(trustedNavigation("https://open.17wanxiao.com/", false))
        assertFalse(trustedNavigation("https://open.17wanxiao.com:444/", true))
        assertFalse(trustedNavigation("https://open.17wanxiao.com.example.org/", true))
        assertFalse(trustedNavigation("https://open.17wanxiao.com@other.example/", true))
        assertFalse(trustedNavigation("https://user@h5cloud.17wanxiao.com/", true))
    }
}
