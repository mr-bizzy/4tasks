package org.tasks.fourlink

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.mr_biz.fourlink.State

/** The switches: sixteen at most, gone lists forgotten, and saved filters carried by name in a backup. */
class CardSwitchesTest {
    private val known = (1..20).map { "list:$it" }

    @Test fun `the seventeenth is refused, and one off makes room`() {
        var on = emptySet<String>()
        for (id in known.take(16)) on = CardSwitches.switch(on, known, id, true)!!
        assertEquals(16, on.size)
        assertNull(CardSwitches.switch(on, known, "list:17", true))
        assertEquals("one already on is no seventeenth", on, CardSwitches.switch(on, known, "list:3", true))
        val room = CardSwitches.switch(on, known, "list:1", false)!!
        assertEquals(16, CardSwitches.switch(room, known, "list:17", true)!!.size)
    }

    @Test fun `a list that is gone takes no place`() {
        val on = (1..15).map { "list:$it" }.toSet() + "list:deleted"
        assertEquals((1..16).map { "list:$it" }.toSet(), CardSwitches.switch(on, known, "list:16", true))
    }

    @Test fun `a restore finds a saved filter by its name, never by the old phone's number`() {
        val saved = CardSwitches.forBackup(setOf("list:a", "filter:5", "filter:6", "builtin:today"), mapOf(5L to "Has: due", 9L to "Other"))
        assertEquals(setOf("list:a", "filter_name:Has: due", "builtin:today"), saved)
        assertEquals(setOf("list:a", "filter:12", "builtin:today"), CardSwitches.fromBackup(saved, mapOf("Other" to 5L, "Has: due" to 12L)))
        assertEquals(setOf("list:a", "builtin:today"), CardSwitches.fromBackup(saved, emptyMap()))
        assertTrue(CardSwitches.fromBackup(setOf("filter:5"), mapOf("Other" to 5L)).isEmpty())
    }

    private val keyA = TaskCard.stateKey("list:a")
    private val keyB = TaskCard.stateKey("list:b")

    private fun asked(keys: String?): List<String>? =
        State.parseKeys(CardSwitches.onlyKeysOn(JSONObject().also { o -> keys?.let { o.put("keys", it) } }, setOf("list:a")).getString("keys"))

    @Test fun `a card that is off has no state key`() {
        assertEquals(listOf(keyA, CardStates.LIST), asked(null))
        assertEquals(listOf(CardStates.LIST), asked(State.keysToText(listOf(CardStates.LIST, keyB))))
        assertEquals(listOf(keyA), asked(State.keysToText(listOf(keyB, keyA))))
        assertEquals("never read as an end to the subscription", listOf("4tasks.none"), asked(State.keysToText(listOf(keyB))))
        assertEquals("the caller's own end stays one", emptyList<String>(), asked("[]"))
        assertNull(asked("nonsense"))
    }
}
