package family.kandp.app

import family.kandp.app.care.Bucket
import family.kandp.app.care.CareTask
import family.kandp.app.care.Repeat
import family.kandp.app.care.RepeatUnit
import family.kandp.app.care.bucket
import family.kandp.app.care.describe
import family.kandp.app.care.nextReminder
import family.kandp.app.care.niceDate
import family.kandp.app.care.parseTask
import family.kandp.app.care.reminderFor
import family.kandp.app.care.starterTasks
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class CareTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val quarterly = Repeat(3, RepeatUnit.MONTH)
    private val yearly = Repeat(1, RepeatUnit.YEAR, seasonal = true)
    private fun filter(due: String) = CareTask("1", "Replace air filter", d(due), quarterly)
    private fun bibs(due: String) = CareTask("2", "Winterize hose bibs", d(due), yearly, leadDays = 35)

    // Next dates
    @Test fun countsFromTheDayItWasDone() = assertEquals(d("2027-04-10"), filter("2026-12-23").done(d("2027-01-10")).due)
    @Test fun seasonalDoneEarlyKeepsItsPlace() = assertEquals(d("2028-10-31"), bibs("2027-10-31").done(d("2027-10-02")).due)
    @Test fun seasonalDoneLateKeepsItsPlace() = assertEquals(d("2028-10-31"), bibs("2027-10-31").done(d("2027-11-20")).due)
    @Test fun seasonalForgottenForYearsCatchesUp() = assertEquals(d("2029-10-31"), bibs("2026-10-31").done(d("2028-12-01")).due)
    @Test fun oneOffIsTickedOff() = assertTrue(CareTask("3", "Fix gate", d("2027-01-01")).done(d("2027-01-01")).completed)
    @Test fun skippingDoesNotCountAsDone() {
        val s = filter("2027-01-05").skipped(d("2027-01-05"))
        assertEquals(d("2027-04-05"), s.due); assertNull(s.lastDone)
    }
    @Test fun undoRestoresEverything() {
        val before = bibs("2027-10-31").copy(lastDone = d("2026-10-20"), notes = "Shutoff in basement")
        assertEquals(before, roundTrip(before))
    }

    // Stored in Home Assistant and read back
    private fun roundTrip(t: CareTask) = parseTask(buildJsonObject {
        put("uid", t.uid); put("summary", t.title); put("due", t.due?.toString())
        put("status", if (t.completed) "completed" else "needs_action"); put("description", t.describe())
    })
    @Test fun everyStarterJobSurvivesARoundTrip() =
        starterTasks(d("2026-12-28")).forEachIndexed { i, t -> t.copy(uid = "$i").let { assertEquals(it, roundTrip(it)) } }
    @Test fun multiLineNotesSurvive() = filter("2027-01-01").copy(notes = "Size: 16x25x1\nHallway return").let { assertEquals(it, roundTrip(it)) }
    @Test fun itemTypedInHomeAssistantIsFine() {
        val t = parseTask(buildJsonObject { put("uid", "9"); put("summary", "Fix gate"); put("status", "needs_action"); put("due", null as String?); put("description", null as String?) })!!
        assertEquals(Bucket.UNDATED, t.bucket(d("2026-12-28"))); assertNull(t.repeat)
    }

    // Starter list
    @Test fun starterListIsUniqueAndNotAllAtOnce() {
        val today = d("2026-12-28"); val s = starterTasks(today)
        assertEquals(18, s.size); assertEquals(18, s.map { it.title }.toSet().size)
        assertTrue(s.all { it.due!! >= today }); assertTrue(s.count { it.bucket(today) == Bucket.WEEK } <= 3)
        assertEquals(d("2027-09-26"), s.first { it.title == "Winterize hose bibs" }.start)
    }

    // Groups
    @Test fun groups() {
        assertEquals(Bucket.OVERDUE, bibs("2027-10-31").bucket(d("2027-11-01")))
        assertEquals(Bucket.WEEK, bibs("2027-10-31").bucket(d("2027-10-24")))
        assertEquals(Bucket.START, bibs("2027-10-31").bucket(d("2027-09-26")))
        assertEquals(Bucket.LATER, bibs("2027-10-31").bucket(d("2027-09-25")))
    }

    @Test fun datesInAnotherYearSaySo() {
        assertEquals("Oct 20, 2026", niceDate(d("2026-10-20"), d("2027-10-01")))
        assertEquals("Dec 20", niceDate(d("2026-12-20"), d("2027-01-03")))
        assertEquals("Apr 15", niceDate(d("2027-04-15"), d("2026-12-28")))
        assertEquals("Oct 31, 2027", niceDate(d("2027-10-31"), d("2026-12-28")))
    }

    // Reminders
    private fun days(t: CareTask, from: String, to: String) = generateSequence(d(from)) { it.plusDays(1) }
        .takeWhile { it <= d(to) }.filter { reminderFor(listOf(t), it.minusDays(1), it) != null }.map { it.toString() }.toList()
    @Test fun remindsAtStartDueAndWeeklyAfter() = assertEquals(
        listOf("2027-09-26", "2027-10-31", "2027-11-07", "2027-11-14"), days(bibs("2027-10-31"), "2027-09-20", "2027-11-15"))
    @Test fun catchesUpAfterThePhoneWasOff() =
        assertEquals("3 days overdue · every 3 months", reminderFor(listOf(filter("2027-01-05")), d("2027-01-03"), d("2027-01-08"))?.second)
    @Test fun onlyOncePerDay() = assertNull(reminderFor(listOf(filter("2027-01-05")), d("2027-01-05"), d("2027-01-05")))
    @Test fun severalBecomeOneNotification() {
        val r = reminderFor((1..5).map { filter("2027-01-05").copy(uid = "$it", title = "Job $it") }, d("2027-01-04"), d("2027-01-05"))!!
        assertEquals("Home care: 5 things to do", r.first); assertEquals("Job 1, Job 2, Job 3 and 2 more", r.second)
    }
    @Test fun nextReminderTime() {
        val z = "-05:00[America/New_York]"
        assertEquals(ZonedDateTime.parse("2027-01-05T08:00$z"), nextReminder(ZonedDateTime.parse("2027-01-05T07:59$z"), 480))
        assertEquals(ZonedDateTime.parse("2027-01-06T08:00$z"), nextReminder(ZonedDateTime.parse("2027-01-05T08:00$z"), 480))
        assertEquals(8, nextReminder(ZonedDateTime.parse("2027-03-13T09:00$z"), 480).hour) // clocks change that night
    }
}
