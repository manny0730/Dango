package com.manny0730.dango.core.preferences

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.data.list.WatchlistSortOption
import com.manny0730.dango.data.schedule.ScheduleFilterMode
import com.manny0730.dango.ui.shell.ShellTab
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

interface UserPreferencesStore {
    val preferences: StateFlow<UserPreferences>
    val isLoaded: StateFlow<Boolean>

    /**
     * Suspends until the backing DataStore has read persisted preferences from disk so cold
     * background workers and app startup never observe uninitialized default values.
     */
    suspend fun awaitLoaded(): UserPreferences

    suspend fun update(transform: (UserPreferences) -> UserPreferences)

    suspend fun setStartTab(tab: StartTabPreference) = update { it.copy(startTab = tab) }
    suspend fun setLastVisitedTab(tab: ShellTab) = update {
        if (it.lastVisitedTab == tab) it else it.copy(lastVisitedTab = tab)
    }

    suspend fun setDefaultAnimeCategory(category: AnimeCategoryPreference) =
        update { it.copy(defaultAnimeCategory = category) }

    suspend fun setLastAnimeCategory(category: SavedWatchlistCategory) = update {
        if (it.lastAnimeCategory == category) it else it.copy(lastAnimeCategory = category)
    }

    suspend fun setDefaultAnimeSort(sort: AnimeSortPreference) =
        update { it.copy(defaultAnimeSort = sort) }

    suspend fun setLastAnimeSort(sort: WatchlistSortOption) = update {
        if (it.lastAnimeSort == sort) it else it.copy(lastAnimeSort = sort)
    }

    suspend fun setDefaultMangaCategory(category: MangaCategoryPreference) =
        update { it.copy(defaultMangaCategory = category) }

    suspend fun setLastMangaCategory(category: SavedWatchlistCategory) = update {
        if (it.lastMangaCategory == category) it else it.copy(lastMangaCategory = category)
    }

    suspend fun setDefaultMangaSort(sort: MangaSortPreference) =
        update { it.copy(defaultMangaSort = sort) }

    suspend fun setLastMangaSort(sort: WatchlistSortOption) = update {
        val sanitized = if (sort == WatchlistSortOption.NEXT_TO_AIR) {
            WatchlistSortOption.LAST_UPDATED
        } else {
            sort
        }
        if (it.lastMangaSort == sanitized) it else it.copy(lastMangaSort = sanitized)
    }

    suspend fun setDefaultScheduleFilter(filter: ScheduleFilterMode) =
        update { it.copy(defaultScheduleFilter = filter) }

    suspend fun setDefaultDiscoverKind(kind: MediaTypeKind) =
        update { it.copy(defaultDiscoverKind = kind) }

    suspend fun setTitleLanguage(language: TitleLanguagePreference) =
        update { it.copy(titleLanguage = language) }

    suspend fun setIncludeAdultContent(include: Boolean) =
        update { it.copy(includeAdultContent = include) }

    suspend fun setAutoCompleteOnMax(enabled: Boolean) =
        update { it.copy(autoCompleteOnMax = enabled) }

    suspend fun setAutoStampDates(enabled: Boolean) =
        update { it.copy(autoStampDates = enabled) }

    suspend fun setHapticsEnabled(enabled: Boolean) =
        update { it.copy(hapticsEnabled = enabled) }

    suspend fun setEpisodeNotificationsEnabled(enabled: Boolean) = update {
        it.copy(
            episodeNotificationsEnabled = enabled,
            hasMigratedLegacyNotificationToggle = true,
        )
    }

    suspend fun setNotificationScope(scope: NotificationScope) =
        update { it.copy(notificationScope = scope) }

    suspend fun setNotificationDelayMinutes(minutes: Int) = update {
        it.copy(notificationDelayMinutes = UserPreferences.sanitizeNotificationDelayMinutes(minutes))
    }

    suspend fun setThemeMode(mode: ThemeModePreference) =
        update { it.copy(themeMode = mode) }

    suspend fun setColorPalette(palette: ColorPalettePreference) =
        update { it.copy(colorPalette = palette) }
}

internal object UserPreferencesSerializer : Serializer<UserPreferences> {
    override val defaultValue: UserPreferences = UserPreferences()

    override suspend fun readFrom(input: InputStream): UserPreferences {
        val raw = input.readBytes().decodeToString()
        if (raw.isBlank()) return defaultValue
        return try {
            val decoded = NetworkFactory.sharedJson.decodeFromString(
                UserPreferences.serializer(),
                raw,
            )
            decoded.copy(
                notificationDelayMinutes = UserPreferences.sanitizeNotificationDelayMinutes(
                    decoded.notificationDelayMinutes,
                ),
            )
        } catch (exception: SerializationException) {
            throw CorruptionException("Unable to deserialize user preferences.", exception)
        } catch (exception: IllegalArgumentException) {
            throw CorruptionException("Malformed user preferences payload.", exception)
        }
    }

    override suspend fun writeTo(t: UserPreferences, output: OutputStream) {
        val encoded = NetworkFactory.sharedJson.encodeToString(UserPreferences.serializer(), t)
        output.write(encoded.encodeToByteArray())
    }
}

/**
 * Unencrypted JSON DataStore dedicated to non-sensitive user preferences (`dango_preferences.json`),
 * kept strictly separate from Tink-encrypted OAuth credentials in `dango_sessions.enc`.
 */
class DataStoreUserPreferencesStore private constructor(
    private val dataStore: DataStore<UserPreferences>,
    ioScope: CoroutineScope,
) : UserPreferencesStore {

    constructor(
        context: Context,
        ioScope: CoroutineScope,
    ) : this(
        dataStore = DataStoreFactory.create(
            serializer = UserPreferencesSerializer,
            corruptionHandler = ReplaceFileCorruptionHandler { UserPreferences() },
            scope = ioScope,
            produceFile = { context.applicationContext.dataStoreFile(DATASTORE_FILE_NAME) },
        ),
        ioScope = ioScope,
    )

    internal constructor(
        produceFile: () -> File,
        ioScope: CoroutineScope,
    ) : this(
        dataStore = DataStoreFactory.create(
            serializer = UserPreferencesSerializer,
            corruptionHandler = ReplaceFileCorruptionHandler { UserPreferences() },
            scope = ioScope,
            produceFile = produceFile,
        ),
        ioScope = ioScope,
    )

    private val _preferences = MutableStateFlow(UserPreferences())
    override val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    override val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    init {
        ioScope.launch {
            dataStore.data.collect { persisted ->
                _preferences.value = persisted
                _isLoaded.value = true
            }
        }
    }

    override suspend fun awaitLoaded(): UserPreferences {
        val persisted = dataStore.data.first()
        _preferences.value = persisted
        _isLoaded.value = true
        return persisted
    }

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        val updated = dataStore.updateData { current ->
            val next = transform(current)
            next.copy(
                notificationDelayMinutes = UserPreferences.sanitizeNotificationDelayMinutes(
                    next.notificationDelayMinutes,
                ),
            )
        }
        _preferences.value = updated
        _isLoaded.value = true
    }

    companion object {
        const val DATASTORE_FILE_NAME = "dango_preferences.json"
    }
}

class InMemoryUserPreferencesStore(
    initial: UserPreferences = UserPreferences(),
) : UserPreferencesStore {
    private val _preferences = MutableStateFlow(initial)
    override val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    private val _isLoaded = MutableStateFlow(true)
    override val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    override suspend fun awaitLoaded(): UserPreferences = _preferences.value

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        _preferences.update { current ->
            val next = transform(current)
            next.copy(
                notificationDelayMinutes = UserPreferences.sanitizeNotificationDelayMinutes(
                    next.notificationDelayMinutes,
                ),
            )
        }
    }
}
