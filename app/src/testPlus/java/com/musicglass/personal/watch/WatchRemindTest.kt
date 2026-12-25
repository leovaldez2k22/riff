package com.musicglass.personal.watch

import android.app.job.JobScheduler
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When a phone reminds of what has not begun, and of what no more. Made-up videos; nothing here reaches YouTube. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchRemindTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val minute = 60_000L; private val day = 1440 * minute; private val now = 1_800_000_000_000L; private val id = "dQw4w9WgXcQ"
    private fun one(startsAt: Long, since: Long = now) = StartReminder(id, "Boats", "A maker", "me", startsAt, since)
    private fun json(text: String) = Json.parseToJsonElement(text)
    @Before fun clean() { context.getSharedPreferences("watch_reminders", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun itLooksADayBeforeAndShortlyBefore() {
        val far = one(now + 3 * day); assertEquals(now + 2 * day, far.looks()); val (say, after) = far.after(Starts.At(far.startsAt), now + 2 * day); assertNull(say); assertEquals(far.startsAt - 10 * minute, after?.looks())
        assertEquals("one that is near is looked at once", now + 50 * minute, one(now + 60 * minute).looks())
    }
    @Test fun itIsToldOnceAndAMovedStartIsWaitedFor() {
        val due = one(now + 10 * minute, since = now - day); val (say, after) = due.after(Starts.At(due.startsAt), now); assertEquals(Say.Soon, say); assertTrue(after!!.told); assertNull(after.looks())
        val (nothing, moved) = due.after(Starts.At(now + 5 * day), now); assertNull(nothing); assertEquals(now + 5 * day, moved?.startsAt); assertEquals("a day before the new time", now + 4 * day, moved?.looks())
        val (still, later) = due.after(Starts.At(0), now); assertNull("without a time it is asked about again", still); assertTrue(later!!.looks()!! > now)
    }
    @Test fun whatBeganEarlyWasCancelledOrIsNotAnsweredFor() {
        val due = one(now + 5 * minute); assertEquals(Say.Live to null, due.after(Starts.Live, now)); assertEquals(Say.Gone to null, due.after(Starts.Gone, now)); assertEquals(Say.There to null, due.after(Starts.There, now))
        assertEquals("then what was known counts", Say.Soon, due.after(Starts.Unknown, now).first); val (say, after) = one(now + 2 * day, now - day).after(Starts.Unknown, now + day); assertNull(say); assertEquals(now + 2 * day - 10 * minute, after?.looks())
    }
    @Test fun theStartIsRead() {
        val waits = """{"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","liveStreamability":{"liveStreamabilityRenderer":{"offlineSlate":{"liveStreamOfflineSlateRenderer":{"scheduledStartTime":"1798387200"}}}}},"videoDetails":{"isUpcoming":true}}"""
        assertEquals(Starts.At(1_798_387_200_000L), readStart(json(waits))); assertEquals(Starts.At(1_798_387_200_000L), readStart(json("""{"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE"},"videoDetails":{"isUpcoming":true},"microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"isLiveNow":false,"startTimestamp":"2026-12-27T16:00:00+00:00"}}}}""")))
        assertEquals(Starts.Live, readStart(json("""{"playabilityStatus":{"status":"OK"},"videoDetails":{"isLive":true}}"""))); assertEquals(Starts.There, readStart(json("""{"playabilityStatus":{"status":"OK"},"videoDetails":{}}"""))); assertEquals(Starts.Gone, readStart(json("""{"playabilityStatus":{"status":"ERROR"}}""")))
        assertEquals("a wall for robots says nothing of the video", Starts.Unknown, readStart(json("""{"playabilityStatus":{"status":"LOGIN_REQUIRED"}}"""))); assertEquals(Starts.Unknown, readStart(null))
    }
    @Test fun youTubesOwnReminderIsReadAsItCame() {
        fun end(key: String, word: String) = """{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/notification/$word"}},"$key":{"params":"$word"}}"""
        val card = """{"upcomingEventData":{"startTime":"1798387200","isReminderSet":true},"buttons":[{"toggleButtonRenderer":{"isToggled":true,"defaultServiceEndpoint":${end("addUpcomingEventReminderEndpoint", "add_it")},"toggledServiceEndpoint":${end("removeUpcomingEventReminderEndpoint", "remove_it")}}}]}"""
        val read = checkNotNull(readReminder(json(card))); assertTrue(read.set); assertEquals("notification/add_it", read.add?.path); assertEquals("add_it", read.add?.body?.get("params").string); assertEquals("notification/remove_it", read.remove?.path)
        assertNull("signed out there is none", readReminder(json("""{"upcomingEventData":{"startTime":"1798387200","isReminderSet":false}}""")))
        assertNull("only where reminders go", readReminder(json(card.replace("notification/", "account/").replace("true", "false"))))
        assertNotNull(readDetails(json("""{"contents":{"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"Boats"}]},"dateText":{"simpleText":"Scheduled for Dec 27, 2026"}}}}"""), id)?.waits); assertNull(readDetails(json("""{"contents":{"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"Boats"}]},"dateText":{"simpleText":"Premiered Dec 1, 2026"}}}}"""), id)?.waits)
    }
    @Test fun theyAreKeptPerAccountAndThePlanEndsWithTheLast() {
        val at = System.currentTimeMillis(); val all = WatchReminders.get(context); all.all.forEach { all.remove(it.owner, it.id) }; val mine = one(at + 3 * day, at); all.set(mine); assertNull(all.of("other", id)); WatchReminders(context).set(mine); assertEquals("it is kept", mine, WatchReminders(context).of("me", id))
        val jobs = context.getSystemService(JobScheduler::class.java); WatchRemind.plan(context); assertEquals(1, jobs.allPendingJobs.count { it.id == 745 }); assertTrue("it outlives a restart", jobs.allPendingJobs.first { it.id == 745 }.isPersisted)
        all.remove("me", id); all.looked(mine, mine.copy(told = true)); assertNull("taken back meanwhile", all.of("me", id)); WatchRemind.plan(context); assertEquals(0, jobs.allPendingJobs.count { it.id == 745 })
    }
}
