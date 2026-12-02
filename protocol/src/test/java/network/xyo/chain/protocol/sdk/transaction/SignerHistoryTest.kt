package network.xyo.chain.protocol.sdk.transaction

import kotlinx.coroutines.*
import network.xyo.chain.protocol.transaction.TransactionFeesBigInt
import network.xyo.client.account.Account
import network.xyo.client.account.model.Account as Signer
import network.xyo.client.account.model.PreviousHashStore
import network.xyo.client.boundwitness.BoundWitnessBuilder
import network.xyo.client.lib.JsonSerializable
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.math.BigInteger

class SignerHistoryTest {
    @Test
    fun mixedBuildersAndDelegatesShareOneHistory() = runBlocking {
        val first = Account.random()
        val second = Account.fromPrivateKey(first.privateKey)
        val wrapper = object : Signer by second {}
        val records = (0..11).map { index -> async(Dispatchers.Default) {
            if (index % 2 == 0) {
                val bw = BoundWitnessBuilder().signer(first).build().first
                bw.previous_hashes.single() to bw.dataHash().toHexString()
            } else {
                val fees = TransactionFeesBigInt(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
                val tx = TransactionBuilder().chain("chain").fees(fees).range(0, index.toLong() + 1)
                    .signer(wrapper).build().boundWitness
                val hash = JsonSerializable.sha256(JsonSerializable.toJson(tx, JsonSerializable.Companion.MetaExclusion.ALL_META))
                tx.previous_hashes.single() to hash.toHexString()
            }
        } }.awaitAll()
        val next = records.toMap()
        assertEquals(records.size, next.size)
        var head: String? = null
        repeat(records.size) { head = checkNotNull(next[head]) }
        assertEquals(head, first.previousHash!!.toHexString())
        assertEquals(head, second.previousHash!!.toHexString())
    }

    @Test
    fun failedWritePreservesReleasedWitnessAndExplicitStartingHead() = runBlocking {
        var fail = false
        var stored: ByteArray? = null
        val original = Account.previousHashStore
        Account.previousHashStore = object : PreviousHashStore {
            override suspend fun getItem(address: ByteArray) = stored
            override suspend fun removeItem(address: ByteArray) { stored = null }
            override suspend fun setItem(address: ByteArray, previousHash: ByteArray) {
                check(!fail)
                stored = previousHash
            }
        }
        try {
            val initial = ByteArray(32) { 3 }
            val account = Account(Account.random().privateKey, initial)
            val builder = BoundWitnessBuilder().signer(account)
            val first = builder.build().first
            assertEquals(initial.toHexString(), first.previous_hashes.single())
            val hash = first.dataHash()
            fail = true
            assertTrue(runCatching { builder.build() }.isFailure)
            assertArrayEquals(hash, first.dataHash())
            assertArrayEquals(hash, account.previousHash)
            assertArrayEquals(hash, stored)
        } finally {
            Account.previousHashStore = original
        }
    }

    @Test
    fun manualAccountWrapperWithoutDelegatedSigningHistoryStillAdvances() = runBlocking {
        val inner = Account.random()
        val manualWrapper = object : Signer {
            override val address get() = inner.address
            override val previousHash get() = inner.previousHash
            override val privateKey get() = inner.privateKey
            override val publicKey get() = inner.publicKey
            override val publicKeyUncompressed get() = inner.publicKeyUncompressed
            override suspend fun sign(hash: ByteArray) = inner.sign(hash)
            override fun verify(msg: ByteArray, signature: ByteArray) = inner.verify(msg, signature)
        }
        val first = BoundWitnessBuilder().signer(manualWrapper).build().first
        assertNull(first.previous_hashes.single())
        assertArrayEquals(first.dataHash(), inner.previousHash)

        val second = BoundWitnessBuilder().signer(manualWrapper).build().first
        assertEquals(first.dataHash().toHexString(), second.previous_hashes.single())
        assertArrayEquals(second.dataHash(), inner.previousHash)
    }

    @Test
    fun retryingAtomicStoreClearsStalePendingUpdates() = runBlocking {
        val original = Account.previousHashStore
        var attempts = 0
        val backing = mutableMapOf<String, String>()
        Account.previousHashStore = object : network.xyo.client.account.model.AtomicPreviousHashStore {
            override suspend fun getItem(address: ByteArray) = backing[address.toHexString()]?.hexToByteArray()
            override suspend fun removeItem(address: ByteArray) { backing.remove(address.toHexString()) }
            override suspend fun setItem(address: ByteArray, previousHash: ByteArray) {
                backing[address.toHexString()] = previousHash.toHexString()
            }
            override suspend fun <T> updateHeads(sign: suspend (Map<String, String>) -> Pair<T, Map<String, String>>): T {
                attempts++
                if (attempts == 1) {
                    // Simulate optimistic conflict: first attempt runs, then we retry with updated snapshot.
                    sign(backing.toMap())
                }
                val (value, updates) = sign(backing.toMap())
                backing.putAll(updates)
                return value
            }
        }
        try {
            val account = Account.random()
            val bw = BoundWitnessBuilder().signer(account).build().first
            assertEquals(1, attempts)
            assertEquals(bw.dataHash().toHexString(), backing[account.address.toHexString()])
            assertArrayEquals(bw.dataHash(), account.previousHash)
        } finally {
            Account.previousHashStore = original
        }
    }
}
