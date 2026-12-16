package org.miniworks.qinggong.kt

import kotlinx.serialization.json.*
import okhttp3.FormBody
import java.time.LocalDateTime
import java.time.Year
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class Message(val title: String, val sender: String, val time: String, val detail: MessageDetail = MessageDetail())
data class MessageDetail(val code: String? = null, val url: String? = null, val content: String = "")
data class Inbox(val rows: List<Message>, val count: Int)

internal fun maskAccount(value: String): String {
    if (value.isBlank()) return "—"
    if (value.length <= 4) return "****"
    val start = (value.length - 4) / 2
    return value.replaceRange(start, start + 4, "****")
}

internal fun messageTime(value: String, year: Int = Year.now().value): String = try {
    val t = LocalDateTime.parse(value.replace(' ', 'T'))
    t.format(DateTimeFormatter.ofPattern(if (year == t.year) "MM-dd HH:mm" else "yyyy-MM-dd HH:mm"))
} catch (_: DateTimeParseException) {
    "--"
}

private fun response(body: String) = parseResponse(body)?.takeIf { it["code"] == JsonPrimitive(200) }

private fun JsonObject.count() = (get("count") as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }

internal fun parseMessages(body: String): Inbox? {
    val result = response(body) ?: return null
    if (sessionStatus(result) != Session.SignedIn) return null
    val rows = (result["obj"] as? JsonArray).orEmpty().map {
        val row = it.jsonObject
        Message(
            maskWorkText(row.getValue("portalCommonMessageTitle").jsonPrimitive.content),
            maskWorkText(row.getValue("memberNickname").jsonPrimitive.content),
            messageTime(row.getValue("portalCommonMessageCreatTime").jsonPrimitive.content),
            row.messageDetail()
        )
    }
    return Inbox(rows, result.count() ?: rows.size)
}

internal fun JsonObject.messageDetail(): MessageDetail {
    fun field(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    return MessageDetail(
        field("portalCommonMessageCode").takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,100}")) },
        workUrl(field("portalCommonMessageMobileUrl")) ?: workUrl(field("portalCommonMessagePcUrl")),
        maskWorkText(field("portalCommonMessageContent").take(32000)))
}

internal suspend fun Portal.markRead(code: String): Boolean =
    post("message read", "https://portal.zzuli.edu.cn/portal/pc/messageDetail/readMessage",
        FormBody.Builder().add("state", "1").add("detailCode", code).build(),
        { if (it == true) 1 else 0 }) { response(it) != null } == true

internal class Profile(val account: String, val fields: List<Pair<String, String>>)

internal fun parseProfile(body: String, detailed: Boolean = false): Profile? {
    val obj = response(body)?.get("obj") as? JsonObject ?: return null
    fun JsonObject.valueOf(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
        ?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    val account = obj.valueOf("memberUsername") ?: return null
    val fields = buildList {
        if (!detailed) {
            obj.valueOf("memberNickname")?.takeUnless { it == account }?.let { add("姓名" to it) }
            val roles = (obj["sysRoleList"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                .mapNotNull { it.valueOf("roleName") }.distinct()
            if (roles.isNotEmpty()) add("身份" to roles.joinToString("、"))
            obj.valueOf("memberPhone")?.let { add("手机号" to maskAccount(it)) }
            obj.valueOf("memberMailbox")?.takeIf { '@' in it }?.let {
                add("邮箱" to (it.take(1) + "***@" + it.substringAfterLast('@')))
            }
            return@buildList
        }
        add("学号 / 账号" to account)
        val labels = mapOf("memberNickname" to "姓名", "memberName" to "姓名", "memberSex" to "性别",
            "memberPhone" to "手机号", "memberMailbox" to "邮箱", "memberBirthday" to "出生日期",
            "memberDepartmentName" to "部门", "departmentName" to "部门", "memberCollege" to "学院",
            "collegeName" to "学院", "memberMajor" to "专业", "majorName" to "专业",
            "memberClass" to "班级", "className" to "班级", "memberGrade" to "年级",
            "memberNation" to "民族", "memberAddress" to "地址", "memberOfficePhone" to "办公电话",
            "memberTypeName" to "人员类型", "memberUnitName" to "单位", "memberCampus" to "校区",
            "memberCreateTime" to "创建时间", "memberUpdateTime" to "更新时间")
        labels.forEach { (key, label) -> obj.valueOf(key)?.let { if ((label to it) !in this) add(label to it) } }
        val roles = (obj["sysRoleList"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .mapNotNull { it.valueOf("roleName") }.distinct()
        if (roles.isNotEmpty()) add("身份" to roles.joinToString("、"))
    }
    return Profile(maskAccount(account), fields)
}

class MessageRepository(private val portal: Portal) {
    suspend fun messages(read: Boolean): Inbox? {
        val state = if (read) "1" else "0"
        return portal.post("messages state=$state", MESSAGES, FormBody.Builder().add("state", state).build(),
            { it?.rows?.size ?: 0 }, ::parseMessages)
    }

    internal suspend fun account(detailed: Boolean = false): Profile? = portal.post(
        "identity", "https://portal.zzuli.edu.cn/portal/sso/getSession?menu=false",
        FormBody.Builder().build(), { if (it == null) 0 else 1 }) { parseProfile(it, detailed) }
}
