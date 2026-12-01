package network.xyo.client.android.datastore.previous_hash_store

import android.content.Context
import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.first
import network.xyo.client.lib.hexStringToByteArray
import network.xyo.client.account.model.AtomicPreviousHashStore
import network.xyo.client.settings.PreviousHashStorePreferences
import network.xyo.client.settings.SettingsInterface
import network.xyo.client.settings.defaultXyoSdkSettings
import network.xyo.data.PreviousHashPrefsDataStoreProtos.PreviousHashPrefsDataStore


class PreviousHashStorePrefsRepository(
    context: Context,
    private val settings: SettingsInterface = defaultXyoSdkSettings
): AtomicPreviousHashStore {
    private val appContext = context.applicationContext
    private val previousHashStorePreferences: PreviousHashStorePreferences = settings.previousHashStorePreferences

    // This should set the proper paths for the prefs datastore each time the the class is instantiated
    @Volatile
    private var previousHashStorePrefsDataStore: DataStore<PreviousHashPrefsDataStore> = appContext.xyoPreviousHashDataStore(
        previousHashStorePreferences.fileName, previousHashStorePreferences.storagePath
    )

    internal val file = appContext.historyFile(previousHashStorePreferences.fileName, previousHashStorePreferences.storagePath)

    override val transactionKey: Any get() = file

    override suspend fun <T> updateHeads(sign: suspend (Map<String, String>) -> Pair<T, Map<String, String>>): T {
        var result: Result<T>? = null
        previousHashStorePrefsDataStore.updateData { current ->
            val (value, updates) = sign(current.addressToHashMap)
            result = Result.success(value)
            current.toBuilder().putAllAddressToHash(updates).build()
        }
        return checkNotNull(result).getOrThrow()
    }

    @OptIn(ExperimentalStdlibApi::class)
    override suspend fun getItem(address: ByteArray): ByteArray? {
        val savedPreviousHashStore = previousHashStorePrefsDataStore.data.first().addressToHashMap
        val searchKey = address.toHexString()
        val savedPreviousHash = savedPreviousHashStore[searchKey] ?: return null
        return hexStringToByteArray(savedPreviousHash)
    }

    @OptIn(ExperimentalStdlibApi::class)
    override suspend fun setItem(address: ByteArray, previousHash: ByteArray) {
        val addressString = address.toHexString()
        val previousHashString = previousHash.toHexString()
        previousHashStorePrefsDataStore.updateData { currentPrefs ->
            currentPrefs.toBuilder()
                .putAddressToHash(addressString, previousHashString)
                .build()
        }
    }

    @OptIn(ExperimentalStdlibApi::class)
    override suspend fun removeItem(address: ByteArray) {
        val addressString = address.toHexString()
        previousHashStorePrefsDataStore.updateData { currentPrefs ->
            currentPrefs.toBuilder()
                .removeAddressToHash(addressString)
                .build()
        }
    }

    suspend fun clearStore() {
        previousHashStorePrefsDataStore.updateData { currentPrefs ->
            currentPrefs.toBuilder()
                .clearAddressToHash()
                .build()
        }
    }



    companion object {
        @Volatile
        private var INSTANCE: PreviousHashStorePrefsRepository? = null

        // Method to retrieve the singleton instance
        @Synchronized
        fun getInstance(context: Context, settings: SettingsInterface? = null): PreviousHashStorePrefsRepository {
            val current = INSTANCE
            return if (current != null && (settings == null || current.settings === settings)) current
            else refresh(context, settings ?: defaultXyoSdkSettings)
        }

        fun refresh(context: Context, settings: SettingsInterface = defaultXyoSdkSettings): PreviousHashStorePrefsRepository {
            synchronized(this) {
                INSTANCE = PreviousHashStorePrefsRepository(context.applicationContext, settings)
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
