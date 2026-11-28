package com.nuvio.tv.domain.livetv

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTvDomainTest {

    @Test
    fun `AdultContentFilter detects adult keywords and categories`() {
        assertTrue(AdultContentFilter.isAdultChannel("Playboy TV HD", listOf("Entretenimento")))
        assertTrue(AdultContentFilter.isAdultChannel("Canal 99", listOf("Adultos +18")))
        assertTrue(AdultContentFilter.isAdultChannel("Venus XXX", listOf("Canais")))
        assertFalse(AdultContentFilter.isAdultChannel("ESPN Brasil FHD", listOf("Esportes")))
        assertFalse(AdultContentFilter.isAdultChannel("CNN Brasil", listOf("Notícias")))
    }

    @Test
    fun `EpgProgramGenerator creates 30-minute time blocks and marks current ON AIR slot`() {
        val now = 1_700_000_900_000L // inside a 30-min block
        val ruler = EpgProgramGenerator.buildTimeRuler(now, slotCount = 4)
        assertEquals(4, ruler.size)
        assertEquals(EpgProgramGenerator.HALF_HOUR_MS, ruler[0].endEpochMs - ruler[0].startEpochMs)

        val channel = LiveTvChannel(
            id = "ch1",
            canonicalKey = "globo",
            number = 1,
            name = "TV Globo HD",
            logoUrl = null,
            posterUrl = null,
            backdropUrl = null,
            description = "Jornal Nacional\nNovela das Nove\nNotícias ao vivo de todo o Brasil.",
            releaseInfo = null,
            categories = listOf("Abertos"),
            primaryCategory = "Abertos",
            addonNames = listOf("Addon BR"),
            sourceRefs = emptyList(),
            isAdult = false
        )

        val schedule = EpgProgramGenerator.buildChannelSchedule(channel, ruler, now)
        assertEquals(4, schedule.size)
        assertTrue(schedule[0].isOnAir)
        assertFalse(schedule[1].isOnAir)
        assertEquals("Jornal Nacional", schedule[0].title)
        assertEquals("Novela das Nove", schedule[1].title)
        assertTrue(schedule[0].progressFraction > 0f && schedule[0].progressFraction < 1f)
    }

    @Test
    fun `LiveChannelConsolidator merges same channel from multiple addons and marks favorites`() {
        val p1 = MetaPreview(
            id = "espn_1",
            type = ContentType.CHANNEL,
            name = "ESPN Brasil FHD",
            poster = "https://img/espn.png",
            posterShape = PosterShape.LANDSCAPE,
            background = null,
            logo = null,
            description = "Esportes ao vivo",
            releaseInfo = null,
            imdbRating = null,
            genres = listOf("Esportes")
        )
        val p2 = p1.copy(id = "espn_2", name = "ESPN Brasil HD")

        val consolidated = LiveChannelConsolidator.consolidate(
            entries = listOf(
                Triple(p1, "Esportes", Triple("addon1", "Addon Um", "https://a1")),
                Triple(p2, "Esportes", Triple("addon2", "Addon Dois", "https://a2"))
            ),
            favoriteIds = setOf("espnbrasil")
        )

        assertEquals(1, consolidated.size)
        val merged = consolidated.first()
        assertEquals("espnbrasil", merged.canonicalKey)
        assertEquals(2, merged.sourceRefs.size)
        assertEquals(listOf("Addon Um", "Addon Dois"), merged.addonNames)
        assertTrue(merged.isFavorite)
    }
}
