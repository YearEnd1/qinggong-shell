package org.miniworks.qinggong.kt

import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

data class Service(val name: String, val url: String, val needLogin: Boolean = false)
data class Category(val name: String, val services: List<Service>)

// Names and order from i 轻工大 3.2.4 → 一网通办 → 热门服务.
private const val WELCOME = "https://gadp.zzuli.edu.cn/adp/custom/zzuli/student/info"
internal const val TEACHING_ENTRY = "https://jwh5.zzuli.edu.cn/kingoh5/wap/authServlet"
val hotServices = listOf(
    Service("学院QQ群", "https://myinfo.zzuli.edu.cn/microapplication/app/login/appLogin?indexUrl=/wyy/qqQun.html", true),
    Service("学生请假", "https://newywtb.zzuli.edu.cn/hnrdapp/platforms/h5/assets/www/mobilemain.action?method=mabileGnzxServiceIndex&menuid=J602fb22edf042a4a78c177ae343ec37&fromcas=Y", true),
    Service("上网缴费", "https://zzzh.net.cn/index/pay/index", true),
    Service("校园卡", "", true),
    Service("报到须知", "https://zhaosheng.zzuli.edu.cn/#/bdxz"),
    Service("宿舍购电", ""),
    Service("本科教务管理", TEACHING_ENTRY, true),
    Service("轻大迎新", WELCOME, true),
    Service("注册报到", WELCOME, true)
)

internal const val INFO_SITE = "https://info.zzuli.edu.cn/_t598/"
internal val infoServices = listOf(
    Service("周会表", INFO_SITE + "bzhy/list.htm"),
    Service("通讯指南", INFO_SITE + "2612/list.htm"),
    Service("校历查询", INFO_SITE + "2620/list.htm"),
    Service("校园百事通", "https://aias.zzuli.edu.cn/api/cas"),
    Service("网格服务", "https://grid.zzuli.edu.cn/portal/pages/report/index")
)

private val localServices = hotServices + infoServices + listOf(
    Service("校园地图", "https://yxgis.zzuli.edu.cn/"),
    Service("馆藏书目检索", "https://lib.zzuli.edu.cn/14829/list.htm"),
    Service("采访荐购", "https://lib.zzuli.edu.cn/cfjg/list.htm"),
    Service("读者捐赠", "https://lib.zzuli.edu.cn/15089/list.htm"),
    Service("移动图书馆", "https://lib.zzuli.edu.cn/14890/list.htm"),
    Service("科技查新", "https://lib.zzuli.edu.cn/14876/list.htm"),
    Service("查收查引", "https://lib.zzuli.edu.cn/cscy/list.htm"),
    Service("资源中心", "https://zyzx.zzuli.edu.cn/"),
    Service("轻工学报", "https://xb.zzuli.edu.cn/"),
    Service("上网账号", "https://ic.zzuli.edu.cn/2017/0523/c14809a335212/page.htm"),
    Service("领导信箱", "https://www.zzuli.edu.cn/2022/0310/c19920a263926/page.htm"),
    Service("心理测评", "http://xlcp.zzuli.edu.cn/user/web-v2/sso", true)
)

// Native-only and personalized entries are still discoverable. Resolve each address
// from the current catalog by name instead of keeping stale session URLs.
private val mobileGroups = linkedMapOf(
    "来访/合作/考生" to "通讯指南|校园地图|报到须知|周会表|校历查询|网格服务",
    "在线学习/图书/数字资源" to "知识搜索|馆藏书目检索|我的图书馆|图书续借|采访荐购|读者捐赠|移动图书馆|资源中心|轻大公开课|上课点名|E-learning|在线学习平台|查收查引|科技查新",
    "学生事务/创业/就业" to "微课堂管理|智慧成绩单|成绩明细|体质健康|本科教务管理|轻大迎新|毕业生离校系统|校历查询|国际交流专项奖学金申请|学生请假|留学生申请及管理系统|学生缴费|职业测评系统|第二课堂管理系统|体育场馆预约|上网账号|校园卡|微课堂报名|注册报到|综合素质测评|学生综合素质评测|上网缴费|成绩查询|活动签到|实验室安全教育与考试系统|学生公寓管理系统|AI辅导员|我要勤工助学|临时困补申请|临时困补|申请奖学金|勤工助学|毕业离校进度",
    "校园文化/网络服务/生活" to "宿舍购电|毕业生离校系统|华住商旅|急救技能实训室预约|心理测评|图书借阅|领导信箱|国（境）外学生项目管|意见反馈|第二课堂管理系统|意见反馈系统|学报社科版|更新日志|学生缴费|资源中心|轻工学报|职业测评系统|版本信息|用户手册|课程信息|隐私声明|学生请假|上网缴费|充电桩|校园百事通|学院QQ群"
)

internal fun combinedCatalog(remote: List<Category>): List<Category> {
    val links = localServices.associateBy { it.name }.toMutableMap()
    val fixed = (hotServices + infoServices).filter { it.url.isNotBlank() }.mapTo(hashSetOf()) { it.name }
    for (entry in remote.flatMap { it.services }) {
        if (entry.url.isNotBlank() && entry.name !in fixed) links[entry.name] = entry
    }
    val groups = remote.groupBy { it.name }
    return (mobileGroups.keys + groups.keys).map { group ->
        val names = mobileGroups[group]?.split('|').orEmpty() +
            groups[group].orEmpty().flatMap { it.services }.map { it.name }
        Category(group, names.distinct().map { name -> links[name] ?: Service(name, "") })
    }
}

// Public entries from findModules remain usable while the full catalog loads.
val publicCategories = listOf(
    Category("来访/合作/考生", listOf(Service("学校首页", SCHOOL), Service("学校简介", "${SCHOOL}160/list.htm"))),
    Category("在线学习/图书/数字资源", listOf(Service("图书馆", "https://lib.zzuli.edu.cn/fwzn/list.htm"))),
    Category("学生事务/创业/就业", listOf(Service("本科生培养", "https://jwc.zzuli.edu.cn/3037/list.htm"))),
    Category("职工事务/教学/科研/财务", listOf(Service("财务处网站", "https://caiwu.zzuli.edu.cn/"))),
    Category("校园文化/网络服务/生活", listOf(Service("学生社团", "https://tw.zzuli.edu.cn/"))),
    Category("联系方式/办事流程", listOf(Service("校医院", "https://hospital.zzuli.edu.cn/lxwm/list.htm")))
)

private fun String.normalized() = filterNot(Char::isWhitespace).lowercase()
fun String.matchesQuery(query: String) = normalized().contains(query.normalized()) ||
    (this == "宿舍购电" && query.normalized() in setOf("电费", "电量", "云缴费", "宿舍电费")) ||
    (this == "上网缴费" && query.normalized() in setOf("校园网缴费", "网费", "网络缴费"))

fun allowedWebUrl(value: String): Boolean {
    val url = value.toHttpUrlOrNull() ?: return false
    if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() || '\\' in value) return false
    return url.host.endsWith(".zzuli.edu.cn") || url.host in setOf(
        "hub.17wanxiao.com", "zzzh.net.cn", "h5cloud.17wanxiao.com"
    )
}

private fun JsonObject.field(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
private fun JsonObject.children(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

internal fun service(row: JsonObject, includeEntries: Boolean = false): Service? {
    val common = row["portalCommonApplication"] as? JsonObject
    val name = sequenceOf(row.field("portalCommonApplicationName"), row.field("portalPcApplicationName"),
        row.field("name"), common?.field("portalCommonApplicationName"), common?.field("Name"))
        .firstOrNull { !it.isNullOrBlank() } ?: return null
    val links = listOf("portalAppApplicationUrl", "portalCommonApplicationUrl", "portalPcApplicationUrl", "url")
        .flatMap { listOfNotNull(row.field(it), common?.field(it)) }
    if (name == "校园卡" || name == "宿舍购电") {
        return Service(name, if (includeEntries) schoolEntry(links, name == "校园卡").orEmpty() else "", true)
    }
    val url = links.firstOrNull { workUrl(it) != null && '{' !in it && '}' !in it && !it.contains("%7b", true) }
        ?: return Service(name, "")
    val gated = url.contains("/cas/", true) || url.contains("/sso", true) || url.contains("login", true)
    return Service(name, url, gated)
}

class ServiceCatalog(private val portal: Portal, private val personal: Boolean = false) {
    private suspend fun modules(sign: String): JsonObject? {
        val form = FormBody.Builder()
            .add("parentModule", if (sign.isEmpty()) "" else "business-navigator")
            .add("roleCodes", if (sign.isEmpty()) "" else "new_student,student")
            .add("sign", sign).build()
        val request = Request.Builder().url("https://portal.zzuli.edu.cn/portal/pc/portalPcApplication/findModules")
            .post(form).build()
        fun parse(body: String): JsonObject? {
            val json = parseResponse(body)
            return if (json != null && (if (personal) json["code"] == JsonPrimitive(200) else json.field("code") == "200")) json["obj"] as? JsonObject else null
        }
        if (personal) return portal.post("catalog", request.url.toString(), form,
            { it?.children("list")?.size ?: 0 }, ::parse)
        return portal.fetch("catalog", request, count = { it?.children("list")?.size ?: 0 }) { code, body ->
            if (code == 200) parse(body) else null
        }
    }

    suspend fun load(includeEntries: Boolean = false): List<Category>? {
        repeat(2) {
            val sign = modules("")?.field("sign")?.takeIf { it.isNotEmpty() } ?: return null
            val result = modules(sign) ?: return null
            if (result["list"] !is JsonArray) return@repeat
            return result.children("list").map { module ->
                Category(module.field("portalPcModulesName"), (module.children("childApp") +
                    module.children("childMenu").flatMap { it.children("childApp") }).mapNotNull { service(it, personal && includeEntries) }.distinct())
            }.filter { it.name.isNotEmpty() && it.services.isNotEmpty() }.ifEmpty { null }
        }
        return null
    }
}
