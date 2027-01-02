package com.manny0730.dango

import android.content.Context
import com.manny0730.dango.core.database.DangoDatabase
import com.manny0730.dango.core.database.WatchlistDao
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.notifications.DataStoreNotificationPreferencesStore
import com.manny0730.dango.core.notifications.EpisodeNotificationScheduler
import com.manny0730.dango.core.notifications.NotificationPreferencesStore
import com.manny0730.dango.core.preferences.DataStoreUserPreferencesStore
import com.manny0730.dango.core.preferences.UserPreferencesStore
import com.manny0730.dango.core.security.CryptoManager
import com.manny0730.dango.core.security.EncryptedSessionStore
import com.manny0730.dango.core.security.PkceGenerator
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.PendingOAuthStore
import com.manny0730.dango.data.catalog.AniListCatalogApi
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.data.profile.ProfileRepository
import com.manny0730.dango.data.schedule.AiringScheduleRepository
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

    private val aniListCatalogApi: AniListCatalogApi by lazy {
        NetworkFactory.createAniListCatalogApi(aniListOkHttpClient)
    }

    val sessionStore: SessionStore by lazy {
        val aead = CryptoManager.createSessionAead(appContext)
        EncryptedSessionStore(
            context = appContext,
            aead = aead,
            ioScope = ioScope,
        )
    }

    val userPreferencesStore: UserPreferencesStore by lazy {
        DataStoreUserPreferencesStore(
            context = appContext,
            ioScope = ioScope,
        )
    }

    val notificationPreferencesStore: NotificationPreferencesStore by lazy {
        DataStoreNotificationPreferencesStore(
            context = appContext,
            ioScope = ioScope,
        )
    }

    private val pendingOAuthStore = PendingOAuthStore()

    private val database: DangoDatabase by lazy {
        DangoDatabase.create(appContext)
    }

    val watchlistDao: WatchlistDao by lazy {
        database.watchlistDao()
    }

    val airingScheduleRepository: AiringScheduleRepository by lazy {
        AiringScheduleRepository(
            sessionStore = sessionStore,
            aniListCatalogApi = aniListCatalogApi,
            includeAdultContentProvider = { userPreferencesStore.awaitLoaded().includeAdultContent },
        )
    }

    val episodeNotificationScheduler: EpisodeNotificationScheduler by lazy {
        EpisodeNotificationScheduler(
            context = appContext,
            notificationPreferencesStore = notificationPreferencesStore,
            userPreferencesStore = userPreferencesStore,
            sessionStore = sessionStore,
            watchlistDao = watchlistDao,
            airingScheduleRepository = airingScheduleRepository,
        )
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
                profileRepository.clearProviderCache(provider)
                episodeNotificationScheduler.onProviderSignedOut()
            },
        )
    }

    val profileRepository: ProfileRepository by lazy {
        ProfileRepository(
            sessionStore = sessionStore,
            authRepository = authRepository,
            malProfileApi = NetworkFactory.createMalProfileApi(malOkHttpClient),
            aniListProfileApi = NetworkFactory.createAniListProfileApi(aniListOkHttpClient),
        )
    }

    val watchlistRepository: WatchlistRepository by lazy {
        WatchlistRepository(
            watchlistDao = watchlistDao,
            sessionStore = sessionStore,
            authRepository = authRepository,
            malListApi = NetworkFactory.createMalListApi(malOkHttpClient),
            aniListListApi = NetworkFactory.createAniListListApi(aniListOkHttpClient),
            userPreferencesStore = userPreferencesStore,
            onAnimeWatchlistChanged = {
                episodeNotificationScheduler.rescheduleFromLocalCache()
            },
        )
    }

    val catalogSearchRepository: CatalogSearchRepository by lazy {
        CatalogSearchRepository(
            sessionStore = sessionStore,
            authRepository = authRepository,
            malCatalogApi = NetworkFactory.createMalCatalogApi(malOkHttpClient),
            aniListCatalogApi = aniListCatalogApi,
            malClientId = BuildConfig.MAL_CLIENT_ID,
            includeAdultContentProvider = { userPreferencesStore.awaitLoaded().includeAdultContent },
        )
    }
}
