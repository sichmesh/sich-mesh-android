// SETTINGS > INTERFACE, one page per setting, chosen on the drum (uiEntries). INTERFACE is this phone's (UiPrefs): the menu's style, vibration and sound of
// its clicks, the bottom bar's four shortcuts, the background effects, the app's language. CONNECTION is the
// device's LoRa and Wi-Fi (Connection.kt).
package org.sichmesh.app.ui

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.sichmesh.app.R
import org.sichmesh.app.data.UiPrefs

/** One page of INTERFACE: the title, the link's strip, the content. */
@Composable
internal fun UiPage(title: Int, content: @Composable (DrumClicks) -> Unit) {
    val clicks = rememberDrumClicks()
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(title), stringResource(R.string.set_part_ui)); LinkLine() } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            content(clicks)
            Spacer(Modifier.height(48.dp))                                // room above the drum button
        }
    }
}

@Composable
fun UiMenuScreen() = UiPage(R.string.set_menu) { clicks ->
    SectionCard(stringResource(R.string.set_menu_how)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MenuChoice(UiPrefs.MENU_DRUM, R.string.set_menu_drum, R.string.set_menu_drum_note) { clicks.tick() }
            MenuChoice(UiPrefs.MENU_REVOLVER, R.string.set_menu_revolver, R.string.set_menu_revolver_note) { clicks.tick() }
        }
    }
}

@Composable
fun UiVibeScreen() = UiPage(R.string.set_vibe) { clicks ->
    SectionCard(stringResource(R.string.set_vibe_how)) {
        Segmented(listOf(R.string.lvl_off, R.string.lvl_weak, R.string.lvl_medium, R.string.lvl_strong), UiPrefs.vibe) { UiPrefs.pickVibe(it); clicks.tick() }
    }
}

@Composable
fun UiSoundScreen() = UiPage(R.string.set_sound) { clicks ->
    SectionCard(stringResource(R.string.set_sound_how)) {
        Segmented(listOf(R.string.lvl_off, R.string.lvl_quiet, R.string.lvl_loud), UiPrefs.sound) { UiPrefs.pickSound(it); clicks.tick() }
    }
}

@Composable
fun UiBarScreen() = UiPage(R.string.set_bar) { clicks -> SectionCard(stringResource(R.string.set_bar_slots)) { BarEditor { clicks.tick() } } }

@Composable
fun UiBgScreen() = UiPage(R.string.set_bg) { clicks ->
    SectionCard(stringResource(R.string.set_bg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.set_bg_fx), color = Sich.Flare, style = MaterialTheme.typography.bodyMedium)
            }
            Switch(
                checked = UiPrefs.bgFx, onCheckedChange = { UiPrefs.pickBgFx(it); clicks.tick() },
                colors = SwitchDefaults.colors(checkedThumbColor = Sich.Void, checkedTrackColor = Sich.Flare, uncheckedThumbColor = Sich.Dim, uncheckedTrackColor = Sich.Ground, uncheckedBorderColor = Sich.Trace),
            )
        }
    }
}

@Composable
fun UiLangScreen() = UiPage(R.string.set_lang) { clicks ->
    SectionCard(stringResource(R.string.set_lang_how)) {
        if (Build.VERSION.SDK_INT >= 33) LanguagePicker { clicks.tick() }
        else Text(stringResource(R.string.set_lang_old), color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
    }
}

/** A choice of the menu's style: a small drawing of it, its name, a line about it; the chosen one lit. */
@Composable
private fun RowScope.MenuChoice(style: String, name: Int, note: Int, picked: () -> Unit) {
    val on = UiPrefs.menu == style
    val shape = chamfer(12.dp)
    Column(
        Modifier.weight(1f).clip(shape)
            .background(if (on) Sich.Raised else Sich.Void)
            .border(if (on) 1.5.dp else 1.dp, if (on) Sich.Flare else Sich.Hair, shape)
            .clickable { UiPrefs.pickMenu(style); picked() }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            val ink = if (on) Sich.Flare else Sich.Trace
            val dim = if (on) Sich.Phos.copy(alpha = 0.45f) else Sich.Hair
            val st = Stroke(1.5.dp.toPx())
            val cx = size.width / 2f; val cy = size.height / 2f
            if (style == UiPrefs.MENU_DRUM) {
                // three tiles side by side, the middle one big and lit, the sides narrowed by the turn
                val t = 40.dp.toPx(); val sw = 22.dp.toPx(); val sh = 32.dp.toPx()
                drawRect(dim, Offset(cx - t / 2 - sw - 4.dp.toPx(), cy - sh / 2), Size(sw, sh), style = st)
                drawRect(dim, Offset(cx + t / 2 + 4.dp.toPx(), cy - sh / 2), Size(sw, sh), style = st)
                drawRect(ink, Offset(cx - t / 2, cy - t / 2), Size(t, t), style = Stroke(2.dp.toPx()))
            } else {
                // rows one above another, the middle one in the frame
                val w = size.width * 0.78f; val h = 12.dp.toPx(); val g = 5.dp.toPx()
                for (k in -2..2) {
                    val y = cy + k * (h + g) - h / 2
                    val sc = 1f - 0.12f * kotlin.math.abs(k)
                    drawRect(if (k == 0) ink else dim, Offset(cx - w * sc / 2, y), Size(w * sc, h), style = if (k == 0) Stroke(2.dp.toPx()) else st)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(name).uppercase(), color = if (on) Sich.Flare else Sich.Phos, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, textAlign = TextAlign.Center)
        Text(stringResource(note), color = Sich.Dim, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
    }
}

/** A row of cut-corner cells, one lit: the device's way of picking one of a few values. */
@Composable
internal fun Segmented(labels: List<Int>, selected: Int, pick: (Int) -> Unit) =
    SegmentedText(labels.map { stringResource(it) }, selected, pick = pick)

@Composable
internal fun SegmentedText(labels: List<String>, selected: Int, enabled: Boolean = true, pick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            val shape = chamfer(7.dp)
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(shape)
                    .background(if (on) Sich.Raised else Sich.Void)
                    .border(if (on) 1.5.dp else 1.dp, if (on) Sich.Flare else Sich.Hair, shape)
                    .clickable(enabled = enabled) { pick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(l.uppercase(), color = if (on) Sich.Flare else if (enabled) Sich.Dim else Sich.Hair, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, letterSpacing = 1.sp, maxLines = 1)
            }
        }
    }
}

/** The bottom bar as it looks, four slots and the drum button's place: tap a slot, then the section for it. */
@Composable
private fun BarEditor(changed: () -> Unit) {
    var slot by remember { mutableIntStateOf(0) }
    val options = barEntries.filter { routeFits(it.route) }          // only what this device has
    Row(Modifier.fillMaxWidth().clip(chamfer(8.dp)).background(Sich.Void).border(1.dp, Sich.Hair, chamfer(8.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((i, r) in UiPrefs.bar.withIndex()) {
            if (i == 2) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(Modifier.size(30.dp).clip(chamfer(8.dp)).border(1.5.dp, Sich.Trace, chamfer(8.dp)), contentAlignment = Alignment.Center) {
                    Icon(HudIcons.Plus, null, tint = Sich.Trace, modifier = Modifier.size(16.dp))
                }
            }
            val e = barEntries.firstOrNull { it.route == r }
            val on = slot == i
            val shape = chamfer(7.dp)
            Column(
                Modifier.weight(1f).padding(horizontal = 2.dp).clip(shape)
                    .background(if (on) Sich.Raised else Color.Transparent)
                    .border(if (on) 1.5.dp else 0.dp, if (on) Sich.Flare else Color.Transparent, shape)
                    .clickable { slot = i; changed() }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (e != null) Icon(e.icon, null, tint = if (on) Sich.Flare else Sich.Dim, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(4.dp))
                Text(if (e != null) stringResource(e.label).uppercase() else "—", color = if (on) Sich.Flare else Sich.Dim, fontSize = 9.sp, maxLines = 1, letterSpacing = 1.sp)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.set_bar_slot, slot + 1).uppercase(), color = Sich.Trace, style = MaterialTheme.typography.labelSmall)
    Spacer(Modifier.height(6.dp))
    for (row in options.chunked(3)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (o in row) {
                val here = UiPrefs.bar.getOrNull(slot) == o.route
                val shape = chamfer(7.dp)
                Row(
                    Modifier.weight(1f).heightIn(min = 44.dp).clip(shape)
                        .background(if (here) Sich.Raised else Sich.Void)
                        .border(if (here) 1.5.dp else 1.dp, if (here) Sich.Flare else Sich.Hair, shape)
                        .clickable { UiPrefs.setSlot(slot, o.route!!); changed() }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(o.icon, null, tint = if (here) Sich.Flare else Sich.Phos, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(o.label).uppercase(), color = if (here) Sich.Flare else Sich.Phos, fontSize = 10.sp, maxLines = 1, letterSpacing = 1.sp)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Spacer(Modifier.height(4.dp))
    HudButton(stringResource(R.string.set_bar_reset), { UiPrefs.resetBar(); slot = 0; changed() }, Modifier.fillMaxWidth(), accent = Sich.Phos)
}

/** The app's language: the phone's, Ukrainian or English (Android keeps it per app and restarts the screen). */
@Composable
private fun LanguagePicker(changed: () -> Unit) {
    if (Build.VERSION.SDK_INT < 33) return
    val ctx = LocalContext.current
    val lm = remember { ctx.getSystemService(LocaleManager::class.java) }
    var cur by remember { mutableStateOf(lm?.applicationLocales?.toLanguageTags().orEmpty()) }
    val tags = listOf("", "uk", "en")
    val sel = tags.indexOfFirst { it.isNotEmpty() && cur.startsWith(it) }.let { if (it < 0) 0 else it }
    Segmented(listOf(R.string.lang_system, R.string.lang_uk, R.string.lang_en), sel) { i ->
        changed()
        cur = tags[i]
        lm?.applicationLocales = if (tags[i].isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tags[i])
    }
}
