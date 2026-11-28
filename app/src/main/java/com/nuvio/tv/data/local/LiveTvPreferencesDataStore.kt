package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.livetv.LiveTvDisplayMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class LiveTvPreferencesDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "livetv_preferences"
        private val FAVORITE_CHANNELS_KEY = stringSetPreferencesKey("favorite_channel_ids")
        private val ADULT_FILTER_ENABLED_KEY = booleanPreferencesKey("adult_filter_enabled")
        private val DISPLAY_MODE_KEY = stringPreferencesKey("display_mode")
        private val LAST_SELECTED_CHANNEL_ID_KEY = stringPreferencesKey("last_selected_channel_id")
    }

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    val favoriteChannelIds: Flow<Set<String>> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            prefs[FAVORITE_CHANNELS_KEY] ?: emptySet()
        }
    }

    /** Adult (+18) content filter is ENABLED (blocked) by default. */
    val adultFilterEnabled: Flow<Boolean> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            prefs[ADULT_FILTER_ENABLED_KEY] ?: true
        }
    }

    val displayMode: Flow<LiveTvDisplayMode> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            when (prefs[DISPLAY_MODE_KEY]) {
                LiveTvDisplayMode.EPG_GRID.name -> LiveTvDisplayMode.EPG_GRID
                else -> LiveTvDisplayMode.SPLIT_SCREEN
            }
        }
    }

    val lastSelectedChannelId: Flow<String?> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            prefs[LAST_SELECTED_CHANNEL_ID_KEY]
        }
    }

    suspend fun toggleFavoriteChannel(channelKey: String) {
        store().edit { prefs ->
            val current = prefs[FAVORITE_CHANNELS_KEY]?.toMutableSet() ?: mutableSetOf()
            if (channelKey in current) {
                current.remove(channelKey)
            } else {
                current.add(channelKey)
            }
            prefs[FAVORITE_CHANNELS_KEY] = current
        }
    }

    suspend fun setAdultFilterEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[ADULT_FILTER_ENABLED_KEY] = enabled
        }
    }

    suspend fun setDisplayMode(mode: LiveTvDisplayMode) {
        store().edit { prefs ->
            prefs[DISPLAY_MODE_KEY] = mode.name
        }
    }

    suspend fun setLastSelectedChannelId(channelId: String) {
        store().edit { prefs ->
            prefs[LAST_SELECTED_CHANNEL_ID_KEY] = channelId
        }
    }
}
