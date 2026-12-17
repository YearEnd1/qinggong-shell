package org.miniworks.qinggong.kt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun BackButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = colors.primary
    Box(modifier.action("返回", onClick), Alignment.Center) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.width / 24f
            val chevron = Path().apply {
                moveTo(16*u, 3*u)
                lineTo(7*u, 12*u)
                lineTo(16*u, 21*u)
            }
            drawPath(chevron, tint, style = Stroke(2.5f*u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun WebThemeButton(dark: Boolean, onClick: () -> Unit) {
    val tint = colors.primary
    val label = if (dark) "切换为浅色网页" else "切换为深色网页"
    Box(Modifier.action(label, onClick), Alignment.Center) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.width / 24f
            val stroke = Stroke(1.8f*u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (dark) {
                drawCircle(tint, 4.6f*u, style = stroke)
                repeat(8) { i ->
                    rotate(i * 45f) {
                        drawLine(tint, Offset(12*u, 1.5f*u), Offset(12*u, 4*u), stroke.width, StrokeCap.Round)
                    }
                }
            } else {
                val moon = Path().apply {
                    moveTo(10*u, 2.5f*u)
                    cubicTo(8*u, 10*u, 14*u, 16*u, 21.5f*u, 14*u)
                    cubicTo(20*u, 22*u, 10*u, 24*u, 5*u, 18.5f*u)
                    cubicTo(0*u, 13*u, 2*u, 4*u, 10*u, 2.5f*u)
                    close()
                }
                drawPath(moon, tint, style = stroke)
            }
        }
    }
}

// Centre short titles on the screen. Longer titles use the actual space between controls.
@Composable
internal fun WebToolbar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Layout(
        modifier = Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 6.dp),
        content = {
            BackButton(onClick = onBack)
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
            Text(title, style = Type.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    ) { items, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val back = items[0].measure(loose)
        val actionsRow = items[1].measure(loose.copy(maxWidth = width - back.width))
        val left = back.width + 4.dp.roundToPx()
        val right = width - actionsRow.width - 4.dp.roundToPx()
        val label = items[2].measure(loose.copy(maxWidth = (right - left).coerceAtLeast(0)))
        layout(width, height) {
            back.placeRelative(0, (height - back.height) / 2)
            actionsRow.placeRelative(width - actionsRow.width, (height - actionsRow.height) / 2)
            val x = ((width - label.width) / 2).coerceAtMost(right - label.width).coerceAtLeast(left)
            label.placeRelative(x, (height - label.height) / 2)
        }
    }
}
