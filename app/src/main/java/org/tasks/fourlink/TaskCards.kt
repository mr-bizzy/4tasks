package org.tasks.fourlink

import android.content.Context
import com.todoroo.astrid.subtasks.SubtasksHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.tasks.broadcast.ComposeRefreshBroadcaster
import org.tasks.data.TaskListQuery
import org.tasks.data.dao.TaskDao
import org.tasks.data.db.Database
import org.tasks.extensions.Context.is24HourFormat
import org.tasks.filters.Filter
import org.tasks.filters.FilterListItem
import org.tasks.filters.FilterProvider
import org.tasks.filters.NotificationsFilter
import org.tasks.filters.SnoozedFilter
import org.tasks.filters.TimerFilter
import org.tasks.filters.key
import org.tasks.injection.ApplicationScope
import org.tasks.preferences.FilterPreferences
import org.tasks.preferences.OpenTasksQueryPreferences
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import timber.log.Timber
import uk.mr_biz.fourlink.Caller
import uk.mr_biz.fourlink.Cards
import uk.mr_biz.fourlink.FunctionSpec
import uk.mr_biz.fourlink.Outcome
import uk.mr_biz.fourlink.State
import uk.mr_biz.fourlink.android.FourLinkState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The lists the user switched on as 4Link cards (spec section 16; owner, 2026-12-23): what `cards.list` and `cards.get`
 * answer, and the ping when one of them changed. Family callers only, which is the library's gate, not this class's.
 */
@Singleton
class TaskCards @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
    private val preferences: Preferences,
    private val tasksPreferences: TasksPreferences,
    private val filterProvider: FilterProvider,
    private val taskDao: TaskDao,
    private val subtasksHelper: SubtasksHelper,
    private val database: Database,
    private val refreshes: ComposeRefreshBroadcaster,
) {
    /** One card as offered now; [day] is in it because Today and Overdue move at midnight (one ping each then). */
    private data class Offered(val day: LocalDate, val entry: Cards.Entry, val card: Cards.Card?)

    /** Made only once a card is on: until then there is no state, and nothing is ever sent. */
    private val state: FourLinkState by lazy { FourLinkState.of(context, TaskCard.NAMESPACE) }

    /** Each card has its own key (PM, 2026-12-23). Declaring one again is no change. */
    private fun declare(keys: Collection<String>) = keys.forEach { state.store.set(it, State.Token.IDLE) }

    private val switched = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val watcher = CardsWatcher(read = ::offered, touch = { state.store.touch(it) })

    /** From process start: the database says when to look, and the app's own refresh says when time has moved a task (a due time, midnight). */
    fun start() {
        scope.launch(Dispatchers.IO) {
            declare(watcher.begin())
            watcher.watch(
                merge(database.invalidationTracker.createFlow(*TABLES, emitInitialState = true), refreshes.refreshes, switched),
            )
        }
    }

    // ---- The switches ----

    val on: Set<String> get() = switchedOn(preferences)

    /** Every list and filter, under its heading, as the widget's picker has them. */
    suspend fun pickerItems(): List<FilterListItem> {
        val items = filterProvider.cardPickerItems()
        // The picker shows these three only while they hold something. One that is a card stays, and says "No tasks".
        val gone = listOf(SnoozedFilter.create(), TimerFilter.create(), NotificationsFilter.create())
            .filter { TaskCard.idOf(it) in on && it !in items }
        if (gone.isEmpty()) return items
        val at = items.indexOfLast { it is Filter && TaskCard.idOf(it)?.startsWith("builtin:") == true } + 1
        return items.take(at) + gone + items.drop(at)
    }

    /** False, and nothing changed, when that would be the seventeenth. */
    fun switch(known: Collection<String>, id: String, turnOn: Boolean): Boolean {
        val next = CardSwitches.switch(on, known, id, turnOn) ?: return false
        preferences.setStringSet(CardSwitches.KEY, next)
        switched.tryEmit(Unit)
        return true
    }

    // ---- 4Link ----

    /** Answers the cards' functions and their state's, or null for any other. */
    suspend fun perform(function: FunctionSpec, arguments: JSONObject, caller: Caller): Outcome? = when (function.id) {
        Cards.LIST -> {
            val entries = filters().map(::entry)
            // A surface subscribes to the keys it was just given, so they are there before the next look.
            declare(entries.mapNotNull { it.state })
            Cards.handleList(entries) { Timber.w("cards.list: $it") }
        }
        Cards.GET -> {
            val filter = filters().firstOrNull { TaskCard.idOf(it) == arguments.optString(Cards.KEY_ID) }
            val card = filter?.let { card(it) }
            Cards.handleGet(arguments, { card }) { Timber.w("cards.get: $it") }
        }
        else -> state.provider.perform(function, CardSwitches.onlyKeysOn(arguments, on), caller)
    }

    private suspend fun filters(): List<Filter> {
        val on = on
        if (on.isEmpty()) return emptyList()
        return pickerItems().filterIsInstance<Filter>().filter { TaskCard.idOf(it) in on }.take(Cards.MAX_CARDS)
    }

    private fun entry(filter: Filter) = Cards.Entry(TaskCard.idOf(filter)!!, TaskCard.name(filter.title), TaskCard.stateKey(TaskCard.idOf(filter)!!))

    private suspend fun offered(): Map<String, Offered> {
        val today = now().toLocalDate()
        return filters().associate { filter ->
            val entry = entry(filter)
            // One filter that cannot be read must not silence the rest.
            val card = runCatching { card(filter) }.onFailure { Timber.w(it, "A card could not be read") }.getOrNull()
            entry.state!! to Offered(today, entry, card)
        }
    }

    private suspend fun card(filter: Filter): Cards.Card {
        val sort = if (preferences.isPerListSortEnabled) FilterPreferences(preferences, tasksPreferences, filter.key()) else preferences
        val query = OpenTasksQueryPreferences(sort)
        subtasksHelper.applySubtasksToWidgetFilter(filter, query)
        val now = now()
        val nowMillis = now.toInstant().toEpochMilli()
        return TaskCard.build(
            title = filter.title,
            // Some filters are their own query, which the preferences do not reach, so the rule is said again here.
            items = taskDao.fetchTasks(TaskListQuery.getQuery(query, filter))
                .map { it.task }
                .filter { !it.isCompleted && !it.isDeleted && it.hideUntil <= nowMillis }
                .map { TaskCard.Item(it.title, it.dueDate) },
            now = now,
            is24Hour = context.is24HourFormat,
            locale = Locale.getDefault(),
        )
    }

    private fun now(): ZonedDateTime = Instant.ofEpochMilli(currentTimeMillis()).atZone(ZoneId.systemDefault())

    companion object {
        /** Everything a card's title, tasks or place in the list can come from. */
        private val TABLES = arrayOf(
            "tasks", "caldav_tasks", "caldav_lists", "caldav_accounts", "tags", "tagdata", "filters", "places", "geofences", "alarms", "notification",
        )

        /** Read without the rest of the app, which a call can arrive before (the catalogue is asked first). */
        fun switchedOn(preferences: Preferences): Set<String> = preferences.getStringSet(CardSwitches.KEY)
    }
}
