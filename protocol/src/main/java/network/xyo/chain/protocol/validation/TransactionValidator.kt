package network.xyo.chain.protocol.validation

import network.xyo.chain.protocol.transaction.TransactionBoundWitness

fun interface TransactionValidator {
    fun validate(transaction: TransactionBoundWitness): List<ValidationError>
}

data class ValidationError(
    val code: String,
    val message: String,
)

@JvmOverloads
fun validateTransaction(
    transaction: TransactionBoundWitness,
    validators: List<TransactionValidator>,
    resolvePublicKey: (String) -> ByteArray? = { null },
): List<ValidationError> {
    return validateSdkBoundWitness(transaction, transaction, preflight = false, resolvePublicKey = resolvePublicKey) + validators.flatMap { it.validate(transaction) }
}

/** Structural checks for an unsigned draft. Any signatures already present are still verified. */
@JvmOverloads
fun validateTransactionPreflight(
    transaction: TransactionBoundWitness,
    validators: List<TransactionValidator>,
    resolvePublicKey: (String) -> ByteArray? = { null },
): List<ValidationError> {
    return validateSdkBoundWitness(transaction, transaction, preflight = true, resolvePublicKey = resolvePublicKey) + validators.flatMap { it.validate(transaction) }
}
