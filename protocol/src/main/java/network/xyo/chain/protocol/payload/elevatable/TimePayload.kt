package network.xyo.chain.protocol.payload.elevatable

import com.squareup.moshi.JsonClass
import network.xyo.client.payload.PayloadHasher
import network.xyo.client.payload.Payload

/**
 * Elevatable time payload. Matches JS `network.xyo.time`: signed epoch milliseconds, with optional
 * XL1 and Ethereum height/hash anchors. `$epoch` on the block bound witness is unsigned client
 * meta and is not this clock.
 */
@JsonClass(generateAdapter = true)
open class TimePayload(
    val epoch: Long,
    val xl1: Long? = null,
    val xl1Hash: String? = null,
    val ethereum: Long? = null,
    val ethereumHash: String? = null,
) : Payload(SCHEMA) {
    @Transient private var wireHash: String? = null
    @Transient private var projectionHash: String? = null

    internal fun retainWireHash(digest: String) {
        wireHash = digest
        projectionHash = PayloadHasher.hashHex(this)
    }

    internal fun matchesCommitment(expected: String): Boolean {
        if (schema != SCHEMA || epoch !in 0..MAX_EPOCH) return false
        val current = PayloadHasher.hashHex(this)
        val original = wireHash ?: return current == expected
        return original == expected && current == projectionHash
    }

    companion object {
        internal const val MAX_EPOCH = 9_999_999_999_999L
        internal const val SUPPORTED_VERSION = 1_000_000L
        const val SCHEMA = "network.xyo.time"
    }
}
