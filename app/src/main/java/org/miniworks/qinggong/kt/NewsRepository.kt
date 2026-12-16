package org.miniworks.qinggong.kt

import okhttp3.Request

data class NewsPage(val articles: List<Headline>, val hasNext: Boolean)

internal data class Feature(val title: String, val url: String, val image: String)
internal data class HomeNews(val articles: List<Headline>, val features: List<Feature>)

// Only the news slider has both a story URL and a school-hosted thumbnail.
internal fun features(html: String): List<Feature> {
    val slider = html.substringAfter("id=\"full-width-slider1\"", "").substringBefore("<ul")
    return slider.splitToSequence("<div class=\"rsContent\">").drop(1).mapNotNull { raw ->
        val item = raw.substringBefore("</div>")
        val link = item.substringAfter("<a ", "").substringBefore(">").attribute("href") ?: return@mapNotNull null
        val img = item.substringAfter("<img ", "").substringBefore(">")
        val src = img.attribute("src") ?: return@mapNotNull null
        val title = img.attribute("alt")?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        if (!link.startsWith("/") || link.startsWith("//") || !src.startsWith("/_upload/article/images/") ||
            listOf(link, src).any { '\\' in it || ".." in it }) return@mapNotNull null
        Feature(title.replace("&amp;", "&"), SCHOOL + link.drop(1), SCHOOL + src.drop(1))
    }.distinctBy { it.url }.take(3).toList()
}

// The university archive selects pages by path and advertises the next page in its pager.
internal fun parseNewsPage(html: String, pageIndex: Int): NewsPage? {
    if ("column-news-list" !in html) return null
    val rows = html.splitToSequence("<div class=\"column-news-item ").drop(1)
        .mapNotNull { parseRow(it.substringBefore("</div>")) }.toList()
    if (rows.isEmpty() && "column-news-item " in html) return null
    return NewsPage(rows, rows.isNotEmpty() && "href=\"/280/list${pageIndex + 1}.htm\"" in html)
}

class NewsRepository(private val portal: Portal) {
    suspend fun load(pageIndex: Int, pageSize: Int = 14): NewsPage? {
        val suffix = if (pageIndex == 1) "" else pageIndex.toString()
        val url = "${SCHOOL}280/list$suffix.htm?pageIndex=$pageIndex&pageSize=$pageSize&portalCommonApplicationId=1"
        return portal.fetch("news page=$pageIndex", Request.Builder().url(url).build(),
            count = { it?.articles?.size ?: 0 }) { code, html ->
            if (code == 200) parseNewsPage(html, pageIndex) else null
        }
    }
}

internal val infoChannels = listOf(
    "公告通知" to "2464", "信息快递" to "2536", "网络公告" to "wlgg",
    "教学信息" to "jwxx", "学工信息" to "xsxx"
).map { (name, slug) -> Service(name, INFO_SITE + slug + "/list.htm") }

private val infoDate = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
internal fun parseInfo(html: String): Map<String, List<Headline>> = buildMap {
    // Associate each block with its own archive link even if the tabs change order.
    for (section in html.split("<div class=\"moret\">").zipWithNext()) {
        val archive = section.second.substringBefore("</div>").substringAfter("<a ").attribute("href") ?: continue
        val channel = infoChannels.find { it.url == mainFrameUrl(archive) } ?: continue
        val articles = section.first.splitToSequence("<a ").drop(1).mapNotNull { block ->
            val tag = block.substringBefore(">")
            val href = tag.attribute("href") ?: return@mapNotNull null
            val url = if (href.startsWith("/") && !href.startsWith("//")) "https://info.zzuli.edu.cn" + href
                else mainFrameUrl(href)
            if (!allowedWebUrl(url)) return@mapNotNull null
            val title = tag.attribute("title")?.trim()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val date = infoDate.find(block.substringAfter("</a>").substringBefore("</tr>")) ?: return@mapNotNull null
            Headline(title.replace("&amp;", "&"), date.value, url)
        }.distinctBy { it.url }.take(6).toList()
        if (articles.isNotEmpty()) put(channel.name, articles)
    }
}

internal suspend fun Portal.infoSections() =
    fetch("info sections", Request.Builder().url(INFO_SITE + "main.htm").build(),
        count = { it?.size ?: 0 }) { code, html -> if (code == 200) parseInfo(html) else null }
