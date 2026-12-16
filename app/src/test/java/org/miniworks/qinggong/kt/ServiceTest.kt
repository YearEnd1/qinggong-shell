package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test

class ServiceTest {
    @Test fun blankQuery() = assertEquals(9, hotServices.count { it.name.matchesQuery("  ") })
    @Test fun mobileAndDynamicServices() {
        val remote = Category("学生事务/创业/就业", listOf(Service("智慧成绩单", SCHOOL), Service("新增", SCHOOL)))
        val groups = combinedCatalog(listOf(remote))
        val rows = groups.single { it.name == remote.name }.services
        assertEquals(SCHOOL, rows.single { it.name == "智慧成绩单" }.url)
        assertTrue(rows.any { it.name == "新增" })
        assertTrue(rows.any { it.name == "上网缴费" && it.name.matchesQuery("校园网缴费") })
        assertTrue(groups.flatMap { it.services }.any { it.name == "充电桩" })
    }
    @Test fun substring() = assertEquals("本科教务管理", hotServices.single { it.name.matchesQuery("教务") }.name)
    @Test fun caseAndSpaces() = assertTrue("学院QQ群".matchesQuery("学 院 qQ"))
    @Test fun allowedHosts() {
        assertTrue(allowedWebUrl(SCHOOL))
        assertTrue(allowedWebUrl("https://h5cloud.17wanxiao.com:18443/path"))
        assertFalse(allowedWebUrl("https://www.zzuli.edu.cn.example.org/"))
        assertFalse(allowedWebUrl("https://badzzuli.edu.cn/"))
        assertFalse(allowedWebUrl("https://www.zzuli.edu.cn@elsewhere.org/"))
        assertFalse(allowedWebUrl("javascript:alert(1)"))
    }
}
