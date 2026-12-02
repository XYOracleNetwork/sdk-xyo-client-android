package network.xyo.chain.protocol.validation

import network.xyo.client.lib.JsonSerializable
import network.xyo.client.boundwitness.BoundWitnessValidator
import network.xyo.client.boundwitness.model.BoundWitnessFields
import network.xyo.client.boundwitness.model.BoundWitnessMeta

private fun sdkErrorCode(message: String): String {
    return when {
        message.startsWith("schema must be") -> "INVALID_SCHEMA"
        message.startsWith("addresses must be unique") -> "DUPLICATE_ADDRESSES"
        message.startsWith("addresses must not be empty") -> "MISSING_ADDRESSES"
        message.startsWith("previous_hashes length") -> "PREVIOUS_HASH_MISMATCH"
        message.startsWith("payload_hashes length") -> "PAYLOAD_MISMATCH"
        message.startsWith("payload_schemas[") -> "INVALID_PAYLOAD_SCHEMA"
        message.startsWith("signatures length") -> "SIGNATURE_MISMATCH"
        message.startsWith("no address at index") -> "MISSING_SIGNATURE_ADDRESS"
        message.startsWith("missing signing digest") -> "MISSING_SIGNING_DIGEST"
        message.startsWith("Missing ML-DSA public key") -> "MISSING_PUBLIC_KEY"
        message.startsWith("Invalid ML-DSA signature") -> "INVALID_SIGNATURE"
        message.startsWith("signature must be 64 bytes") -> "INVALID_SIGNATURE"
        message.startsWith("could not recover public key") -> "INVALID_SIGNATURE"
        message.startsWith("signature address mismatch") -> "SIGNATURE_ADDRESS_MISMATCH"
        message.startsWith("signature validation failed") -> "INVALID_SIGNATURE"
        else -> "BOUND_WITNESS_INVALID"
    }
}

internal fun validateSdkBoundWitness(
    fields: BoundWitnessFields,
    meta: BoundWitnessMeta,
    preflight: Boolean,
    resolvePublicKey: (String) -> ByteArray? = { null },
): List<ValidationError> {
    val verifySignatures = !preflight || meta.__signatures.isNotEmpty()
    val digest = if (verifySignatures) {
        try {
            JsonSerializable.sha256(JsonSerializable.toJson(fields, JsonSerializable.Companion.MetaExclusion.ALL_META))
        } catch (e: IllegalArgumentException) {
            return listOf(ValidationError("INVALID_SIGNING_DATA", e.message ?: "Invalid signing data"))
        }
    } else null
    val validator = BoundWitnessValidator(fields, meta, digest, resolvePublicKey)
    val errors = if (verifySignatures) validator.validate() else buildList {
        addAll(validator.schema())
        addAll(validator.addresses())
        addAll(validator.previousHashes())
        addAll(validator.validatePayloadHashesLength())
        addAll(validator.schemas())
    }
    return errors.map { ValidationError(sdkErrorCode(it.message.orEmpty()), it.message.orEmpty()) }
}
