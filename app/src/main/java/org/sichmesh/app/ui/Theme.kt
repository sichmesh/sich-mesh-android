// The SICH look, taken from the device firmware (sich-s3 ui_os.inc) and the P4 prototype: the same colours,
// the cut corners of its frames, the hazard stripes, the scan lines, and a monospaced type (JetBrains Mono, OFL).
package org.sichmesh.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.sichmesh.app.R

object Sich {
    // the firmware palette (ui_os.inc: BG, PN, FG, DIM, AC) and the page around the P4 prototype
    val Void = Color(0xFF081008)        // BG: the screen
    val Ground = Color(0xFF0F1D0F)      // PN: panels, bars
    val Phos = Color(0xFF8FE388)        // FG: text
    val Trace = Color(0xFF3F6E3B)       // DIM: lines, quiet text
    val Flare = Color(0xFFD2FFB0)       // AC: headings, outlines, the accent
    val Page = Color(0xFF05090A)
    // derived the way the firmware mixes them
    val Raised = lerp(Void, Phos, 0.12f)   // FG12: a button, my bubble
    val Lit = lerp(Void, Phos, 0.30f)      // FG30: a pressed / selected button
    val Haze = lerp(Void, Flare, 0.55f)    // the hazard stripes
    val Dim = lerp(Trace, Phos, 0.35f)     // DIMTXT: secondary text
    val Hair = lerp(Void, Trace, 0.55f)    // thin separators
    // states (the device draws them in the accent; on a phone a colour reads faster)
    val Amber = Color(0xFFFFC266)
    val Alarm = Color(0xFFFF6B5E)
    val Sky = Color(0xFF9FD8FF)            // ORLYK, the internet side
}

val Mono = FontFamily(
    Font(R.font.jbm_regular, FontWeight.Normal),
    Font(R.font.jbm_medium, FontWeight.Medium),
    Font(R.font.jbm_bold, FontWeight.Bold),
)

private val scheme = darkColorScheme(
    primary = Sich.Flare, onPrimary = Sich.Void,
    primaryContainer = Sich.Raised, onPrimaryContainer = Sich.Flare,
    secondary = Sich.Phos, onSecondary = Sich.Void,
    secondaryContainer = Sich.Raised, onSecondaryContainer = Sich.Flare,
    tertiary = Sich.Sky, onTertiary = Sich.Void,
    background = Sich.Void, onBackground = Sich.Phos,
    surface = Sich.Void, onSurface = Sich.Phos,
    surfaceVariant = Sich.Ground, onSurfaceVariant = Sich.Dim,
    surfaceContainer = Sich.Ground, surfaceContainerLow = Sich.Ground, surfaceContainerLowest = Sich.Void,
    surfaceContainerHigh = Sich.Ground, surfaceContainerHighest = Sich.Raised,
    outline = Sich.Trace, outlineVariant = Sich.Hair,
    error = Sich.Alarm, onError = Sich.Void,
)

private fun TextStyle.m(size: Int, w: FontWeight = FontWeight.Normal, ls: Double = 0.0) =
    copy(fontFamily = Mono, fontSize = size.sp, fontWeight = w, letterSpacing = ls.sp)

private val type = Typography().let { t ->
    Typography(
        displaySmall = t.displaySmall.m(34, FontWeight.Bold),
        headlineSmall = t.headlineSmall.m(22, FontWeight.Bold, 1.0),
        titleLarge = t.titleLarge.m(17, FontWeight.Bold, 1.2),
        titleMedium = t.titleMedium.m(15, FontWeight.Medium, 0.3),
        titleSmall = t.titleSmall.m(13, FontWeight.Medium, 0.5),
        bodyLarge = t.bodyLarge.m(15),
        bodyMedium = t.bodyMedium.m(13),
        bodySmall = t.bodySmall.m(11),
        labelLarge = t.labelLarge.m(13, FontWeight.Bold, 1.5),
        labelMedium = t.labelMedium.m(11, FontWeight.Medium, 1.0),
        labelSmall = t.labelSmall.m(10, FontWeight.Medium, 1.2),
    )
}

@Composable
fun SichTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type, content = content)
