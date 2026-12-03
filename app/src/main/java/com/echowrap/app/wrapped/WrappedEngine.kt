package com.echowrap.app.wrapped

import androidx.compose.runtime.Immutable
import com.echowrap.app.data.db.PlayEventDao
import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.db.PlayTimestampRow
import com.echowrap.app.data.db.PlayerBreakdownRow
import com.echowrap.app.data.db.RangeSummaryRow
import com.echowrap.app.data.db.TopAlbumRow
import com.echowrap.app.data.db.TopArtistRow
import com.echowrap.app.data.db.TopTrackRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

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
data class WrappedReport(
    val period: WrappedPeriod,
    val periodLabel: String,
    val summary: RangeSummaryRow,
    val topTracks: List<TopTrackRow>,
    val mostSkipped: List<TopTrackRow>,
    val topArtists: List<TopArtistRow>,
    val topAlbums: List<TopAlbumRow>,
    val playerBreakdown: List<PlayerBreakdownRow>,
    val hourlyMinutes: List<Long>,
    val peakHour: Int,
    val peakDayOfWeek: String,
    val longestStreakDays: Int,
    val activeDaysCount: Int,
    val skipRatePercent: Int,
    val fullListenRatePercent: Int,
    val topArtistSharePercent: Int,
    val persona: ListeningPersona,
    val monthlyMinutes: List<MonthlyStat>
) {
    val isEmpty: Boolean
        get() = summary.countedPlays == 0 && summary.skippedPlays == 0
}

class WrappedEngine(private val playEventDao: PlayEventDao) {

    suspend fun generateReport(period: WrappedPeriod): WrappedReport = withContext(Dispatchers.IO) {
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
        val mostSkipped = playEventDao.getMostSkippedInRange(startMs, endMs, limit = 5)
        val topArtists = playEventDao.getTopArtistsInRange(startMs, endMs, limit = 10)
        val topAlbums = playEventDao.getTopAlbumsInRange(startMs, endMs, limit = 8)
        val players = playEventDao.getPlayerBreakdownInRange(startMs, endMs)
        val timestamps = playEventDao.getPlayTimestampsInRange(startMs, endMs)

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
            val hour = zdt.hour
            hourlyMs[hour] += row.listenedMs
            val dowIndex = zdt.dayOfWeek.value - 1
            dayOfWeekMs[dowIndex] += row.listenedMs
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

        val totalEvents = summary.countedPlays + summary.skippedPlays
        val skipRatePercent = if (totalEvents > 0) {
            ((summary.skippedPlays * 100.0) / totalEvents).toInt()
        } else 0
        val fullListenRatePercent = if (summary.countedPlays > 0) {
            ((summary.fullPlays * 100.0) / summary.countedPlays).toInt()
        } else 0

        val topArtistMs = topArtists.firstOrNull()?.totalListenedMs ?: 0L
        val topArtistSharePercent = if (summary.totalListenedMs > 0L) {
            ((topArtistMs * 100.0) / summary.totalListenedMs).toInt().coerceIn(0, 100)
        } else 0

        val persona = derivePersona(
            summary = summary,
            topTracks = topTracks,
            peakHour = peakHour,
            skipRatePercent = skipRatePercent,
            fullListenRatePercent = fullListenRatePercent,
            topArtistSharePercent = topArtistSharePercent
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
            summary = summary,
            topTracks = topTracks,
            mostSkipped = mostSkipped,
            topArtists = topArtists,
            topAlbums = topAlbums,
            playerBreakdown = players,
            hourlyMinutes = hourlyMinutes,
            peakHour = peakHour,
            peakDayOfWeek = peakDayOfWeek,
            longestStreakDays = longestStreak,
            activeDaysCount = activeDates.size,
            skipRatePercent = skipRatePercent,
            fullListenRatePercent = fullListenRatePercent,
            topArtistSharePercent = topArtistSharePercent,
            persona = persona,
            monthlyMinutes = monthlyStats
        )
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
        skipRatePercent: Int,
        fullListenRatePercent: Int,
        topArtistSharePercent: Int
    ): ListeningPersona {
        val topSongPlays = topTracks.firstOrNull()?.playCount ?: 0
        return when {
            summary.countedPlays < 5 -> ListeningPersona(
                title = "The Opening Note",
                subtitle = "Your offline story is just beginning. Keep listening and watch your profile evolve.",
                trait = "Fresh Start"
            )
            peakHour >= 22 || peakHour <= 4 -> ListeningPersona(
                title = "The Midnight Voyager",
                subtitle = "Your speakers come alive after dark when the rest of the world goes quiet.",
                trait = "Late-Night Listener"
            )
            fullListenRatePercent >= 78 && skipRatePercent <= 12 -> ListeningPersona(
                title = "The Zero-Skip Purist",
                subtitle = "You don't rush songs — you stay from the first beat to the final fade-out.",
                trait = "$fullListenRatePercent% Full Listens"
            )
            topSongPlays >= 15 || topArtistSharePercent >= 38 -> ListeningPersona(
                title = "The Repeat Loyalist",
                subtitle = "When a track hits right, you don't move on — you run it back again and again.",
                trait = "Deep Replay Energy"
            )
            summary.uniqueArtists >= 20 && topArtistSharePercent <= 18 -> ListeningPersona(
                title = "The Crate Digger",
                subtitle = "You roam widely across your local library instead of staying in one lane.",
                trait = "${summary.uniqueArtists} Artists Explored"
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
