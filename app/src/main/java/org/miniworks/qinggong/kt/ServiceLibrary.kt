package org.miniworks.qinggong.kt

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import org.json.JSONArray

internal class ServiceLibrary(context: Context) {
    private val prefs = context.getSharedPreferences("services", Context.MODE_PRIVATE)
    var favorites by mutableStateOf(prefs.getStringSet("favorites", emptySet()).orEmpty().toSet())
        private set
    var recent by mutableStateOf(JSONArray(prefs.getString("recent", "[]")).let { a ->
        List(a.length()) { a.getString(it) }
    })
        private set
    fun toggle(name: String) {
        favorites = if (name in favorites) favorites - name else favorites + name
        prefs.edit().putStringSet("favorites", favorites).apply()
    }
    fun visit(name: String) {
        recent = (listOf(name) + recent).distinct().take(8)
        prefs.edit().putString("recent", JSONArray(recent).toString()).apply()
    }
    fun clearAccount() {
        favorites = emptySet()
        recent = emptyList()
        prefs.edit().clear().apply()
    }
    fun clearRecent() {
        recent = emptyList()
        prefs.edit().remove("recent").apply()
    }
}

@Composable
internal fun FavoriteButton(library: ServiceLibrary, name: String) {
    val saved = name in library.favorites
    val status = if (saved) "已收藏" else "未收藏"
    Box(Modifier.semantics { stateDescription = status }
        .action(if (saved) "取消收藏$name" else "收藏$name") { library.toggle(name) }, Alignment.Center) {
        Icon(if (saved) Icons.Filled.Star else Icons.Outlined.Star, null, Modifier.size(24.dp),
            if (saved) Color(0xFFF5AC18) else colors.onSurfaceVariant)
    }
}

@Composable
internal fun ServiceList(title: String, names: Collection<String>,
    all: Map<String, Service>, enabled: (Service) -> Boolean, launch: (Service) -> Unit) {
    if (names.isEmpty()) return
    Group(title) {
        ServiceGrid(names.map { all[it] ?: Service(it, "") }, enabled, launch)
    }
}

@Composable
internal fun ServiceGrid(items: List<Service>, enabled: (Service) -> Boolean, launch: (Service) -> Unit,
    columns: Int = 4) {
    items.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            row.forEach { service ->
                val active = enabled(service)
                val click = if (active) Modifier.action(service.name) { launch(service) } else Modifier
                Column(Modifier.weight(1f).then(click), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val tint = if (active) colors.primary else colors.onSurfaceVariant
                    Box(Modifier.size(32.dp),
                        Alignment.Center) {
                        if (service.name == "上网缴费") WifiIcon(tint)
                        else Icon(serviceIcon(service.name), null, Modifier.size(25.dp), tint)
                    }
                    Text(service.name, Modifier.padding(horizontal = 2.dp),
                        color = if (active) colors.onSurface else colors.secondaryText,
                        style = if (columns == 5) Type.caption1 else Type.footnote,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    if (!active) Text("登录后可用", style = Type.caption2, color = colors.secondaryText)
                }
            }
            if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
        }
    }
}

@Composable
internal fun WifiIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
        val center = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * .82f)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),
            cap = androidx.compose.ui.graphics.StrokeCap.Round)
        for (scale in listOf(.28f, .51f, .74f)) {
            val r = size.width * scale
            drawArc(tint, 227f, 86f, false, center - androidx.compose.ui.geometry.Offset(r, r),
                androidx.compose.ui.geometry.Size(2*r, 2*r), style = stroke)
        }
        drawCircle(tint, 1.6.dp.toPx(), center)
    }
}
