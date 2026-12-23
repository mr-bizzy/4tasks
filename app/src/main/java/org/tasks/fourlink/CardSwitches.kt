package org.tasks.fourlink

import org.json.JSONObject
import uk.mr_biz.fourlink.Cards
import uk.mr_biz.fourlink.State

/** Which lists are offered as cards: a set of [TaskCard.idOf] ids, empty until the user switches one on. */
object CardSwitches {
    /** The preference that holds the set; it goes into the backup file with the others. */
    const val KEY = "fourlink_cards"

    const val MAX = Cards.MAX_CARDS
    const val FULL = "At most $MAX lists can be cards. Switch another one off first."

    /**
     * [on] with [id] switched, or null when that would be the seventeenth. [known] are the ids there are now: one whose
     * list is gone is dropped, so it never takes a place the user cannot see.
     */
    fun switch(on: Set<String>, known: Collection<String>, id: String, turnOn: Boolean): Set<String>? {
        val kept = on.filterTo(linkedSetOf()) { it in known }
        if (!turnOn) return kept - id
        if (id !in kept && kept.size >= MAX) return null
        return kept + id
    }

    /**
     * A state call's [arguments] with only the list's key and those of cards that are on: the library's store cannot forget a key while the
     * app runs, and a card switched off must have none.
     */
    fun onlyKeysOn(arguments: JSONObject, on: Set<String>): JSONObject {
        val keys = on.map(TaskCard::stateKey) + CardStates.LIST
        val asked = arguments.opt(State.KEY_KEYS)
        val wanted = when {
            asked == null || asked == JSONObject.NULL -> keys
            // Not a list of keys: the library says so.
            else -> State.parseKeys(asked as? String)?.let { if (it.isEmpty()) it else it.filter(keys::contains).ifEmpty { return unknown(arguments) } }
                ?: return arguments
        }
        return JSONObject(arguments.toString()).put(State.KEY_KEYS, State.keysToText(wanted))
    }

    /** Asked for none that is on. Not an empty list, which would end the caller's subscription. */
    private fun unknown(arguments: JSONObject) =
        JSONObject(arguments.toString()).put(State.KEY_KEYS, State.keysToText(listOf("${TaskCard.NAMESPACE}.none")))

    private const val BY_NAME = "filter_name:"

    /**
     * The switches as a backup carries them. A saved filter's id is this database's own row number and is not in the
     * file, so another phone gives it a new one: the file names the filter, or a restore could offer the wrong one.
     */
    fun forBackup(on: Set<String>, filterNames: Map<Long, String>): Set<String> = on.mapNotNullTo(linkedSetOf()) { id ->
        if (!id.startsWith(TaskCard.CUSTOM)) id
        else id.removePrefix(TaskCard.CUSTOM).toLongOrNull()?.let(filterNames::get)?.let { BY_NAME + it }
    }

    /** [saved] from a backup, with each saved filter's name turned into its id here. A filter there is no more is left out. */
    fun fromBackup(saved: Set<String>, filterIds: Map<String, Long>): Set<String> = saved.mapNotNullTo(linkedSetOf()) { id ->
        when {
            id.startsWith(BY_NAME) -> filterIds[id.removePrefix(BY_NAME)]?.let { "${TaskCard.CUSTOM}$it" }
            id.startsWith(TaskCard.CUSTOM) -> null
            else -> id
        }
    }
}
