package fit.daft.app.domain

import fit.daft.app.data.QuestClaimEntity
import fit.daft.app.data.RideRecordEntity
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

data class QuestProgress(
    val key: String,
    val title: String,
    val subtitle: String,
    val periodLabel: String, // "Weekly" or "Monthly"
    val currentValue: Double,
    val targetValue: Double,
    val unit: String,
    val completed: Boolean,
    val claimed: Boolean,
) {
    val fraction: Float
        get() = if (targetValue <= 0.0) 0f else (currentValue / targetValue).toFloat().coerceIn(0f, 1f)
}

data class QuestSummary(
    val activeStreakDays: Int,
    val longestStreakDays: Int,
    val quests: List<QuestProgress>,
    val claimedCount: Int,
)

/**
 * Evaluates weekly & monthly training quests and consecutive active-day streaks
 * from locally persisted rides and runs.
 */
object QuestEngine {

    fun evaluate(
        rides: List<RideRecordEntity>,
        claims: List<QuestClaimEntity>,
        today: LocalDate = LocalDate.now(),
    ): QuestSummary {
        val claimedKeys = claims.map { it.questKey }.toSet()
        val weekFields = WeekFields.of(Locale.getDefault())
        val weekKey = "${today.year}-W${today.get(weekFields.weekOfWeekBasedYear())}"
        val monthKey = "${today.year}-M${today.monthValue}"

        val startOfWeek = today.minusDays(6)
        val startOfMonth = today.withDayOfMonth(1)

        val recentWeek = rides.filter { ride ->
            val d = runCatching { LocalDate.parse(ride.dayIso) }.getOrNull() ?: return@filter false
            !d.isBefore(startOfWeek) && !d.isAfter(today)
        }
        val thisMonth = rides.filter { ride ->
            val d = runCatching { LocalDate.parse(ride.dayIso) }.getOrNull() ?: return@filter false
            !d.isBefore(startOfMonth) && !d.isAfter(today)
        }

        val (activeStreak, longestStreak) = computeStreaks(rides, today)

        val weekDistKm = recentWeek.sumOf { it.distanceKm }
        val weekElevM = recentWeek.sumOf { it.elevationGainM }.toDouble()
        val weekTss = recentWeek.sumOf { it.tss }
        val weekRideCount = recentWeek.count { !it.sportType.contains("RUN") }
        val weekRunCount = recentWeek.count { it.sportType.contains("RUN") }
        val brickProgress = (if (weekRideCount > 0) 1.0 else 0.0) + (if (weekRunCount > 0) 1.0 else 0.0)

        val monthRunKm = thisMonth.filter { it.sportType.contains("RUN") }.sumOf { it.distanceKm }
        val monthTotalKm = thisMonth.sumOf { it.distanceKm }
        val monthMatches = thisMonth.sumOf { it.matchesBurned }.toDouble()

        val list = listOf(
            buildQuest(
                key = "wk_dist_$weekKey",
                title = "Rolling 7-Day Distance",
                subtitle = "Accumulate 120 km across cycling & running this week",
                periodLabel = "Weekly",
                current = weekDistKm,
                target = 120.0,
                unit = "km",
                claimedKeys = claimedKeys,
            ),
            buildQuest(
                key = "wk_tss_$weekKey",
                title = "Weekly Training Load",
                subtitle = "Log 250 TSS of structured or free-ride endurance work",
                periodLabel = "Weekly",
                current = weekTss,
                target = 250.0,
                unit = "TSS",
                claimedKeys = claimedKeys,
            ),
            buildQuest(
                key = "wk_climb_$weekKey",
                title = "Alpine Elevation",
                subtitle = "Climb 1,000 m outdoors or on incline treadmill sessions",
                periodLabel = "Weekly",
                current = weekElevM,
                target = 1000.0,
                unit = "m",
                claimedKeys = claimedKeys,
            ),
            buildQuest(
                key = "wk_brick_$weekKey",
                title = "Multi-Sport Brick",
                subtitle = "Complete at least 1 cycling session and 1 run in 7 days",
                periodLabel = "Weekly",
                current = brickProgress,
                target = 2.0,
                unit = "sports",
                claimedKeys = claimedKeys,
            ),
            buildQuest(
                key = "wk_streak_$weekKey",
                title = "5-Day Consistency Streak",
                subtitle = "Record an activity on 5 consecutive days",
                periodLabel = "Streak",
                current = activeStreak.toDouble(),
                target = 5.0,
                unit = "days",
                claimedKeys = claimedKeys,
            ),
            buildQuest(
                key = "mo_run_$monthKey",
                title = "Monthly Runner 50K",
                subtitle = "Cover 50 km on foot outdoors or on the treadmill",
                periodLabel = "Monthly",
                current = monthRunKm,
                target = 50.0,
                unit = "km",
                claimedKeys = claimedKeys,
            ),
            buildQuest(
                key = "mo_vol_$monthKey",
                title = "Monthly Gran Fondo 400K",
                subtitle = "Accumulate 400 km total volume during ${today.month.name.lowercase().replaceFirstChar { it.uppercase() }}",
                periodLabel = "Monthly",
                current = monthTotalKm,
                target = 400.0,
                unit = "km",
                claimedKeys = claimedKeys,
            ),
            buildQuest(
                key = "mo_matches_$monthKey",
                title = "Match Burner",
                subtitle = "Burn 12 high-intensity W′ matches across the month",
                periodLabel = "Monthly",
                current = monthMatches,
                target = 12.0,
                unit = "matches",
                claimedKeys = claimedKeys,
            ),
        )

        return QuestSummary(
            activeStreakDays = activeStreak,
            longestStreakDays = longestStreak,
            quests = list,
            claimedCount = claims.size,
        )
    }

    private fun buildQuest(
        key: String,
        title: String,
        subtitle: String,
        periodLabel: String,
        current: Double,
        target: Double,
        unit: String,
        claimedKeys: Set<String>,
    ): QuestProgress {
        val rounded = (current * 10.0).roundToInt() / 10.0
        return QuestProgress(
            key = key,
            title = title,
            subtitle = subtitle,
            periodLabel = periodLabel,
            currentValue = rounded,
            targetValue = target,
            unit = unit,
            completed = current >= target,
            claimed = key in claimedKeys,
        )
    }

    private fun computeStreaks(rides: List<RideRecordEntity>, today: LocalDate): Pair<Int, Int> {
        val days = rides.mapNotNull { runCatching { LocalDate.parse(it.dayIso) }.getOrNull() }
            .distinct()
            .sorted()
        if (days.isEmpty()) return 0 to 0

        val daySet = days.toSet()
        // Active streak counts back from today (or yesterday if not ridden yet today)
        var cursor = if (today in daySet) today else today.minusDays(1)
        var active = 0
        while (cursor in daySet) {
            active++
            cursor = cursor.minusDays(1)
        }

        var longest = 1
        var run = 1
        for (i in 1 until days.size) {
            if (days[i] == days[i - 1].plusDays(1)) {
                run++
                if (run > longest) longest = run
            } else {
                run = 1
            }
        }
        return active to longest
    }
}
