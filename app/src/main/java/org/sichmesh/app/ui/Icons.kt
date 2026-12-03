// Line icons in the device's style (thin strokes, square ends), for the bottom bar and the screens.
package org.sichmesh.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun icon(name: String, vararg paths: String): ImageVector {
    val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    for (d in paths) b.addPath(
        pathData = addPathNodes(d), stroke = SolidColor(Color.White), strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Square, strokeLineJoin = StrokeJoin.Miter,
    )
    return b.build()
}

object HudIcons {
    /** LoRa chat: a speech frame with a cut corner and two lines of text. */
    val Chat = icon("chat", "M3 5h18v11H9l-4 3.5V16H3z", "M7 9h10", "M7 12h6")
    /** ORLYK: a shield with a keyhole (the sealed internet channel). */
    val Orlyk = icon("orlyk", "M12 2.8l7.5 3v5.6c0 4.6-3.1 8.1-7.5 9.8c-4.4-1.7-7.5-5.2-7.5-9.8V5.8z", "M12 10.2a1.6 1.6 0 1 0 0.01 0z", "M12 12v3")
    /** Nodes: three nodes and the links between them. */
    val Nodes = icon("nodes", "M5 7.5a2 2 0 1 0 0.01 0z", "M19 7.5a2 2 0 1 0 0.01 0z", "M12 17.5a2 2 0 1 0 0.01 0z", "M7 8h10", "M6 9.5l5 6.5", "M18 9.5l-5 6.5")
    /** The device: a radio with an antenna and a screen. */
    val Device = icon("device", "M6 9h12v12H6z", "M8.5 9L13 2.5", "M8.5 12h7v4h-7z", "M9 18.5h1.5", "M13.5 18.5h1.5")
    /** Radar / search. */
    val Radar = icon("radar", "M12 3a9 9 0 1 0 0.01 0z", "M12 7.5a4.5 4.5 0 1 0 0.01 0z", "M12 12L18.5 5.5")
    /** Bluetooth rune. */
    val Link = icon("link", "M7 7l10 10l-5 4V3l5 4L7 17")
    val Send = icon("send", "M3 11.5L21 3l-6.5 18l-3-7.5z", "M11.5 13.5L21 3")
    val Plus = icon("plus", "M12 4v16", "M4 12h16")
    val Play = icon("play", "M7 4.5v15l12-7.5z")
    val Pin = icon("pin", "M12 21s-6.5-6.2-6.5-11a6.5 6.5 0 1 1 13 0c0 4.8-6.5 11-6.5 11z", "M12 7.8a2.2 2.2 0 1 0 0.01 0z")
    val Edit = icon("edit", "M4 20h4l11-11l-4-4L4 16z", "M13.5 6.5l4 4")
    val Trash = icon("trash", "M4 7h16", "M9 7V4h6v3", "M6.5 7l1 13h9l1-13")
    val Check = icon("check", "M4 12.5l5 5L20 6.5")
    val Ping = icon("ping", "M3 12h4l2.5-6l5 12l2.5-6h4")
    /** The menu's style: a drum of three tiles. */
    val Drum = icon("drum", "M3 7h18v10H3z", "M9 7v10", "M15 7v10")
    /** Vibration: a phone between two waves. */
    val Vibe = icon("vibe", "M9 4h6v16H9z", "M5.5 9v6", "M18.5 9v6", "M2.5 11v2", "M21.5 11v2")
    /** Sound: a speaker and its waves. */
    val Sound = icon("sound", "M4 9h4l5-4v14l-5-4H4z", "M16 9.5a3.5 3.5 0 0 1 0 5", "M18.5 7a7 7 0 0 1 0 10")
    /** The bottom bar: a strip with four places. */
    val Bar = icon("bar", "M3 15h18v6H3z", "M7 18h1", "M11 18h1", "M15 18h1", "M19 18h1", "M8 4h8v7H8z")
    /** The background: a screen with scan lines. */
    val Screen = icon("screen", "M3 4h18v16H3z", "M3 8.5h18", "M3 12.5h18", "M3 16.5h18")
    /** Language: a globe. */
    val Globe = icon("globe", "M12 3a9 9 0 1 0 0.01 0z", "M3 12h18", "M12 3c3.5 3.5 3.5 14.5 0 18", "M12 3c-3.5 3.5-3.5 14.5 0 18")
    /** Voice: a microphone. */
    val Mic = icon("mic", "M9 3.5h6v9.5H9z", "M6 11a6 6 0 0 0 12 0", "M12 17v3.5", "M8.5 20.5h7")
    /** Time: a clock. */
    val Clock = icon("clock", "M12 3a9 9 0 1 0 0.01 0z", "M12 7v5l3.5 2")
    /** The device's hotspot: a point and its waves. */
    val Hotspot = icon("hotspot", "M12 17.5a1 1 0 1 0 0.01 0z", "M8.5 14a5 5 0 0 1 7 0", "M5.5 11a9 9 0 0 1 13 0")
    /** Pause: two bars. */
    val Pause = icon("pause", "M8 5v14", "M16 5v14")
    /** Back: an arrow to the left. */
    val Back = icon("back", "M20 12H5", "M11 6l-6 6l6 6")
    /** A padlock: a network with a password. */
    val Lock = icon("lock", "M6 11h12v9H6z", "M8.5 11V8a3.5 3.5 0 0 1 7 0v3")
    /** The open network: the shackle off one side. */
    val Unlock = icon("unlock", "M6 11h12v9H6z", "M8.5 11V8a3.5 3.5 0 0 1 6.8-1.2")
    /** SOS: a warning triangle. */
    val Sos = icon("sos", "M12 3l9.5 17h-19z", "M12 9.5v5", "M12 17.3v0.2")
    /** Settings: a wheel with eight spokes. */
    val Gear = icon("gear", "M12 8.6a3.4 3.4 0 1 0 0.01 0z", "M12 2.5v3", "M12 18.5v3", "M2.5 12h3", "M18.5 12h3", "M5.3 5.3l2.1 2.1", "M16.6 16.6l2.1 2.1", "M5.3 18.7l2.1-2.1", "M16.6 7.4l2.1-2.1")
    /** Close: a cross. */
    val Close = icon("close", "M6 6l12 12", "M18 6L6 18")
    /** The compass: a ring and its needle. */
    val Compass = icon("compass", "M12 2.5a9.5 9.5 0 1 0 0.01 0z", "M12 5.5l3 7h-6z", "M12 18.5l-3-6h6z")
    /** Radar: rings, a cross and a mark. */
    val Scope = icon("scope", "M12 3a9 9 0 1 0 0.01 0z", "M12 7.5a4.5 4.5 0 1 0 0.01 0z", "M12 3v18", "M3 12h18", "M16.8 7.6a0.9 0.9 0 1 0 0.01 0z")
    /** Download: an arrow into a tray. */
    val Download = icon("download", "M12 4v11", "M7.5 10.5L12 15l4.5-4.5", "M5 19.5h14")
    /** Saved map areas: two stacked sheets. */
    val Layers = icon("layers", "M12 4l9 4.5-9 4.5-9-4.5z", "M3 13l9 4.5 9-4.5")
    /** Copy: two sheets. */
    val Copy = icon("copy", "M9 9h11v11H9z", "M5 15V4h11")
    /** Send to someone: three dots joined. */
    val Share = icon("share", "M18 3.5a2.5 2.5 0 1 0 0.01 0z", "M6 9.5a2.5 2.5 0 1 0 0.01 0z", "M18 15.5a2.5 2.5 0 1 0 0.01 0z", "M8.3 10.8l7.4-3.6", "M8.3 13.2l7.4 3.6")
    /** The fingerprint. */
    val Finger = icon("finger", "M7 6.5a7 7 0 0 1 11 5.7v1.3", "M5 12a7 7 0 0 1 1-3.6", "M9 12a3 3 0 0 1 6 0v2", "M12 12v3.5a6 6 0 0 0 1.5 4", "M9 15.5a9 9 0 0 0 1.4 4.5", "M15 16.5a8 8 0 0 1-0.6 3.5")
    /** Erase one digit. */
    val Erase = icon("erase", "M9 6h11v12H9l-6-6z", "M12.5 9.5l5 5", "M17.5 9.5l-5 5")
    /** A face, for the face unlock. */
    val Face = icon("face", "M12 3.5c-4 0-6.5 3-6.5 7.3 0 4.6 3 9.7 6.5 9.7s6.5-5.1 6.5-9.7c0-4.3-2.5-7.3-6.5-7.3z", "M9.3 10.2v1.4", "M14.7 10.2v1.4", "M12 11.5v2.5h-1", "M9.8 16.4c1.3 1 3.1 1 4.4 0")
}
