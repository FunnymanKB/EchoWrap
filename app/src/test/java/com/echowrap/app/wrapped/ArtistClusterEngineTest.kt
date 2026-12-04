package com.echowrap.app.wrapped

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistClusterEngineTest {

    @Test
    fun splitsCollaborationsAndClustersSimilarComposerVariants() {
        val contributions = listOf(
            ArtistTrackContribution("t1", "G. V. Prakash Kumar, Udit Narayan", 3, 600_000L, null),
            ArtistTrackContribution("t2", "G. V. Prakash, Shreya Ghoshal", 2, 400_000L, null),
            ArtistTrackContribution("t3", "GV Prakash", 1, 200_000L, null),
            ArtistTrackContribution("t4", "Anirudh Ravichander, Jonita Gandhi", 4, 900_000L, null),
            ArtistTrackContribution("t5", "Anirudh", 2, 300_000L, null)
        )

        val (hierarchy, _) = ArtistClusterEngine.buildHierarchy(contributions)

        val gv = hierarchy.firstOrNull { it.displayName.contains("Prakash", ignoreCase = true) }
        val anirudh = hierarchy.firstOrNull { it.displayName.contains("Anirudh", ignoreCase = true) }

        assertTrue(gv != null)
        assertEquals(1_200_000L, gv!!.totalListenedMs)
        assertEquals(6, gv.playCount)
        assertEquals(3, gv.trackCount)

        assertTrue(anirudh != null)
        assertEquals(1_200_000L, anirudh!!.totalListenedMs)
        assertEquals(6, anirudh.playCount)
        assertEquals(2, anirudh.trackCount)
    }

    @Test
    fun respectsUserAliasesAndRanksByListeningHours() {
        val contributions = listOf(
            ArtistTrackContribution("t1", "Thaman S", 5, 1_500_000L, null),
            ArtistTrackContribution("t2", "S. Thaman", 2, 500_000L, null),
            ArtistTrackContribution("t3", "CustomAlias", 3, 2_500_000L, null)
        )
        val aliases = mapOf("customalias" to "A. R. Rahman")

        val (hierarchy, _) = ArtistClusterEngine.buildHierarchy(contributions, userAliases = aliases)

        assertEquals("A. R. Rahman", hierarchy[0].displayName)
        assertEquals(2_500_000L, hierarchy[0].totalListenedMs)
        assertTrue(hierarchy[1].displayName.contains("Thaman"))
        assertEquals(2_000_000L, hierarchy[1].totalListenedMs)
    }
}
