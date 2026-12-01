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
}
