// The app's lock: a 6-digit PIN (required, set on the first start), the fingerprint or face (optional).
// Asked every time the app is opened anew, and when it comes back after a minute in the background.
//  - The PIN is kept as PBKDF2 (own salt) sealed with an HMAC key of the Android Keystore that never leaves the
//    phone's secure hardware: a copied settings file cannot be brute-forced on another machine.
//  - Wrong tries: 5 = a 30 s pause, then each next 5 doubles it (up to 15 min); kept across restarts.
//  - The fingerprint (a "strong" biometric) opens a Keystore key that only the phone's biometric hardware can
//    unlock; a new fingerprint added in the phone's settings destroys that key (then: the PIN, and turn it on again).
//    A phone with only a "weak" biometric (most face unlocks) gets the system prompt without the key.
//  - Forgot the PIN: the app's data on this phone is wiped (the device and its data are not touched).
package org.sichmesh.app.data

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

object AppLock {
    const val LEN = 6
    const val TRIES = 5
    private const val PAUSE_MS = 30_000L
    private const val PAUSE_MAX_MS = 15 * 60_000L
    private const val AWAY_MS = 60_000L
    private const val ITER = 40_000
    private const val KS = "AndroidKeyStore"
    private const val K_PIN = "sich_pin_mac"
    private const val K_BIO = "sich_bio"
    private val TOKEN = "SICH-UNLOCK".toByteArray()

    private lateinit var p: SharedPreferences

    var hasPin by mutableStateOf(false); private set
    var locked by mutableStateOf(true); private set
    var bio by mutableStateOf(false); private set
    /** The fingerprint key was destroyed (a new fingerprint in the phone): the PIN, then turn it on again. */
    var bioLost by mutableStateOf(false); private set
    private var awaySince = 0L

    fun load(ctx: Context) {
        p = ctx.applicationContext.getSharedPreferences("lock", Context.MODE_PRIVATE)
        hasPin = p.contains("hash")
        bio = p.getBoolean("bio", false)
        if (bio && !p.contains("bioMode")) { p.edit().putBoolean("bio", false).apply(); bio = false }   // turned on before the key existed: turn on again
    }

    // ------------------------------------------------------------ when to ask
    /** The app opened anew (not a screen rotation): ask again. */
    fun lockNow() { if (hasPin) locked = true }
    fun away() { awaySince = SystemClock.elapsedRealtime() }
    fun back() { if (hasPin && awaySince > 0 && SystemClock.elapsedRealtime() - awaySince > AWAY_MS) locked = true; awaySince = 0 }

    // ------------------------------------------------------------ the PIN
    private fun ks(): KeyStore = KeyStore.getInstance(KS).apply { load(null) }
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITER, 256)).encoded

    /** The HMAC key that stays in the phone's secure hardware. */
    private fun macKey(): SecretKey {
        (ks().getKey(K_PIN, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KS)
        g.init(KeyGenParameterSpec.Builder(K_PIN, KeyProperties.PURPOSE_SIGN).build())
        return g.generateKey()
    }

    private fun seal(b: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(macKey()) }.doFinal(b)

    /** v2 = sealed by the Keystore; v1 = PBKDF2 only (a phone whose Keystore failed). */
    private fun digest(pin: String, salt: ByteArray, v: Int): ByteArray = if (v >= 2) seal(pbkdf2(pin, salt)) else pbkdf2(pin, salt)

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val (h, v) = try { seal(pbkdf2(pin, salt)) to 2 } catch (_: Exception) { pbkdf2(pin, salt) to 1 }
        p.edit().putString("salt", b64(salt)).putString("hash", b64(h)).putInt("v", v)
            .putInt("fails", 0).putInt("rounds", 0).putLong("until", 0).apply()
        hasPin = true; locked = false
    }

    /** Is this the PIN? (counts the wrong tries) */
    fun check(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val salt = unb64(p.getString("salt", null) ?: return false)
        val v = p.getInt("v", 1)
        val ok = try { MessageDigest.isEqual(digest(pin, salt, v), unb64(p.getString("hash", null) ?: return false)) } catch (_: Exception) { false }
        if (ok) {
            p.edit().putInt("fails", 0).putInt("rounds", 0).putLong("until", 0).apply()
            if (v < 2) try { setPin(pin) } catch (_: Exception) {}        // an old PIN: seal it with the Keystore now
            return true
        }
        val f = p.getInt("fails", 0) + 1
        if (f >= TRIES) {
            val r = p.getInt("rounds", 0)
            val pause = minOf(PAUSE_MS shl minOf(r, 10), PAUSE_MAX_MS)
            p.edit().putInt("fails", 0).putInt("rounds", r + 1).putLong("until", System.currentTimeMillis() + pause).apply()
        } else p.edit().putInt("fails", f).apply()
        return false
    }

    fun triesLeft(): Int = TRIES - p.getInt("fails", 0)

    /** Seconds still to wait after too many wrong tries (0 = may try). */
    fun waitSeconds(): Int = ((p.getLong("until", 0) - System.currentTimeMillis() + 999) / 1000).toInt().coerceAtLeast(0)

    fun unlock(pin: String): Boolean = check(pin).also { if (it) { locked = false; bioLost = false } }

    // ------------------------------------------------------------ fingerprint / face
    private fun can(ctx: Context, a: Int) = BiometricManager.from(ctx).canAuthenticate(a) == BiometricManager.BIOMETRIC_SUCCESS

    /** Can this phone open the app with a fingerprint or the face (set up in the phone's settings)? */
    fun bioAvailable(ctx: Context): Boolean = can(ctx, BIOMETRIC_WEAK)

    /** A "strong" biometric: the Keystore key is used. */
    fun bioStrong(ctx: Context): Boolean = can(ctx, BIOMETRIC_STRONG)

    /** The way it was turned on: "strong" (the key) or "weak" (the prompt only). */
    val bioMode: String get() = p.getString("bioMode", "") ?: ""

    private fun newBioKey(): SecretKey {
        val k = ks(); if (k.containsAlias(K_BIO)) k.deleteEntry(K_BIO)
        val b = KeyGenParameterSpec.Builder(K_BIO, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        else @Suppress("DEPRECATION") b.setUserAuthenticationValidityDurationSeconds(-1)
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS); g.init(b.build())
        return g.generateKey()
    }

    /** Turning the fingerprint on: a fresh key, to be opened by the biometric prompt. */
    fun bioEncryptCipher(): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, newBioKey()) }

    /** After the prompt: keep the sealed token; from now on only this finger hardware can open it. */
    fun bioSaveStrong(c: Cipher) {
        val ct = c.doFinal(TOKEN)
        p.edit().putBoolean("bio", true).putString("bioMode", "strong").putString("bioIv", b64(c.iv)).putString("bioCt", b64(ct)).apply()
        bio = true; bioLost = false
    }

    fun bioSaveWeak() { p.edit().putBoolean("bio", true).putString("bioMode", "weak").remove("bioIv").remove("bioCt").apply(); bio = true; bioLost = false }

    /** Opening: the cipher for the prompt; null = the key is gone (a new fingerprint in the phone). */
    fun bioDecryptCipher(): Cipher? = try {
        val key = ks().getKey(K_BIO, null) as SecretKey
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, unb64(p.getString("bioIv", "")!!))) }
    } catch (_: Exception) {
        bioOff(); bioLost = true; null
    }

    private var bioPassed = false

    /** The prompt opened the key: does it open our token? (the app opens with finishBio, after the animation) */
    fun verifyStrong(c: Cipher): Boolean {
        val ok = bioMode == "strong" && try { c.doFinal(unb64(p.getString("bioCt", "")!!)).contentEquals(TOKEN) } catch (_: Exception) { false }
        bioPassed = ok
        return ok
    }

    /** A weak biometric (the prompt only) said yes. */
    fun passWeak() { bioPassed = bioMode == "weak" }

    /** Open the app if the biometric check above passed. */
    fun finishBio() { if (bioPassed) { bioPassed = false; locked = false } }

    fun bioOff() {
        p.edit().putBoolean("bio", false).remove("bioMode").remove("bioIv").remove("bioCt").apply(); bio = false
        try { ks().deleteEntry(K_BIO) } catch (_: Exception) {}
    }

    // ------------------------------------------------------------ forgot the PIN
    /** Wipe all of the app's data on this phone (Android closes the app). */
    fun reset(ctx: Context) {
        try { ks().apply { deleteEntry(K_BIO); deleteEntry(K_PIN) } } catch (_: Exception) {}
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).clearApplicationUserData()
    }
}
