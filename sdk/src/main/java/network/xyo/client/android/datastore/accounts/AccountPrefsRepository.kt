package network.xyo.client.android.datastore.accounts

import android.content.Context
import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.first
import network.xyo.client.account.Account
import network.xyo.client.account.QuantAccount
import network.xyo.client.account.model.Account as Signer
import network.xyo.client.android.datastore.previous_hash_store.PreviousHashStorePrefsRepository
import network.xyo.client.settings.LegacyAccountMigration
import network.xyo.client.settings.AccountPreferences
import network.xyo.client.settings.SettingsInterface
import network.xyo.client.settings.defaultXyoSdkSettings
import network.xyo.data.AccountPrefsDataStoreProtos.AccountPrefsDataStore as Record

class AccountPrefsRepository(context: Context, private val settings: SettingsInterface = defaultXyoSdkSettings) {
    val accountPreferences: AccountPreferences = settings.accountPreferences
    private val name = accountPreferences.fileName
    private val path = accountPreferences.storagePath
    private val store = context.applicationContext.xyoAccountDataStore(name, path)
    private val envelope = AccountKeyEnvelope(accountFile(context.noBackupFilesDir, name, path).path)
    private val history = PreviousHashStorePrefsRepository(context, settings)

    private suspend fun restore(record: Record): Signer {
        val signer = envelope.open(record)
        val head = history.getItem(signer.address)
        when (signer) {
            is Account -> signer.bindHistory(history, head)
            is QuantAccount -> signer.bindHistory(history, head)
        }
        return signer
    }

    private suspend fun resolveLegacy(record: Record): Record {
        if (!record.legacyImport) return record
        val original = envelope.open(record)
        val privateBytes = original.privateKey
        val quantum = try {
            QuantAccount(privateBytes)
        } finally {
            privateBytes.fill(0)
        }
        val expected = (settings as? LegacyAccountMigration)?.expectedLegacySignerAddress
        val chosen = if (expected != null) {
            listOf(original, quantum).singleOrNull { it.addressString == expected }
                ?: error("Legacy seed does not match the expected signer")
        } else {
            val classicalHead = history.getItem(original.address)
            val quantumHead = history.getItem(quantum.address)
            check(classicalHead == null || quantumHead == null) { "Select the expected legacy signer address" }
            when {
                quantumHead != null -> quantum
                classicalHead != null -> original
                else -> {
                    // Older releases reopened untagged keys as classical. Retain a recoverable
                    // envelope when no history identifies the original import algorithm.
                    return record
                }
            }
        }
        return envelope.seal(chosen)
    }

    suspend fun getAccount(): Signer {
        val current = store.data.first()
        val record = if (current != Record.getDefaultInstance() && !current.legacyImport) {
            current
        } else {
            store.updateData {
                if (it == Record.getDefaultInstance()) envelope.seal(Account.random()) else resolveLegacy(it)
            }
        }
        return restore(record)
    }

    suspend fun initializeAccount(account: Signer): Signer? {
        var inserted = false
        val committed = store.updateData {
            if (it == Record.getDefaultInstance()) {
                inserted = true
                envelope.seal(account)
            } else it
        }
        return if (inserted) restore(committed) else null
    }

    suspend fun clearSavedAccountKey(): DataStore<Record> {
        store.updateData { Record.getDefaultInstance() }
        return store
    }

    companion object {
        @Volatile
        private var INSTANCE: AccountPrefsRepository? = null

        @Synchronized
        fun getInstance(context: Context, settings: SettingsInterface? = null): AccountPrefsRepository {
            val current = INSTANCE
            return if (current != null && (settings == null || current.settings === settings)) current
            else refresh(context, settings ?: defaultXyoSdkSettings)
        }

        fun refresh(context: Context, settings: SettingsInterface = defaultXyoSdkSettings): AccountPrefsRepository {
            synchronized(this) {
                INSTANCE = AccountPrefsRepository(context.applicationContext, settings)
                return INSTANCE!!
            }
        }

        fun resetInstance() {
            synchronized(this) {
                INSTANCE = null
            }
        }
    }
}
