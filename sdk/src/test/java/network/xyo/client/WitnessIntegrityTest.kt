package network.xyo.client

import com.squareup.moshi.Json
import network.xyo.client.account.Account
import network.xyo.client.account.QuantAccount
import network.xyo.client.boundwitness.*
import network.xyo.client.lib.JsonSerializable
import network.xyo.client.payload.Payload
import network.xyo.client.payload.PayloadHasher
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class WitnessIntegrityTest {
    class TaggedPayload(@Json(name = "\$tag") val tag: String? = null) : Payload("network.test")

    @Test
    fun signedReferencesRequireFullHashes() {
        val original = TaggedPayload()
        val tagged = TaggedPayload("added")
        val hash = PayloadHasher.hashHex(original)
        val bw = BoundWitness().apply {
            payload_hashes = listOf(hash)
            payload_schemas = listOf(original.schema)
        }
        assertEquals(hash, PayloadHasher.dataHashHex(tagged))
        val substituted = BoundWitnessWrapper(bw, listOf(tagged))
        assertEquals(listOf(hash), substituted.missingPayloads())
        assertTrue(substituted.payloadsBySchema<Payload>(original.schema).isEmpty())
        assertEquals(listOf(original), BoundWitnessWrapper(bw, listOf(original)).payloadsBySchema<Payload>(original.schema))
    }

    @Test
    fun invalidSignatureScalarsCannotIdentifyASigner() {
        val order = network.xyo.client.lib.Secp256k1CurveConstants.n
        val one = java.math.BigInteger.ONE
        for (invalid in listOf(java.math.BigInteger.ZERO, order)) {
            assertNull(network.xyo.client.lib.recoverPublicKey(one, invalid, one, 0))
            assertNull(network.xyo.client.lib.recoverPublicKey(one, one, invalid, 0))
        }
    }

    @Test
    fun comparesCanonicalSignerIdentities() {
        val identity = Account.random().addressString
        val bw = BoundWitness().apply { addresses = listOf(identity, "0x" + identity.uppercase()) }
        assertTrue(BoundWitnessValidator(bw).addressesUniqueness().isNotEmpty())
        bw.addresses = listOf(identity, Account.random().addressString)
        assertTrue(BoundWitnessValidator(bw).addressesUniqueness().isEmpty())
    }

    @Test
    fun numericBoundariesAreExplicit() {
        for (value in listOf("9007199254740990", "9007199254740991", "-9007199254740990", "-9007199254740991")) {
            val json = "{\"value\":$value}"
            assertEquals(json, JsonSerializable.sortJson(json))
        }
        for (value in listOf("9007199254740992", "9007199254740993", "-9007199254740992")) {
            assertThrows<IllegalArgumentException> { JsonSerializable.sortJson("{\"value\":$value}") }
        }
    }

    @Test
    fun rejectsNonstandardSeedLengthsAcrossImports() {
        for (size in listOf(0, 31, 33)) {
            assertThrows<IllegalArgumentException> { QuantAccount(ByteArray(size)) }
            assertThrows<IllegalArgumentException> { QuantAccount.fromPrivateKey(ByteArray(size)) }
            assertThrows<IllegalArgumentException> { QuantAccount.fromPrivateKey("00".repeat(size)) }
        }
    }
}
