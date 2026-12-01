package network.xyo.client.account.model

/**
 * Backward-compatible alias for [AccountInstance].
 *
 * New code should prefer [AccountInstance] to match JS SDK naming.
 */
interface Account : AccountInstance {
    /** Shared by account wrappers that delegate signing to the same SDK signer. */
    val signingHistory: network.xyo.client.account.SignerHistory? get() = null
}
