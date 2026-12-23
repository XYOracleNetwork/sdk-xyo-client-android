package network.xyo.client.account.address

object XyoAddress {
    const val QUANT_ADDRESS_BYTE_LENGTH = 20

    fun isLegacyAddress(address: String): Boolean {
        if (address.length != 40) return false
        return address.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun isQuantAddress(address: String): Boolean {
        if (address != address.lowercase()) return false
        val decoded = tryDecodeQuantAddress(address) ?: return false
        return decoded.bytes.size == QUANT_ADDRESS_BYTE_LENGTH
    }

    fun isAddress(address: String): Boolean {
        return canonical(address) != null
    }

    /**
     * Canonical form used for signer identity checks: lowercase 40-char hex for
     * legacy addresses (optional `0x` prefix stripped), unmodified Bech32m for
     * post-quantum addresses. Returns null when [address] is not a valid address.
     */
    fun canonical(address: String): String? {
        if (isQuantAddress(address)) return address
        val hex = address.lowercase().removePrefix("0x")
        return if (isLegacyAddress(hex)) hex else null
    }

    fun equal(a: String, b: String): Boolean {
        val left = canonical(a) ?: return false
        val right = canonical(b) ?: return false
        return left == right
    }

    class DecodedQuantAddress(val hrp: String, val bytes: ByteArray)

    fun tryDecodeQuantAddress(address: String): DecodedQuantAddress? {
        if (address != address.lowercase()) return null
        val decoded = Bech32m.decode(address) ?: return null
        if (decoded.data.size != QUANT_ADDRESS_BYTE_LENGTH) return null
        return DecodedQuantAddress(decoded.hrp, decoded.data)
    }

    fun encodeQuantAddress(hrp: String, bytes: ByteArray): String {
        return Bech32m.encode(hrp, bytes)
    }
}
