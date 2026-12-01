package network.xyo.client.lib

import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.bouncycastle.math.ec.ECAlgorithms
import java.math.BigInteger

data class Point(val x: BigInteger, val y: BigInteger) {
    fun isAtInfinity() = x == BigInteger.ZERO && y == BigInteger.ZERO
}

fun ByteArray.padStart(targetLength: Int, padValue: Byte = 0): ByteArray {
    if (this.size >= targetLength) return this
    val padding = ByteArray(targetLength - this.size) { padValue }
    return padding + this
}

// Double and Add algorithm for point multiplication
fun pointMultiply(k: BigInteger, point: Point): Point {
    var result = Point(BigInteger.ZERO, BigInteger.ZERO) // Infinity point
    var addend = point
    var scalar = k

    while (scalar > BigInteger.ZERO) {
        if (scalar.and(BigInteger.ONE) == BigInteger.ONE) {
            result = pointAdd(result, addend)
        }
        addend = pointDouble(addend)
        scalar = scalar.shiftRight(1)
    }

    return result
}

// Point addition on the elliptic curve
fun pointAdd(p: Point, q: Point): Point {
    if (p.isAtInfinity()) return q
    if (q.isAtInfinity()) return p

    val slope = if (p.x == q.x) {
        if ((p.y + q.y).mod(Secp256k1CurveConstants.p) == BigInteger.ZERO) return Point(BigInteger.ZERO, BigInteger.ZERO)
        (BigInteger.valueOf(3) * p.x.pow(2) + Secp256k1CurveConstants.a).mod(Secp256k1CurveConstants.p) * (BigInteger.valueOf(2) * p.y).modInverse(Secp256k1CurveConstants.p)
    } else {
        (q.y - p.y).mod(Secp256k1CurveConstants.p) * (q.x - p.x).modInverse(Secp256k1CurveConstants.p)
    }.mod(Secp256k1CurveConstants.p)

    val xR = (slope.pow(2) - p.x - q.x).mod(Secp256k1CurveConstants.p)
    val yR = (slope * (p.x - xR) - p.y).mod(Secp256k1CurveConstants.p)

    return Point(xR, yR)
}

// Point doubling on the elliptic curve
fun pointDouble(p: Point): Point = pointAdd(p, p)

private val secp256k1 = CustomNamedCurves.getByName("secp256k1")

/** Recover Q from a valid ECDSA scalar pair and a checked compressed curve point. */
fun recoverPublicKey(messageHash: BigInteger, r: BigInteger, s: BigInteger, v: Int): Point? {
    val n = secp256k1.n
    if (v !in 0..3 || r.signum() <= 0 || r >= n || s.signum() <= 0 || s >= n) return null
    val x = r + n * BigInteger.valueOf((v / 2).toLong())
    if (x >= secp256k1.curve.field.characteristic) return null
    val encoded = byteArrayOf((2 + v % 2).toByte()) + x.toByteArrayPadded(32)
    val point = try {
        secp256k1.curve.decodePoint(encoded)
    } catch (invalid: IllegalArgumentException) {
        return null
    }
    val inverse = r.modInverse(n)
    val key = ECAlgorithms.sumOfTwoMultiplies(
        secp256k1.g, messageHash.negate().multiply(inverse).mod(n),
        point, s.multiply(inverse).mod(n),
    ).normalize()
    if (key.isInfinity || !key.isValid) return null
    return Point(key.affineXCoord.toBigInteger(), key.affineYCoord.toBigInteger())
}

private fun toKeccak(bytes: ByteArray): ByteArray {
    val keccak = Keccak.Digest256()
    keccak.update(bytes)
    return keccak.digest()
}

fun BigInteger.toByteArrayPadded(length: Int): ByteArray {
    val bytes = toByteArray()
    if (bytes.size == length) return bytes
    if (bytes.size == length + 1 && bytes[0] == 0.toByte()) {
        return bytes.copyOfRange(1, bytes.size)
    }
    if (bytes.size < length) {
        return ByteArray(length - bytes.size) + bytes
    }
    return bytes.takeLast(length).toByteArray()
}

// Convert public key to Ethereum address
fun publicKeyToAddress(publicKey: ByteArray): ByteArray {
    val keyWithoutPrefix = if (publicKey.size == 65 && publicKey[0] == 0x04.toByte()) {
        publicKey.copyOfRange(1, publicKey.size)
    } else {
        publicKey
    }
    val hash = toKeccak(keyWithoutPrefix)
    return hash.copyOfRange(12, hash.size)
}

// Main function to recover address
fun recoverPublicKey(messageHash: ByteArray, signature: ByteArray): ByteArray? {
    return recoverPublicKey(messageHash, signature, 0) ?: recoverPublicKey(messageHash, signature, 1)
}

fun recoverPublicKey(messageHash: ByteArray, signature: ByteArray, v: Int): ByteArray? {
    if (signature.size != 64) return null

    val r = BigInteger(1, signature.copyOfRange(0, 32))
    val s = BigInteger(1, signature.copyOfRange(32, 64))

    val messageHashBI = BigInteger(1, messageHash)

    val publicPoint = recoverPublicKey(messageHashBI, r, s, v) ?: return null
    return publicPoint.x.toByteArrayPadded(32) + publicPoint.y.toByteArrayPadded(32)
}
