package network.xyo.chain.protocol.validation

import network.xyo.chain.protocol.transaction.TransactionBoundWitness
import network.xyo.client.account.address.XyoAddress

class TransactionFromValidator : TransactionValidator {
    override fun validate(transaction: TransactionBoundWitness): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()

        if (transaction.from.isBlank()) {
            errors.add(ValidationError("MISSING_FROM", "Transaction must have a 'from' address"))
        } else if (XyoAddress.canonical(transaction.from) == null) {
            errors.add(ValidationError("INVALID_FROM", "Invalid 'from' address format"))
        }

        if (transaction.addresses.isEmpty()) {
            errors.add(ValidationError("MISSING_ADDRESSES", "Transaction must have at least one signer address"))
        } else if (XyoAddress.canonical(transaction.from) != null &&
            transaction.addresses.none { XyoAddress.equal(transaction.from, it) }
        ) {
            errors.add(
                ValidationError(
                    "FROM_NOT_SIGNER",
                    "Transaction 'from' address must be one of the signer addresses",
                ),
            )
        }

        return errors
    }
}
