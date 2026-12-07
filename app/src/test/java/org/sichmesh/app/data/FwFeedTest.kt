// The app's feed check against the real release files (web-flasher public/firmware/<board>/latest.json + .sig,
// signed by tools/make_release.py with the release key) and the device's version rule (sich-s3 fwupd.cpp cmpVersion).
package org.sichmesh.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FwFeedTest {
    private fun res(name: String) = javaClass.classLoader!!.getResourceAsStream("fw/$name")!!.readBytes()
    private fun feed(board: String) = res("$board-latest.json")
    private fun sig(board: String) = String(res("$board-latest.json.sig"), Charsets.US_ASCII)
    private fun url(board: String) = "https://flasher.sichmesh.org/firmware/$board/latest.json"

    @Test fun realFeedsAreSigned() {
        for (b in listOf("sich-s3", "heltec-v4")) assertTrue(b, FwFeed.verify(feed(b), sig(b)))
    }

    @Test fun aChangedByteOrAWrongSignatureIsRefused() {
        val f = feed("sich-s3").copyOf(); f[f.size / 2] = (f[f.size / 2] + 1).toByte()
        assertFalse(FwFeed.verify(f, sig("sich-s3")))
        assertFalse(FwFeed.verify(feed("sich-s3"), sig("heltec-v4")))           // another file's signature
        assertFalse(FwFeed.verify(feed("sich-s3"), "00".repeat(64)))
        assertFalse(FwFeed.verify(feed("sich-s3"), "zz"))
        val otherKey = "04" + "11".repeat(64)
        assertFalse(FwFeed.verify(feed("sich-s3"), sig("sich-s3"), otherKey))
    }

    @Test fun offerIsForItsOwnBoardOnly() {
        val s3 = FwFeed.parseFeed(feed("sich-s3"), sig("sich-s3"), "s3", url("sich-s3"))
        assertNotNull(s3); s3!!
        assertEquals("s3", s3.variant)
        assertTrue(s3.url.startsWith("https://flasher.sichmesh.org/"))
        assertTrue(s3.notesEn.isNotEmpty() && s3.notesUk.isNotEmpty())
        val h = FwFeed.parseFeed(feed("heltec-v4"), sig("heltec-v4"), "heltec-v4", url("heltec-v4"))
        assertNotNull(h); assertEquals("heltec-v4", h!!.variant)
        assertNull(FwFeed.parseFeed(feed("sich-s3"), sig("sich-s3"), "heltec-v4", url("heltec-v4")))   // an S3 image for a Heltec
        assertNull(FwFeed.parseFeed(feed("sich-s3"), sig("sich-s3"), "s3", "https://example.org/latest.json"))   // file on another host
        assertNull(FwFeed.parseFeed(feed("sich-s3"), sig("heltec-v4"), "s3", url("sich-s3")))          // not signed
    }

    @Test fun feedOnlyFromTheReleaseSite() {
        assertTrue(FwFeed.feedOk(url("sich-s3"))); assertTrue(FwFeed.feedOk(url("heltec-v4")))
        assertFalse(FwFeed.feedOk("http://flasher.sichmesh.org/firmware/sich-s3/latest.json"))      // not https
        assertFalse(FwFeed.feedOk("https://192.168.1.1/latest.json"))                              // the phone's own network
        assertFalse(FwFeed.feedOk("https://flasher.sichmesh.org.evil.example/latest.json"))
        assertFalse(FwFeed.feedOk("https://evil.example/?flasher.sichmesh.org"))
        assertFalse(FwFeed.feedOk(""))
    }

    @Test fun versionRuleIsTheDevicesOne() {
        val order = listOf("2.0.0-alpha.3", "2.0.0-beta.1", "2.0.0-beta.2", "2.0.0-beta.10", "2.0.0-beta.14", "2.0.0-rc.1", "2.0.0", "2.0.1-beta.1", "2.1.0", "10.0.0")
        for (i in order.indices) for (j in order.indices) {
            val c = FwFeed.cmpVersion(order[i], order[j])
            assertEquals("${order[i]} vs ${order[j]}", i.compareTo(j).coerceIn(-1, 1), c.coerceIn(-1, 1))
        }
        assertEquals(0, FwFeed.cmpVersion("2.0.0", "2.0.0-s3"))                   // anything else after the numbers = the release
        assertEquals(0, FwFeed.cmpVersion("2.0.0-beta.14", "2.0.0-beta.14"))
    }
}
