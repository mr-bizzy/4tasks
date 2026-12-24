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
import uk.mr_biz.fourlink.android.FourLinkState
import java.time.Instant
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
    private val state by lazy { FourLinkState.of(context, TaskCard.NAMESPACE) }

    private val states by lazy { CardStates(state.store) }

    private val switched = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val watcher = CardsWatcher(read = ::offered, touch = { states.touch(it) })

    /** From process start: the database says when to look, and the app's own refresh says when time has moved a task (a due time, midnight). */
    fun start() {
        scope.launch(Dispatchers.IO) {
            // The list's own key first, before the database is even open: a subscribe can be the call that started the app.
            states
            states.declare(watcher.begin())
            watcher.watch(
                merge(database.invalidationTracker.createFlow(*TABLES, emitInitialState = true), refreshes.refreshes, switched),
            )
        }
    }

    // ---- The switches ----

    val on: Set<String> get() = preferences.getStringSet(CardSwitches.KEY)

    /** Every list and filter, under its heading, as the widget's picker has them. */
    suspend fun pickerItems(): List<FilterListItem> {
        val items = filterProvider.cardPickerItems()
        // The picker shows these three only while they hold something. One that is a card stays, and says "No tasks"; and
        // always in the same place, or snoozing a task could look like a new order of the cards.
        val passing = listOf(SnoozedFilter.create(), TimerFilter.create(), NotificationsFilter.create())
        val (there, rest) = items.partition { it in passing }
        val shown = passing.filter { it in there || TaskCard.idOf(it) in on }
        val at = rest.indexOfLast { it is Filter && TaskCard.idOf(it)?.startsWith("builtin:") == true } + 1
        return rest.take(at) + shown + rest.drop(at)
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
            states.declare(entries.mapNotNull { it.state })
            Cards.handleList(entries, CardStates.LIST) { Timber.w("cards.list: $it") }
        }
        Cards.GET -> {
            val filter = filters().firstOrNull { TaskCard.idOf(it) == arguments.optString(Cards.KEY_ID) }
            val card = filter?.let { card(it) }
            Cards.handleGet(arguments, { card }) { Timber.w("cards.get: $it") }
        }
        else -> states.let { state.provider }.perform(function, CardSwitches.onlyKeysOn(arguments, on), caller)
    }

    private suspend fun filters(): List<Filter> {
        val on = on
        if (on.isEmpty()) return emptyList()
        return pickerItems().filterIsInstance<Filter>().filter { TaskCard.idOf(it) in on }.take(Cards.MAX_CARDS)
    }

    private fun entry(filter: Filter) = Cards.Entry(TaskCard.idOf(filter)!!, TaskCard.name(filter.title), TaskCard.stateKey(TaskCard.idOf(filter)!!))

    private suspend fun offered(): Map<String, Any> {
        val today = now().toLocalDate()
        return CardStates.of(
            filters().map { filter ->
                // One filter that cannot be read must not silence the rest.
                entry(filter) to runCatching { card(filter) }.onFailure { Timber.w(it, "A card could not be read") }.getOrNull()
            },
            today,
        )
    }

    private suspend fun card(filter: Filter): Cards.Card {
        val sort = if (preferences.isPerListSortEnabled) FilterPreferences(preferences, tasksPreferences, filter.key()) else preferences
        val query = OpenTasksQueryPreferences(sort)
        subtasksHelper.applySubtasksToWidgetFilter(filter, query)
        val now = now()
        val nowMillis = now.toInstant().toEpochMilli()
        val openSubtasks = taskDao.openSubtasks().associate { it.task to it.count }
        return TaskCard.build(
            title = filter.title,
            // Some filters are their own query, which the preferences do not reach, so the rule is said again here.
            items = taskDao.fetchTasks(TaskListQuery.getQuery(query, filter))
                .map { it.task }
                .filter { !it.isCompleted && !it.isDeleted && it.hideUntil <= nowMillis }
                // A row that is itself a subtask says its own too: pressing it does the same (PM, 2026-12-25).
                .map { TaskCard.Item(it.title, it.dueDate, it.remoteId, openSubtasks[it.id] ?: 0) },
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
    }
}
