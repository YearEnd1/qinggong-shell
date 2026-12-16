package org.miniworks.qinggong.kt

import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val PC = "https://portal.zzuli.edu.cn/portal/pc/"
internal const val SCHOOL_MAIL = PC + "mail/login"

internal enum class WorkKind(
    val title: String, private val type: String? = null, val countOnly: Boolean = false,
    private val badgePath: String = "processDetail/count",
    private val listPath: String = "processDetail/list"
) {
    Messages("系统消息", badgePath = "message/list", listPath = "message/list"),
    Todo("我的待办", "1"),
    ToRead("我的待阅", "4"),
    LateTodo("滞办件", "3", true),
    LateRead("滞阅件", "6", true),
    Intervened("被干预件", badgePath = "commonProcessIntervene/count", listPath = "commonProcessIntervene/list"),
    Done("我的已办", "2"),
    Read("我的已阅", "5"),
    Applications("我的申请", badgePath = "process/list", listPath = "process/list"),
    Mail("学校邮箱", badgePath = "mail/getUnreadMsg");

    val badgeUrl get() = PC + badgePath
    val listUrl get() = PC + listPath

    // A null page requests just the badge. The portal uses the inbox request for page one.
    fun form(page: Int? = null): FormBody = FormBody.Builder().apply {
        type?.let { add("type", it) }
        if (this@WorkKind == Messages) add("state", "0")
        if (page != null) {
            require(page > 0 && !countOnly && this@WorkKind != Mail)
            when (this@WorkKind) {
                Applications -> add("instanceName", "")
                Intervened -> add("portalCommonProcessInstanceName", "")
                Messages -> Unit
                else -> { add("senderName", ""); add("taskName", "") }
            }
            if (this@WorkKind != Messages || page > 1) {
                add("pageNum", page.toString())
                add("pageSize", "20")
            }
        }
    }.build()
}

internal data class WorkRow(val title: String, val subtitle: String, val url: String?, val message: MessageDetail? = null)
internal data class WorkPage(val count: Int, val rows: List<WorkRow>)

private val accountPattern = Regex("(?<![0-9])[0-9]{12}(?![0-9])")
internal fun maskWorkText(text: String) = accountPattern.replace(text) { maskAccount(it.value) }

private fun JsonObject.field(vararg keys: String): String = keys.firstNotNullOfOrNull {
    (get(it) as? JsonPrimitive)?.takeIf { v -> v.isString }?.content?.trim()?.takeIf(String::isNotEmpty)
}.orEmpty()

internal fun workUrl(raw: String): String? {
    if (!raw.startsWith("https://", true) && !raw.startsWith("http://", true)) return null
    val value = mainFrameUrl(raw)
    val parsed = value.toHttpUrlOrNull() ?: return null
    if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty() ||
        '\\' in value || value.any { it.isISOControl() }) return null
    return value
}

private fun JsonObject.toWorkRow(kind: WorkKind): WorkRow {
    var title = field("portalCommonProcessDetailTaskName", "portalCommonProcessInstanceName", "portalCommonMessageTitle")
    var sender = field("memberNickname", "senderName", "applicant",
        "portalCommonProcessInstanceCreateUserNickname", "portalCommonProcessInstanceCreateUser")
    val date = field("portalCommonProcessDetailNodeCreatTime", "portalCommonProcessInstanceCreateTime",
        "processDetailNodeCreatTime", "processInstanceCreateTime", "portalCommonMessageCreatTime",
        "messageCreatTime", "portalCommonProcessInterveneTime")
    var status = ""
    if (kind == WorkKind.Applications) {
        val name = field("portalCommonProcessInstanceName").ifBlank { title }
        val split = if (name.endsWith(']')) name.lastIndexOf('[') else -1
        if (split >= 0) status = name.substring(split + 1, name.lastIndex).trim()
        title = field("portalCommonProcessApplicationName").ifBlank {
            (if (split >= 0) name.take(split) else name).removePrefix("姓名：").trim()
        }
        sender = field("portalCommonProcessInstanceCreateUser").ifBlank { sender }
    }
    val subtitle = listOf(status, sender, date.take(16).replace('T', ' ')).filter(String::isNotBlank).joinToString("  ")
    val url = workUrl(field("portalCommonProcessDetailTaskMobileUrl"))
        ?: workUrl(field("portalCommonProcessInstanceMobileUrl"))
        ?: if (kind == WorkKind.Messages) workUrl(field("portalCommonMessageMobileUrl")) else null
    return WorkRow(maskWorkText(title.ifBlank { kind.title }), maskWorkText(subtitle), url,
        if (kind == WorkKind.Messages) messageDetail().takeIf { it.code != null || it.content.isNotBlank() || url == null } else null)
}

private fun JsonObject.workCount(): Int? {
    if (get("code") != JsonPrimitive(200)) return null
    return (get("count") as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull?.takeIf { it >= 0 }
}

internal fun parseWorkBadge(kind: WorkKind, body: String): Int? {
    val result = parseResponse(body) ?: return null
    val count = result.workCount() ?: return null
    if (kind == WorkKind.Messages && result["obj"] !is JsonArray &&
        !(count == 0 && result["obj"] == JsonNull)) return null
    return count
}

internal fun parseWorkPage(kind: WorkKind, body: String): WorkPage? {
    val result = parseResponse(body) ?: return null
    val count = result.workCount() ?: return null
    val data = result["obj"]
    if (count == 0 && data == JsonNull) return WorkPage(0, emptyList())
    if (data !is JsonArray || data.size > count || (count > 0 && data.isEmpty())) return null
    return WorkPage(count, data.map { (it as? JsonObject)?.toWorkRow(kind) ?: return null })
}

internal suspend fun Portal.workBadge(kind: WorkKind): Int? =
    post("workbench badge=${kind.name}", kind.badgeUrl, kind.form(), { it ?: 0 }) { parseWorkBadge(kind, it) }

internal suspend fun Portal.workPage(kind: WorkKind, page: Int): WorkPage? =
    post("workbench list=${kind.name}", kind.listUrl, kind.form(page), { it?.rows?.size ?: 0 }) {
        parseWorkPage(kind, it)
    }
