package org.tasks.fourlink

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.mr_biz.fourlink.Caller
import uk.mr_biz.fourlink.Cards
import uk.mr_biz.fourlink.Outcome
import uk.mr_biz.fourlink.State
import uk.mr_biz.fourlink.StateProvider
import uk.mr_biz.fourlink.StateStore
import uk.mr_biz.fourlink.Subscriptions
import uk.mr_biz.fourlink.TextStorage
import java.time.LocalDate

/** The list of cards has a key of its own (4Link 16a, library 1.3; order 2026-12-23): which cards there are, never what they hold. */
@OptIn(ExperimentalCoroutinesApi::class)
class CardStatesTest {
    private val list = "4tasks.cards"
    private var day = LocalDate.of(2026, 12, 23)

    private fun entry(id: String, title: String) = Cards.Entry(id, title, TaskCard.stateKey(id))
    private fun card(status: String) = Cards.Card(title = "t", status = status)
    private val a = entry("list:a", "A") to card("1 task")
    private val b = entry("list:b", "B") to card("2 tasks")
    private val keyA = a.first.state!!
    private val keyB = b.first.state!!

    private var cards: List<Pair<Cards.Entry, Cards.Card?>> = listOf(a, b)
    private val touches = mutableListOf<String>()
    private val moments = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** The keys touched by going from the cards as they are to [next]. */
    private fun TestScope.touchedBy(next: List<Pair<Cards.Entry, Cards.Card?>>): Set<String> {
        touches.clear()
        cards = next
        moments.tryEmit(Unit); runCurrent(); advanceTimeBy(1_001)
        assertEquals("each once", touches.size, touches.toSet().size)
        return touches.toSet()
    }

    private fun watching(test: suspend TestScope.() -> Unit) = runTest {
        val w = CardsWatcher(read = { CardStates.of(cards, day) }, touch = { touches += it })
        w.begin()
        backgroundScope.launch { w.watch(moments) }
        runCurrent()
        test()
    }

    @Test fun `switched on and off`() = watching {
        assertEquals(setOf(list, keyB), touchedBy(listOf(a)))
        assertEquals(setOf(list, keyB), touchedBy(listOf(a, b)))
        assertEquals(setOf(list, keyA, keyB), touchedBy(emptyList()))
        assertEquals("the first one, with a page already open", setOf(list, keyA), touchedBy(listOf(a)))
    }

    @Test fun `renamed or deleted`() = watching {
        assertEquals(setOf(list, keyA), touchedBy(listOf(entry("list:a", "New") to a.second, b)))
        assertEquals(setOf(list, keyA), touchedBy(listOf(b)))
    }

    @Test fun `a new order moves the list's key and no card's`() = watching {
        assertEquals(setOf(list), touchedBy(listOf(b, a)))
    }

    @Test fun `a card's content, and midnight, never move the list's key`() = watching {
        assertEquals(setOf(keyA), touchedBy(listOf(a.first to card("9 tasks"), b)))
        day = day.plusDays(1)
        assertEquals(setOf(keyA, keyB), touchedBy(cards))
        assertEquals(emptySet<String>(), touchedBy(cards))
    }

    @Test fun `declared at the start with no card on, so a page can wait for the first`() = runTest {
        val store = StateStore("4tasks", processStartMs = 1_000)
        val states = CardStates(store)
        assertEquals(setOf(list), store.keys())
        cards = emptyList()
        val watcher = CardsWatcher(read = { CardStates.of(cards, day) }, touch = states::touch)
        assertEquals(setOf(list), watcher.begin())

        val memory = object : TextStorage {
            var text: String? = null
            override fun read() = text
            override fun write(text: String) { this.text = text }
        }
        val arguments = CardSwitches.onlyKeysOn(JSONObject().put("keys", State.keysToText(listOf(list))), emptySet())
        val answer = StateProvider(store, Subscriptions(memory)).subscribe(arguments, Caller(1, "uk.mr_biz.fourkeys", "ab")) as Outcome.Ok
        assertEquals(listOf(list), State.parseKeys(JSONObject(answer.json).getString("keys")))

        backgroundScope.launch { watcher.watch(moments) }
        runCurrent()
        val before = store.get(listOf(list)).getValue(list).seq
        cards = listOf(a); moments.tryEmit(Unit); runCurrent()
        assertTrue(store.get(listOf(list)).getValue(list).seq > before)
        assertEquals(setOf(list, keyA), store.keys())
    }

    @Test fun `the reply names the list's key with no card and with two`() {
        for (entries in listOf(emptyList(), listOf(a.first, b.first))) {
            val json = (Cards.handleList(entries, CardStates.LIST) as Outcome.Ok).json
            val drops = mutableListOf<String>()
            assertEquals(Cards.Listing(entries, list), Cards.parseListing(json, drops::add))
            assertTrue(drops.toString(), drops.isEmpty())
            assertEquals(setOf("cards", "state"), JSONObject(json).keys().asSequence().toSet())
        }
    }
}
