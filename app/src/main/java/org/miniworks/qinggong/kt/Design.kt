package org.miniworks.qinggong.kt

import android.graphics.Typeface
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Type {
    private val family = sequenceOf("PingFang SC", "Noto Sans SC")
        .map { Typeface.create(it, Typeface.NORMAL) }
        .firstOrNull { it != Typeface.DEFAULT }?.let { FontFamily(it) } ?: FontFamily.Default

    private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

    val largeTitle = style(34, 41, FontWeight.Bold)
    val title1 = style(28, 34)
    val title2 = style(22, 28)
    val title3 = style(20, 25)
    val headline = style(17, 22, FontWeight.SemiBold)
    val body = style(17, 22)
    val callout = style(16, 21)
    val subhead = style(15, 20)
    val footnote = style(13, 18)
    val caption1 = style(12, 16)
    val caption2 = style(11, 13)
}

private val light = lightColorScheme(
    primary = Color(0xFF1B3A6B), onPrimary = Color.White,
    background = Color(0xFFF2F2F7), surface = Color.White, surfaceContainerHigh = Color.White,
    onSurface = Color.Black, onSurfaceVariant = Color(0x993C3C43), outline = Color(0xFFC6C6C8)
)
private val dark = darkColorScheme(
    primary = Color(0xFF5B87C5), onPrimary = Color.Black,
    background = Color.Black, surface = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF2C2C2E),
    onSurface = Color.White, onSurfaceVariant = Color(0x99EBEBF5), outline = Color(0xFF38383A)
)

val colors: ColorScheme
    @Composable get() = MaterialTheme.colorScheme

// Keep secondary icons at 60%. Small text needs more contrast on light surfaces.
val ColorScheme.secondaryText: Color
    get() = if (background == Color.Black) onSurfaceVariant else onSurfaceVariant.copy(alpha = .75f)

@Composable
fun CampusTheme(isDark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isDark) dark else light) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            ProvideTextStyle(Type.body, content)
        }
    }
}

fun <T> motion() = tween<T>(250, easing = LinearOutSlowInEasing)

@Composable
fun Modifier.pressFeedback(source: MutableInteractionSource, label: String): Modifier {
    val pressed by source.collectIsPressedAsState()
    return sizeIn(minWidth = 44.dp, minHeight = 44.dp)
        .semantics { contentDescription = label }
        .alpha(if (pressed) .6f else 1f)
}

@Composable
fun Modifier.action(label: String, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return pressFeedback(source, label).clickable(
        interactionSource = source, indication = null, role = Role.Button, onClick = onClick
    )
}

@Composable
fun TextAction(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.action(text, onClick), contentAlignment = Alignment.Center) {
        Text(text, color = colors.primary, style = Type.body)
    }
}

@Composable
fun Hairline(inset: Int = 0) {
    HorizontalDivider(Modifier.padding(start = inset.dp), thickness = .5.dp, color = colors.outline)
}

@Composable
fun Group(title: String? = null, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    if (title != null) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, Modifier.weight(1f).semantics { heading() }, colors.secondaryText, style = Type.footnote)
            action()
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.surface), content = content)
}

@Composable
fun GroupRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
