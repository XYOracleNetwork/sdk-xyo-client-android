package network.xyo.client.account.model

import network.xyo.client.types.Address
import network.xyo.client.types.Hash

interface PreviousHashStore {
    suspend fun getItem(address: Address): Hash?
    suspend fun removeItem(address: Address)
    suspend fun setItem(address: Address, previousHash: Hash)
}

/** Serializes predecessor reads, signing, and the resulting head updates as one transaction. */
interface AtomicPreviousHashStore : PreviousHashStore {
    val transactionKey: Any get() = this
    suspend fun <T> updateHeads(sign: suspend (Map<String, String>) -> Pair<T, Map<String, String>>): T
}
