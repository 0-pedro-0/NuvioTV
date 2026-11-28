@file:OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.nuvio.tv.ui.screens.livetv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.livetv.EpgProgramSlot
import com.nuvio.tv.domain.livetv.EpgTimeBlock
import com.nuvio.tv.domain.livetv.LiveTvChannel
import com.nuvio.tv.domain.livetv.LiveTvDisplayMode
import com.nuvio.tv.domain.livetv.ResolvedChannelStream
import com.nuvio.tv.ui.components.BrandWordmark
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.LocalStartupLoadingState
import com.nuvio.tv.ui.components.TrailerPlayer
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
fun LiveTvHomeScreen(
    viewModel: LiveTvViewModel = hiltViewModel(),
    onOpenFullscreenPlayer: (channel: LiveTvChannel, stream: ResolvedChannelStream) -> Unit,
    onOpenStreamScreenFallback: (channel: LiveTvChannel) -> Unit,
    onNavigateToAddons: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val startupLoadingState = LocalStartupLoadingState.current
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(uiState.isLoading) {
        if (!uiState.isLoading) {
            startupLoadingState?.complete = true
        }
    }

    // Voice Search integration (Android TV SpeechRecognizer)
    var isVoiceListening by remember { mutableStateOf(false) }
    val isVoiceAvailable = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }
    val speechRecognizer = remember(context, isVoiceAvailable) {
        if (isVoiceAvailable) runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull() else null
    }
    val strVoiceUnavailable = stringResource(R.string.search_voice_unavailable)
    val strVoiceMicPermission = stringResource(R.string.search_voice_mic_permission)

    fun startVoiceListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        isVoiceListening = true
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.startListening(intent)
        }.onFailure {
            isVoiceListening = false
            Toast.makeText(context, strVoiceUnavailable, Toast.LENGTH_SHORT).show()
        }
    }

    val requestAudioPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceListening()
        } else {
            Toast.makeText(context, strVoiceMicPermission, Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(speechRecognizer) {
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isVoiceListening = false }
            override fun onError(error: Int) { isVoiceListening = false }
            override fun onResults(results: Bundle?) {
                isVoiceListening = false
                val recognized = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (recognized.isNotEmpty()) {
                    viewModel.onSearchQueryChanged(recognized)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
        speechRecognizer?.setRecognitionListener(listener)
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(horizontal = 28.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Control Bar: BrandWordmark, Search + Voice Search, Split/EPG Mode Switch, +18 Parental Filter, Addons
        LiveTvTopHeaderBar(
            uiState = uiState,
            isVoiceListening = isVoiceListening,
            onSearchQueryChange = viewModel::onSearchQueryChanged,
            onClearSearch = { viewModel.onSearchQueryChanged("") },
            onVoiceClick = {
                val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasPerm) startVoiceListening() else requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
            },
            onToggleDisplayMode = viewModel::toggleDisplayMode,
            onToggleAdultFilter = viewModel::toggleAdultFilter,
            onNavigateToAddons = onNavigateToAddons,
            onRefresh = viewModel::refreshChannels,
            onKeyboardDone = { keyboardController?.hide() }
        )

        // 2. Category Tabs: All Channels, ★ Favorites, and Consolidated Addon Categories
        LiveTvCategoryTabsRow(
            selectedCategory = uiState.selectedCategory,
            categories = uiState.availableCategories,
            totalChannelCount = uiState.filteredChannels.size,
            onSelectCategory = viewModel::selectCategory
        )

        // 3. Main Content Area
        when {
            uiState.isLoading && uiState.allChannels.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator()
                }
            }

            uiState.filteredChannels.isEmpty() -> {
                LiveTvEmptyState(
                    isFavoritesTab = uiState.selectedCategory == CATEGORY_FAVORITES,
                    onNavigateToAddons = onNavigateToAddons,
                    onRefresh = viewModel::refreshChannels
                )
            }

            uiState.displayMode == LiveTvDisplayMode.SPLIT_SCREEN -> {
                LiveTvSplitScreenLayout(
                    uiState = uiState,
                    viewModel = viewModel,
                    onChannelFocused = viewModel::selectChannel,
                    onChannelClicked = { channel ->
                        val activeStream = uiState.activePreviewStream
                        if (uiState.selectedChannel?.canonicalKey == channel.canonicalKey && activeStream != null) {
                            viewModel.previewPlayerPool.yield()
                            onOpenFullscreenPlayer(channel, activeStream)
                        } else if (uiState.selectedChannel?.canonicalKey == channel.canonicalKey && !uiState.isLoadingStreams) {
                            viewModel.previewPlayerPool.yield()
                            onOpenStreamScreenFallback(channel)
                        } else {
                            viewModel.selectChannel(channel)
                        }
                    },
                    onOpenFullscreen = {
                        val channel = uiState.selectedChannel ?: return@LiveTvSplitScreenLayout
                        val stream = uiState.activePreviewStream
                        viewModel.previewPlayerPool.yield()
                        if (stream != null) {
                            onOpenFullscreenPlayer(channel, stream)
                        } else {
                            onOpenStreamScreenFallback(channel)
                        }
                    },
                    onOpenStreamPicker = { viewModel.setShowStreamSelectorDialog(true) },
                    onToggleFavorite = {
                        uiState.selectedChannel?.let(viewModel::toggleFavorite)
                    }
                )
            }

            else -> {
                LiveTvEpgGridGuideLayout(
                    uiState = uiState,
                    onChannelSelected = { channel ->
                        viewModel.selectChannel(channel)
                        val stream = uiState.activePreviewStream
                        viewModel.previewPlayerPool.yield()
                        if (stream != null && uiState.selectedChannel?.canonicalKey == channel.canonicalKey) {
                            onOpenFullscreenPlayer(channel, stream)
                        } else {
                            onOpenStreamScreenFallback(channel)
                        }
                    },
                    onChannelFocused = viewModel::selectChannel,
                    onToggleFavorite = viewModel::toggleFavorite
                )
            }
        }
    }

    if (uiState.showStreamSelectorDialog) {
        LiveTvStreamSelectorDialog(
            channelName = uiState.selectedChannel?.name.orEmpty(),
            streams = uiState.selectedChannelStreams,
            activeStream = uiState.activePreviewStream,
            onSelectStream = viewModel::selectPreviewStream,
            onDismiss = { viewModel.setShowStreamSelectorDialog(false) }
        )
    }
}

@Composable
private fun LiveTvTopHeaderBar(
    uiState: LiveTvUiState,
    isVoiceListening: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onVoiceClick: () -> Unit,
    onToggleDisplayMode: () -> Unit,
    onToggleAdultFilter: () -> Unit,
    onNavigateToAddons: () -> Unit,
    onRefresh: () -> Unit,
    onKeyboardDone: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BrandWordmark()

        Spacer(modifier = Modifier.width(6.dp))

        // Search input box
        Box(
            modifier = Modifier
                .weight(1f)
                .height(42.dp)
                .clip(RoundedCornerShape(50))
                .background(NuvioTheme.colors.BackgroundCard)
                .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(50))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (uiState.searchQuery.isEmpty()) {
                        Text(
                            text = if (isVoiceListening) stringResource(R.string.livetv_voice_listening)
                            else stringResource(R.string.livetv_search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isVoiceListening) Color(0xFFEF5350) else NuvioTheme.colors.TextTertiary,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = NuvioTheme.colors.TextPrimary),
                        cursorBrush = SolidColor(NuvioTheme.colors.Primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onKeyboardDone() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (uiState.searchQuery.isNotEmpty()) {
                    Button(
                        onClick = onClearSearch,
                        contentPadding = PaddingValues(4.dp),
                        colors = ButtonDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Voice Search Button
        Button(
            onClick = onVoiceClick,
            colors = ButtonDefaults.colors(
                containerColor = if (isVoiceListening) Color(0xFFD32F2F) else NuvioTheme.colors.BackgroundCard,
                contentColor = NuvioTheme.colors.TextPrimary,
                focusedContainerColor = NuvioTheme.colors.Secondary,
                focusedContentColor = NuvioTheme.colors.OnSecondary
            ),
            shape = ButtonDefaults.shape(RoundedCornerShape(50)),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = stringResource(R.string.livetv_voice_search),
                modifier = Modifier.size(18.dp)
            )
        }

        // Split-Screen / EPG Grid Guide Switcher
        Button(
            onClick = onToggleDisplayMode,
            colors = ButtonDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                contentColor = NuvioTheme.colors.TextPrimary,
                focusedContainerColor = NuvioTheme.colors.Secondary,
                focusedContentColor = NuvioTheme.colors.OnSecondary
            ),
            shape = ButtonDefaults.shape(RoundedCornerShape(50)),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = if (uiState.displayMode == LiveTvDisplayMode.SPLIT_SCREEN) Icons.Default.GridOn else Icons.Default.ViewSidebar,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (uiState.displayMode == LiveTvDisplayMode.SPLIT_SCREEN) {
                    stringResource(R.string.livetv_mode_epg)
                } else {
                    stringResource(R.string.livetv_mode_split)
                },
                style = MaterialTheme.typography.labelLarge
            )
        }

        // Parental Control (+18 Adult Filter) 1-Click Toggle
        Button(
            onClick = onToggleAdultFilter,
            colors = ButtonDefaults.colors(
                containerColor = if (uiState.adultFilterEnabled) Color(0xFF1B5E20) else Color(0xFFB71C1C),
                contentColor = Color.White,
                focusedContainerColor = NuvioTheme.colors.Secondary,
                focusedContentColor = NuvioTheme.colors.OnSecondary
            ),
            shape = ButtonDefaults.shape(RoundedCornerShape(50)),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = if (uiState.adultFilterEnabled) Icons.Default.Lock else Icons.Default.LockOpen,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (uiState.adultFilterEnabled) {
                    stringResource(R.string.livetv_adult_filter_on)
                } else {
                    stringResource(R.string.livetv_adult_filter_off)
                },
                style = MaterialTheme.typography.labelLarge
            )
        }

        // Addon Manager Shortcut
        Button(
            onClick = onNavigateToAddons,
            colors = ButtonDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                contentColor = NuvioTheme.colors.TextPrimary,
                focusedContainerColor = NuvioTheme.colors.Secondary,
                focusedContentColor = NuvioTheme.colors.OnSecondary
            ),
            shape = ButtonDefaults.shape(RoundedCornerShape(50)),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(imageVector = Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.livetv_btn_addons), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun LiveTvCategoryTabsRow(
    selectedCategory: String,
    categories: List<String>,
    totalChannelCount: Int,
    onSelectCategory: (String) -> Unit
) {
    val allLabel = stringResource(R.string.livetv_tab_all)
    val favLabel = stringResource(R.string.livetv_tab_favorites)
    val tabs = remember(categories, allLabel, favLabel) {
        listOf(CATEGORY_ALL to allLabel, CATEGORY_FAVORITES to favLabel) +
            categories.map { it to it }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(tabs, key = { it.first }) { (key, label) ->
                val isSelected = selectedCategory == key
                Card(
                    onClick = { onSelectCategory(key) },
                    colors = CardDefaults.colors(
                        containerColor = if (isSelected) Color(0xFFD32F2F) else NuvioTheme.colors.BackgroundCard,
                        focusedContainerColor = NuvioTheme.colors.Secondary
                    ),
                    shape = CardDefaults.shape(RoundedCornerShape(50)),
                    border = CardDefaults.border(
                        focusedBorder = Border(
                            border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                            shape = RoundedCornerShape(50)
                        )
                    )
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = stringResource(R.string.livetv_channel_count, totalChannelCount),
            style = MaterialTheme.typography.labelMedium,
            color = NuvioTheme.colors.TextSecondary
        )
    }
}

@Composable
private fun LiveTvSplitScreenLayout(
    uiState: LiveTvUiState,
    viewModel: LiveTvViewModel,
    onChannelFocused: (LiveTvChannel) -> Unit,
    onChannelClicked: (LiveTvChannel) -> Unit,
    onOpenFullscreen: () -> Unit,
    onOpenStreamPicker: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Left Pane: Scrollable Unified Channel List (42% width)
        LazyColumn(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(uiState.filteredChannels, key = { it.canonicalKey }) { channel ->
                val isSelected = uiState.selectedChannel?.canonicalKey == channel.canonicalKey
                val channelEpg = uiState.epgMap[channel.canonicalKey].orEmpty()
                val currentProgram = channelEpg.firstOrNull { it.isOnAir } ?: channelEpg.firstOrNull()

                LiveChannelListCard(
                    channel = channel,
                    currentProgram = currentProgram,
                    isSelected = isSelected,
                    onFocused = { onChannelFocused(channel) },
                    onClick = { onChannelClicked(channel) }
                )
            }
        }

        // Right Pane: Split-Screen Live Video Preview + EPG Synopsis & Stream/Resolution Controls (58% width)
        val selectedChannel = uiState.selectedChannel
        if (selectedChannel != null) {
            val channelSchedule = uiState.epgMap[selectedChannel.canonicalKey].orEmpty()
            val currentSlot = channelSchedule.firstOrNull { it.isOnAir } ?: channelSchedule.firstOrNull()
            val nextSlot = channelSchedule.getOrNull(1)

            Column(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NuvioTheme.colors.BackgroundElevated)
                    .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Compact Split-Screen Live Video Player Window (16:9)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                ) {
                    val previewUrl = uiState.activePreviewStream?.url
                    if (!previewUrl.isNullOrBlank()) {
                        TrailerPlayer(
                            trailerUrl = previewUrl,
                            isPlaying = true,
                            muted = false,
                            onEnded = {},
                            cropToFill = false,
                            modifier = Modifier.fillMaxSize(),
                            trailerPlayerPool = viewModel.previewPlayerPool
                        )
                    } else {
                        if (!selectedChannel.backdropUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = selectedChannel.backdropUrl,
                                contentDescription = selectedChannel.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (uiState.isLoadingStreams) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    LoadingIndicator()
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = stringResource(R.string.livetv_preview_loading),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.livetv_preview_no_stream),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }

                    // Top-Left Overlay: ON AIR Badge + Channel Number & Name
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFFD32F2F))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Text(
                                text = stringResource(R.string.livetv_on_air_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                        Text(
                            text = "${selectedChannel.number}. ${selectedChannel.name}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }

                    // Top-Right Overlay: Active Resolution & Addon Badge
                    uiState.activePreviewStream?.let { activeStream ->
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${activeStream.resolutionLabel} • ${activeStream.addonName}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFF81C784)
                            )
                        }
                    }
                }

                // Channel EPG Details, Current Program Progress Bar, and Action Buttons
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentSlot?.title ?: selectedChannel.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = NuvioTheme.colors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentSlot?.subtitle ?: selectedChannel.categories.joinToString(" • "),
                                style = MaterialTheme.typography.labelMedium,
                                color = NuvioTheme.colors.TextSecondary,
                                maxLines = 1
                            )
                        }

                        if (nextSlot != null) {
                            Text(
                                text = "${stringResource(R.string.livetv_up_next)} ${nextSlot.title}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NuvioTheme.colors.TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }

                    // Real-time progress bar of the current ON AIR event
                    currentSlot?.let { slot ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.15f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(slot.progressFraction.coerceIn(0.05f, 1f))
                                    .fillMaxHeight()
                                    .background(Color(0xFFE53935))
                            )
                        }
                    }

                    Text(
                        text = selectedChannel.description ?: currentSlot?.synopsis.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Split-Screen Action Bar: Fullscreen, Stream & Resolution Selector, Favorite
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onOpenFullscreen,
                            colors = ButtonDefaults.colors(
                                containerColor = Color(0xFFD32F2F),
                                contentColor = Color.White,
                                focusedContainerColor = NuvioTheme.colors.Secondary,
                                focusedContentColor = NuvioTheme.colors.OnSecondary
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(50))
                        ) {
                            Icon(imageVector = Icons.Default.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.livetv_btn_fullscreen))
                        }

                        Button(
                            onClick = onOpenStreamPicker,
                            enabled = uiState.selectedChannelStreams.isNotEmpty(),
                            colors = ButtonDefaults.colors(
                                containerColor = NuvioTheme.colors.BackgroundCard,
                                contentColor = NuvioTheme.colors.TextPrimary,
                                focusedContainerColor = NuvioTheme.colors.Secondary,
                                focusedContentColor = NuvioTheme.colors.OnSecondary
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(50))
                        ) {
                            Icon(imageVector = Icons.Default.HighQuality, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (uiState.isLoadingStreams) {
                                    stringResource(R.string.livetv_btn_streams_loading)
                                } else {
                                    stringResource(R.string.livetv_btn_streams, uiState.selectedChannelStreams.size)
                                }
                            )
                        }

                        Button(
                            onClick = onToggleFavorite,
                            colors = ButtonDefaults.colors(
                                containerColor = if (selectedChannel.isFavorite) Color(0xFFF57F17) else NuvioTheme.colors.BackgroundCard,
                                contentColor = Color.White,
                                focusedContainerColor = NuvioTheme.colors.Secondary,
                                focusedContentColor = NuvioTheme.colors.OnSecondary
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(50))
                        ) {
                            Icon(
                                imageVector = if (selectedChannel.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (selectedChannel.isFavorite) {
                                    stringResource(R.string.livetv_btn_favorite_remove)
                                } else {
                                    stringResource(R.string.livetv_btn_favorite_add)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChannelListCard(
    channel: LiveTvChannel,
    currentProgram: EpgProgramSlot?,
    isSelected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocused() },
        colors = CardDefaults.colors(
            containerColor = if (isSelected) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.Secondary
        ),
        border = CardDefaults.border(
            border = if (isSelected) {
                Border(border = BorderStroke(1.5.dp, Color(0xFFE53935)), shape = RoundedCornerShape(12.dp))
            } else {
                Border.None
            },
            focusedBorder = Border(
                border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                shape = RoundedCornerShape(12.dp)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "%02d".format(channel.number),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFFEF5350)
            )

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                if (!channel.logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (channel.isFavorite) {
                        Text(
                            text = "★",
                            color = Color(0xFFFFCA28),
                            fontSize = 14.sp
                        )
                    }
                }

                Text(
                    text = currentProgram?.title ?: channel.primaryCategory,
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                currentProgram?.let { slot ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(slot.progressFraction.coerceIn(0.05f, 1f))
                                .fillMaxHeight()
                                .background(Color(0xFFE53935))
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full EPG Grid Guide:
 * - Dynamic 30-minute time ruler synchronized in real time
 * - Automatic highlight for ON AIR programs and progress bar of the current event
 */
@Composable
private fun LiveTvEpgGridGuideLayout(
    uiState: LiveTvUiState,
    onChannelSelected: (LiveTvChannel) -> Unit,
    onChannelFocused: (LiveTvChannel) -> Unit,
    onToggleFavorite: (LiveTvChannel) -> Unit
) {
    val horizontalScrollState = rememberScrollState()
    val slotWidth = 230.dp
    val channelColumnWidth = 220.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .background(NuvioTheme.colors.BackgroundElevated)
            .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Time Ruler Header (30-minute blocks)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(channelColumnWidth)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.livetv_epg_column_channel),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = NuvioTheme.colors.TextPrimary
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(horizontalScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                uiState.timeRuler.forEachIndexed { index, block ->
                    val isCurrentBlock = index == 0
                    Row(
                        modifier = Modifier
                            .width(slotWidth)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCurrentBlock) Color(0xFFD32F2F).copy(alpha = 0.25f) else NuvioTheme.colors.BackgroundCard)
                            .border(
                                width = 1.dp,
                                color = if (isCurrentBlock) Color(0xFFE53935) else NuvioTheme.colors.Border,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = block.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        if (isCurrentBlock) {
                            Text(
                                text = stringResource(R.string.livetv_epg_now_marker),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = Color(0xFFFF5252)
                            )
                        }
                    }
                }
            }
        }

        // Channel Rows + 30-Minute Program Blocks
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(uiState.filteredChannels, key = { it.canonicalKey }) { channel ->
                val slots = uiState.epgMap[channel.canonicalKey].orEmpty()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left cell: Channel info + quick favorite toggle on long click / click
                    Card(
                        onClick = { onChannelSelected(channel) },
                        onLongClick = { onToggleFavorite(channel) },
                        modifier = Modifier
                            .width(channelColumnWidth)
                            .height(74.dp)
                            .padding(end = 8.dp)
                            .onFocusChanged { if (it.isFocused) onChannelFocused(channel) },
                        colors = CardDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.Secondary
                        ),
                        shape = CardDefaults.shape(RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "%02d".format(channel.number),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFFEF5350)
                            )
                            if (!channel.logoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = channel.logoUrl,
                                    contentDescription = channel.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = channel.name,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = NuvioTheme.colors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = channel.primaryCategory,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NuvioTheme.colors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (channel.isFavorite) {
                                Text(text = "★", color = Color(0xFFFFCA28), fontSize = 13.sp)
                            }
                        }
                    }

                    // Right cells: 30-Minute Program Slots
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(horizontalScrollState),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        slots.forEach { slot ->
                            Card(
                                onClick = { onChannelSelected(channel) },
                                modifier = Modifier
                                    .width(slotWidth)
                                    .height(74.dp)
                                    .onFocusChanged { if (it.isFocused) onChannelFocused(channel) },
                                colors = CardDefaults.colors(
                                    containerColor = if (slot.isOnAir) Color(0xFF261414) else NuvioTheme.colors.BackgroundCard,
                                    focusedContainerColor = NuvioTheme.colors.Secondary
                                ),
                                border = CardDefaults.border(
                                    border = if (slot.isOnAir) {
                                        Border(border = BorderStroke(1.5.dp, Color(0xFFE53935)), shape = RoundedCornerShape(10.dp))
                                    } else {
                                        Border.None
                                    },
                                    focusedBorder = Border(
                                        border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                ),
                                shape = CardDefaults.shape(RoundedCornerShape(10.dp))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (slot.isOnAir) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color(0xFFD32F2F))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.livetv_on_air_badge),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = Color.White
                                                )
                                            }
                                        }
                                        Text(
                                            text = slot.title,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = NuvioTheme.colors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Text(
                                        text = slot.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NuvioTheme.colors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    if (slot.isOnAir) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.White.copy(alpha = 0.15f))
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(slot.progressFraction.coerceIn(0.05f, 1f))
                                                    .fillMaxHeight()
                                                    .background(Color(0xFFE53935))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveTvStreamSelectorDialog(
    channelName: String,
    streams: List<ResolvedChannelStream>,
    activeStream: ResolvedChannelStream?,
    onSelectStream: (ResolvedChannelStream) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(NuvioTheme.colors.BackgroundElevated)
                .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "${stringResource(R.string.livetv_stream_picker_title)} • $channelName",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = NuvioTheme.colors.TextPrimary
            )
            Text(
                text = stringResource(R.string.livetv_stream_picker_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary
            )

            LazyColumn(
                modifier = Modifier.height(320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(streams) { index, item ->
                    val isCurrent = activeStream?.url == item.url && activeStream.addonName == item.addonName
                    Card(
                        onClick = { onSelectStream(item) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.colors(
                            containerColor = if (isCurrent) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.Secondary
                        ),
                        shape = CardDefaults.shape(RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${index + 1}. ${item.serverLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = NuvioTheme.colors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.addonName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NuvioTheme.colors.TextSecondary
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isCurrent) Color(0xFFD32F2F) else Color.White.copy(alpha = 0.12f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = item.resolutionLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveTvEmptyState(
    isFavoritesTab: Boolean,
    onNavigateToAddons: () -> Unit,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                imageVector = if (isFavoritesTab) Icons.Default.StarBorder else Icons.Default.LiveTv,
                contentDescription = null,
                tint = Color(0xFFE53935),
                modifier = Modifier.size(56.dp)
            )
            Text(
                text = stringResource(R.string.livetv_no_channels_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = NuvioTheme.colors.TextPrimary
            )
            Text(
                text = if (isFavoritesTab) {
                    stringResource(R.string.livetv_no_favorites_subtitle)
                } else {
                    stringResource(R.string.livetv_no_channels_subtitle)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onNavigateToAddons,
                    colors = ButtonDefaults.colors(
                        containerColor = Color(0xFFD32F2F),
                        contentColor = Color.White,
                        focusedContainerColor = NuvioTheme.colors.Secondary
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(50))
                ) {
                    Icon(imageVector = Icons.Default.Extension, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.livetv_btn_addons))
                }
                Button(
                    onClick = onRefresh,
                    colors = ButtonDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundCard,
                        contentColor = NuvioTheme.colors.TextPrimary,
                        focusedContainerColor = NuvioTheme.colors.Secondary
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(50))
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.livetv_btn_refresh))
                }
            }
        }
    }
}
