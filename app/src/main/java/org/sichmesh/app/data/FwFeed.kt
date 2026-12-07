// The pure part of the firmware update through the phone (FwUpdate.kt): the signature of the release feed, the version rule
// and what a feed may offer. No Android in here, so the PC unit tests check it against the real release files.
package org.sichmesh.app.data

import org.json.JSONObject
import java.math.BigInteger
import java.net.URI
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec

object FwFeed {
    /** The release key's public half: the same bytes as WEB_SIGN_PUB in sich-s3 include/web_keys.h. */
    const val SIGN_PUB_HEX = "04a7eedee69f5c59ec9ca66b7ce2aa8e0214532bdf183b401211cfd14039648dce9ce703434a756f02cdc9ffe03acfca485b36ce394c391e732286cbedee286583"
    const val HDR = 192                               // the .sfw header (sich-s3 src/fwupd.h)
    const val MAX_SIZE = 8 shl 20
    const val FEED_HOST = "flasher.sichmesh.org"     // the only place the app reads an update list from

    /** The feed address the device gave (status node.feed): https on the release site only. */
    fun feedOk(url: String): Boolean = url.startsWith("https://") && runCatching { URI(url).host == FEED_HOST }.getOrDefault(false)

    data class Offer(val variant: String, val version: String, val url: String, val size: Int, val notesEn: List<String>, val notesUk: List<String>)

    /** ECDSA P-256 over SHA-256 of [data]; [sigHex] = raw r|s as 128 hex characters (as tools/make_release.py writes it). */
    fun verify(data: ByteArray, sigHex: String, pubHex: String = SIGN_PUB_HEX): Boolean = runCatching {
        val sig = hex(sigHex.trim()); val pub = hex(pubHex)
        if (sig.size != 64 || pub.size != 65 || pub[0] != 4.toByte()) return false
        val params = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
        val key = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, pub.copyOfRange(1, 33)), BigInteger(1, pub.copyOfRange(33, 65))), params))
        Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(data); verify(der(sig)) }
    }.getOrDefault(false)

    /** The device's rule (sich-s3 fwupd.cpp cmpVersion): "2.0.0-beta.1" < "2.0.0-beta.10" < "2.0.0-rc.1" < "2.0.0" < "2.0.1-beta.1". */
    fun cmpVersion(a: String, b: String): Int {
        val (na, ra) = split(a); val (nb, rb) = split(b)
        for (k in 0 until 3) if (na[k] != nb[k]) return na[k].compareTo(nb[k])
        if (ra.first != rb.first) return ra.first.compareTo(rb.first)
        return ra.second.compareTo(rb.second)
    }

    /** The feed, if it is signed and says something this board can take: else null. */
    fun parseFeed(json: ByteArray, sigHex: String, board: String, feedUrl: String): Offer? {
        if (!verify(json, sigHex)) return null
        val j = runCatching { JSONObject(String(json, Charsets.UTF_8)) }.getOrNull() ?: return null
        val url = j.optString("url"); val size = j.optInt("size")
        val sameHost = runCatching { URI(url).host == URI(feedUrl).host }.getOrDefault(false)
        if (j.optString("variant") != board || j.optString("version").isEmpty() || !url.startsWith("https://") || !sameHost ||
            size <= HDR + 1024 || size > MAX_SIZE) return null
        val notes = j.optJSONObject("notes")
        fun lines(k: String) = notes?.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        return Offer(board, j.optString("version"), url, size, lines("en"), lines("uk"))
    }

    // ---------------------------------------------------------------- helpers
    private fun split(v: String): Pair<List<Long>, Pair<Int, Long>> {
        var s = v; val n = mutableListOf<Long>()
        for (k in 0 until 3) {
            val m = Regex("^-?\\d+").find(s); n += m?.value?.toLongOrNull() ?: 0L; s = s.substring(m?.value?.length ?: 0)
            if (k < 2 && s.startsWith(".")) s = s.substring(1)
        }
        if (!s.startsWith("-")) return n to (3 to 0L)
        s = s.substring(1)
        val r = when { s.startsWith("alpha") -> { s = s.substring(5); 0 }; s.startsWith("beta") -> { s = s.substring(4); 1 }; s.startsWith("rc") -> { s = s.substring(2); 2 }; else -> return n to (3 to 0L) }
        if (s.startsWith(".") || s.startsWith("-")) s = s.substring(1)
        return n to (r to (Regex("^-?\\d+").find(s)?.value?.toLongOrNull() ?: 0L))
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun der(rs: ByteArray): ByteArray {                // raw r|s -> ASN.1 DER, as Java's Signature wants it
        fun int(b: ByteArray): ByteArray { val v = BigInteger(1, b).toByteArray(); return byteArrayOf(2, v.size.toByte()) + v }
        val body = int(rs.copyOfRange(0, 32)) + int(rs.copyOfRange(32, 64))
        return byteArrayOf(0x30, body.size.toByte()) + body
    }
}
