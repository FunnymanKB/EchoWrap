package com.echowrap.app.wrapped

import androidx.compose.runtime.Immutable
import com.echowrap.app.data.db.PlayEventDao
import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.db.PlayerBreakdownRow
import com.echowrap.app.data.db.RangeSummaryRow
import com.echowrap.app.data.db.TopAlbumRow
import com.echowrap.app.data.db.TopTrackRow
import com.echowrap.app.data.db.TrackEventDetailRow
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.data.repo.TrackingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class WrappedPeriod(val label: String) {
    THIS_YEAR("This Year"),
    THIS_MONTH("This Month"),
    LAST_30_DAYS("Last 30 Days"),
    ALL_TIME("All Time")
}

@Immutable
data class ListeningPersona(
    val title: String,
    val subtitle: String,
    val trait: String
)

@Immutable
data class MonthlyStat(
    val label: String,
    val minutes: Long
)

@Immutable
data class FirstSongHighlight(
    val title: String,
    val artist: String,
    val artPath: String?,
    val dateLabel: String,
    val timeLabel: String,
    val year: Int
)

@Immutable
data class GenreStat(
    val name: String,
    val totalMs: Long,
    val trackCount: Int
)

@Immutable
data class SoundStatusInsight(
    val title: String,
    val subtitle: String
)

@Immutable
data class TopSongInsight(
    val rank: Int,
    val title: String,
    val artist: String,
    val artPath: String?,
    val playCount: Int,
    val totalListenedMs: Long,
    val narrative: String
)

@Immutable
data class WrappedReport(
    val period: WrappedPeriod,
    val periodLabel: String,
    val listenerName: String,
    val summary: RangeSummaryRow,
    val firstSong: FirstSongHighlight?,
    val listeningAge: Int,
    val listeningEraLabel: String,
    val totalGenresCount: Int,
    val topGenres: List<GenreStat>,
    val soundStatus: SoundStatusInsight,
    val topSongCards: List<TopSongInsight>,
    val topTracks: List<TopTrackRow>,
    val clusteredArtists: List<ArtistHierarchyNode>,
    val topAlbums: List<TopAlbumRow>,
    val playerBreakdown: List<PlayerBreakdownRow>,
    val hourlyMinutes: List<Long>,
    val peakHour: Int,
    val peakDayOfWeek: String,
    val longestStreakDays: Int,
    val activeDaysCount: Int,
    val fullListenRatePercent: Int,
    val topArtistSharePercent: Int,
    val persona: ListeningPersona,
    val monthlyMinutes: List<MonthlyStat>
) {
    val isEmpty: Boolean
        get() = summary.countedPlays == 0
}

class WrappedEngine(private val playEventDao: PlayEventDao) {

    suspend fun generateReport(
        period: WrappedPeriod,
        config: TrackerConfig = TrackerConfig()
    ): WrappedReport = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val now = LocalDate.now(zone)
        val endMs = System.currentTimeMillis()
        val (startMs, periodLabel) = when (period) {
            WrappedPeriod.THIS_YEAR -> {
                val start = now.withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
                start to "${now.year} Wrapped"
            }
            WrappedPeriod.THIS_MONTH -> {
                val start = now.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val monthName = now.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
                start to "$monthName ${now.year}"
            }
            WrappedPeriod.LAST_30_DAYS -> {
                val start = now.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()
                start to "Last 30 Days"
            }
            WrappedPeriod.ALL_TIME -> {
                0L to "All-Time Wrapped"
            }
        }

        val summary = playEventDao.getSummaryInRange(startMs, endMs)
        val topTracks = playEventDao.getTopTracksInRange(startMs, endMs, limit = 10)
        val topAlbums = playEventDao.getTopAlbumsInRange(startMs, endMs, limit = 8)
        val players = playEventDao.getPlayerBreakdownInRange(startMs, endMs)
        val timestamps = playEventDao.getPlayTimestampsInRange(startMs, endMs)
        val firstPlayRow = playEventDao.getFirstCountedPlayInRange(startMs, endMs)
        val trackStats = playEventDao.getTrackWrappedStatsInRange(startMs, endMs)

        // Cluster artists strictly from played songs (not unplayed files)
        val contributions = trackStats.map { row ->
            ArtistTrackContribution(
                trackKey = TrackingRepository.buildTrackKey(row.artist, row.title),
                rawArtistField = row.artist,
                playCount = row.playCount,
                totalListenedMs = row.totalListenedMs,
                artPath = row.artPath
            )
        }
        val (clusteredArtists, _) = ArtistClusterEngine.buildHierarchy(
            contributions = contributions,
            userAliases = config.artistAliases,
            artistPhotos = config.artistPhotos
        )

        val firstSong = firstPlayRow?.let { row ->
            val zdt = Instant.ofEpochMilli(row.startedAtMs).atZone(zone)
            val dateFmt = DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())
            val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
            FirstSongHighlight(
                title = row.title,
                artist = row.artist,
                artPath = row.artPath,
                dateLabel = zdt.format(dateFmt),
                timeLabel = zdt.format(timeFmt).lowercase(),
                year = zdt.year
            )
        }

        var weightedYearSum = 0.0
        var weightedYearWeight = 0.0
        val genreBuckets = linkedMapOf<String, MutableList<Long>>()

        for (row in trackStats) {
            if (row.releaseYear in 1920..now.year) {
                weightedYearSum += row.releaseYear * row.totalListenedMs.toDouble()
                weightedYearWeight += row.totalListenedMs.toDouble()
            }
            val effectiveGenre = row.genre.trim()
            if (effectiveGenre.isNotEmpty()) {
                genreBuckets.getOrPut(effectiveGenre) { mutableListOf() }.add(row.totalListenedMs)
            }
        }

        val (listeningAge, listeningEra) = if (weightedYearWeight > 0.0) {
            val avgYear = (weightedYearSum / weightedYearWeight).roundToInt()
            val musicAge = (now.year - avgYear + 18).coerceIn(16, 80)
            val decade = (avgYear / 10) * 10
            val era = when {
                avgYear % 10 <= 3 -> "early ${decade}s"
                avgYear % 10 <= 6 -> "mid ${decade}s"
                else -> "late ${decade}s"
            }
            musicAge to era
        } else {
            val fallbackAge = (21 + (clusteredArtists.size.coerceAtMost(25) / 2)).coerceIn(18, 45)
            fallbackAge to "modern offline era"
        }

        val topGenres = genreBuckets.entries.map { (genreName, list) ->
            GenreStat(
                name = genreName,
                totalMs = list.sum(),
                trackCount = list.size
            )
        }.sortedByDescending { it.totalMs }

        val top5Ids = topTracks.take(5).map { it.trackId }
        val topEventsByTrack = if (top5Ids.isNotEmpty()) {
            playEventDao.getEventsForTracksInRange(startMs, endMs, top5Ids).groupBy { it.trackId }
        } else {
            emptyMap()
        }

        val topSongCards = topTracks.take(5).mapIndexed { idx, track ->
            val rank = idx + 1
            val evList = topEventsByTrack[track.trackId].orEmpty()
            TopSongInsight(
                rank = rank,
                title = track.title,
                artist = track.artist,
                artPath = track.artPath,
                playCount = track.playCount,
                totalListenedMs = track.totalListenedMs,
                narrative = buildSongNarrative(rank, track, evList, zone)
            )
        }

        val hourlyMs = LongArray(24)
        val dayOfWeekMs = LongArray(7)
        val activeDates = HashSet<LocalDate>()
        val monthlyBuckets = LinkedHashMap<YearMonth, Long>()

        if (period == WrappedPeriod.THIS_YEAR) {
            for (m in 1..12) {
                monthlyBuckets[YearMonth.of(now.year, m)] = 0L
            }
        }

        for (row in timestamps) {
            if (row.status == PlayStatus.SKIPPED) continue
            val zdt = Instant.ofEpochMilli(row.startedAtMs).atZone(zone)
            hourlyMs[zdt.hour] += row.listenedMs
            dayOfWeekMs[zdt.dayOfWeek.value - 1] += row.listenedMs
            activeDates.add(zdt.toLocalDate())
            val ym = YearMonth.from(zdt)
            monthlyBuckets[ym] = (monthlyBuckets[ym] ?: 0L) + row.listenedMs
        }

        val hourlyMinutes = hourlyMs.map { it / 60_000L }
        val peakHour = hourlyMs.indices.maxByOrNull { hourlyMs[it] } ?: 20
        val peakDowIdx = dayOfWeekMs.indices.maxByOrNull { dayOfWeekMs[it] } ?: 4
        val peakDayOfWeek = DayOfWeek.of(peakDowIdx + 1)
            .getDisplayName(TextStyle.FULL, Locale.getDefault())
        val longestStreak = computeLongestStreak(activeDates)

        val fullListenRatePercent = if (summary.countedPlays > 0) {
            ((summary.fullPlays * 100.0) / summary.countedPlays).toInt()
        } else 0

        val totalArtistMs = clusteredArtists.sumOf { it.totalListenedMs }.coerceAtLeast(1L)
        val topArtistMs = clusteredArtists.firstOrNull()?.totalListenedMs ?: 0L
        val topArtistSharePercent = ((topArtistMs * 100.0) / totalArtistMs).toInt().coerceIn(0, 100)

        val soundStatus = deriveSoundStatus(
            artists = clusteredArtists,
            genreCount = topGenres.size,
            peakHour = peakHour,
            fullListenRatePercent = fullListenRatePercent
        )

        val persona = derivePersona(
            summary = summary,
            topTracks = topTracks,
            peakHour = peakHour,
            fullListenRatePercent = fullListenRatePercent,
            topArtistSharePercent = topArtistSharePercent,
            uniqueClusteredArtists = clusteredArtists.size
        )

        val monthlyStats = monthlyBuckets.entries
            .sortedBy { it.key }
            .takeLast(12)
            .map { (ym, ms) ->
                MonthlyStat(
                    label = ym.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    minutes = ms / 60_000L
                )
            }

        WrappedReport(
            period = period,
            periodLabel = periodLabel,
            listenerName = config.displayName.trim().ifEmpty { "Listener" },
            summary = summary,
            firstSong = firstSong,
            listeningAge = listeningAge,
            listeningEraLabel = listeningEra,
            totalGenresCount = topGenres.size,
            topGenres = topGenres.take(5),
            soundStatus = soundStatus,
            topSongCards = topSongCards,
            topTracks = topTracks,
            clusteredArtists = clusteredArtists,
            topAlbums = topAlbums,
            playerBreakdown = players,
            hourlyMinutes = hourlyMinutes,
            peakHour = peakHour,
            peakDayOfWeek = peakDayOfWeek,
            longestStreakDays = longestStreak,
            activeDaysCount = activeDates.size,
            fullListenRatePercent = fullListenRatePercent,
            topArtistSharePercent = topArtistSharePercent,
            persona = persona,
            monthlyMinutes = monthlyStats
        )
    }

    private fun buildSongNarrative(
        rank: Int,
        track: TopTrackRow,
        events: List<TrackEventDetailRow>,
        zone: ZoneId
    ): String {
        if (events.isEmpty()) return "Played ${track.playCount} times."
        val firstMonth = Instant.ofEpochMilli(events.first().startedAtMs)
            .atZone(zone)
            .month
            .getDisplayName(TextStyle.FULL, Locale.getDefault())

        val peakMonth = events.groupingBy {
            Instant.ofEpochMilli(it.startedAtMs).atZone(zone).month
        }.eachCount().maxByOrNull { it.value }?.key
            ?.getDisplayName(TextStyle.FULL, Locale.getDefault()) ?: firstMonth

        val consecutiveWeeks = computeMaxConsecutiveWeeks(events, zone)

        return when (rank) {
            1 -> "You first played this in $firstMonth and went on to listen ${track.playCount} times."
            2 -> if (consecutiveWeeks >= 2) {
                "You played this $consecutiveWeeks weeks in a row. It kept pulling you back in."
            } else {
                "Always in heavy rotation — ${track.playCount} plays in your headphones."
            }
            else -> "You played this most in $peakMonth. Right time, right song."
        }
    }

    private fun computeMaxConsecutiveWeeks(events: List<TrackEventDetailRow>, zone: ZoneId): Int {
        val weekFields = WeekFields.ISO
        val weekKeys = events.map { ev ->
            val d = Instant.ofEpochMilli(ev.startedAtMs).atZone(zone).toLocalDate()
            d.get(weekFields.weekBasedYear()) * 53 + d.get(weekFields.weekOfWeekBasedYear())
        }.distinct().sorted()
        if (weekKeys.isEmpty()) return 0
        var best = 1
        var cur = 1
        for (i in 1 until weekKeys.size) {
            if (weekKeys[i] == weekKeys[i - 1] + 1) {
                cur++
                if (cur > best) best = cur
            } else {
                cur = 1
            }
        }
        return best
    }

    private fun deriveSoundStatus(
        artists: List<ArtistHierarchyNode>,
        genreCount: Int,
        peakHour: Int,
        fullListenRatePercent: Int
    ): SoundStatusInsight {
        if (artists.size >= 2) {
            val a1 = artists[0]
            val a2 = artists[1]
            val gap = abs(a1.playCount - a2.playCount)
            if (a1.playCount >= 3 && gap <= maxOf(5, a1.playCount / 3)) {
                return SoundStatusInsight(
                    title = "Love Triangle",
                    subtitle = "You're deeply in love with ${a1.displayName} & ${a2.displayName}. You kept both in steady rotation, with just $gap plays separating them."
                )
            }
        }
        return when {
            artists.isNotEmpty() && artists[0].playCount >= 10 -> SoundStatusInsight(
                title = "Devoted",
                subtitle = "${artists[0].displayName} had your full loyalty — pure chemistry from the first track."
            )
            genreCount >= 6 -> SoundStatusInsight(
                title = "Open Relationship",
                subtitle = "You roamed across $genreCount genres without settling down in one corner."
            )
            peakHour >= 22 || peakHour <= 4 -> SoundStatusInsight(
                title = "Late Night Situationship",
                subtitle = "Once midnight hits, your favorite tracks come out to keep you company."
            )
            else -> SoundStatusInsight(
                title = "Steady Rhythm",
                subtitle = "$fullListenRatePercent% full listens — you and your music stayed locked in."
            )
        }
    }

    private fun computeLongestStreak(dates: Set<LocalDate>): Int {
        if (dates.isEmpty()) return 0
        val sorted = dates.sorted()
        var best = 1
        var current = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1].plusDays(1)) {
                current++
                if (current > best) best = current
            } else {
                current = 1
            }
        }
        return best
    }

    private fun derivePersona(
        summary: RangeSummaryRow,
        topTracks: List<TopTrackRow>,
        peakHour: Int,
        fullListenRatePercent: Int,
        topArtistSharePercent: Int,
        uniqueClusteredArtists: Int
    ): ListeningPersona {
        val topSongPlays = topTracks.firstOrNull()?.playCount ?: 0
        return when {
            summary.countedPlays < 5 -> ListeningPersona(
                title = "The Opening Note",
                subtitle = "Your story is just beginning. Keep listening and watch your profile evolve.",
                trait = "Fresh Start"
            )
            peakHour >= 22 || peakHour <= 4 -> ListeningPersona(
                title = "The Midnight Voyager",
                subtitle = "Your speakers come alive after dark when the rest of the world goes quiet.",
                trait = "Late-Night Listener"
            )
            fullListenRatePercent >= 78 -> ListeningPersona(
                title = "The Zero-Skip Purist",
                subtitle = "You don't rush songs — you stay from the first beat to the final fade-out.",
                trait = "$fullListenRatePercent% Full Listens"
            )
            topSongPlays >= 15 || topArtistSharePercent >= 38 -> ListeningPersona(
                title = "The Repeat Loyalist",
                subtitle = "When a track hits right, you don't move on — you run it back again and again.",
                trait = "Deep Replay Energy"
            )
            uniqueClusteredArtists >= 20 && topArtistSharePercent <= 18 -> ListeningPersona(
                title = "The Crate Digger",
                subtitle = "You roam widely across your music instead of staying in one lane.",
                trait = "$uniqueClusteredArtists Artists Explored"
            )
            peakHour in 5..10 -> ListeningPersona(
                title = "The Dawn Ritualist",
                subtitle = "Your mornings start with music setting the pace before the day begins.",
                trait = "Morning Peak"
            )
            else -> ListeningPersona(
                title = "The Everyday Curator",
                subtitle = "Steady, intentional listening woven into your daily offline routine.",
                trait = "${summary.countedPlays} Plays Logged"
            )
        }
    }
}
