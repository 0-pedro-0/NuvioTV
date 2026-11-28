@file:OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.nuvio.tv.ui.screens.livetv

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.nuvio.tv.domain.livetv.LiveTvChannel
import com.nuvio.tv.domain.livetv.ResolvedChannelStream
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Translucent lateral zapping drawer for fullscreen live playback.
 * Opens seamlessly over the running video without interrupting audio or video playback.
 * Supports D-Pad Up/Down channel browsing, Left/Right category switching, and instant channel tuning.
 */
@Composable
fun LiveZappingDrawer(
    visible: Boolean,
    currentChannelTitle: String,
    viewModel: LiveTvViewModel = hiltViewModel(),
    onTuneChannelStream: (channel: LiveTvChannel, stream: ResolvedChannelStream) -> Unit,
    onTuneChannelFallback: (channel: LiveTvChannel) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val firstChannelFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val allLabel = stringResource(R.string.livetv_tab_all)
    val favLabel = stringResource(R.string.livetv_tab_favorites)
    val categoryTabs = remember(uiState.availableCategories, allLabel, favLabel) {
        listOf(CATEGORY_ALL to allLabel, CATEGORY_FAVORITES to favLabel) +
            uiState.availableCategories.map { it to it }
    }

    LaunchedEffect(visible, uiState.filteredChannels.size) {
        if (visible && uiState.filteredChannels.isNotEmpty()) {
            val activeIdx = uiState.filteredChannels.indexOfFirst {
                it.name.equals(currentChannelTitle, ignoreCase = true) ||
                    it.canonicalKey == uiState.selectedChannel?.canonicalKey
            }.coerceAtLeast(0)
            runCatching { listState.scrollToItem(activeIdx) }
            withFrameNanos { }
            runCatching { firstChannelFocusRequester.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(animationSpec = tween(220), initialOffsetX = { -it }) + fadeIn(tween(180)),
        exit = slideOutHorizontally(animationSpec = tween(200), targetOffsetX = { -it }) + fadeOut(tween(150)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onKeyEvent { event ->
                    if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                        when (event.key) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.DirectionLeft -> {
                                val idx = categoryTabs.indexOfFirst { it.first == uiState.selectedCategory }
                                if (idx > 0) {
                                    viewModel.selectCategory(categoryTabs[idx - 1].first)
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                val idx = categoryTabs.indexOfFirst { it.first == uiState.selectedCategory }
                                if (idx in 0 until categoryTabs.lastIndex) {
                                    viewModel.selectCategory(categoryTabs[idx + 1].first)
                                } else {
                                    onDismiss()
                                }
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(440.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF00B0E14),
                                Color(0xD810141D),
                                Color(0x9910141D)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
                    )
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE53935))
                        )
                        Text(
                            text = stringResource(R.string.livetv_zapping_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.colors(
                            containerColor = Color.White.copy(alpha = 0.12f),
                            contentColor = Color.White,
                            focusedContainerColor = NuvioTheme.colors.Secondary
                        ),
                        shape = ButtonDefaults.shape(RoundedCornerShape(50)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }

                Text(
                    text = stringResource(R.string.livetv_zapping_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f)
                )

                // Category Pills (Left/Right D-Pad switches category)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(categoryTabs, key = { it.first }) { (key, label) ->
                        val isSelected = uiState.selectedCategory == key
                        Card(
                            onClick = { viewModel.selectCategory(key) },
                            colors = CardDefaults.colors(
                                containerColor = if (isSelected) Color(0xFFD32F2F) else Color.White.copy(alpha = 0.1f),
                                focusedContainerColor = NuvioTheme.colors.Secondary
                            ),
                            shape = CardDefaults.shape(RoundedCornerShape(50))
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Channel List
                if (uiState.filteredChannels.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (uiState.isLoading) {
                            LoadingIndicator()
                        } else {
                            Text(
                                text = stringResource(R.string.livetv_no_channels_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                } else {
                    val activeIdx = remember(uiState.filteredChannels, currentChannelTitle, uiState.selectedChannel) {
                        uiState.filteredChannels.indexOfFirst {
                            it.name.equals(currentChannelTitle, ignoreCase = true) ||
                                it.canonicalKey == uiState.selectedChannel?.canonicalKey
                        }.coerceAtLeast(0)
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        itemsIndexed(uiState.filteredChannels, key = { _, ch -> ch.canonicalKey }) { index, channel ->
                            val isPlayingNow = channel.name.equals(currentChannelTitle, ignoreCase = true)
                            val slots = uiState.epgMap[channel.canonicalKey].orEmpty()
                            val currentSlot = slots.firstOrNull { it.isOnAir } ?: slots.firstOrNull()

                            ZappingChannelCard(
                                channel = channel,
                                currentProgram = currentSlot,
                                isPlayingNow = isPlayingNow,
                                modifier = if (index == activeIdx) {
                                    Modifier.focusRequester(firstChannelFocusRequester)
                                } else {
                                    Modifier
                                },
                                onClick = {
                                    viewModel.selectChannel(channel)
                                    val cachedStream = uiState.activePreviewStream
                                        ?.takeIf { uiState.selectedChannel?.canonicalKey == channel.canonicalKey }
                                    if (cachedStream != null) {
                                        onTuneChannelStream(channel, cachedStream)
                                    } else {
                                        onTuneChannelFallback(channel)
                                    }
                                },
                                onLongClick = { viewModel.toggleFavorite(channel) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZappingChannelCard(
    channel: LiveTvChannel,
    currentProgram: EpgProgramSlot?,
    isPlayingNow: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.colors(
            containerColor = if (isPlayingNow) Color(0x44E53935) else Color.White.copy(alpha = 0.08f),
            focusedContainerColor = NuvioTheme.colors.Secondary
        ),
        border = CardDefaults.border(
            border = if (isPlayingNow) {
                Border(border = BorderStroke(1.5.dp, Color(0xFFE53935)), shape = RoundedCornerShape(12.dp))
            } else {
                Border.None
            },
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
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
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "%02d".format(channel.number),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFFFF5252)
            )

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.5f)),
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
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(20.dp)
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
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (channel.isFavorite) {
                        Text(text = "★", color = Color(0xFFFFCA28), fontSize = 13.sp)
                    }
                    if (isPlayingNow) {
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
                }

                Text(
                    text = currentProgram?.title ?: channel.primaryCategory,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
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
                            .background(Color.White.copy(alpha = 0.16f))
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
