package com.nuvio.tv.ui.screens.livetv

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.TrailerPlayerPool
import com.nuvio.tv.data.local.LiveTvPreferencesDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.livetv.AdultContentFilter
import com.nuvio.tv.domain.livetv.EpgProgramGenerator
import com.nuvio.tv.domain.livetv.EpgProgramSlot
import com.nuvio.tv.domain.livetv.EpgTimeBlock
import com.nuvio.tv.domain.livetv.LiveChannelConsolidator
import com.nuvio.tv.domain.livetv.LiveTvChannel
import com.nuvio.tv.domain.livetv.LiveTvDisplayMode
import com.nuvio.tv.domain.livetv.ResolvedChannelStream
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.StreamRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

const val CATEGORY_ALL = "__ALL__"
const val CATEGORY_FAVORITES = "__FAVORITES__"

@Immutable
data class LiveTvUiState(
    val isLoading: Boolean = true,
    val installedAddonsCount: Int = 0,
    val displayMode: LiveTvDisplayMode = LiveTvDisplayMode.SPLIT_SCREEN,
    val adultFilterEnabled: Boolean = true,
    val searchQuery: String = "",
    val selectedCategory: String = CATEGORY_ALL,
    val availableCategories: List<String> = emptyList(),
    val allChannels: List<LiveTvChannel> = emptyList(),
    val filteredChannels: List<LiveTvChannel> = emptyList(),
    val selectedChannel: LiveTvChannel? = null,
    val selectedChannelStreams: List<ResolvedChannelStream> = emptyList(),
    val activePreviewStream: ResolvedChannelStream? = null,
    val isLoadingStreams: Boolean = false,
    val showStreamSelectorDialog: Boolean = false,
    val nowEpochMs: Long = System.currentTimeMillis(),
    val timeRuler: List<EpgTimeBlock> = EpgProgramGenerator.buildTimeRuler(System.currentTimeMillis()),
    val epgMap: Map<String, List<EpgProgramSlot>> = emptyMap()
)

@HiltViewModel
class LiveTvViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val addonRepository: AddonRepository,
    private val catalogRepository: CatalogRepository,
    private val streamRepository: StreamRepository,
    private val serverCatalog: ServerCatalog,
    private val liveTvPreferences: LiveTvPreferencesDataStore,
    val previewPlayerPool: TrailerPlayerPool
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveTvUiState())
    val uiState: StateFlow<LiveTvUiState> = _uiState.asStateFlow()

    private val rawCatalogEntries = ConcurrentHashMap<String, List<Triple<MetaPreview, String, Triple<String, String, String>>>>()
    private val channelStreamsCache = ConcurrentHashMap<String, List<ResolvedChannelStream>>()
    private var catalogLoadJob: Job? = null
    private var streamLoadJob: Job? = null
    private var favoriteIdsCache: Set<String> = emptySet()

    init {
        observePreferences()
        observeAddonsAndLoadChannels()
        startRealtimeEpgClock()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            combine(
                liveTvPreferences.favoriteChannelIds,
                liveTvPreferences.adultFilterEnabled,
                liveTvPreferences.displayMode
            ) { favs, adultFilter, mode ->
                Triple(favs, adultFilter, mode)
            }.collectLatest { (favs, adultFilter, mode) ->
                favoriteIdsCache = favs
                _uiState.update {
                    it.copy(
                        adultFilterEnabled = adultFilter,
                        displayMode = mode
                    )
                }
                rebuildConsolidatedChannels()
            }
        }
    }

    private fun observeAddonsAndLoadChannels() {
        viewModelScope.launch {
            combine(
                addonRepository.getInstalledAddons(),
                serverCatalog.addons
            ) { installed, servers ->
                installed.enabledAddons() + servers
            }
                .distinctUntilChanged()
                .collectLatest { addons ->
                    loadUnifiedChannelsFromAddons(addons)
                }
        }
    }

    private fun startRealtimeEpgClock() {
        viewModelScope.launch {
            while (true) {
                delay(30_000L)
                val now = System.currentTimeMillis()
                val ruler = EpgProgramGenerator.buildTimeRuler(now)
                _uiState.update { state ->
                    val updatedEpg = buildEpgMap(state.filteredChannels, ruler, now)
                    state.copy(
                        nowEpochMs = now,
                        timeRuler = ruler,
                        epgMap = updatedEpg
                    )
                }
            }
        }
    }

    fun refreshChannels() {
        viewModelScope.launch {
            channelStreamsCache.clear()
            val addons = _lastAddonsSnapshot
            loadUnifiedChannelsFromAddons(addons, force = true)
        }
    }

    private var _lastAddonsSnapshot: List<Addon> = emptyList()

    private fun loadUnifiedChannelsFromAddons(addons: List<Addon>, force: Boolean = false) {
        _lastAddonsSnapshot = addons
        catalogLoadJob?.cancel()
        if (addons.isEmpty()) {
            rawCatalogEntries.clear()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    installedAddonsCount = 0,
                    allChannels = emptyList(),
                    filteredChannels = emptyList(),
                    selectedChannel = null,
                    selectedChannelStreams = emptyList(),
                    activePreviewStream = null
                )
            }
            return
        }

        val liveCatalogs = addons.flatMap { addon ->
            addon.catalogs
                .filterNot { it.isSearchOnlyCatalog() }
                .map { catalog -> addon to catalog }
        }

        if (liveCatalogs.isEmpty()) {
            rawCatalogEntries.clear()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    installedAddonsCount = addons.size,
                    allChannels = emptyList(),
                    filteredChannels = emptyList()
                )
            }
            return
        }

        catalogLoadJob = viewModelScope.launch {
            if (force || rawCatalogEntries.isEmpty()) {
                _uiState.update { it.copy(isLoading = true, installedAddonsCount = addons.size) }
                rawCatalogEntries.clear()
            } else {
                _uiState.update { it.copy(installedAddonsCount = addons.size) }
            }

            val jobs = liveCatalogs.map { (addon, catalog) ->
                launch {
                    val key = "${addon.baseUrl}|${catalog.apiType}|${catalog.id}"
                    runCatching {
                        catalogRepository.getCatalog(
                            addonBaseUrl = addon.baseUrl,
                            addonId = addon.id,
                            addonName = addon.displayName,
                            catalogId = catalog.id,
                            catalogName = catalog.name,
                            type = catalog.apiType,
                            skip = 0,
                            skipStep = 100,
                            extraArgs = emptyMap(),
                            supportsSkip = false
                        ).collect { result ->
                            if (result is NetworkResult.Success) {
                                val items = result.data.items.filterNot {
                                    it.id.startsWith("__placeholder_") ||
                                        it.apiType.equals("movie", ignoreCase = true) ||
                                        it.apiType.equals("series", ignoreCase = true)
                                }
                                val addonMeta = Triple(addon.id, addon.displayName, addon.baseUrl)
                                rawCatalogEntries[key] = items.map { preview ->
                                    Triple(preview, catalog.name, addonMeta)
                                }
                                rebuildConsolidatedChannels()
                            }
                        }
                    }
                }
            }
            jobs.joinAll()
            _uiState.update { it.copy(isLoading = false) }
            rebuildConsolidatedChannels()
        }
    }

    private fun rebuildConsolidatedChannels() {
        val flatEntries = rawCatalogEntries.values.flatten()
        val consolidated = LiveChannelConsolidator.consolidate(
            entries = flatEntries,
            favoriteIds = favoriteIdsCache
        )

        val state = _uiState.value
        val visibleAfterAdultFilter = AdultContentFilter.filterChannels(
            channels = consolidated,
            blockAdult = state.adultFilterEnabled
        )

        val dynamicCategories = visibleAfterAdultFilter
            .flatMap { it.categories }
            .map { it.trim() }
            .filter { it.isNotEmpty() && (!state.adultFilterEnabled || !AdultContentFilter.isAdultText(it)) }
            .distinct()

        val activeCategory = when {
            state.selectedCategory == CATEGORY_ALL || state.selectedCategory == CATEGORY_FAVORITES -> state.selectedCategory
            state.selectedCategory in dynamicCategories -> state.selectedCategory
            else -> CATEGORY_ALL
        }

        val filtered = filterChannelsByCategoryAndQuery(
            channels = visibleAfterAdultFilter,
            category = activeCategory,
            query = state.searchQuery
        )

        val now = System.currentTimeMillis()
        val ruler = EpgProgramGenerator.buildTimeRuler(now)
        val epgMap = buildEpgMap(filtered, ruler, now)

        val currentSelected = state.selectedChannel
        val nextSelected = when {
            currentSelected != null && filtered.any { it.canonicalKey == currentSelected.canonicalKey } ->
                filtered.first { it.canonicalKey == currentSelected.canonicalKey }
            else -> filtered.firstOrNull()
        }

        val channelChanged = nextSelected?.canonicalKey != currentSelected?.canonicalKey
        _uiState.update {
            it.copy(
                allChannels = visibleAfterAdultFilter,
                availableCategories = dynamicCategories,
                selectedCategory = activeCategory,
                filteredChannels = filtered,
                selectedChannel = nextSelected,
                nowEpochMs = now,
                timeRuler = ruler,
                epgMap = epgMap
            )
        }

        if (channelChanged && nextSelected != null) {
            loadStreamsForChannel(nextSelected)
        } else if (nextSelected == null) {
            previewPlayerPool.stop()
            _uiState.update {
                it.copy(
                    selectedChannelStreams = emptyList(),
                    activePreviewStream = null,
                    isLoadingStreams = false
                )
            }
        }
    }

    private fun filterChannelsByCategoryAndQuery(
        channels: List<LiveTvChannel>,
        category: String,
        query: String
    ): List<LiveTvChannel> {
        val byCategory = when (category) {
            CATEGORY_ALL -> channels
            CATEGORY_FAVORITES -> channels.filter { it.isFavorite }
            else -> channels.filter { ch ->
                ch.categories.any { it.equals(category, ignoreCase = true) } ||
                    ch.addonNames.any { it.equals(category, ignoreCase = true) }
            }
        }

        val trimmedQuery = query.trim().lowercase()
        if (trimmedQuery.isEmpty()) return byCategory

        return byCategory.filter { ch ->
            ch.name.lowercase().contains(trimmedQuery) ||
                ch.number.toString() == trimmedQuery ||
                ch.categories.any { it.lowercase().contains(trimmedQuery) } ||
                ch.addonNames.any { it.lowercase().contains(trimmedQuery) } ||
                (ch.description?.lowercase()?.contains(trimmedQuery) == true)
        }
    }

    private fun buildEpgMap(
        channels: List<LiveTvChannel>,
        ruler: List<EpgTimeBlock>,
        nowEpochMs: Long
    ): Map<String, List<EpgProgramSlot>> {
        val livePrefix = context.getString(R.string.livetv_on_air_badge)
        val upcomingPrefix = context.getString(R.string.livetv_up_next).removeSuffix(":")
        val defaultSynopsis = context.getString(R.string.livetv_program_default_synopsis)

        return channels.associate { channel ->
            channel.canonicalKey to EpgProgramGenerator.buildChannelSchedule(
                channel = channel,
                timeBlocks = ruler,
                nowEpochMs = nowEpochMs,
                liveTitlePrefix = livePrefix,
                upcomingTitlePrefix = upcomingPrefix,
                defaultSynopsis = defaultSynopsis
            )
        }
    }

    fun selectCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
        rebuildConsolidatedChannels()
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        rebuildConsolidatedChannels()
    }

    fun toggleDisplayMode() {
        val next = when (_uiState.value.displayMode) {
            LiveTvDisplayMode.SPLIT_SCREEN -> LiveTvDisplayMode.EPG_GRID
            LiveTvDisplayMode.EPG_GRID -> LiveTvDisplayMode.SPLIT_SCREEN
        }
        viewModelScope.launch {
            liveTvPreferences.setDisplayMode(next)
        }
    }

    fun setDisplayMode(mode: LiveTvDisplayMode) {
        viewModelScope.launch {
            liveTvPreferences.setDisplayMode(mode)
        }
    }

    fun toggleAdultFilter() {
        val next = !_uiState.value.adultFilterEnabled
        viewModelScope.launch {
            liveTvPreferences.setAdultFilterEnabled(next)
        }
    }

    fun toggleFavorite(channel: LiveTvChannel) {
        viewModelScope.launch {
            liveTvPreferences.toggleFavoriteChannel(channel.canonicalKey)
        }
    }

    fun selectChannel(channel: LiveTvChannel) {
        val current = _uiState.value.selectedChannel
        if (current?.canonicalKey == channel.canonicalKey && _uiState.value.activePreviewStream != null) {
            return
        }
        _uiState.update { it.copy(selectedChannel = channel) }
        viewModelScope.launch {
            liveTvPreferences.setLastSelectedChannelId(channel.canonicalKey)
        }
        loadStreamsForChannel(channel)
    }

    fun selectAdjacentChannel(step: Int): LiveTvChannel? {
        val list = _uiState.value.filteredChannels
        if (list.isEmpty()) return null
        val currentKey = _uiState.value.selectedChannel?.canonicalKey
        val currentIndex = list.indexOfFirst { it.canonicalKey == currentKey }.coerceAtLeast(0)
        val nextIndex = (currentIndex + step + list.size) % list.size
        val nextChannel = list[nextIndex]
        selectChannel(nextChannel)
        return nextChannel
    }

    fun selectPreviewStream(stream: ResolvedChannelStream) {
        _uiState.update {
            it.copy(
                activePreviewStream = stream,
                showStreamSelectorDialog = false
            )
        }
    }

    fun setShowStreamSelectorDialog(show: Boolean) {
        _uiState.update { it.copy(showStreamSelectorDialog = show) }
    }

    private fun loadStreamsForChannel(channel: LiveTvChannel, forceRefresh: Boolean = false) {
        streamLoadJob?.cancel()
        val cached = channelStreamsCache[channel.canonicalKey]
        if (!forceRefresh && !cached.isNullOrEmpty()) {
            _uiState.update {
                it.copy(
                    selectedChannelStreams = cached,
                    activePreviewStream = cached.firstOrNull(),
                    isLoadingStreams = false
                )
            }
            return
        }

        streamLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingStreams = true,
                    selectedChannelStreams = emptyList(),
                    activePreviewStream = null
                )
            }

            val resolvedMap = LinkedHashMap<String, ResolvedChannelStream>()
            for (sourceRef in channel.sourceRefs) {
                runCatching {
                    streamRepository.getStreamsFromAllAddons(
                        type = sourceRef.apiType,
                        videoId = sourceRef.itemId,
                        forceRefresh = forceRefresh,
                        contentId = sourceRef.itemId
                    ).collect { result ->
                        if (result is NetworkResult.Success) {
                            result.data.forEach { group ->
                                group.streams.forEach { stream ->
                                    val playableUrl = stream.getStreamUrl()?.takeIf { it.isNotBlank() }
                                    if (playableUrl != null) {
                                        val resolved = mapToResolvedChannelStream(stream, playableUrl, group.addonName)
                                        resolvedMap.putIfAbsent("${group.addonName}|$playableUrl", resolved)
                                    }
                                }
                            }
                            val currentList = resolvedMap.values.toList()
                            if (currentList.isNotEmpty() && _uiState.value.selectedChannel?.canonicalKey == channel.canonicalKey) {
                                channelStreamsCache[channel.canonicalKey] = currentList
                                _uiState.update { state ->
                                    state.copy(
                                        selectedChannelStreams = currentList,
                                        activePreviewStream = state.activePreviewStream ?: currentList.first()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (_uiState.value.selectedChannel?.canonicalKey == channel.canonicalKey) {
                val finalStreams = resolvedMap.values.toList()
                if (finalStreams.isNotEmpty()) {
                    channelStreamsCache[channel.canonicalKey] = finalStreams
                }
                _uiState.update { state ->
                    state.copy(
                        isLoadingStreams = false,
                        selectedChannelStreams = finalStreams,
                        activePreviewStream = state.activePreviewStream ?: finalStreams.firstOrNull()
                    )
                }
            }
        }
    }

    private fun mapToResolvedChannelStream(
        stream: Stream,
        url: String,
        addonName: String
    ): ResolvedChannelStream {
        val combinedText = listOfNotNull(stream.name, stream.title, stream.description, stream.quality).joinToString(" ")
        val resolution = when {
            combinedText.contains("4k", ignoreCase = true) || combinedText.contains("2160", ignoreCase = true) || combinedText.contains("uhd", ignoreCase = true) -> "4K UHD"
            combinedText.contains("1080", ignoreCase = true) || combinedText.contains("fhd", ignoreCase = true) -> "FHD 1080p"
            combinedText.contains("720", ignoreCase = true) || Regex("\\bhd\\b", RegexOption.IGNORE_CASE).containsMatchIn(combinedText) -> "HD 720p"
            combinedText.contains("480", ignoreCase = true) || Regex("\\bsd\\b", RegexOption.IGNORE_CASE).containsMatchIn(combinedText) -> "SD 480p"
            else -> "AUTO / LIVE"
        }
        val serverLabel = stream.getDisplayNameOrNull()?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: addonName
        val headers = stream.behaviorHints?.proxyHeaders?.request.orEmpty()

        return ResolvedChannelStream(
            stream = stream,
            url = url,
            headers = headers,
            resolutionLabel = resolution,
            serverLabel = serverLabel,
            addonName = addonName
        )
    }
}
