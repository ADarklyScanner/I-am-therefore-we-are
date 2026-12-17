package com.fauxx.we.pledge

import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPrivateCrtKey

/**
 * One-per-member tokens for a campaign, with RSA blind signatures (Chaum). The organizer signs a
 * blinded token for each member they know, so a pledge carrying a signed token is real, but the
 * organizer can't tell which member's token it is. Each token counts once.
 */
object BlindToken {

    val E: BigInteger = BigInteger.valueOf(65537)
    const val BITS = 2048

    /** The organizer's key. [n] is public and goes in the campaign; [d] stays on their phone. */
    data class OrganizerKey(val n: BigInteger, val d: BigInteger)

    /** What a member keeps while waiting for the organizer's answer. */
    data class Pending(val token: ByteArray, val r: BigInteger, val blinded: BigInteger)

    /** A finished token: the random value and the organizer's signature on it. */
    data class Token(val token: ByteArray, val sig: BigInteger) {
        val tokenHex get() = token.hex()
        val sigHex get() = sig.toString(16)
    }

    fun newOrganizerKey(): OrganizerKey {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(java.security.spec.RSAKeyGenParameterSpec(BITS, E), SecureRandom())
        val key = gen.generateKeyPair().private as RSAPrivateCrtKey
        return OrganizerKey(key.modulus, key.privateExponent)
    }

    /** Full-domain hash of [token] into 0..n-1, so a token can't be forged from other signatures. */
    fun fdh(token: ByteArray, n: BigInteger): BigInteger {
        val need = (n.bitLength() + 7) / 8 + 32
        val out = java.io.ByteArrayOutputStream()
        var counter = 0
        while (out.size() < need) {
            val md = MessageDigest.getInstance("SHA-256")
            md.update("IATWA-TOKEN1".toByteArray())
            md.update(byteArrayOf((counter shr 24).toByte(), (counter shr 16).toByte(), (counter shr 8).toByte(), counter.toByte()))
            md.update(token)
            out.write(md.digest())
            counter++
        }
        return BigInteger(1, out.toByteArray()).mod(n)
    }

    /** Member: make a token and blind it for the organizer. */
    fun blind(n: BigInteger, random: SecureRandom = SecureRandom()): Pending {
        val token = ByteArray(32).also { random.nextBytes(it) }
        var r: BigInteger
        do {
            r = BigInteger(n.bitLength(), random).mod(n)
        } while (r < BigInteger.valueOf(2) || r.gcd(n) != BigInteger.ONE)
        val blinded = fdh(token, n).multiply(r.modPow(E, n)).mod(n)
        return Pending(token, r, blinded)
    }

    /** Organizer: sign a blinded request. They only see a random-looking number. */
    fun signBlinded(key: OrganizerKey, blinded: BigInteger): BigInteger {
        require(blinded.signum() > 0 && blinded < key.n) { "request out of range" }
        return blinded.modPow(key.d, key.n)
    }

    /** Member: unblind the organizer's answer. Null if it isn't a valid signature. */
    fun unblind(n: BigInteger, pending: Pending, signedBlinded: BigInteger): Token? {
        val sig = signedBlinded.multiply(pending.r.modInverse(n)).mod(n)
        return Token(pending.token, sig).takeIf { verify(n, it.token, it.sig) }
    }

    fun verify(n: BigInteger, token: ByteArray, sig: BigInteger): Boolean =
        sig.signum() > 0 && sig < n && sig.modPow(E, n) == fdh(token, n)
}
