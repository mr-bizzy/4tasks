package org.tasks.fourlink

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.mr_biz.fourlink.AuditLog
import uk.mr_biz.fourlink.CallerIdentity
import uk.mr_biz.fourlink.ErrorCode
import uk.mr_biz.fourlink.Family
import uk.mr_biz.fourlink.MemoryStorage
import uk.mr_biz.fourlink.Outcome
import uk.mr_biz.fourlink.Pairing
import uk.mr_biz.fourlink.PairingStore
import uk.mr_biz.fourlink.Plumbing
import uk.mr_biz.fourlink.ProviderCore
import uk.mr_biz.fourlink.ProviderGate
import uk.mr_biz.fourlink.Reply
import uk.mr_biz.fourlink.SignerLookup
import uk.mr_biz.fourlink.SkillPrompt
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** tasks.done: a press on a card's row (4Link 16b; order 2026-12-24). Exactly that task, and only the user's own press. */
class TasksDoneTest {
    private val clock = Clock.fixed(Instant.parse("2026-10-02T13:05:00Z"), ZoneId.of("Europe/London"))
    private val port = FakePort()
    private val door = TasksDoorLogic(port, clock, Locale.ENGLISH)

    private fun done(id: String) = runBlocking { door.perform("tasks.done", JSONObject().put("task", id)) }
    private fun summary(o: Outcome) = JSONObject((o as Outcome.Ok).json).getString("summary")

    @Test fun `the task the id names is completed, and no other`() {
        port.open(7, "Milk"); port.open(8, "Milk")
        assertEquals("Done: Milk.", summary(done(port.permanentId(8))))
        assertEquals(listOf(8L), port.completedIds)
    }

    @Test fun `unknown, deleted, a title or a row number completes nothing`() {
        port.open(7, "Pay rent"); port.open(8, "Gone")
        port.deleted += 8
        for (id in listOf("123", port.permanentId(8), "Pay rent", "7", "")) {
            assertEquals("There is no task with id $id.", (done(id) as Outcome.BadArguments).message)
        }
        assertTrue(port.completedIds.isEmpty())
    }

    @Test fun `a task already done is left alone, in the words of tasks complete`() {
        port.tasks += TaskInfo(7, "Water plants", null, false, null, completed = true, repeats = true)
        assertEquals("“Water plants” was already done.", summary(done(port.permanentId(7))))
        assertTrue(port.completedIds.isEmpty())
    }

    @Test fun `a repeating task moves to its next date and keeps its id`() {
        port.open(7, "Water plants", repeats = true)
        port.advanceOnComplete = 7
        assertEquals("Done: Water plants. It repeats, so the next one is Fri 9 Oct 15:00.", summary(done(port.permanentId(7))))
        assertFalse(runBlocking { port.taskByPermanentId(port.permanentId(7)) }!!.completed)
    }

    // ---- Who may ----

    private val signers = object : SignerLookup {
        private val apps = mapOf(1 to ("uk.mr_biz.fourkeys" to "aa".repeat(32)), 2 to ("com.example.other" to "bb".repeat(32)))
        override fun packagesOf(uid: Int) = listOfNotNull(apps[uid]?.first)
        override fun signerDigests(packageName: String) = apps.values.firstOrNull { it.first == packageName }?.let { listOf(it.second) }
    }
    private val pairings = PairingStore(MemoryStorage())
    private val core = ProviderCore(
        "4Tasks", { TasksCatalogue.OFFERED },
        ProviderGate(Family(listOf("aa".repeat(32))), pairings, signers, audit = AuditLog(MemoryStorage())),
    ) { f, a, _ -> runBlocking { door.perform(f.id, a) } }

    private fun grant(vararg ids: String) = pairings.put(Pairing("com.example.other", "bb".repeat(32), ids.toSet(), 0L))

    private fun press(uid: Int, origin: String?) =
        core.invoke(CallerIdentity.identify(uid, signers), "tasks.done", """{"task":"${port.permanentId(7)}"}""", "1", origin)

    @Test fun `our own app's user may, its model may not`() {
        port.open(7, "Milk")
        for (origin in listOf("model", null)) {
            val refused = press(1, origin) as Reply.Error
            assertEquals(ErrorCode.REFUSED, refused.code)
            assertEquals("not_for_model", refused.reason)
        }
        assertTrue(port.completedIds.isEmpty())
        assertTrue(press(1, "user") is Reply.Json)
        assertEquals(listOf(7L), port.completedIds)
    }

    @Test fun `another developer's app may not, whatever it was granted and whatever it says`() {
        port.open(7, "Milk")
        assertEquals(ErrorCode.NOT_PAIRED, (press(2, "user") as Reply.Error).code)
        grant("tasks.list", "tasks.complete")
        assertEquals(ErrorCode.NOT_GRANTED, (press(2, "user") as Reply.Error).code)
        grant("tasks.done")
        assertEquals("not_for_model", (press(2, "user") as Reply.Error).reason)
        assertTrue(port.completedIds.isEmpty())
    }

    @Test fun `no model and no pairing screen is ever shown it`() {
        assertNull(Plumbing.forModel(TasksCatalogue.OFFERED).find("tasks.done"))
        val sources = listOf(SkillPrompt.Source("uk.mr_biz.fourtasks", TasksCatalogue.OFFERED, family = true))
        assertFalse(SkillPrompt.instructions(sources, clock.instant().atZone(clock.zone)).contains("tasks.done"))
        assertTrue(SkillPrompt.parse("""{"function":"tasks.done","arguments":{"task":"1"}}""", sources) is SkillPrompt.Decision.None)
    }
}
