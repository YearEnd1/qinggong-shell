package org.miniworks.qinggong.kt

internal const val EDITION = "公开版 · 仅支持本人手动配置和文件导入"
@Suppress("UNUSED_PARAMETER")
internal fun schoolEntry(links: List<String>, card: Boolean): String? = null
@Suppress("UNUSED_PARAMETER")
internal suspend fun schoolEntries(portal: Portal): SchoolEntries = SchoolEntries.Manual
