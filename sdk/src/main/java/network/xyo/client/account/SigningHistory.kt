package network.xyo.client.account

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import network.xyo.client.account.model.Account as Signer
import network.xyo.client.account.model.PreviousHashStore
import network.xyo.client.account.model.AtomicPreviousHashStore
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

private class LocalHead(val identity: String, @Volatile var value: ByteArray?)
private val liveHeads = java.util.WeakHashMap<String, java.lang.ref.WeakReference<LocalHead>>()

class SignerHistory internal constructor(
    private val identity: String,
    initial: ByteArray?,
    private val defaultStore: () -> PreviousHashStore?
) {
    private val initialHead = initial?.copyOf()
    private val local by lazy {
        synchronized(liveHeads) {
            liveHeads[identity]?.get() ?: LocalHead(identity, initialHead).also {
                liveHeads[identity] = java.lang.ref.WeakReference(it)
            }
        }
    }
    @Volatile private var storedHead = initialHead
    private var boundStore: PreviousHashStore? = null
    internal val store get() = boundStore ?: defaultStore()
    internal val head get() = if (store == null) local.value else storedHead
    internal fun committed(hash: ByteArray) {
        if (store == null) local.value = hash.copyOf() else storedHead = hash.copyOf()
    }
    internal fun initialPredecessor() = initialHead
    internal fun bind(store: PreviousHashStore, head: ByteArray?) {
        boundStore = store
        storedHead = head?.copyOf()
    }
}

private val signingStripes = Array(64) { Mutex() }

private suspend fun <T> withStripedLocks(keys: Collection<Any>, block: suspend () -> T): T {
    val indices = keys.map { (it.hashCode() and 0x7fffffff) % signingStripes.size }.distinct().sorted()
    val locked = ArrayList<Mutex>(indices.size)
    try {
        for (index in indices) {
            val mutex = signingStripes[index]
            mutex.lock()
            locked.add(mutex)
        }
        return block()
    } finally {
        for (i in locked.lastIndex downTo 0) {
            locked[i].unlock()
        }
    }
}

private class SigningSession(val accounts: List<Signer>) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<SigningSession>
    val pending = mutableMapOf<Signer, ByteArray>()
    val delegates = mutableMapOf<Signer, SignerHistory>()
}

internal suspend fun signAndAdvance(account: Signer, hash: ByteArray, sign: (ByteArray) -> ByteArray): ByteArray {
    val session = currentCoroutineContext()[SigningSession]
    if (session == null) return withSigningHistory(listOf(account)) { signAndAdvance(account, hash, sign) }
    val owner = session.accounts.firstOrNull {
        it === account ||
            (it.signingHistory != null && it.signingHistory === account.signingHistory) ||
            it.addressString == account.addressString
    } ?: error("Signer is outside the active signing session")
    val digest = hash.copyOf()
    val signature = sign(digest)
    session.pending[owner] = digest
    if (owner.signingHistory == null) {
        account.signingHistory?.let { session.delegates[owner] = it }
    }
    return signature
}

/** Build and sign against the current committed heads. Return only after persistence succeeds. */
suspend fun <T> withSigningHistory(accounts: List<Signer>, build: suspend (List<String?>) -> T): T {
    val stores = accounts.associateWith { it.signingHistory?.store }
    val persistent = stores.values.filterNotNull()
    val durable = persistent.filterIsInstance<AtomicPreviousHashStore>().distinctBy { it.transactionKey }
    val custom = stores.filterValues { it != null && it !is AtomicPreviousHashStore }
    require(durable.size <= 1 && (custom.isEmpty() || (durable.isEmpty() && custom.size == 1))) {
        "Co-signers with persistent history must share an atomic history store"
    }
    val lockKeys = buildList<Any>(accounts.size + durable.size + custom.size) {
        for (signer in accounts) add(signer.addressString)
        for (store in durable) add(store.transactionKey)
        for (store in custom.values) store?.let(::add)
    }
    return withStripedLocks(lockKeys) {
        val session = SigningSession(accounts)
        val heads = mutableMapOf<Signer, ByteArray?>()
        for ((signer, store) in stores) {
            if (store !is AtomicPreviousHashStore) {
                heads[signer] = if (store == null) signer.previousHash
                    else store.getItem(signer.address) ?: signer.signingHistory?.initialPredecessor()
            }
        }
        suspend fun buildRecord(): T = withContext(session) { build(accounts.map { heads[it]?.toHexString() }) }

        val store = durable.singleOrNull()
        val result = if (store == null) buildRecord() else store.updateHeads { snapshot ->
            session.pending.clear()
            session.delegates.clear()
            val members = accounts.filter { stores[it] is AtomicPreviousHashStore }
            for (member in members) {
                heads[member] = snapshot[member.address.toHexString()]?.hexToByteArray()
                    ?: member.signingHistory?.initialPredecessor()
            }
            val value = buildRecord()
            val updates = members.mapNotNull { member ->
                session.pending[member]?.let { member.address.toHexString() to it.toHexString() }
            }.toMap()
            value to updates
        }
        for ((signer, target) in custom) session.pending[signer]?.let { target!!.setItem(signer.address, it) }
        for ((signer, delegate) in session.delegates) {
            val hash = session.pending[signer] ?: continue
            delegate.store?.setItem(signer.address, hash)
            delegate.committed(hash)
        }
        for ((signer, hash) in session.pending) signer.signingHistory?.committed(hash)
        result
    }
}
