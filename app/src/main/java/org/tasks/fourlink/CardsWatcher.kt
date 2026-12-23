package org.tasks.fourlink

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import timber.log.Timber

/**
 * Says which cards, or the list of them, changed (spec 16b: when the CONTENT changed, not on a timer). Something in the database moving is
 * only the moment to look: [read] gives what is on offer now under its state keys ([CardStates.of]), and [touch] is called for the
 * keys whose card differs from the last look, and for no other. It looks at most once in [gapMs], so no key is touched
 * more often than that, and the last change is never lost. So a sync that changes nothing says nothing, and a task in one
 * list says nothing about another (PM, 2026-12-23: one shared key had a surface read sixteen cards for one change). A
 * card switched off is touched once more, so a surface showing it asks and is told there is no such card.
 */
class CardsWatcher<T : Any>(
    private val read: suspend () -> Map<String, T>,
    private val touch: (key: String) -> Unit,
    private val gapMs: Long = GAP_MS,
) {
    private var last: Map<String, T> = emptyMap()

    /** The cards to compare with, before any change; their keys. */
    suspend fun begin(): Set<String> {
        last = look()
        return last.keys
    }

    suspend fun watch(moments: Flow<*>) = moments.conflate().collect {
        val before = last
        last = look()
        (before.keys + last.keys).filter { before[it] != last[it] }.forEach(touch)
        delay(gapMs)
    }

    /** What is on offer, or what was when it cannot be read: a failure is no change. */
    private suspend fun look(): Map<String, T> = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w(e, "The cards could not be read")
        last
    }

    companion object {
        const val GAP_MS = 1_000L
    }
}
