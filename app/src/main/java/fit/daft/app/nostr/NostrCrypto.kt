package fit.daft.app.nostr

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Pure-Kotlin BIP-340 Schnorr signing over secp256k1 and NIP-19 Bech32 (npub / nsec) encoding.
 */
object NostrCrypto {
    private val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    private val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val GX = BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16)
    private val GY = BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16)
    private val TWO = BigInteger.valueOf(2)
    private val THREE = BigInteger.valueOf(3)
    private val random = SecureRandom()

    private data class Point(val x: BigInteger, val y: BigInteger)

    private fun pointAdd(p1: Point?, p2: Point?): Point? {
        if (p1 == null) return p2
        if (p2 == null) return p1
        if (p1.x == p2.x) {
            if (p1.y != p2.y) return null
            // Point doubling: lambda = (3 * x^2) / (2 * y) mod P
            val num = THREE.multiply(p1.x.multiply(p1.x)).mod(P)
            val den = TWO.multiply(p1.y).mod(P)
            val lam = num.multiply(den.modInverse(P)).mod(P)
            val xr = lam.multiply(lam).subtract(TWO.multiply(p1.x)).mod(P)
            val yr = lam.multiply(p1.x.subtract(xr)).subtract(p1.y).mod(P)
            return Point(xr, yr)
        }
        val num = p2.y.subtract(p1.y).mod(P)
        val den = p2.x.subtract(p1.x).mod(P)
        val lam = num.multiply(den.modInverse(P)).mod(P)
        val xr = lam.multiply(lam).subtract(p1.x).subtract(p2.x).mod(P)
        val yr = lam.multiply(p1.x.subtract(xr)).subtract(p1.y).mod(P)
        return Point(xr, yr)
    }

    private fun scalarMul(k: BigInteger, base: Point = Point(GX, GY)): Point {
        var r: Point? = null
        var q: Point? = base
        var d = k.mod(N)
        while (d.signum() > 0) {
            if (d.testBit(0)) r = pointAdd(r, q)
            q = pointAdd(q, q)
            d = d.shiftRight(1)
        }
        return requireNotNull(r) { "Point at infinity" }
    }

    fun generatePrivateKeyHex(): String {
        while (true) {
            val bytes = ByteArray(32).also { random.nextBytes(it) }
            val d = BigInteger(1, bytes)
            if (d > BigInteger.ZERO && d < N) return toHex(bytes)
        }
    }

    fun derivePublicKeyHex(privHex: String): String {
        val d = BigInteger(1, fromHex(privHex))
        require(d > BigInteger.ZERO && d < N) { "Invalid secp256k1 private key" }
        val pt = scalarMul(d)
        return toHex(to32Bytes(pt.x))
    }

    fun signBip340(msgHash32: ByteArray, privKeyHex: String): String {
        require(msgHash32.size == 32) { "BIP-340 message must be 32 bytes" }
        val d0 = BigInteger(1, fromHex(privKeyHex))
        require(d0 > BigInteger.ZERO && d0 < N) { "Invalid private key" }
        val pubPt = scalarMul(d0)
        val d = if (pubPt.y.testBit(0)) N.subtract(d0) else d0
        val pubBytes = to32Bytes(pubPt.x)

        val aux = ByteArray(32).also { random.nextBytes(it) }
        val auxHash = taggedHash("BIP0340/aux", aux)
        val dBytes = to32Bytes(d)
        val t = ByteArray(32) { i -> (dBytes[i].toInt() xor auxHash[i].toInt()).toByte() }
        val randHash = taggedHash("BIP0340/nonce", t + pubBytes + msgHash32)
        val k0 = BigInteger(1, randHash).mod(N)
        require(k0.signum() != 0) { "Invalid nonce" }
        val rPt = scalarMul(k0)
        val k = if (rPt.y.testBit(0)) N.subtract(k0) else k0
        val rBytes = to32Bytes(rPt.x)

        val eHash = taggedHash("BIP0340/challenge", rBytes + pubBytes + msgHash32)
        val e = BigInteger(1, eHash).mod(N)
        val s = k.add(e.multiply(d)).mod(N)
        return toHex(rBytes + to32Bytes(s))
    }

    fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun taggedHash(tag: String, msg: ByteArray): ByteArray {
        val tagHash = sha256(tag.toByteArray(Charsets.UTF_8))
        val md = MessageDigest.getInstance("SHA-256")
        md.update(tagHash)
        md.update(tagHash)
        md.update(msg)
        return md.digest()
    }

    private fun to32Bytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
            else -> ByteArray(32 - raw.size) + raw
        }
    }

    fun toHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun fromHex(hex: String): ByteArray {
        val clean = hex.trim().lowercase()
        require(clean.length % 2 == 0) { "Odd hex length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    // -------------------------------------------------------------------------
    // Bech32 (NIP-19 npub / nsec)
    // -------------------------------------------------------------------------

    private const val CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

    fun encodeNpub(pubkeyHex: String): String = bech32Encode("npub", fromHex(pubkeyHex))
    fun encodeNsec(privkeyHex: String): String = bech32Encode("nsec", fromHex(privkeyHex))

    fun decodeKeyInputToHex(input: String, expectedHrp: String): String {
        val trimmed = input.trim().lowercase()
        if (trimmed.length == 64 && trimmed.all { it in '0'..'9' || it in 'a'..'f' }) {
            return trimmed
        }
        val (hrp, data) = bech32Decode(trimmed)
        require(hrp == expectedHrp && data.size == 32) { "Expected a valid $expectedHrp or 64-char hex key" }
        return toHex(data)
    }

    private fun bech32Encode(hrp: String, data8Bit: ByteArray): String {
        val data5 = convertBits(data8Bit, 8, 5, pad = true)
        val checksum = createChecksum(hrp, data5)
        val combined = data5 + checksum
        return buildString(hrp.length + 1 + combined.size) {
            append(hrp)
            append('1')
            combined.forEach { append(CHARSET[it]) }
        }
    }

    private fun bech32Decode(str: String): Pair<String, ByteArray> {
        val sep = str.lastIndexOf('1')
        require(sep > 0 && sep + 7 <= str.length) { "Invalid Bech32 format" }
        val hrp = str.substring(0, sep)
        val vals = IntArray(str.length - sep - 1) { i ->
            val idx = CHARSET.indexOf(str[sep + 1 + i])
            require(idx >= 0) { "Invalid Bech32 character" }
            idx
        }
        require(polymod(hrpExpand(hrp) + vals) == 1) { "Invalid Bech32 checksum" }
        val payload5 = vals.copyOfRange(0, vals.size - 6)
        val bytes8 = convertBitsFrom5To8(payload5)
        return hrp to bytes8
    }

    private fun convertBits(data: ByteArray, fromBits: Int, toBits: Int, pad: Boolean): IntArray {
        var acc = 0
        var bits = 0
        val out = ArrayList<Int>()
        val maxv = (1 shl toBits) - 1
        for (b in data) {
            acc = (acc shl fromBits) or (b.toInt() and 0xFF)
            bits += fromBits
            while (bits >= toBits) {
                bits -= toBits
                out.add((acc ushr bits) and maxv)
            }
        }
        if (pad && bits > 0) {
            out.add((acc shl (toBits - bits)) and maxv)
        }
        return out.toIntArray()
    }

    private fun convertBitsFrom5To8(data: IntArray): ByteArray {
        var acc = 0
        var bits = 0
        val out = ArrayList<Byte>()
        for (v in data) {
            acc = (acc shl 5) or v
            bits += 5
            while (bits >= 8) {
                bits -= 8
                out.add(((acc ushr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    private fun hrpExpand(hrp: String): IntArray {
        val ret = IntArray(hrp.length * 2 + 1)
        for (i in hrp.indices) ret[i] = hrp[i].code ushr 5
        ret[hrp.length] = 0
        for (i in hrp.indices) ret[hrp.length + 1 + i] = hrp[i].code and 31
        return ret
    }

    private fun polymod(values: IntArray): Int {
        val gen = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)
        var chk = 1
        for (v in values) {
            val b = chk ushr 25
            chk = ((chk and 0x1ffffff) shl 5) xor v
            for (i in 0..4) {
                if (((b ushr i) and 1) != 0) chk = chk xor gen[i]
            }
        }
        return chk
    }

    private fun createChecksum(hrp: String, data: IntArray): IntArray {
        val values = hrpExpand(hrp) + data + IntArray(6)
        val mod = polymod(values) xor 1
        return IntArray(6) { i -> (mod ushr (5 * (5 - i))) and 31 }
    }
}
