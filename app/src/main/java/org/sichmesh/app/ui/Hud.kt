// The building blocks of the SICH look: the screen background (scan lines and a glow, as on the device), frames with
// cut corners, hazard stripes, corner brackets, buttons, the screen header.
package org.sichmesh.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.sichmesh.app.R

/** The device's frames: the top-left and bottom-right corners cut at 45° (ui_os.inc cc()). */
fun chamfer(k: Dp = 10.dp): Shape = CutCornerShape(topStart = k, bottomEnd = k)

/** The screen: BG, a soft glow in the middle and faint scan lines, as on the device's display. */
fun Modifier.hudBackground(): Modifier = this
    .background(Sich.Void)
    .drawBehind {
        if (!org.sichmesh.app.data.UiPrefs.bgFx) return@drawBehind             // effects off: the plain screen colour
        drawRect(Brush.radialGradient(listOf(Sich.Ground.copy(alpha = 0.9f), Color.Transparent), center = Offset(size.width / 2, size.height * 0.32f), radius = size.maxDimension * 0.75f))
        val step = 3.dp.toPx()
        var y = 0f
        while (y < size.height) { drawLine(Color.Black.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
    }

/** Diagonal hazard stripes, the device's divider under a title (10 px pattern, 5 px filled, 45°). */
@Composable
fun Hazard(modifier: Modifier = Modifier, height: Dp = 6.dp, color: Color = Sich.Haze) {
    Canvas(modifier.fillMaxWidth().height(height)) {
        val p = 10.dp.toPx(); val f = 5.dp.toPx(); val h = size.height
        clipRect {
            var x = -h
            while (x < size.width + h) {
                drawPath(Path().apply { moveTo(x, h); lineTo(x + f, h); lineTo(x + f + h, 0f); lineTo(x + h, 0f); close() }, color)
                x += p
            }
        }
    }
}

/** The [ ] corner marks around a block. */
fun Modifier.brackets(color: Color = Sich.Trace, len: Dp = 12.dp, inset: Dp = 0.dp): Modifier = drawWithContent {
    drawContent()
    val l = len.toPx(); val i = inset.toPx(); val w = size.width - i; val h = size.height - i; val s = 1.5.dp.toPx()
    fun ln(a: Offset, b: Offset) = drawLine(color, a, b, s)
    ln(Offset(i, i), Offset(i + l, i)); ln(Offset(i, i), Offset(i, i + l))
    ln(Offset(w - l, i), Offset(w, i)); ln(Offset(w, i), Offset(w, i + l))
    ln(Offset(i, h), Offset(i + l, h)); ln(Offset(i, h - l), Offset(i, h))
    ln(Offset(w - l, h), Offset(w, h)); ln(Offset(w, h - l), Offset(w, h))
}

/** A panel: PN fill, a 1 dp line, cut corners. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)   // combinedClickable (stable in newer Compose)
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    k: Dp = 10.dp,
    border: Color = Sich.Hair,
    fill: Color = Sich.Ground,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = chamfer(k)
    Column(
        modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, border, shape)
            .then(if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** A label above a block, the device's style: small, spaced capitals. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Sich.Trace) =
    Text(text.uppercase(), modifier = modifier, style = MaterialTheme.typography.labelSmall, color = color)

/** The device's button: FG12 fill, a 2 dp accent outline, cut corners, the label in capitals. */
@Composable
fun HudButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Sich.Flare,
    solid: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    val shape = chamfer(8.dp)
    val a = if (enabled) accent else Sich.Trace
    Row(
        modifier
            .heightIn(min = 46.dp)
            .clip(shape)
            .background(if (solid && enabled) a else if (enabled) lerpRaised(accent) else Sich.Ground)
            .border(if (solid) 0.dp else 1.5.dp, a, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (solid && enabled) Sich.Void else a, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun lerpRaised(c: Color) = androidx.compose.ui.graphics.lerp(Sich.Void, c, 0.12f)

/** A small framed square button with an icon (back, actions). */
@Composable
fun HudIconButton(onClick: () -> Unit, enabled: Boolean = true, tint: Color = Sich.Flare, content: @Composable BoxScope.() -> Unit) {
    val shape = chamfer(6.dp)
    Box(
        Modifier.size(40.dp).clip(shape).background(Sich.Ground).border(1.dp, if (enabled) Sich.Trace else Sich.Hair, shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center, content = content,
    )
}

/** A screen's header: a back button on inner screens, the title in spaced capitals, a second line, actions;
 *  the hazard stripe under it, as under the device's title bar. */
@Composable
fun HudHeader(
    title: String,
    subtitle: String? = null,
    subtitleColor: Color = Sich.Dim,
    back: (() -> Unit)? = null,
    badge: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (back != null) {
                HudIconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Sich.Flare, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title.uppercase(), style = MaterialTheme.typography.titleLarge, color = Sich.Flare, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (badge != null) {
                        Spacer(Modifier.width(10.dp))
                        Text(badge, color = Sich.Void, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, maxLines = 1,
                            modifier = Modifier.clip(chamfer(5.dp)).background(Sich.Phos).padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
                if (!subtitle.isNullOrEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
        Hazard(height = 5.dp)
    }
}

/** A square badge: the count of unread, in the accent. */
@Composable
fun CountTag(n: Int, color: Color = Sich.Flare) {
    if (n <= 0) return
    Box(Modifier.clip(chamfer(4.dp)).background(color).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text(if (n > 99) "99+" else "$n", color = Sich.Void, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}

/** A tag with a word: [ OK ], [ ONLINE ] ... */
@Composable
fun StateTag(text: String, color: Color) {
    Box(Modifier.border(1.dp, color, chamfer(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text.uppercase(), color = color, style = MaterialTheme.typography.labelSmall)
    }
}

/** Signal bars from RSSI. */
@Composable
fun Bars(rssi: Int, color: Color = Sich.Flare, modifier: Modifier = Modifier) {
    val n = when { rssi > -70 -> 4; rssi > -85 -> 3; rssi > -100 -> 2; rssi > -115 -> 1; else -> 0 }
    Canvas(modifier.size(18.dp, 14.dp)) {
        val bw = size.width / 5
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4
            drawRect(if (i < n) color else Sich.Hair, Offset(i * bw * 1.3f, size.height - h), androidx.compose.ui.geometry.Size(bw, h))
        }
    }
}

/** A thin line between rows. */
@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Sich.Hair))

@Composable
fun Gap(h: Int) = Spacer(Modifier.height(h.dp))
