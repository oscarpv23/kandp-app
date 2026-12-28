package family.kandp.app.care

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class RepeatUnit(val word: String) { DAY("day"), WEEK("week"), MONTH("month"), YEAR("year") }

/** seasonal = keeps its place in the calendar; otherwise it counts from the day it was done. */
data class Repeat(val every: Int, val unit: RepeatUnit, val seasonal: Boolean = false) {
    fun after(d: LocalDate, times: Int = 1): LocalDate = (every.coerceAtLeast(1) * times.toLong()).let {
        when (unit) {
            RepeatUnit.DAY -> d.plusDays(it)
            RepeatUnit.WEEK -> d.plusWeeks(it)
            RepeatUnit.MONTH -> d.plusMonths(it)
            RepeatUnit.YEAR -> d.plusYears(it)
        }
    }

    val text: String get() = if (every == 1) "every ${unit.word}" else "every $every ${unit.word}s"
}

/** One home care job. Lives as an item in Home Assistant's "Home care" to-do list. */
data class CareTask(
    val uid: String?,
    val title: String,
    val due: LocalDate? = null,
    val repeat: Repeat? = null,
    val leadDays: Int = 0,
    val lastDone: LocalDate? = null,
    val notes: String = "",
    val completed: Boolean = false,
) {
    val start: LocalDate? get() = due?.takeIf { leadDays > 0 }?.minusDays(leadDays.toLong())

    private fun nextDue(today: LocalDate): LocalDate? {
        val r = repeat ?: return due
        if (!r.seasonal || due == null) return r.after(today)
        return generateSequence(1) { it + 1 }.map { r.after(due, it) }.first { it > today }
    }

    /** One-off jobs are ticked off; repeating ones move to their next date. */
    fun done(today: LocalDate): CareTask =
        if (repeat == null) copy(completed = true, lastDone = today)
        else copy(due = nextDue(today), lastDone = today, completed = false)

    fun skipped(today: LocalDate): CareTask = copy(due = nextDue(today))
}

// ---- how a job is written in Home Assistant: readable there, and parsed back here ----

private val repeatLine = Regex("""Repeats every (?:(\d+) )?(day|week|month|year)s?( by season)?""")
private val startLine = Regex("""Start (\d+) days early""")
private val doneLine = Regex("""Last done (\d{4}-\d{2}-\d{2})""")

fun CareTask.describe(): String = listOfNotNull(
    repeat?.let { "Repeats ${it.text}" + if (it.seasonal) " by season" else "" },
    leadDays.takeIf { it > 0 }?.let { "Start $it days early" },
    lastDone?.let { "Last done $it" },
    notes.trim().ifEmpty { null },
).joinToString("\n")

private fun date(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

/** Home Assistant gives the moment of completion, possibly in UTC; we want the day here. */
private fun localDate(s: String?): LocalDate? = s?.let {
    runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() }.getOrNull() ?: date(it)
}

fun parseTask(item: JsonObject): CareTask? {
    fun str(k: String) = item[k]?.jsonPrimitive?.contentOrNull
    var repeat: Repeat? = null
    var lead = 0
    var last: LocalDate? = null
    val notes = str("description").orEmpty().lines().filter { raw ->
        val line = raw.trim()
        val r = repeatLine.matchEntire(line)
        val s = startLine.matchEntire(line)
        val d = doneLine.matchEntire(line)
        when {
            r != null -> repeat = Repeat(
                r.groupValues[1].toIntOrNull()?.coerceIn(1, 999) ?: 1,
                RepeatUnit.entries.first { it.word == r.groupValues[2] },
                r.groupValues[3].isNotEmpty(),
            )
            s != null -> lead = s.groupValues[1].toIntOrNull()?.coerceIn(0, 365) ?: 0
            d != null -> last = date(d.groupValues[1])
        }
        r == null && s == null && d == null
    }
    val completed = str("status") == "completed"
    return CareTask(
        uid = str("uid"),
        title = str("summary") ?: return null,
        due = date(str("due")),
        repeat = repeat,
        leadDays = lead,
        lastDone = if (completed) localDate(str("completed")) ?: last else last,
        notes = notes.joinToString("\n").trim(),
        completed = completed,
    )
}

fun parseTasks(items: JsonArray): List<CareTask> = items.mapNotNull { (it as? JsonObject)?.let(::parseTask) }

// ---- grouping and wording ----

enum class Bucket(val label: String) {
    OVERDUE("Overdue"), WEEK("This week"), START("Time to start"), LATER("Coming up"), UNDATED("No date")
}

fun CareTask.bucket(today: LocalDate): Bucket {
    val d = due ?: return Bucket.UNDATED
    val s = start
    return when {
        d < today -> Bucket.OVERDUE
        d <= today.plusDays(7) -> Bucket.WEEK
        s != null && s <= today -> Bucket.START
        else -> Bucket.LATER
    }
}

fun openTasks(tasks: List<CareTask>, today: LocalDate): Map<Bucket, List<CareTask>> =
    tasks.filterNot { it.completed }
        .sortedWith(compareBy({ it.due ?: LocalDate.MAX }, { it.title }))
        .groupBy { it.bucket(today) }.toSortedMap()

fun niceDate(d: LocalDate, today: LocalDate): String =
    d.format(DateTimeFormatter.ofPattern(if (d.year == today.year || d in today.minusMonths(6)..today.plusMonths(6)) "MMM d" else "MMM d, yyyy"))

fun CareTask.whenText(today: LocalDate): String {
    val d = due ?: return repeat?.text?.replaceFirstChar(Char::uppercase) ?: "Any time"
    val days = ChronoUnit.DAYS.between(today, d)
    val s = start
    val whenDue = when {
        days == -1L -> "1 day overdue"
        days < 0 -> "${-days} days overdue"
        days == 0L -> "Due today"
        days == 1L -> "Due tomorrow"
        days <= 7 -> "Due " + d.format(DateTimeFormatter.ofPattern("EEEE"))
        s != null && s <= today -> "Finish by ${niceDate(d, today)}"
        s != null -> "Start ${niceDate(s, today)} · due ${niceDate(d, today)}"
        else -> "Due ${niceDate(d, today)}"
    }
    return listOfNotNull(whenDue, repeat?.text).joinToString(" · ")
}

fun careSummary(tasks: List<CareTask>?, today: LocalDate): String {
    if (tasks.isNullOrEmpty()) return "Set up your list"
    val g = openTasks(tasks, today)
    val parts = listOfNotNull(
        g[Bucket.OVERDUE]?.let { "${it.size} overdue" },
        g[Bucket.WEEK]?.let { "${it.size} due this week" },
        g[Bucket.START]?.let { "${it.size} to start" },
    )
    return parts.joinToString(" · ").ifEmpty { "Nothing due this week" }
}

// ---- the morning reminder ----

/**
 * What to say today, or null for nothing new. A job is mentioned on the day it can be started, the
 * day it's due, and weekly while overdue. `last` is the last day checked, so days with the phone
 * off are caught up.
 */
fun reminderFor(tasks: List<CareTask>, last: LocalDate, today: LocalDate): Pair<String, String>? {
    val from = maxOf(last.plusDays(1), today.minusDays(6))
    val days = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= today }.toList()
    val hits = tasks.filterNot { it.completed }.sortedBy { it.due }.filter { t ->
        val due = t.due ?: return@filter false
        days.any { d -> d == t.start || (d >= due && ChronoUnit.DAYS.between(due, d) % 7 == 0L) }
    }
    if (hits.isEmpty()) return null
    if (hits.size == 1) return hits[0].title to hits[0].whenText(today)
    val names = hits.take(3).joinToString(", ") { it.title } + if (hits.size > 3) " and ${hits.size - 3} more" else ""
    return "Home care: ${hits.size} things to do" to names
}

fun nextReminder(now: ZonedDateTime, minuteOfDay: Int): ZonedDateTime {
    fun at(d: LocalDate) = d.atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(now.zone)
    return at(now.toLocalDate()).takeIf { it > now } ?: at(now.toLocalDate().plusDays(1))
}

// ---- starter list ----

/** First dates are spread out, so a new list doesn't land all at once. */
fun starterTasks(today: LocalDate): List<CareTask> {
    fun every(title: String, n: Int, unit: RepeatUnit, firstInDays: Long, notes: String = "") =
        CareTask(null, title, today.plusDays(firstInDays), Repeat(n, unit), notes = notes)
    fun season(title: String, month: Int, day: Int, lead: Int, notes: String = ""): CareTask {
        val d = LocalDate.of(today.year, month, day).let { if (it < today) it.plusYears(1) else it }
        return CareTask(null, title, d, Repeat(1, RepeatUnit.YEAR, seasonal = true), lead, notes = notes)
    }
    val m = RepeatUnit.MONTH
    return listOf(
        every("Check air filter", 1, m, 4),
        every("Test smoke and CO alarms", 1, m, 6),
        every("Clean dishwasher filter", 1, m, 9),
        every("Replace air filter", 3, m, 21, "Size: add yours here"),
        every("Clean range hood filter", 3, m, 30),
        every("Test GFCI outlets", 3, m, 40),
        every("Replace fridge water filter", 6, m, 50),
        every("Vacuum fridge coils", 6, m, 60),
        every("Clean dryer vent", 1, RepeatUnit.YEAR, 75),
        every("Flush water heater", 1, RepeatUnit.YEAR, 90),
        season("Turn hose bibs back on", 4, 15, 14, "After the last hard freeze"),
        season("Service the AC", 4, 30, 30),
        season("Clean gutters (spring)", 4, 30, 21),
        season("Check roof and exterior", 5, 15, 21),
        season("Service the heating", 10, 15, 30),
        season("Winterize hose bibs", 10, 31, 35, "Disconnect hoses, shut off and drain before the first hard freeze"),
        season("Replace alarm batteries", 11, 1, 0),
        season("Clean gutters (fall)", 11, 30, 21),
    )
}
