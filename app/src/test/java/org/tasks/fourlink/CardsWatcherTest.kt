package org.tasks.fourlink

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pings: for the cards that changed and no other, each at most once a second, and never otherwise. */
@OptIn(ExperimentalCoroutinesApi::class)
class CardsWatcherTest {
    private var cards = mapOf("A" to "a", "B" to "b")
    private var broken = false
    private val touches = mutableListOf<Pair<String, Long>>()
    private val moments = MutableSharedFlow<Unit>(extraBufferCapacity = 64)

    private fun TestScope.watcher() =
        CardsWatcher(read = { if (broken) error("no database") else cards }, touch = { touches += it to currentTime })

    private fun TestScope.look() { moments.tryEmit(Unit); runCurrent() }

    private fun watching(test: suspend TestScope.() -> Unit) = runTest {
        val w = watcher()
        assertEquals(cards.keys, w.begin())
        backgroundScope.launch { w.watch(moments) }
        runCurrent()
        test()
    }

    @Test fun `a change in list A touches A's key and not B's`() = watching {
        cards = cards + ("A" to "a2"); look(); advanceTimeBy(1_001)
        assertEquals(listOf("A"), touches.map { it.first })
        cards = cards + ("B" to "b2"); look(); advanceTimeBy(1_001)
        assertEquals(listOf("A", "B"), touches.map { it.first })
    }

    @Test fun `a look that finds nothing new says nothing`() = watching {
        repeat(5) { look(); advanceTimeBy(1_001) }
        assertTrue(touches.isEmpty())
    }

    @Test fun `a burst is at most one ping a second for each key, and the last change is never lost`() = watching {
        for (i in 1..25) { cards = mapOf("A" to "a$i", "B" to if (i > 12) "late" else "b"); look(); advanceTimeBy(100) }
        advanceTimeBy(5_000)
        assertEquals(listOf(0L, 1_000L, 2_000L, 3_000L), touches.filter { it.first == "A" }.map { it.second })
        assertEquals(listOf(2_000L), touches.filter { it.first == "B" }.map { it.second })
    }

    @Test fun `a card switched on or off is said once, for its own key, and then silence`() = watching {
        cards = mapOf("A" to "a"); look(); advanceTimeBy(1_001)
        assertEquals(listOf("B"), touches.map { it.first })
        cards = emptyMap(); look(); advanceTimeBy(1_001)
        assertEquals(listOf("B", "A"), touches.map { it.first })
        repeat(5) { look(); advanceTimeBy(1_001) }
        assertEquals(2, touches.size)
        cards = mapOf("C" to "c"); look()
        assertEquals("C", touches.last().first)
    }

    @Test fun `with no card from the start nothing is ever said`() = runTest {
        cards = emptyMap()
        val w = watcher()
        assertTrue(w.begin().isEmpty())
        backgroundScope.launch { w.watch(moments) }
        runCurrent()
        repeat(5) { look(); advanceTimeBy(1_001) }
        assertTrue(touches.isEmpty())
    }

    @Test fun `a read that fails is no change, and the next one works`() = watching {
        broken = true; look(); advanceTimeBy(1_001)
        assertTrue(touches.isEmpty())
        broken = false; cards = cards + ("B" to "b2"); look()
        assertEquals(listOf("B"), touches.map { it.first })
    }
}
