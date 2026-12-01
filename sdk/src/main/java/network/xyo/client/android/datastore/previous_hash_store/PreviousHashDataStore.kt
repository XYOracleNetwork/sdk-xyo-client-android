package network.xyo.client.android.datastore.previous_hash_store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.MultiProcessDataStoreFactory
import network.xyo.client.settings.defaultXyoSdkSettings
import network.xyo.data.PreviousHashPrefsDataStoreProtos.PreviousHashPrefsDataStore
import java.io.File

private val stores = mutableMapOf<File, DataStore<PreviousHashPrefsDataStore>>()

internal fun Context.historyFile(name: String?, path: String?): File {
    val defaults = defaultXyoSdkSettings.previousHashStorePreferences
    return File(File(filesDir, path ?: defaults.storagePath.orEmpty()), name ?: defaults.fileName!!).canonicalFile
}

fun Context.xyoPreviousHashDataStore(name: String?, path: String?): DataStore<PreviousHashPrefsDataStore> =
    synchronized(stores) {
        val file = historyFile(name, path)
        stores.getOrPut(file) {
            MultiProcessDataStoreFactory.create(serializer = PreviousHashStorePrefsDataStoreSerializer, produceFile = { file })
        }
    }
