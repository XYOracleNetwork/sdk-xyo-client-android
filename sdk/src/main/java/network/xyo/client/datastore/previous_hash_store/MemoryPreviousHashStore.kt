import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import network.xyo.client.account.model.AtomicPreviousHashStore
import network.xyo.client.types.Address
import network.xyo.client.types.Hash

class MemoryPreviousHashStore : AtomicPreviousHashStore {
    private val mutex = Mutex()
    private val store = mutableMapOf<String, String>()

    override suspend fun getItem(address: Address): Hash? = mutex.withLock { store[address.toHexString()]?.hexToByteArray() }
    override suspend fun removeItem(address: Address) { mutex.withLock { store.remove(address.toHexString()) } }
    override suspend fun setItem(address: Address, previousHash: Hash) {
        mutex.withLock { store[address.toHexString()] = previousHash.toHexString() }
    }
    override suspend fun <T> updateHeads(sign: suspend (Map<String, String>) -> Pair<T, Map<String, String>>): T =
        mutex.withLock {
            val (result, updates) = sign(store.toMap())
            store.putAll(updates)
            result
        }
}
