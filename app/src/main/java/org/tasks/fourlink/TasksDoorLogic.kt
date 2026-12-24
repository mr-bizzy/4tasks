package org.tasks.fourlink

import org.json.JSONObject
import uk.mr_biz.fourlink.Outcome
import uk.mr_biz.fourlink.Suggestion
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** A list of tasks, as the door needs to know it. */
data class ListInfo(val id: Long, val title: String, val readOnly: Boolean, val googleTasks: Boolean = false)

data class TaskInfo(
    val id: Long,
    val title: String,
    val dueMillis: Long?,
    val dueAllDay: Boolean,
    val listTitle: String?,
    val completed: Boolean,
    val repeats: Boolean,
    val listId: Long? = null,
)

data class NewTask(val title: String, val notes: String?, val due: Moment?, val listId: Long?)

data class TaskFilter(
    val listId: Long?,
    val dueFromMillis: Long?,
    val dueToMillis: Long?,
    val includeCompleted: Boolean,
    val limit: Int,
)

data class TaskPage(val total: Int, val tasks: List<TaskInfo>)

/** [task] is the task as it is after completing; [advanced] when a repeating task moved to its next date instead. */
data class CompletionInfo(val task: TaskInfo?, val advanced: Boolean)

/**
 * Everything the door needs from Tasks.org, in terms that need no Android and no
 * database, so the rules below can be tested on the workstation. [EnginePort]
 * is the real one; it calls Tasks.org's own data layer, so alarms and
 * notifications behave exactly as if the user had made the task in the app.
 *
 * Implementations throw [IllegalArgumentException] for a bad request,
 * [UnsupportedOperationException] for a read-only list, anything else for a failure.
 */
interface TasksPort {
    suspend fun lists(): List<ListInfo>
    suspend fun createTask(task: NewTask): TaskInfo
    suspend fun addReminder(taskId: Long, triggerAtMillis: Long)
    suspend fun listTasks(filter: TaskFilter): TaskPage
    suspend fun task(id: Long): TaskInfo?
    /** The task whose permanent id (not its number here) is exactly [id], or null when there is none or it was deleted. */
    suspend fun taskByPermanentId(id: String): TaskInfo?
    suspend fun openTasksMatching(text: String): List<TaskInfo>
    /** Every open task, for matching a title by sound and for naming the nearest ones. */
    suspend fun openTasks(): List<TaskInfo>
    suspend fun complete(id: Long): CompletionInfo
    fun exactAlarmsAllowed(): Boolean
    /** Makes a list in the local account on this phone (creating that account if there is none). */
    suspend fun createLocalList(title: String): ListInfo
    /** Marks the task as a dictation 4Dictate handed over (tasks.add note=true); see [DictatedNotes]. */
    suspend fun markDictatedNote(taskId: Long)
}

/**
 * What each 4Link function does (the rules of docs/PHASE0-PLAN.md section 4).
 * Everything is checked before anything is written. The sentences returned are
 * read by the user on 4Dictate's card, and by the model.
 */
class TasksDoorLogic(
    private val port: TasksPort,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val locale: Locale = Locale.getDefault(),
    /**
     * Whether this caller may be told task titles in an error or a suggestion: our own apps, or a
     * paired app that was granted tasks.list. Anyone else could otherwise read titles by guessing
     * words at tasks.complete, which they were never allowed to read.
     */
    private val mayNameTasks: Boolean = true,
) {
    private val zone get() = clock.zone

    suspend fun perform(functionId: String, args: JSONObject): Outcome = try {
        when (functionId) {
            TasksCatalogue.ADD -> add(args)
            TasksCatalogue.LIST -> list(args)
            TasksCatalogue.COMPLETE -> complete(args)
            TasksCatalogue.LISTS -> lists()
            TasksCatalogue.DONE -> done(args)
            else -> Outcome.Failed("4Tasks has no code for “$functionId”.")
        }
    } catch (e: BadArgument) {
        Outcome.BadArguments(e.message.orEmpty(), e.suggestion)
    } catch (e: IllegalArgumentException) {
        Outcome.BadArguments(e.message ?: "An argument was not accepted.")
    } catch (e: UnsupportedOperationException) {
        Outcome.Refused(e.message ?: "That list cannot be changed.")
    }

    private fun now(): LocalDateTime = LocalDateTime.now(clock)

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

    private fun fmtDue(t: TaskInfo): String? = t.dueMillis?.let { ms ->
        val at = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
        DoorDates.describe(if (t.dueAllDay) Moment.Day(at.toLocalDate()) else Moment.DayTime(at), now().toLocalDate(), locale)
    }

    // ---- tasks.add -------------------------------------------------------

    private suspend fun add(a: JSONObject): Outcome {
        val title = a.text("title") ?: throw BadArgument("title is empty. Say what the task is.")
        val notes = a.text("notes")
        val due = a.text("due")?.let { DoorDates.parse("due", it) }
        val reminder = a.text("reminder")?.let { DoorDates.parse("reminder", it) }
        if (reminder != null && reminder !is Moment.DayTime) {
            throw BadArgument("reminder needs a time as well as a day, like 2026-10-03T15:00.")
        }
        val allowPast = a.optBoolean("allow_past", false)
        if (reminder is Moment.DayTime && !allowPast && reminder.at.isBefore(now())) {
            throw BadArgument(
                "The reminder time ${DoorDates.describe(reminder, now().toLocalDate(), locale)} has already passed " +
                    "(it is now ${DoorDates.describe(Moment.DayTime(now()), now().toLocalDate(), locale)}). Send a later time.",
            )
        }
        // note=true: 4Dictate handing over a dictation made while the phone was locked. It always goes to the Notes list (found as
        // any other list name is), which is made on this phone when there is none, and the task is marked as a 4Dictate note.
        val note = a.optBoolean(TasksCatalogue.NOTE, false)
        val listName = if (note) NOTES_LIST else a.text("list")
        var list = listName?.let { resolveList(port.lists(), it, forWriting = true, TasksCatalogue.ADD, a, notesMayFallBack = true) }
        val madeNotesList = note && list == null
        if (madeNotesList) list = port.createLocalList(NOTES_LIST)
        // A request for the Notes list with no such list is the one case where a missing list is not an error: it goes to the default list, and the summary says so.
        val fellBackFromNotes = !note && listName != null && list == null

        val created = port.createTask(NewTask(title, notes, due, list?.id))
        if (note) port.markDictatedNote(created.id)
        var reminderNote = ""
        if (reminder is Moment.DayTime) {
            try {
                port.addReminder(created.id, reminder.startMillis(zone))
            } catch (e: Exception) {
                return Outcome.Failed(
                    "“$title” was added, but its reminder could not be set (${e.message ?: "unknown reason"}). " +
                        "Set the reminder in 4Tasks.",
                )
            }
            reminderNote = if (!port.exactAlarmsAllowed()) {
                " This phone is not allowing exact alarms for 4Tasks, so the reminder may come late."
            } else ""
        }

        // Google Tasks cannot hold a reminder or a time of day (its API carries a due DATE only), so say what stays on the phone.
        val onGoogle = port.lists().firstOrNull { it.id == (created.listId ?: list?.id) }?.googleTasks == true
        val googleNote = when {
            !onGoogle -> ""
            reminder != null -> " Google Tasks cannot keep reminders, so this reminder stays on this phone and is not synced."
            due is Moment.DayTime -> " Google Tasks keeps only the date of a due time, so the time of day stays on this phone."
            else -> ""
        }

        val today = now().toLocalDate()
        val parts = buildList {
            due?.let { add(DoorDates.describe(it, today, locale)) }
            if (reminder != null) {
                add(if (due == reminder) "reminder set" else "reminder set for ${DoorDates.describe(reminder, today, locale)}")
            }
        }
        val where = list?.title ?: created.listTitle
        val notesNote = when {
            fellBackFromNotes -> " There is no Notes list, so it went to ${where?.let { "$it, " }.orEmpty()}the default list."
            madeNotesList -> " There was no Notes list, so 4Tasks made one on this phone."
            else -> ""
        }
        // 4Dictate shows this line when it acts without asking, so it must say WHICH list the task went to.
        val summary = (if (where != null) "Added to $where: " else "Added: ") + created.title +
            (if (parts.isEmpty()) "" else " — " + parts.joinToString(", ")) +
            "." + notesNote + reminderNote + googleNote
        return Outcome.Ok(JSONObject().put("id", created.id).put("summary", summary).toString())
    }

    // ---- tasks.list ------------------------------------------------------

    private suspend fun list(a: JSONObject): Outcome {
        val listName = a.text("list")
        val list = listName?.let { resolveList(port.lists(), it, forWriting = false, TasksCatalogue.LIST, a) }
        val from = a.text("due_from")?.let { DoorDates.parse("due_from", it) }?.startMillis(zone)
        val to = a.text("due_to")?.let { DoorDates.parse("due_to", it) }?.let {
            if (it is Moment.Day) DoorDates.endOfDayMillis(it.date, zone) else it.startMillis(zone)
        }
        if (from != null && to != null && from > to) throw BadArgument("due_from is after due_to.")
        val page = port.listTasks(TaskFilter(list?.id, from, to, a.optBoolean("include_completed", false), MAX_LISTED))
        val lines = page.tasks.joinToString("\n") { t ->
            buildString {
                append('#').append(t.id).append(' ')
                if (t.completed) append("(done) ")
                append(t.title)
                fmtDue(t)?.let { append(" — due ").append(it) }
                t.listTitle?.let { append(" [").append(it).append(']') }
            }
        }
        return Outcome.Ok(
            JSONObject().put("count", page.total).put("tasks", lines.ifEmpty { "No tasks." }).toString(),
        )
    }

    // ---- tasks.complete --------------------------------------------------

    private suspend fun complete(a: JSONObject): Outcome {
        val id = if (a.has("id") && !a.isNull("id")) a.optLong("id", -1L).takeIf { it > 0 } else null
        val title = a.text("title")
        if (id == null && title == null) throw BadArgument("Send the task's id or part of its title.")

        val target: TaskInfo = if (id != null) {
            port.task(id) ?: throw BadArgument("There is no task with id $id.")
        } else {
            pickByTitle(title!!)
        }
        return complete(target)
    }

    /** A press on a card's row: exactly that task, never by its title. */
    private suspend fun done(a: JSONObject): Outcome {
        val id = a.getString(TasksCatalogue.DONE_TASK)
        return complete(port.taskByPermanentId(id) ?: throw BadArgument("There is no task with id $id."))
    }

    private suspend fun complete(target: TaskInfo): Outcome {
        if (target.completed) return Outcome.Ok(JSONObject().put("summary", "“${target.title}” was already done.").toString())

        val done = port.complete(target.id)
        val summary = if (done.advanced) {
            val next = done.task?.let { fmtDue(it) }
            "Done: ${target.title}. It repeats" + (next?.let { ", so the next one is $it." } ?: ".")
        } else {
            "Done: ${target.title}."
        }
        return Outcome.Ok(JSONObject().put("summary", summary).toString())
    }

    /**
     * Exactly one open task, found by its words. A whole-title match wins over a part-title match.
     * If no title contains the words, tasks that SOUND like them are looked for, but never completed:
     * a single one is offered as a suggestion for the user to confirm (spec 11a), several are named.
     */
    private suspend fun pickByTitle(wanted: String): TaskInfo {
        val candidates = port.openTasksMatching(wanted)
        if (candidates.isNotEmpty()) {
            val exact = candidates.filter { it.title.trim().equals(wanted, ignoreCase = true) }
            if (exact.size == 1) return exact.single()
            if (candidates.size == 1) return candidates.single()
            if (!mayNameTasks) {
                throw BadArgument("“$wanted” matches several open tasks. Nothing was completed. Say more of the title.")
            }
            throw BadArgument("“$wanted” matches several open tasks: ${named(candidates)}. Nothing was completed. Say more of the title, or send the id.")
        }

        val open = port.openTasks()
        val alike = open.filter { SoundsLike.matches(wanted, it.title) }
        if (!mayNameTasks) throw BadArgument("No open task matches “$wanted”.")
        when {
            alike.size == 1 -> {
                val t = alike.single()
                val title = t.title.trim().take(QUOTED_TITLE_MAX)
                throw BadArgument(
                    "No open task contains “$wanted”. One sounds like it: “$title”. Nothing was completed.",
                    Suggestion(
                        question = "Did you mean “$title”?",
                        function = TasksCatalogue.COMPLETE,
                        arguments = JSONObject().put("id", t.id),
                    ),
                )
            }
            alike.size > 1 -> throw BadArgument(
                "No open task contains “$wanted”, and several sound like it: ${named(alike)}. Nothing was completed. Say more of the title, or send the id.",
            )
            open.isEmpty() -> throw BadArgument("No open task matches “$wanted”: there are no open tasks.")
            else -> throw BadArgument(
                "No open task matches “$wanted”. Open tasks: ${named(open, withIds = false)}.",
            )
        }
    }

    private fun named(tasks: List<TaskInfo>, withIds: Boolean = true): String {
        val shown = tasks.take(MAX_CANDIDATES).joinToString("; ") {
            val t = it.title.trim().take(QUOTED_TITLE_MAX)
            if (withIds) "“$t” (id ${it.id})" else "“$t”"
        }
        val more = if (tasks.size > MAX_CANDIDATES) " and ${tasks.size - MAX_CANDIDATES} more" else ""
        return shown + more
    }

    // ---- lists.list ------------------------------------------------------

    private suspend fun lists(): Outcome {
        val all = port.lists()
        return Outcome.Ok(
            JSONObject().put("count", all.size).put("lists", all.joinToString(", ") { it.title }).toString(),
        )
    }

    // ---- shared ----------------------------------------------------------

    /**
     * The list the caller named. An exact name (any case) wins. Failing that, names are compared by [ListNames.key]: if exactly one list has that key it
     * is used. Two or more are never guessed between, and a name that is only close is never used: both answer bad_arguments, with a suggestion when
     * there is one clear candidate. Returns null only for a request for "Notes" when [notesMayFallBack] and there is no such list.
     */
    private fun resolveList(
        all: List<ListInfo>,
        name: String,
        forWriting: Boolean,
        functionId: String,
        args: JSONObject,
        notesMayFallBack: Boolean = false,
    ): ListInfo? {
        val exact = all.firstOrNull { it.title.trim().equals(name, ignoreCase = true) }
        val key = ListNames.key(name)
        val alike = if (exact != null) listOf(exact) else all.filter { key.isNotEmpty() && ListNames.key(it.title) == key }
        val nothingAdded = if (forWriting) " Nothing was added." else ""
        val match = when {
            alike.size == 1 -> alike.single()
            alike.size > 1 -> throw BadArgument(
                "“$name” could be any of these lists: ${listNames(alike)}.$nothingAdded Say which one.",
            )
            notesMayFallBack && ListNames.isNotes(name) -> return null
            else -> {
                val close = all.filter { ListNames.isClose(name, it.title) && !(forWriting && it.readOnly) }
                val known = "The lists are: ${all.joinToString(", ") { it.title }.ifEmpty { "(none)" }}."
                if (close.size == 1) {
                    val title = close.single().title.trim().take(LIST_QUOTED_MAX)
                    throw BadArgument(
                        "There is no list called “$name”. One is close: “$title”.$nothingAdded $known",
                        Suggestion(
                            question = "Did you mean the list “$title”?",
                            function = functionId,
                            arguments = JSONObject(args.toString()).put("list", close.single().title.trim()),
                        ),
                    )
                }
                throw BadArgument("There is no list called “$name”. $known")
            }
        }
        if (forWriting && match.readOnly) throw BadArgument("The list “${match.title}” is read-only.")
        return match
    }

    private fun listNames(lists: List<ListInfo>) = lists.joinToString(", ") { "“${it.title.trim().take(LIST_QUOTED_MAX)}”" }

    companion object {
        /** The list a dictated note goes to. */
        const val NOTES_LIST = "Notes"
        const val MAX_LISTED = 50
        const val MAX_CANDIDATES = 5
        /** A task title quoted in a sentence is cut here, so a question stays within 200 characters. */
        const val QUOTED_TITLE_MAX = 120
        const val LIST_QUOTED_MAX = 60
    }
}
