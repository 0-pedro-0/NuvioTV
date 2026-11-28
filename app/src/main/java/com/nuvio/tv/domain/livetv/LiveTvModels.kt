package com.nuvio.tv.domain.livetv

import androidx.compose.runtime.Immutable
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.Stream

enum class LiveTvDisplayMode {
    SPLIT_SCREEN,
    EPG_GRID
}

@Immutable
data class LiveChannelSourceRef(
    val itemId: String,
    val apiType: String,
    val addonId: String,
    val addonName: String,
    val addonBaseUrl: String,
    val catalogName: String
)

@Immutable
data class LiveTvChannel(
    val id: String,
    val canonicalKey: String,
    val number: Int,
    val name: String,
    val logoUrl: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val description: String?,
    val releaseInfo: String?,
    val categories: List<String>,
    val primaryCategory: String,
    val addonNames: List<String>,
    val sourceRefs: List<LiveChannelSourceRef>,
    val isAdult: Boolean,
    val isFavorite: Boolean = false
) {
    val primarySource: LiveChannelSourceRef
        get() = sourceRefs.first()
}

@Immutable
data class EpgTimeBlock(
    val startEpochMs: Long,
    val endEpochMs: Long,
    val label: String
)

@Immutable
data class EpgProgramSlot(
    val channelId: String,
    val title: String,
    val subtitle: String,
    val synopsis: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val isOnAir: Boolean,
    val progressFraction: Float
) {
    val durationMinutes: Int
        get() = ((endEpochMs - startEpochMs) / 60_000L).toInt().coerceAtLeast(1)
}

@Immutable
data class ResolvedChannelStream(
    val stream: Stream,
    val url: String,
    val headers: Map<String, String>,
    val resolutionLabel: String,
    val serverLabel: String,
    val addonName: String
)

object LiveChannelConsolidator {
    private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
    private val QUALITY_SUFFIX = Regex("\\b(fhd|uhd|4k|hd|sd|1080p|720p|480p|h265|hevc)\\b", RegexOption.IGNORE_CASE)

    fun canonicalChannelKey(name: String, fallbackId: String): String {
        val stripped = name
            .replace(QUALITY_SUFFIX, " ")
            .lowercase()
            .replace(NON_ALPHANUMERIC, "")
            .trim()
        return stripped.takeIf { it.length >= 2 } ?: fallbackId.lowercase().trim()
    }

    fun consolidate(
        entries: List<Triple<MetaPreview, String, Triple<String, String, String>>>,
        favoriteIds: Set<String>
    ): List<LiveTvChannel> {
        val grouped = LinkedHashMap<String, MutableList<Triple<MetaPreview, String, Triple<String, String, String>>>>()
        for (entry in entries) {
            val preview = entry.first
            val key = canonicalChannelKey(preview.name, preview.id)
            grouped.getOrPut(key) { mutableListOf() }.add(entry)
        }

        var channelNumber = 1
        return grouped.map { (canonicalKey, group) ->
            val primaryPreview = group.first().first
            val allGenres = group.flatMap { (preview, catalogName, _) ->
                (preview.genres + listOf(catalogName))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            }.distinct()

            val sourceRefs = group.map { (preview, catalogName, addonMeta) ->
                LiveChannelSourceRef(
                    itemId = preview.id,
                    apiType = preview.apiType.ifBlank { "channel" },
                    addonId = addonMeta.first,
                    addonName = addonMeta.second,
                    addonBaseUrl = addonMeta.third,
                    catalogName = catalogName
                )
            }.distinctBy { "${it.addonBaseUrl}|${it.itemId}|${it.apiType}" }

            val addonNames = sourceRefs.map { it.addonName }.distinct()
            val logo = group.firstNotNullOfOrNull { it.first.logo?.takeIf { u -> u.isNotBlank() } }
                ?: group.firstNotNullOfOrNull { it.first.poster?.takeIf { u -> u.isNotBlank() } }
                ?: group.firstNotNullOfOrNull { it.first.landscapePoster?.takeIf { u -> u.isNotBlank() } }
            val poster = group.firstNotNullOfOrNull { it.first.poster?.takeIf { u -> u.isNotBlank() } } ?: logo
            val backdrop = group.firstNotNullOfOrNull { it.first.backdropUrl?.takeIf { u -> u.isNotBlank() } } ?: poster
            val description = group.firstNotNullOfOrNull { it.first.description?.takeIf { d -> d.isNotBlank() } }
            val releaseInfo = group.firstNotNullOfOrNull { it.first.releaseInfo?.takeIf { r -> r.isNotBlank() } }
            val ageRating = group.firstNotNullOfOrNull { it.first.ageRating?.takeIf { a -> a.isNotBlank() } }

            val isAdult = AdultContentFilter.isAdultChannel(
                name = primaryPreview.name,
                categories = allGenres,
                description = description,
                ageRating = ageRating
            )

            val primaryCategory = allGenres.firstOrNull() ?: addonNames.firstOrNull() ?: "Live TV"
            val channelId = primaryPreview.id
            val isFav = channelId in favoriteIds || canonicalKey in favoriteIds

            LiveTvChannel(
                id = channelId,
                canonicalKey = canonicalKey,
                number = channelNumber++,
                name = primaryPreview.name.trim(),
                logoUrl = logo,
                posterUrl = poster,
                backdropUrl = backdrop,
                description = description,
                releaseInfo = releaseInfo,
                categories = allGenres,
                primaryCategory = primaryCategory,
                addonNames = addonNames,
                sourceRefs = sourceRefs,
                isAdult = isAdult,
                isFavorite = isFav
            )
        }
    }
}
