package com.fauxx.we.apps

import java.io.File
import java.util.zip.ZipFile

/** Tracking code worth knowing about, found by the Java package its classes live in. */
data class SdkSignature(
    val name: String,
    /** Package prefixes, like "com.inmobi". */
    val packages: List<String>,
    val why: String,
    val source: String,
)

object SdkSignatures {
    private const val EFF = "https://www.eff.org/deeplinks/2026/07/developers-beware-ad-libraries-betray-your-users-location-privacy"

    val ALL: List<SdkSignature> = listOf(
        SdkSignature("InMobi", listOf("com.inmobi"),
            "Ad library the EFF found passing location on to ad buyers.", EFF),
        SdkSignature("BidMachine", listOf("io.bidmachine"),
            "Ad library the EFF found passing location on to ad buyers.", EFF),
        SdkSignature("Verve (PubNative HyBid)", listOf("net.pubnative"),
            "Ad library the EFF found passing location on to ad buyers.", EFF),
        SdkSignature("Arity (Allstate)", listOf("com.arity"),
            "Driving-data code owned by the insurer Allstate. Texas sued Allstate over the data it collected.", "https://www.texasattorneygeneral.gov/news/releases/attorney-general-ken-paxton-sues-allstate-and-arity-unlawfully-collecting-using-and-selling-over-45"),
        SdkSignature("Meta app events", listOf("com.facebook.appevents"),
            "Tells Meta what you do in the app, even without a Facebook account.", "https://developers.facebook.com/docs/app-events/"),
    )
}

/**
 * Looks inside an installed app's code for the packages in [SdkSignatures]. It reads the class
 * names listed in each classes.dex file of the APK; nothing is run and nothing leaves the phone.
 */
object SdkScanner {

    /** Names of the signatures found in the APK files at [paths]. */
    fun scanApk(paths: List<String>, signatures: List<SdkSignature> = SdkSignatures.ALL): List<SdkSignature> {
        val prefixes = signatures.associateWith { s -> s.packages.map { descriptor(it) } }
        val found = mutableSetOf<SdkSignature>()
        for (path in paths) {
            if (!File(path).canRead()) continue
            runCatching {
                ZipFile(path).use { zip ->
                    for (entry in zip.entries()) {
                        if (!DEX.matches(entry.name)) continue
                        val dex = zip.getInputStream(entry).use { it.readBytes() }
                        val names = typeNames(dex, prefixes.values.flatten())
                        for ((sig, ps) in prefixes) if (ps.any { p -> names.any { it.startsWith(p) } }) found += sig
                        if (found.size == signatures.size) return signatures
                    }
                }
            }
        }
        return signatures.filter { it in found }
    }

    private val DEX = Regex("""classes\d*\.dex""")

    /** "com.inmobi" -> "Lcom/inmobi/" as bytes. */
    internal fun descriptor(pkg: String): ByteArray = ("L" + pkg.replace('.', '/') + "/").toByteArray(Charsets.US_ASCII)

    /**
     * Strings in the dex string table that start with any of [prefixes]. Reads the table as the
     * dex format lays it out: string_ids_size and string_ids_off in the header, then for each
     * string a ULEB128 length followed by MUTF-8 bytes. Returns an empty list for anything that
     * isn't a dex file.
     */
    internal fun typeNames(dex: ByteArray, prefixes: List<ByteArray>): List<ByteArray> {
        if (dex.size < 0x70 || dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() || dex[2] != 'x'.code.toByte()) {
            return emptyList()
        }
        val count = u32(dex, 0x38)
        val idsOff = u32(dex, 0x3C)
        if (count <= 0 || idsOff <= 0 || idsOff.toLong() + count.toLong() * 4 > dex.size) return emptyList()
        val out = mutableListOf<ByteArray>()
        for (i in 0 until count) {
            var p = u32(dex, idsOff + i * 4)
            if (p <= 0 || p >= dex.size) continue
            // Skip the ULEB128 length.
            while (p < dex.size && dex[p].toInt() and 0x80 != 0) p++
            p++
            if (p >= dex.size || dex[p] != 'L'.code.toByte()) continue
            for (prefix in prefixes) {
                if (startsWith(dex, p, prefix)) {
                    var end = p
                    while (end < dex.size && dex[end].toInt() != 0) end++
                    out += dex.copyOfRange(p, end)
                    break
                }
            }
        }
        return out
    }

    private fun startsWith(a: ByteArray, at: Int, prefix: ByteArray): Boolean {
        if (at + prefix.size > a.size) return false
        for (j in prefix.indices) if (a[at + j] != prefix[j]) return false
        return true
    }

    private fun u32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or
            ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean = startsWith(this, 0, prefix)
}
