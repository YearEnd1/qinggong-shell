package org.miniworks.qinggong.kt

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun FeaturedNews(portal: Portal, items: List<Feature>, open: (String, String) -> Unit) {
    val pager = rememberPagerState { items.size }
    val shade = remember {
        Brush.verticalGradient(0f to Color.Transparent, .48f to Color.Black.copy(alpha = .16f),
            .8f to Color.Black.copy(alpha = .74f), 1f to Color.Black.copy(alpha = .87f))
    }
    val height = 176.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(height)) { index ->
            val item = items[index]
            // Keep decoded images scoped to composed pages. Never persist a photo cache.
            val photo by produceState<ImageBitmap?>(null, item) {
                value = portal.thumbnail(item)?.asImageBitmap()
            }
            Box(Modifier.fillMaxSize().background(Color(0xFF1B3A6B))
                .action("第 ${index + 1} 张，共 ${items.size} 张，${item.title}") { open(item.title, item.url) }) {
                photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Spacer(Modifier.matchParentSize().background(shade))
                Text(item.title, Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 24.dp),
                    color = Color.White, style = Type.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (items.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(items.size) { index ->
                val active = index == pager.currentPage
                Spacer(Modifier.size(if (active) 14.dp else 6.dp, 6.dp)
                    .background(Color.White.copy(alpha = if (active) 1f else .55f), CircleShape))
            }
        }
    }
}
