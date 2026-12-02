package network.xyo.client.prefs

import android.content.Context
import android.net.Uri
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import network.xyo.client.account.Account
import network.xyo.client.account.QuantAccount
import network.xyo.client.android.datastore.accounts.*
import network.xyo.client.android.settings.XyoSdk
import network.xyo.client.boundwitness.BoundWitnessBuilder
import network.xyo.client.settings.*
import network.xyo.client.payload.Payload
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

internal open class TestProfile(val directory: String = UUID.randomUUID().toString()) : SettingsInterface {
    override val accountPreferences = object : DefaultAccountPreferences() { override val storagePath = directory }
    override val previousHashStorePreferences = object : DefaultPreviousHashStorePreferences() { override val storagePath = directory }
}

internal suspend fun reports(context: Context, profile: TestProfile, side: String): List<String> {
    val repo = AccountPrefsRepository(context, profile)
    return (1..4).map { index ->
        val bw = BoundWitnessBuilder().signer(repo.getAccount()).payloads(listOf(Payload("test.$side.$index"))).build().first
        bw.previous_hashes.single().orEmpty() + "/" + bw.dataHash().toHexString()
    }
}

class SecureAccountTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun migrationPreservesIdentityAndBindsCiphertextToTheProfile() = runBlocking {
        for (source in listOf(Account.random(), Account.fromPrivateKey(ByteArray(32).also { it[31] = 7 }))) {
            val profile = TestProfile()
            val name = profile.accountPreferences.fileName
            val legacyFile = accountFile(context.filesDir, name, profile.directory)
            val legacy = legacyAccountStore(legacyFile)
            legacy.updateData { it.toBuilder().setAccountKey(source.privateKey.toHexString()).build() }
            val restored = AccountPrefsRepository(context, profile).getAccount()
            val digest = ByteArray(32) { 9 }
            assertEquals(source.addressString, restored.addressString)
            assertTrue(source.verify(digest, restored.sign(digest)))
            assertTrue(legacy.data.first().accountKey.isEmpty())
            assertFalse(legacyFile.readBytes().decodeToString().contains(source.privateKey.toHexString()))
            val stored = context.xyoAccountDataStore(name, profile.directory).data.first()
            assertFalse(stored.hasAccountKey())
            assertEquals(1, stored.version)
            assertFalse(stored.ciphertext.isEmpty)
            // After signing with the classical key, the next read finalizes legacy_import = false.
            assertEquals(source.addressString, AccountPrefsRepository(context, profile).getAccount().addressString)
            assertFalse(context.xyoAccountDataStore(name, profile.directory).data.first().legacyImport)
            val other = TestProfile()
            context.xyoAccountDataStore(name, other.directory).updateData { stored }
            val attempt = runCatching { AccountPrefsRepository(context, other).getAccount() }
            assertTrue("A copied envelope must fail closed", attempt.isFailure)
            assertEquals(stored, context.xyoAccountDataStore(name, other.directory).data.first())
        }
    }

    @Test
    fun untaggedQuantumImportCanBeRecoveredUsingItsKnownIdentity() = runBlocking {
        val original = QuantAccount.random()
        val profile = object : TestProfile(), LegacyAccountMigration {
            override val expectedLegacySignerAddress = original.addressString
        }
        val file = accountFile(context.filesDir, profile.accountPreferences.fileName, profile.directory)
        legacyAccountStore(file).updateData { it.toBuilder().setAccountKey(original.privateKey.toHexString()).build() }
        val migrated = AccountPrefsRepository(context, profile).getAccount()
        assertEquals(original.addressString, migrated.addressString)
        val digest = ByteArray(32) { 2 }
        assertTrue(original.verify(digest, migrated.sign(digest)))
        assertEquals(original.addressString, AccountPrefsRepository(context, TestProfile(profile.directory)).getAccount().addressString)
    }

    @Test
    fun creationAndImportsHaveExactlyOneWinner() = runBlocking {
        val profile = TestProfile()
        val first = (1..8).map { async(Dispatchers.IO) { AccountPrefsRepository(context, profile).getAccount().addressString } }.awaitAll()
        assertEquals(listOf(AccountPrefsRepository(context, profile).getAccount().addressString), first.distinct())
        val imports = TestProfile()
        val winners = (1..6).map { async(Dispatchers.IO) {
            AccountPrefsRepository(context, imports).initializeAccount(Account.random())?.addressString
        } }.awaitAll().filterNotNull()
        assertEquals(listOf(AccountPrefsRepository(context, imports).getAccount().addressString), winners)
    }

    @Test
    fun profilesRetainTheirOwnAlgorithmSignerAndHistory() = runBlocking {
        val a = TestProfile()
        val b = TestProfile()
        val classical = Account.random()
        val quantum = QuantAccount.random()
        AccountPrefsRepository(context, a).initializeAccount(classical)
        AccountPrefsRepository(context, b).initializeAccount(quantum)
        val sdkA = XyoSdk.refresh(context, a)
        suspend fun report(sdk: XyoSdk) = BoundWitnessBuilder().signer(sdk.getAccount(context)).build().first
        val first = report(sdkA)
        val sdkB = XyoSdk.refresh(context, b)
        val second = report(sdkB)
        assertEquals(listOf(classical.addressString), first.addresses)
        assertEquals(listOf(quantum.addressString), second.addresses)
        assertTrue(classical.verify(first.dataHash(), first.__signatures.single().hexToByteArray()))
        assertTrue(quantum.verify(second.dataHash(), second.__signatures.single().hexToByteArray()))
        assertNull(second.previous_hashes.single())
        assertEquals(classical.addressString, sdkA.getAccount(context).addressString)
        XyoSdk.resetInstance()
        assertEquals(first.dataHash().toHexString(), report(XyoSdk.refresh(context, a)).previous_hashes.single())
        val repo = AccountPrefsRepository(context, a)
        repo.clearSavedAccountKey()
        assertNotEquals(classical.addressString, sdkA.getAccount(context).addressString)
    }

    @Test
    fun coSignersCommitTogetherOrKeepBothPredecessors() = runBlocking {
        val a = TestProfile()
        val b = TestProfile()
        val left = AccountPrefsRepository(context, a).getAccount()
        val right = AccountPrefsRepository(context, b).getAccount()
        assertTrue(runCatching { BoundWitnessBuilder().signers(listOf(left, right)).build() }.isFailure)
        assertNull(AccountPrefsRepository(context, a).getAccount().previousHash)
        assertNull(AccountPrefsRepository(context, b).getAccount().previousHash)
        val shared = object : SettingsInterface {
            override val accountPreferences = b.accountPreferences
            override val previousHashStorePreferences = a.previousHashStorePreferences
        }
        val other = AccountPrefsRepository(context, shared).getAccount()
        val record = BoundWitnessBuilder().signers(listOf(left, other)).build().first
        assertEquals(listOf(null, null), record.previous_hashes)
        assertArrayEquals(record.dataHash(), AccountPrefsRepository(context, a).getAccount().previousHash)
        assertArrayEquals(record.dataHash(), AccountPrefsRepository(context, shared).getAccount().previousHash)
    }

    @Test
    fun interleavedProcessesReleaseOneContinuousChain() = runBlocking {
        val profile = TestProfile()
        val remote = async(Dispatchers.IO) {
            val uri = Uri.parse("content://" + context.packageName + ".security-head-test")
            val reply = checkNotNull(context.contentResolver.call(uri, "sign", profile.directory, null))
            assertNotEquals(Process.myPid(), reply.getInt("pid"))
            reply.getStringArrayList("records")!!
        }
        val local = async(Dispatchers.IO) { reports(context, profile, "local") }
        val pairs = (local.await() + remote.await()).map { it.split("/") }
        assertEquals(8, pairs.size)
        val next = pairs.associate { it.first() to it.last() }
        assertEquals(pairs.size, next.size)
        var head = ""
        repeat(8) { head = checkNotNull(next[head]) }
        assertEquals(head, AccountPrefsRepository(context, profile).getAccount().previousHash!!.toHexString())
    }
}
