package network.xyo.client.account

import network.xyo.client.account.model.Account
import network.xyo.client.account.model.AccountStatic
import network.xyo.client.account.model.PreviousHashStore
import network.xyo.client.lib.Secp256k1CurveConstants
import network.xyo.client.lib.hexStringToByteArray
import network.xyo.client.lib.publicKeyToAddress
import network.xyo.client.lib.recoverPublicKey
import network.xyo.client.lib.toByteArrayPadded
import org.bouncycastle.jcajce.provider.digest.Keccak
import tech.figure.hdwallet.ec.PrivateKey
import tech.figure.hdwallet.ec.extensions.toBytesPadded
import tech.figure.hdwallet.ec.secp256k1Curve
import tech.figure.hdwallet.signer.BCECSigner
import java.math.BigInteger
import java.security.SecureRandom

open class Account private constructor (private val _privateKey: PrivateKey, _previousHash: ByteArray? = null):
    Account {

    constructor(privateKey: ByteArray, previousHash: ByteArray? = null) : this(PrivateKey.fromBytes(privateKey, secp256k1Curve), previousHash)
    constructor(privateKey: BigInteger, previousHash: ByteArray? = null) : this(privateKey.toByteArrayPadded(32), previousHash)

    private val _address = addressFromUncompressedPublicKey(publicKeyUncompressed)

    final override val signingHistory = SignerHistory(addressString, _previousHash) { previousHashStore }
    internal fun bindHistory(store: PreviousHashStore, head: ByteArray?) = signingHistory.bind(store, head)

    final override val address: ByteArray
        get() = _address
    final override val previousHash: ByteArray?
        get() = signingHistory.head?.copyOf()
    final override val privateKey: ByteArray
        get() = _privateKey.key.toBytesPadded(32)
    final override val publicKey: ByteArray
        get() = _privateKey.toPublicKey().compressed()
    final override val publicKeyUncompressed: ByteArray
        get() = _privateKey.toPublicKey().key.toBytesPadded(64)

    override suspend fun sign(hash: ByteArray): ByteArray = signAndAdvance(this, hash) { digest ->
        val result = BCECSigner().sign(_privateKey, digest)
        result.encodeAsBTC().toByteArray()
    }

    override fun verify(msg: ByteArray, signature: ByteArray): Boolean {
        if (signature.size != 64) return false
        for (v in 0..1) {
            val recoveredPublicKey = recoverPublicKey(msg, signature, v) ?: continue
            val recoveredAddress = publicKeyToAddress(recoveredPublicKey)
            if (recoveredAddress.contentEquals(address)) {
                return true
            }
        }
        return false
    }

    companion object: AccountStatic<Account> {
        override var previousHashStore: PreviousHashStore? = null

        override fun fromPrivateKey(key: ByteArray): Account {
            return Account(key)
        }

        override fun fromPrivateKey(key: String): Account {
            return fromPrivateKey(hexStringToByteArray(key))
        }

        override fun random(): Account {
            return fromPrivateKey(generatePrivateKeyBytes())
        }

        fun addressFromUncompressedPublicKey(key: ByteArray): ByteArray {
            require(key.size == 64) { "Invalid Key Length: expected 64, got ${key.size}" }
            val publicKeyHash = toKeccak(key)
            return publicKeyHash.copyOfRange(12, publicKeyHash.size)
        }

        private fun toKeccak(bytes: ByteArray): ByteArray {
            val keccak = Keccak.Digest256()
            keccak.update(bytes)
            return keccak.digest()
        }

        private fun generatePrivateKeyBytes(): ByteArray {
            val secureRandom = SecureRandom()
            val keyBytes = ByteArray(32)
            while (true) {
                secureRandom.nextBytes(keyBytes)
                val bi = BigInteger(1, keyBytes)
                if (bi > BigInteger.ZERO && bi < Secp256k1CurveConstants.n) {
                    return keyBytes
                }
            }
        }
    }
}
