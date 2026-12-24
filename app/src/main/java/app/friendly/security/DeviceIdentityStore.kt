package app.friendly.security

import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class DeviceIdentity(
    val id: String,
    val privateKeyBase64: String,
    val publicKeyBase64: String
)

@Singleton
class DeviceIdentityStore @Inject constructor(private val crypto: KeystoreCrypto) {
    @Synchronized
    fun getOrCreate(): DeviceIdentity {
        val existingId = crypto.getString(DEVICE_ID_KEY) ?: UUID.randomUUID().toString()
        val privateKey = crypto.getString(PRIVATE_KEY)
        val publicKey = crypto.getString(PUBLIC_KEY)
        if (privateKey != null && publicKey != null) {
            return DeviceIdentity(existingId, privateKey, publicKey)
        }
        val pair = if (privateKey != null) {
            runCatching { KeyPair(Key.fromBase64(privateKey)) }.getOrNull() ?: KeyPair()
        } else KeyPair()
        val identity = DeviceIdentity(
            id = existingId,
            privateKeyBase64 = pair.privateKey.toBase64(),
            publicKeyBase64 = pair.publicKey.toBase64()
        )
        crypto.putString(DEVICE_ID_KEY, identity.id)
        crypto.putString(PRIVATE_KEY, identity.privateKeyBase64)
        crypto.putString(PUBLIC_KEY, identity.publicKeyBase64)
        return identity
    }

    private companion object {
        const val DEVICE_ID_KEY = "device.id"
        const val PRIVATE_KEY = "wireguard.private_key"
        const val PUBLIC_KEY = "wireguard.public_key"
    }
}
