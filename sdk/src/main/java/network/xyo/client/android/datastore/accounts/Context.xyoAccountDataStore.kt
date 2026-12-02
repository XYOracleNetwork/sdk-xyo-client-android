package network.xyo.client.android.datastore.accounts

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.MultiProcessDataStoreFactory
import kotlinx.coroutines.flow.first
import network.xyo.client.account.Account
import network.xyo.client.settings.defaultXyoSdkSettings
import network.xyo.data.AccountPrefsDataStoreProtos.AccountPrefsDataStore as Record
import java.io.File

private val stores = mutableMapOf<File, DataStore<Record>>()

internal fun accountFile(root: File, name: String?, path: String?): File {
    val defaults = defaultXyoSdkSettings.accountPreferences
    val directory = File(root, path ?: defaults.storagePath.orEmpty())
    return File(directory, name ?: defaults.fileName!!).canonicalFile.also {
        require(it.path.startsWith(root.canonicalPath + File.separator)) { "Invalid account storage path" }
    }
}

internal fun legacyAccountStore(file: File): DataStore<Record> = synchronized(stores) {
    stores.getOrPut(file) { MultiProcessDataStoreFactory.create(AccountPrefsDataStoreSerializer, produceFile = { file }) }
}

fun Context.xyoAccountDataStore(name: String?, path: String?): DataStore<Record> {
    val file = accountFile(noBackupFilesDir, name, path)
    val legacyFile = accountFile(filesDir, name, path)
    return synchronized(stores) {
        stores.getOrPut(file) {
            val envelope = AccountKeyEnvelope(file.path)
            val migration = object : DataMigration<Record> {
                private val legacy by lazy { legacyAccountStore(legacyFile) }
                private var migratedKey: String? = null
                override suspend fun shouldMigrate(currentData: Record) =
                    legacyFile.exists() && legacyFile.length() > 0L && legacy.data.first().accountKey.isNotEmpty()

                override suspend fun migrate(currentData: Record): Record {
                    val old = legacy.data.first().accountKey
                    if (old.isEmpty()) return currentData
                    val account = Account.fromPrivateKey(old)
                    val result = if (currentData == Record.getDefaultInstance()) envelope.seal(account, legacy = true) else currentData
                    check(envelope.open(result).addressString == account.addressString) { "Conflicting legacy identity" }
                    migratedKey = old
                    return result
                }

                override suspend fun cleanUp() {
                    // DataStore calls this only after the encrypted record is durable.
                    legacy.updateData { current ->
                        if (current.accountKey == migratedKey) Record.getDefaultInstance() else current
                    }
                    migratedKey = null
                }
            }
            MultiProcessDataStoreFactory.create(AccountPrefsDataStoreSerializer,
                migrations = listOf(migration), produceFile = { file })
        }
    }
}
