package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test

class WorkbenchTest {
    private fun fields(kind: WorkKind, page: Int? = null) = kind.form(page).run {
        (0 until size).associate { name(it) to value(it) }
    }

    @Test fun matchStudentMenuAndTypes() {
        assertEquals("系统消息 我的待办 我的待阅 滞办件 滞阅件 被干预件 我的已办 我的已阅 我的申请 学校邮箱",
            WorkKind.entries.joinToString(" ") { it.title })
        assertEquals(listOf("1", "4", "3", "6", "2", "5"), WorkKind.entries.mapNotNull { fields(it)["type"] })
        assertEquals(listOf(WorkKind.LateTodo, WorkKind.LateRead), WorkKind.entries.filter { it.countOnly })
        assertEquals(MESSAGES, WorkKind.Messages.badgeUrl)
        assertTrue(WorkKind.Mail.badgeUrl.endsWith("/mail/getUnreadMsg"))
        assertTrue(WorkKind.Intervened.badgeUrl.endsWith("/commonProcessIntervene/count"))
        assertTrue(WorkKind.Applications.badgeUrl.endsWith("/process/list"))
        assertTrue(fields(WorkKind.Applications).isEmpty())
    }

    @Test fun requestPages() {
        assertEquals(mapOf("state" to "0"), fields(WorkKind.Messages, 1))
        val paging = mapOf("pageNum" to "2", "pageSize" to "20")
        assertEquals(paging + ("state" to "0"), fields(WorkKind.Messages, 2))
        assertEquals(paging + ("instanceName" to ""), fields(WorkKind.Applications, 2))
        assertEquals(paging + ("portalCommonProcessInstanceName" to ""), fields(WorkKind.Intervened, 2))
        assertEquals(paging + mapOf("type" to "5", "senderName" to "", "taskName" to ""), fields(WorkKind.Read, 2))
    }

    @Test fun distinguishEmptyFromFailure() {
        val kind = WorkKind.Messages
        val empty = """{"code":200,"count":0,"obj":null}"""
        assertEquals(0, parseWorkBadge(kind, empty))
        assertEquals(WorkPage(0, emptyList()), parseWorkPage(kind, empty))
        for (bad in listOf("not json", """{"code":530,"count":0,"obj":null}""",
            """{"code":200,"count":0}""", """{"code":200,"count":-1,"obj":[]}""",
            """{"code":200,"count":1,"obj":null}""", """{"code":200,"count":"0","obj":[]}""")) {
            assertNull(parseWorkBadge(kind, bad))
            assertNull(parseWorkPage(kind, bad))
        }
        assertEquals(3, parseWorkBadge(WorkKind.Done, """{"code":200,"count":3}"""))
        for (bad in listOf("""{"code":200,"count":1,"obj":[]}""", """{"code":200,"count":0,"obj":[{}]}""",
            """{"code":200,"count":1,"obj":[1]}""")) assertNull(parseWorkPage(kind, bad))
    }

    @Test fun applicationStatusAndPrivacy() {
        val page = parseWorkPage(WorkKind.Applications, """{"code":200,"count":24,"obj":[{
            "portalCommonProcessInstanceName":"姓名：甲[已完成]",
            "portalCommonProcessApplicationName":"测试申请",
            "portalCommonProcessInstanceCreateUser":"123456789012",
            "portalCommonProcessInstanceCreateTime":"2026-02-05T13:27:20"}]}""")!!
        assertEquals(24, page.count)
        assertEquals(WorkRow("测试申请", "已完成  1234****9012  2026-02-05 13:27", null), page.rows.single())
        assertEquals("1234567890123 / 1234****9012", maskWorkText("1234567890123 / 123456789012"))
    }

    @Test fun preferMobileLinksAndSkipInvalidTargets() {
        val body = """{"code":200,"count":2,"obj":[
            {"portalCommonProcessDetailTaskMobileUrl":"javascript:alert(1)",
             "portalCommonProcessInstanceMobileUrl":"http://portal.zzuli.edu.cn/item?id=123456789012",
             "portalCommonMessageMobileUrl":"https://example.org/"},
            {"portalCommonMessageTitle":"  测试  ","portalCommonMessageMobileUrl":"https://example.org/"}]}"""
        val rows = parseWorkPage(WorkKind.Messages, body)!!.rows
        assertEquals("https://portal.zzuli.edu.cn/item?id=123456789012", rows.first().url)
        assertEquals(WorkRow("测试", "", "https://example.org/"), rows.last())
        assertNull(parseWorkPage(WorkKind.Todo, body)!!.rows.last().url)
        assertNull(workUrl("https://user@example.org/"))
        assertNull(workUrl("intent://example.org/"))
    }
}
