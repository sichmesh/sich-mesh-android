// The interface settings of this phone (not the device's): the menu's style, the clicks' vibration and sound,
// the bottom bar's four shortcuts, the background effects. Compose state, so every screen follows a change at once.
package org.sichmesh.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object UiPrefs {
    const val MENU_DRUM = "drum"                 // A: the cylinder along the bottom
    const val MENU_REVOLVER = "revolver"         // B: the upright drum, rows turning up and down
    val DEFAULT_BAR = listOf("chats", "orlyk", "nodes", "device")

    var menu by mutableStateOf(MENU_DRUM); private set
    var vibe by mutableIntStateOf(2); private set         // 0 off, 1 weak, 2 medium, 3 strong
    var sound by mutableIntStateOf(1); private set        // 0 off, 1 quiet, 2 loud
    var bgFx by mutableStateOf(true); private set         // the glow and the scan lines
    val bar = mutableStateListOf<String>().apply { addAll(DEFAULT_BAR) }

    private var sp: SharedPreferences? = null

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)
        sp = p
        menu = p.getString("menu", MENU_DRUM).takeIf { it == MENU_DRUM || it == MENU_REVOLVER } ?: MENU_DRUM
        vibe = p.getInt("vibe", 2).coerceIn(0, 3)
        sound = p.getInt("sound", 1).coerceIn(0, 2)
        bgFx = p.getBoolean("bgfx", true)
        val b = p.getString("bar", null)?.split(',')?.filter { it.isNotBlank() }
        bar.clear(); bar.addAll(if (b != null && b.size == 4) b else DEFAULT_BAR)
    }

    fun pickMenu(v: String) { menu = v; sp?.edit()?.putString("menu", v)?.apply() }
    fun pickVibe(v: Int) { vibe = v.coerceIn(0, 3); sp?.edit()?.putInt("vibe", vibe)?.apply() }
    fun pickSound(v: Int) { sound = v.coerceIn(0, 2); sp?.edit()?.putInt("sound", sound)?.apply() }
    fun pickBgFx(v: Boolean) { bgFx = v; sp?.edit()?.putBoolean("bgfx", v)?.apply() }

    /** Put [route] in [slot]; a section already in another slot swaps places with what was there. */
    fun setSlot(slot: Int, route: String) {
        if (slot !in 0..3) return
        val other = bar.indexOf(route)
        if (other == slot) return
        if (other >= 0) bar[other] = bar[slot]
        bar[slot] = route
        saveBar()
    }

    fun resetBar() { bar.clear(); bar.addAll(DEFAULT_BAR); saveBar() }

    private fun saveBar() { sp?.edit()?.putString("bar", bar.joinToString(","))?.apply() }
}
