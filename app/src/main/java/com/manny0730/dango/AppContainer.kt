package com.manny0730.dango

import android.content.Context
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.security.CryptoManager
import com.manny0730.dango.core.security.EncryptedSessionStore
import com.manny0730.dango.core.security.PkceGenerator
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.PendingOAuthStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val imageOkHttpClient: OkHttpClient by lazy {
        NetworkFactory.createOkHttpClient(handleAniListRateLimit = false)
    }

    private val malOkHttpClient: OkHttpClient by lazy {
        NetworkFactory.createOkHttpClient(handleAniListRateLimit = false)
    }

    private val aniListOkHttpClient: OkHttpClient by lazy {
        NetworkFactory.createOkHttpClient(handleAniListRateLimit = true)
    }

    private val sessionStore: SessionStore by lazy {
        val aead = CryptoManager.createSessionAead(appContext)
        EncryptedSessionStore(
            context = appContext,
            aead = aead,
            ioScope = ioScope,
        )
    }

    private val pendingOAuthStore = PendingOAuthStore()

    val authRepository: AuthRepository by lazy {
        AuthRepository(
            sessionStore = sessionStore,
            malAuthApi = NetworkFactory.createMalAuthApi(malOkHttpClient),
            malUserApi = NetworkFactory.createMalUserApi(malOkHttpClient),
            aniListApi = NetworkFactory.createAniListApi(aniListOkHttpClient),
            pendingOAuthStore = pendingOAuthStore,
            randomGenerator = PkceGenerator,
            malClientId = BuildConfig.MAL_CLIENT_ID,
            aniListClientId = BuildConfig.ANILIST_CLIENT_ID,
        )
    }
}
