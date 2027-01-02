package com.manny0730.dango

import android.content.Context
import com.manny0730.dango.core.database.DangoDatabase
import com.manny0730.dango.core.database.WatchlistDao
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.security.CryptoManager
import com.manny0730.dango.core.security.EncryptedSessionStore
import com.manny0730.dango.core.security.PkceGenerator
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.PendingOAuthStore
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.list.WatchlistRepository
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

    private val database: DangoDatabase by lazy {
        DangoDatabase.create(appContext)
    }

    private val watchlistDao: WatchlistDao by lazy {
        database.watchlistDao()
    }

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
            onProviderSignedOut = { provider ->
                watchlistDao.clearProviderData(provider)
            },
        )
    }

    val watchlistRepository: WatchlistRepository by lazy {
        WatchlistRepository(
            watchlistDao = watchlistDao,
            sessionStore = sessionStore,
            authRepository = authRepository,
            malListApi = NetworkFactory.createMalListApi(malOkHttpClient),
            aniListListApi = NetworkFactory.createAniListListApi(aniListOkHttpClient),
        )
    }

    val catalogSearchRepository: CatalogSearchRepository by lazy {
        CatalogSearchRepository(
            sessionStore = sessionStore,
            authRepository = authRepository,
            malCatalogApi = NetworkFactory.createMalCatalogApi(malOkHttpClient),
            aniListCatalogApi = NetworkFactory.createAniListCatalogApi(aniListOkHttpClient),
            malClientId = BuildConfig.MAL_CLIENT_ID,
        )
    }
}
