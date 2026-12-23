package org.tasks.fourlink

import uk.mr_biz.fourlink.Cards
import uk.mr_biz.fourlink.State
import uk.mr_biz.fourlink.StateStore
import java.time.LocalDate

/**
 * The cards' state keys in the process's [store]: one for each card, for its content, and [LIST] for which cards there
 * are (spec 16a). [LIST] is declared at once, card or no card, so that a page open before the first one is switched on
 * has something to wait for.
 */
class CardStates(private val store: StateStore) {
    init { declare(listOf(LIST)) }

    /** Declaring a key again is no change. */
    fun declare(keys: Collection<String>) = keys.forEach { store.set(it, State.Token.IDLE) }

    fun touch(key: String) = store.touch(key)

    /** One card as offered now; [day] is in it because Today and Overdue move at midnight (one ping each then). */
    private data class Offered(val day: LocalDate, val entry: Cards.Entry, val card: Cards.Card?)

    companion object {
        const val LIST = "${TaskCard.NAMESPACE}.cards"

        /**
         * What each key stands for now, to compare with the last look: a card's key for that card, and [LIST] for the
         * cards' ids, titles and order, so a task moves only its own card's key.
         */
        fun of(offered: List<Pair<Cards.Entry, Cards.Card?>>, day: LocalDate): Map<String, Any> =
            mapOf<String, Any>(LIST to offered.map { it.first }) +
                offered.associate { (entry, card) -> entry.state!! to Offered(day, entry, card) }
    }
}
