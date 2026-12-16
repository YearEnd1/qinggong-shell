package org.miniworks.qinggong.kt

import org.junit.Assert.*
import org.junit.Test

class NewsTest {
    @Test fun sliderUsesOnlyLocalImagesAndArticleLinks() {
        fun slide(href: String, src: String) = """<div class="rsContent">
            <a href="$href"><img class="rsImg" src="$src" alt="新闻&amp;校园" /></a></div>"""
        val path = "/_upload/article/images/abc.jpg"
        val html = """<div id="full-width-slider1">""" + slide("//example.org", path) +
            slide("/a", "//example.org/image") + slide("/b", path).repeat(2)
        assertEquals(listOf(Feature("新闻&校园", SCHOOL + "b", SCHOOL + path.drop(1))), features(html))
        assertTrue(features(slide("/a", path)).isEmpty())
    }

    @Test fun dateAndPager() {
        val html = """<div class="column-news-list"><div class="column-news-item item-1">
            <a href='/a'>A</a><span>2026-01-02</span></div></div><a href="/280/list2.htm">下一页</a>"""
        val page = parseNewsPage(html, 1)!!
        assertEquals("01-02", page.articles.single().date)
        assertTrue(page.hasNext)
    }

    @Test fun emptyArchive() {
        assertEquals(NewsPage(emptyList(), false), parseNewsPage("""<div class="column-news-list"></div>""", 1))
        assertNull(parseNewsPage("<html>error</html>", 1))
    }
}
