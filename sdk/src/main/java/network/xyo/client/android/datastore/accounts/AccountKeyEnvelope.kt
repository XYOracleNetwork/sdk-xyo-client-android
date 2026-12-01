package network.xyo.client.android.datastore.accounts

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.protobuf.ByteString
import network.xyo.client.account.Account
import network.xyo.client.account.QuantAccount
import network.xyo.client.account.model.Account as Signer
import network.xyo.data.AccountPrefsDataStoreProtos.AccountPrefsDataStore as Record
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AccountKeyEnvelope(profile: String) {
    private val alias = "network.xyo.account." + MessageDigest.getInstance("SHA-256").digest(profile.toByteArray()).toHexString()
    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun existingKey() = keystore().getKey(alias, null) as SecretKey?
    private fun createKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        generateKey()
    }

    private fun aad(algorithm: String, address: String, legacy: Boolean) = "1/$alias/$algorithm/$address/$legacy".toByteArray()

    fun seal(account: Signer, legacy: Boolean = false): Record {
        val algorithm = when (account) {
            is QuantAccount -> "ML-DSA-65"
            is Account -> "secp256k1"
            else -> error("Unsupported signing algorithm")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        cipher.updateAAD(aad(algorithm, account.addressString, legacy))
        val secret = account.privateKey.copyOf()
        require(secret.size == 32)
        val encrypted = try { cipher.doFinal(secret) } finally { secret.fill(0) }
        return Record.newBuilder().setVersion(1).setAlgorithm(algorithm).setAddress(account.addressString)
            .setLegacyImport(legacy).setIv(ByteString.copyFrom(cipher.iv)).setCiphertext(ByteString.copyFrom(encrypted)).build()
    }

    fun open(record: Record, head: ByteArray? = null): Signer {
        require(record.version == 1 && !record.hasAccountKey() && record.iv.size() == 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(existingKey()) { "Account wrapping key is unavailable" },
            GCMParameterSpec(128, record.iv.toByteArray()))
        cipher.updateAAD(aad(record.algorithm, record.address, record.legacyImport))
        val secret = cipher.doFinal(record.ciphertext.toByteArray())
        try {
            require(secret.size == 32)
            val signer = when (record.algorithm) {
                "secp256k1" -> Account(secret, head)
                "ML-DSA-65" -> QuantAccount(secret.copyOf(), head)
                else -> error("Unknown stored signing algorithm")
            }
            check(signer.addressString == record.address) { "Stored signing identity mismatch" }
            return signer
        } finally {
            secret.fill(0)
        }
    }
}
