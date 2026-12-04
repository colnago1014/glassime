package com.colna.glassime

import android.content.Context
import android.util.Base64
import com.colna.glassime.sync.SyncCrypto
import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/** 同步用的设备密钥，生成一次就存起来，配对指纹才稳定。 */
object SyncKeyStore {

    private const val PREFS = "glassime_sync_keys"
    private const val KEY_PRIVATE = "private_pkcs8"
    private const val KEY_PUBLIC = "public_x509"

    @Synchronized
    fun loadOrCreate(context: Context): KeyPair {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val privateB64 = sp.getString(KEY_PRIVATE, null)
        val publicB64 = sp.getString(KEY_PUBLIC, null)
        if (!privateB64.isNullOrEmpty() && !publicB64.isNullOrEmpty()) {
            try {
                val factory = KeyFactory.getInstance("EC")
                val public = factory.generatePublic(
                    X509EncodedKeySpec(Base64.decode(publicB64, Base64.NO_WRAP)),
                )
                val private = factory.generatePrivate(
                    PKCS8EncodedKeySpec(Base64.decode(privateB64, Base64.NO_WRAP)),
                )
                return KeyPair(public, private)
            } catch (_: Throwable) {
                // 存坏了就重新生成，代价是旧设备的配对要重来
            }
        }
        val fresh = SyncCrypto.generateKeyPair()
        sp.edit()
            .putString(KEY_PRIVATE, Base64.encodeToString(fresh.private.encoded, Base64.NO_WRAP))
            .putString(KEY_PUBLIC, Base64.encodeToString(fresh.public.encoded, Base64.NO_WRAP))
            .apply()
        return fresh
    }
}
