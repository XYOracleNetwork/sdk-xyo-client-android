package network.xyo.chain.protocol.validation

import kotlinx.coroutines.runBlocking
import network.xyo.chain.protocol.block.BlockBoundWitness
import network.xyo.chain.protocol.sdk.transaction.TransactionBuilder
import network.xyo.chain.protocol.transaction.TransactionFeesBigInt
import network.xyo.client.account.Account
import network.xyo.client.lib.JsonSerializable
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.math.BigInteger

class SignedRecordTest {
    @Test
    fun validatesSignaturesOnBuiltTransactions() = runBlocking {
        val signer = Account.random()
        val fees = TransactionFeesBigInt(BigInteger.ONE, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
        val tx = TransactionBuilder().chain("test").range(1, 4).fees(fees).signer(signer).build().boundWitness
        assertEquals(emptyList<ValidationError>(), validateTransaction(tx, emptyList()))
        assertTrue(validateTransaction(tx.copy(exp = 5), emptyList()).isNotEmpty())
        val draft = tx.copy(signatures = null)
        assertTrue(validateTransaction(draft, emptyList()).isNotEmpty())
        assertTrue(validateTransactionPreflight(draft, emptyList()).isEmpty())
        assertTrue(validateTransactionPreflight(tx.copy(exp = 5), emptyList()).isNotEmpty())
    }

    @Test
    fun verifiesPostQuantumKeysAgainstTheClaimedAddress() = runBlocking {
        val account = network.xyo.client.account.QuantAccount.random()
        val fees = TransactionFeesBigInt(BigInteger.ONE, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
        val tx = TransactionBuilder().chain("test").range(1, 4).fees(fees).signer(account).build().boundWitness
        assertTrue(validateTransaction(tx, emptyList()) { account.publicKey }.isEmpty())
        assertEquals(listOf("MISSING_PUBLIC_KEY"), validateTransaction(tx, emptyList()).map { it.code })
        assertEquals(listOf("INVALID_SIGNATURE"), validateTransaction(tx.copy(exp = 5), emptyList()) { account.publicKey }.map { it.code })
        val other = network.xyo.client.account.QuantAccount.random()
        assertEquals(listOf("INVALID_SIGNATURE"), validateTransaction(tx, emptyList()) { other.publicKey }.map { it.code })
    }

    @Test
    fun validatesBlockSignatures() = runBlocking {
        val signer = Account.random()
        val draft = BlockBoundWitness(3, "test", null, addresses = listOf(signer.addressString), previous_hashes = listOf(null))
        val hash = JsonSerializable.sha256(JsonSerializable.toJson(draft, JsonSerializable.Companion.MetaExclusion.ALL_META))
        val block = draft.copy(signatures = listOf(JsonSerializable.bytesToHex(signer.sign(hash))))
        assertEquals(emptyList<ValidationError>(), validateBlock(block, emptyList()))
        assertTrue(validateBlock(block.copy(block = 4), emptyList()).isNotEmpty())
        assertTrue(validateBlock(draft, emptyList()).isNotEmpty())
        assertTrue(validateBlockPreflight(draft, emptyList()).isEmpty())
    }
}
