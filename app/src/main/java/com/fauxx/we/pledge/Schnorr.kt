package com.fauxx.we.pledge

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * BIP-340 Schnorr signatures on secp256k1, the signature scheme Nostr uses. Plain BigInteger
 * arithmetic in Jacobian coordinates: no native library, and fast enough for the few hundred
 * signatures a campaign count checks. Checked against the BIP-340 test vectors.
 *
 * Keys here are throwaway keys made for one campaign; nothing in this file touches an account.
 */
object Schnorr {

    private val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val GX = BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16)
    private val GY = BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16)
    private val SEVEN = BigInteger.valueOf(7)
    private val TWO = BigInteger.valueOf(2)
    private val THREE = BigInteger.valueOf(3)

    /** An affine point; null stands for the point at infinity. */
    private data class Pt(val x: BigInteger, val y: BigInteger)

    /** A Jacobian point (X, Y, Z) standing for (X/Z², Y/Z³); Z = 0 is infinity. */
    private class Jac(val x: BigInteger, val y: BigInteger, val z: BigInteger) {
        val infinite get() = z.signum() == 0
    }

    private val G = Pt(GX, GY)
    private val INF = Jac(BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)

    private fun BigInteger.m() = mod(P)

    private fun Pt.jac() = Jac(x, y, BigInteger.ONE)

    private fun Jac.affine(): Pt? {
        if (infinite) return null
        val zi = z.modInverse(P)
        val zi2 = zi.multiply(zi).m()
        return Pt(x.multiply(zi2).m(), y.multiply(zi2).multiply(zi).m())
    }

    private fun dbl(p: Jac): Jac {
        if (p.infinite || p.y.signum() == 0) return INF
        val y2 = p.y.multiply(p.y).m()
        val s = p.x.multiply(y2).shiftLeft(2).m()
        val m = p.x.multiply(p.x).multiply(THREE).m()
        val x3 = m.multiply(m).subtract(s.shiftLeft(1)).m()
        val y3 = m.multiply(s.subtract(x3)).subtract(y2.multiply(y2).shiftLeft(3)).m()
        val z3 = p.y.multiply(p.z).shiftLeft(1).m()
        return Jac(x3, y3, z3)
    }

    private fun add(p: Jac, q: Jac): Jac {
        if (p.infinite) return q
        if (q.infinite) return p
        val z1z1 = p.z.multiply(p.z).m()
        val z2z2 = q.z.multiply(q.z).m()
        val u1 = p.x.multiply(z2z2).m()
        val u2 = q.x.multiply(z1z1).m()
        val s1 = p.y.multiply(q.z).multiply(z2z2).m()
        val s2 = q.y.multiply(p.z).multiply(z1z1).m()
        if (u1 == u2) return if (s1 == s2) dbl(p) else INF
        val h = u2.subtract(u1).m()
        val r = s2.subtract(s1).m()
        val h2 = h.multiply(h).m()
        val h3 = h2.multiply(h).m()
        val u1h2 = u1.multiply(h2).m()
        val x3 = r.multiply(r).subtract(h3).subtract(u1h2.shiftLeft(1)).m()
        val y3 = r.multiply(u1h2.subtract(x3)).subtract(s1.multiply(h3)).m()
        val z3 = h.multiply(p.z).multiply(q.z).m()
        return Jac(x3, y3, z3)
    }

    private fun mul(p: Pt, k: BigInteger): Jac {
        var r = INF
        val base = p.jac()
        for (i in k.bitLength() - 1 downTo 0) {
            r = dbl(r)
            if (k.testBit(i)) r = add(r, base)
        }
        return r
    }

    private fun liftX(x: BigInteger): Pt? {
        if (x >= P) return null
        val c = x.modPow(THREE, P).add(SEVEN).m()
        val y = c.modPow(P.add(BigInteger.ONE).shiftRight(2), P)
        if (y.multiply(y).m() != c) return null
        return Pt(x, if (y.testBit(0)) P.subtract(y) else y)
    }

    private fun bytes32(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
            else -> ByteArray(32 - raw.size) + raw
        }
    }

    private fun int(b: ByteArray) = BigInteger(1, b)

    private fun sha256(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update(it) }
        return md.digest()
    }

    private val tagCache = HashMap<String, ByteArray>()

    private fun taggedHash(tag: String, vararg parts: ByteArray): ByteArray {
        val t = synchronized(tagCache) { tagCache.getOrPut(tag) { sha256(tag.toByteArray()) } }
        return sha256(t, t, *parts)
    }

    /** A new random secret key, 32 bytes. */
    fun newSecretKey(random: SecureRandom = SecureRandom()): ByteArray {
        while (true) {
            val b = ByteArray(32).also { random.nextBytes(it) }
            val d = int(b)
            if (d.signum() > 0 && d < N) return b
        }
    }

    /** The 32-byte x-only public key for [secret]. */
    fun publicKey(secret: ByteArray): ByteArray {
        val d = int(secret)
        require(d.signum() > 0 && d < N) { "secret key out of range" }
        return bytes32(mul(G, d).affine()!!.x)
    }

    /** Sign [message] with [secret]; [aux] is 32 bytes of fresh randomness. */
    fun sign(message: ByteArray, secret: ByteArray, aux: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }): ByteArray {
        val d0 = int(secret)
        require(d0.signum() > 0 && d0 < N) { "secret key out of range" }
        require(aux.size == 32) { "aux must be 32 bytes" }
        val pt = mul(G, d0).affine()!!
        val d = if (pt.y.testBit(0)) N.subtract(d0) else d0
        val px = bytes32(pt.x)
        val t = bytes32(d).also { db ->
            val h = taggedHash("BIP0340/aux", aux)
            for (i in 0 until 32) db[i] = (db[i].toInt() xor h[i].toInt()).toByte()
        }
        val k0 = int(taggedHash("BIP0340/nonce", t, px, message)).mod(N)
        require(k0.signum() != 0) { "nonce is zero" }
        val r = mul(G, k0).affine()!!
        val k = if (r.y.testBit(0)) N.subtract(k0) else k0
        val rx = bytes32(r.x)
        val e = int(taggedHash("BIP0340/challenge", rx, px, message)).mod(N)
        return rx + bytes32(k.add(e.multiply(d)).mod(N))
    }

    /** True when [sig] is a valid signature of [message] by x-only [publicKey]. */
    fun verify(message: ByteArray, publicKey: ByteArray, sig: ByteArray): Boolean {
        if (publicKey.size != 32 || sig.size != 64) return false
        val pt = liftX(int(publicKey)) ?: return false
        val r = int(sig.copyOfRange(0, 32))
        val s = int(sig.copyOfRange(32, 64))
        if (r >= P || s >= N) return false
        val e = int(taggedHash("BIP0340/challenge", sig.copyOfRange(0, 32), publicKey, message)).mod(N)
        val negP = Pt(pt.x, P.subtract(pt.y).m())
        val big = add(mul(G, s), mul(negP, e))
        val rr = big.affine() ?: return false
        if (rr.y.testBit(0)) return false
        return rr.x == r
    }
}

private const val HEX = "0123456789abcdef"

internal fun ByteArray.hex(): String {
    val out = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xff
        out.append(HEX[v shr 4]).append(HEX[v and 0xf])
    }
    return out.toString()
}

/** Hex to bytes; throws IllegalArgumentException on anything that isn't even-length hex. */
internal fun String.unhex(): ByteArray {
    require(length % 2 == 0) { "odd hex length" }
    return ByteArray(length / 2) {
        val hi = Character.digit(this[it * 2], 16)
        val lo = Character.digit(this[it * 2 + 1], 16)
        require(hi >= 0 && lo >= 0) { "not hex" }
        ((hi shl 4) or lo).toByte()
    }
}
