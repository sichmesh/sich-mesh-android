// The lock screens: create the PIN (the first start), open the app (PIN, or the fingerprint / face with its
// scanner), and SETTINGS → INTERFACE → PROTECTION (change the PIN, the fingerprint / face on or off).
// While locked nothing of the app is drawn under it (SichApp shows only this).
package org.sichmesh.app.ui

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.delay
import org.sichmesh.app.R
import org.sichmesh.app.data.AppLock

private class BioTexts(val title: String, val sub: String, val pin: String)

@Composable
private fun bioTexts() = BioTexts(stringResource(R.string.lock_bio_title), stringResource(R.string.lock_bio_sub), stringResource(R.string.lock_bio_use_pin))

/** The phone's own biometric prompt; with a Keystore cipher when `crypto` is given (a strong biometric). */
private fun prompt(
    act: FragmentActivity, t: BioTexts, strong: Boolean, crypto: BiometricPrompt.CryptoObject?,
    ok: (BiometricPrompt.AuthenticationResult) -> Unit, miss: () -> Unit, gone: () -> Unit,
) {
    val bp = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { ok(result) }
        override fun onAuthenticationFailed() { miss() }
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { gone() }
    })
    val info = BiometricPrompt.PromptInfo.Builder().setTitle(t.title).setSubtitle(t.sub).setNegativeButtonText(t.pin)
        .setAllowedAuthenticators(if (strong) BIOMETRIC_STRONG else BIOMETRIC_WEAK).setConfirmationRequired(false).build()
    if (crypto != null) bp.authenticate(info, crypto) else bp.authenticate(info)
}

/** Turn the fingerprint / face on: a strong biometric seals a Keystore token, a weak one only the prompt. */
private fun enableBio(act: FragmentActivity, t: BioTexts, done: (Boolean) -> Unit) {
    if (AppLock.bioStrong(act)) {
        val c = try { AppLock.bioEncryptCipher() } catch (_: Exception) { null }
        if (c != null) {
            prompt(act, t, true, BiometricPrompt.CryptoObject(c), ok = { r ->
                val cc = r.cryptoObject?.cipher
                done(cc != null && try { AppLock.bioSaveStrong(cc); true } catch (_: Exception) { false })
            }, miss = {}, gone = { done(false) })
            return
        }
    }
    prompt(act, t, false, null, ok = { AppLock.bioSaveWeak(); done(true) }, miss = {}, gone = { done(false) })
}

/** The scanner: corner marks, a beam running over the finger / face; green flash on success, red on a miss.
 *  scan: 0 waiting, 1 scanning, 2 recognised, 3 not recognised. */
@Composable
private fun BioScanner(face: Boolean, scan: Int, tap: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "scan")
    val y by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Reverse), label = "beam")
    val glow by inf.animateFloat(0.45f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "glow")
    val okRing by animateFloatAsState(if (scan == 2) 1f else 0f, tween(350), label = "ok")
    val color = when (scan) { 2 -> Sich.Flare; 3 -> Sich.Alarm; else -> Sich.Phos }
    Box(Modifier.size(160.dp).clickable(remember { MutableInteractionSource() }, null, onClick = tap), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension; val l = s * 0.2f; val w = 3.dp.toPx(); val m = s * 0.06f
            fun corner(x: Float, y0: Float, dx: Float, dy: Float) {
                drawLine(color, Offset(x, y0), Offset(x + dx * l, y0), w, StrokeCap.Square)
                drawLine(color, Offset(x, y0), Offset(x, y0 + dy * l), w, StrokeCap.Square)
            }
            corner(m, m, 1f, 1f); corner(s - m, m, -1f, 1f); corner(m, s - m, 1f, -1f); corner(s - m, s - m, -1f, -1f)
            if (scan == 1) {
                val yy = s * 0.16f + s * 0.68f * y; val band = 22.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, color.copy(alpha = 0.35f), Color.Transparent), startY = yy - band, endY = yy + band),
                    topLeft = Offset(s * 0.14f, yy - band), size = Size(s * 0.72f, band * 2))
                drawLine(color, Offset(s * 0.14f, yy), Offset(s * 0.86f, yy), 2.dp.toPx())
            }
            if (okRing > 0f) drawCircle(Sich.Flare.copy(alpha = 0.22f * okRing), radius = s * 0.46f * okRing)
        }
        Icon(if (face) HudIcons.Face else HudIcons.Finger, null, tint = color.copy(alpha = if (scan == 1) glow else 1f), modifier = Modifier.size(88.dp))
    }
}

/** Six cells and a keypad; `done` gets the six digits. `again` changes = the cells empty again. */
@Composable
private fun PinPad(title: String, note: String, noteAlarm: Boolean, enabled: Boolean, again: Any, bio: (() -> Unit)?, done: (String) -> Unit) {
    val clicks = rememberDrumClicks()
    var pin by remember(again) { mutableStateOf("") }
    LaunchedEffect(pin) { if (pin.length == AppLock.LEN) { delay(150); val p = pin; pin = ""; done(p) } }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(title.uppercase(), color = Sich.Flare, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (i in 0 until AppLock.LEN) {
                val on = i < pin.length
                Box(Modifier.size(16.dp).clip(chamfer(4.dp)).background(if (on) Sich.Flare else Sich.Void).border(1.5.dp, if (on) Sich.Flare else Sich.Trace, chamfer(4.dp)))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(note, color = if (noteAlarm) Sich.Amber else Sich.Dim, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.height(36.dp))
        Spacer(Modifier.height(6.dp))
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("bio", "0", "del"))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (r in rows) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (k in r) {
                    val shape = chamfer(10.dp)
                    val active = enabled && when (k) { "bio" -> bio != null; "del" -> pin.isNotEmpty(); else -> pin.length < AppLock.LEN }
                    val visible = k != "bio" || bio != null
                    Box(
                        Modifier.size(width = 76.dp, height = 60.dp).then(
                            if (visible) Modifier.clip(shape).background(Sich.Ground).border(1.dp, Sich.Trace, shape)
                                .clickable(enabled = active) {
                                    clicks.tick()
                                    when (k) { "bio" -> bio?.invoke(); "del" -> pin = pin.dropLast(1); else -> pin += k }
                                } else Modifier
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (k) {
                            "bio" -> if (bio != null) Icon(HudIcons.Finger, stringResource(R.string.lock_bio_btn), tint = Sich.Flare, modifier = Modifier.size(28.dp))
                            "del" -> Icon(HudIcons.Erase, stringResource(R.string.lock_erase), tint = if (active) Sich.Flare else Sich.Trace, modifier = Modifier.size(26.dp))
                            else -> Text(k, color = if (enabled) Sich.Flare else Sich.Trace, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockFrame(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Sich.Void).hudBackground()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding().navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Image(painterResource(R.drawable.sich_mark), null, colorFilter = ColorFilter.tint(Sich.Phos), modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(8.dp))
            Text("SICH MESH", color = Sich.Phos, fontSize = 12.sp, letterSpacing = 4.sp)
            Spacer(Modifier.height(22.dp))
            content()
        }
    }
}

/** The first start: create the PIN, repeat it; then the fingerprint / face, if the phone has one. */
@Composable
fun PinSetup() {
    val ctx = LocalContext.current
    val act = ctx as FragmentActivity
    val t = bioTexts()
    var first by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(0) }            // 0 create, 1 repeat, 2 the fingerprint / face
    var mismatch by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    BackHandler { act.moveTaskToBack(true) }

    LockFrame {
        when (step) {
            0 -> PinPad(stringResource(R.string.lock_create), if (mismatch) stringResource(R.string.lock_mismatch) else "", mismatch, true, round, null) { p ->
                first = p; mismatch = false; step = 1; round++
            }
            1 -> PinPad(stringResource(R.string.lock_repeat), "", false, true, round, null) { p ->
                if (p != first) { mismatch = true; first = ""; step = 0; round++ }
                else if (AppLock.bioAvailable(ctx)) step = 2
                else AppLock.setPin(p)
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Icon(HudIcons.Finger, null, tint = Sich.Flare, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.lock_bio_offer).uppercase(), color = Sich.Flare, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                HudButton(stringResource(R.string.lock_bio_on), { enableBio(act, t) { ok -> if (ok) AppLock.setPin(first) } }, Modifier.fillMaxWidth(), solid = true)
                Spacer(Modifier.height(10.dp))
                HudButton(stringResource(R.string.lock_bio_skip), { AppLock.bioOff(); AppLock.setPin(first) }, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Opening the app: the scanner (fingerprint / face) or the PIN; "forgot" wipes the app's data on this phone. */
@Composable
fun UnlockScreen() {
    val ctx = LocalContext.current
    val act = ctx as FragmentActivity
    val t = bioTexts()
    val useBio = AppLock.bio && AppLock.bioAvailable(ctx)
    val face = !ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
    var showPin by remember { mutableStateOf(!useBio) }
    var scan by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    var alarm by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    var wait by remember { mutableIntStateOf(AppLock.waitSeconds()) }
    var forgot by remember { mutableStateOf(false) }
    BackHandler { act.moveTaskToBack(true) }

    fun runBio() {
        if (scan == 1 || scan == 2) return
        scan = 1
        if (AppLock.bioMode == "strong") {
            val c = AppLock.bioDecryptCipher()
            if (c == null) { scan = 0; showPin = true; return }               // the key is gone: the PIN
            prompt(act, t, true, BiometricPrompt.CryptoObject(c),
                ok = { r -> val cc = r.cryptoObject?.cipher; scan = if (cc != null && AppLock.verifyStrong(cc)) 2 else 3 },
                miss = { scan = 3 }, gone = { if (scan != 2) scan = 0 })
        } else {
            prompt(act, t, false, null, ok = { AppLock.passWeak(); scan = 2 }, miss = { scan = 3 }, gone = { if (scan != 2) scan = 0 })
        }
    }

    LaunchedEffect(Unit) { if (useBio && wait == 0) runBio() }
    LaunchedEffect(scan) {
        if (scan == 2) { delay(550); AppLock.finishBio() }                    // the green flash, then in
        if (scan == 3) { delay(700); if (scan == 3) scan = 1 }                 // a miss: the prompt stays open, scan again
    }
    LaunchedEffect(wait) { if (wait > 0) { delay(1000); wait = AppLock.waitSeconds(); if (wait == 0) { note = ""; alarm = false } } }

    val waitText = if (wait > 0) stringResource(R.string.lock_wait, wait) else ""
    val wrongText = stringResource(R.string.lock_wrong, AppLock.triesLeft())
    val lostText = stringResource(R.string.lock_bio_lost)
    LockFrame {
        if (!showPin) {
            BioScanner(face, scan) { runBio() }
            Spacer(Modifier.height(12.dp))
            val status = when (scan) {
                1 -> stringResource(if (face) R.string.lock_scan_face else R.string.lock_scan_finger)
                2 -> stringResource(R.string.lock_scan_ok)
                3 -> stringResource(R.string.lock_scan_miss)
                else -> stringResource(R.string.lock_scan_tap)
            }
            Text(status.uppercase(), color = when (scan) { 2 -> Sich.Flare; 3 -> Sich.Alarm; else -> Sich.Phos }, fontSize = 13.sp, letterSpacing = 1.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(26.dp))
            HudButton(stringResource(R.string.lock_use_pin), { showPin = true }, Modifier.fillMaxWidth(0.7f))
        } else {
            val shown = when { wait > 0 -> waitText; AppLock.bioLost && note.isEmpty() -> lostText; else -> note }
            PinPad(stringResource(R.string.lock_enter), shown, alarm || wait > 0 || AppLock.bioLost, wait == 0, round,
                if (useBio && AppLock.bio) ({ showPin = false; scan = 0; runBio() }) else null) { p ->
                if (!AppLock.unlock(p)) {
                    round++
                    wait = AppLock.waitSeconds()
                    alarm = true
                    note = if (wait > 0) "" else wrongText
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = { forgot = true }) { Text(stringResource(R.string.lock_forgot), color = Sich.Dim, fontSize = 13.sp) }
    }
    if (forgot) AlertDialog(
        onDismissRequest = { forgot = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.lock_reset_title), color = Sich.Flare) },
        text = { Text(stringResource(R.string.lock_reset_text)) },
        confirmButton = { TextButton(onClick = { forgot = false; AppLock.reset(ctx) }) { Text(stringResource(R.string.lock_reset_go), color = Sich.Alarm) } },
        dismissButton = { TextButton(onClick = { forgot = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** SETTINGS → INTERFACE → PROTECTION. */
@Composable
fun UiLockScreen() {
    val ctx = LocalContext.current
    val act = ctx as FragmentActivity
    val t = bioTexts()
    var changing by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }             // 0 the current PIN, 1 the new one, 2 repeat
    var fresh by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var alarm by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    val wrong = stringResource(R.string.lock_wrong, AppLock.triesLeft())
    val mismatch = stringResource(R.string.lock_mismatch)

    UiPage(R.string.set_lock) { _ ->
        SectionCard(stringResource(R.string.lock_pin)) {
            if (!changing) {
                if (done) { Text(stringResource(R.string.lock_changed), color = Sich.Flare, fontSize = 13.sp); Spacer(Modifier.height(10.dp)) }
                HudButton(stringResource(R.string.lock_change), { changing = true; step = 0; note = ""; alarm = false; done = false; round++ }, Modifier.fillMaxWidth())
            } else {
                val title = stringResource(when (step) { 0 -> R.string.lock_old; 1 -> R.string.lock_new; else -> R.string.lock_repeat })
                val wait = AppLock.waitSeconds()
                PinPad(title, if (wait > 0) stringResource(R.string.lock_wait, wait) else note, alarm || wait > 0, wait == 0, round, null) { p ->
                    when (step) {
                        0 -> if (AppLock.check(p)) { step = 1; note = ""; alarm = false } else { note = wrong; alarm = true }
                        1 -> { fresh = p; step = 2; note = ""; alarm = false }
                        else -> if (p == fresh) { AppLock.setPin(p); changing = false; done = true } else { step = 1; note = mismatch; alarm = true }
                    }
                    round++
                }
                Spacer(Modifier.height(12.dp))
                HudButton(stringResource(R.string.cancel), { changing = false }, Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionCard(stringResource(R.string.lock_bio_section)) {
            if (!AppLock.bioAvailable(ctx)) Text(stringResource(R.string.lock_bio_none), color = Sich.Dim, fontSize = 12.sp)
            else SegmentedText(listOf(stringResource(R.string.lvl_off), stringResource(R.string.lock_on)), if (AppLock.bio) 1 else 0, true) { i ->
                if (i == 1) enableBio(act, t) {} else AppLock.bioOff()
            }
        }
    }
}
