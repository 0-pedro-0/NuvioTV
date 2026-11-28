package com.nuvio.tv.domain.livetv

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Generates dynamic 30-minute EPG time blocks synchronized to the wall clock,
 * extracts real EPG program info from channel descriptions/releaseInfo when provided by addons,
 * and computes live progress bars for ON AIR programs.
 */
object EpgProgramGenerator {
    const val HALF_HOUR_MS = 30 * 60 * 1000L

    /** Rounds down any timestamp to the nearest 30-minute boundary (:00 or :30). */
    fun floorToHalfHour(epochMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = epochMs
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val minute = get(Calendar.MINUTE)
            set(Calendar.MINUTE, if (minute < 30) 0 else 30)
        }
        return cal.timeInMillis
    }

    fun formatTimeSlot(epochMs: Long): String {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        return formatter.format(Date(epochMs))
    }

    /**
     * Builds the dynamic 30-minute ruler blocks starting from the current 30-minute boundary.
     */
    fun buildTimeRuler(nowEpochMs: Long, slotCount: Int = 6): List<EpgTimeBlock> {
        val baseStart = floorToHalfHour(nowEpochMs)
        return (0 until slotCount).map { index ->
            val start = baseStart + index * HALF_HOUR_MS
            val end = start + HALF_HOUR_MS
            EpgTimeBlock(
                startEpochMs = start,
                endEpochMs = end,
                label = formatTimeSlot(start)
            )
        }
    }

    /**
     * Builds the schedule of EPG slots for [channel] aligned with [timeBlocks].
     * Parses structured program titles if the addon embeds them in [LiveTvChannel.description]
     * or [LiveTvChannel.releaseInfo], falling back to synchronized 30-min live slots.
     */
    fun buildChannelSchedule(
        channel: LiveTvChannel,
        timeBlocks: List<EpgTimeBlock>,
        nowEpochMs: Long,
        liveTitlePrefix: String = "Ao Vivo",
        upcomingTitlePrefix: String = "A Seguir",
        defaultSynopsis: String = "Transmissão ao vivo com programação em tempo real."
    ): List<EpgProgramSlot> {
        val parsedLines = parseStructuredEpgLines(channel.description, channel.releaseInfo)

        return timeBlocks.mapIndexed { index, block ->
            val isOnAir = nowEpochMs in block.startEpochMs until block.endEpochMs
            val progress = when {
                nowEpochMs < block.startEpochMs -> 0f
                nowEpochMs >= block.endEpochMs -> 1f
                else -> ((nowEpochMs - block.startEpochMs).toFloat() / (block.endEpochMs - block.startEpochMs).toFloat())
                    .coerceIn(0f, 1f)
            }

            val timeRangeLabel = "${formatTimeSlot(block.startEpochMs)} - ${formatTimeSlot(block.endEpochMs)}"
            val title = when {
                index == 0 && parsedLines.currentTitle != null -> parsedLines.currentTitle
                index == 1 && parsedLines.nextTitle != null -> parsedLines.nextTitle
                index == 0 -> "${channel.name} • $liveTitlePrefix"
                else -> "$upcomingTitlePrefix • ${channel.primaryCategory}"
            }
            val synopsis = when {
                index == 0 && !parsedLines.synopsis.isNullOrBlank() -> parsedLines.synopsis
                else -> defaultSynopsis
            }

            EpgProgramSlot(
                channelId = channel.id,
                title = title,
                subtitle = "$timeRangeLabel • ${channel.primaryCategory}",
                synopsis = synopsis,
                startEpochMs = block.startEpochMs,
                endEpochMs = block.endEpochMs,
                isOnAir = isOnAir,
                progressFraction = progress
            )
        }
    }

    private data class ParsedEpgInfo(
        val currentTitle: String?,
        val nextTitle: String?,
        val synopsis: String?
    )

    private fun parseStructuredEpgLines(description: String?, releaseInfo: String?): ParsedEpgInfo {
        val rawDesc = description?.trim().orEmpty()
        val rawRel = releaseInfo?.trim().orEmpty()
        if (rawDesc.isEmpty() && rawRel.isEmpty()) {
            return ParsedEpgInfo(null, null, null)
        }

        val lines = rawDesc.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val firstLine = lines.firstOrNull() ?: rawRel.takeIf { it.isNotEmpty() }
        val secondLine = lines.getOrNull(1)
        val remainingSynopsis = if (lines.size > 2) {
            lines.drop(2).joinToString(" ")
        } else {
            rawDesc.takeIf { it.isNotEmpty() }
        }

        return ParsedEpgInfo(
            currentTitle = firstLine?.take(70),
            nextTitle = secondLine?.take(70),
            synopsis = remainingSynopsis
        )
    }
}
