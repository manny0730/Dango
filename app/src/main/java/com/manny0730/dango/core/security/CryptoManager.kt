package com.manny0730.dango.core.security

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.io.IOException
import java.security.GeneralSecurityException

object CryptoManager {
    internal const val KEYSET_PREF_NAME = "dango_tink_keyset_prefs"
    private const val KEYSET_NAME = "dango_sessions_aead_keyset"
    private const val MASTER_KEY_URI = "android-keystore://dango_master_key"

    @Volatile
    private var tinkRegistered = false

    fun createSessionAead(context: Context): Aead {
        ensureTinkRegistered()
        val appContext = context.applicationContext
        return try {
            buildAead(appContext)
        } catch (exception: GeneralSecurityException) {
            recoverCorruptedKeyset(appContext)
        } catch (exception: IOException) {
            recoverCorruptedKeyset(appContext)
        }
    }

    private fun ensureTinkRegistered() {
        if (tinkRegistered) return
        synchronized(this) {
            if (!tinkRegistered) {
                AeadConfig.register()
                tinkRegistered = true
            }
        }
    }

    private fun buildAead(appContext: Context): Aead {
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, KEYSET_NAME, KEYSET_PREF_NAME)
            .withKeyTemplate(KeyTemplate.createFrom(PredefinedAeadParameters.AES256_GCM))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    /**
     * If Android Keystore keys were invalidated (e.g., OS credential reset or corrupt prefs),
     * clear the unrecoverable encrypted keyset so a fresh key can be minted cleanly.
     * Existing encrypted DataStore payloads will fail decryption and be reset by the
     * DataStore corruption handler to a signed-out state.
     */
    private fun recoverCorruptedKeyset(appContext: Context): Aead {
        appContext.getSharedPreferences(KEYSET_PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        return buildAead(appContext)
    }
}
