package org.tasks.fourlink

import org.tasks.data.entity.Task
import org.tasks.filters.CaldavFilter
import org.tasks.filters.CustomFilter
import org.tasks.filters.Filter
import org.tasks.filters.MyTasksFilter
import org.tasks.filters.NotificationsFilter
import org.tasks.filters.PlaceFilter
import org.tasks.filters.RecentlyModifiedFilter
import org.tasks.filters.SnoozedFilter
import org.tasks.filters.TagFilter
import org.tasks.filters.TimerFilter
import org.tasks.filters.TodayFilter
import uk.mr_biz.fourlink.CallerIdentity
import uk.mr_biz.fourlink.Cards
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One list or filter as a 4Link card (spec section 16): its open tasks by when they are due. Never more of a task
 * than its title, its due date and an id, and all a press can do is complete it ([PRESS]). No Android and no database here, so the rules are tested on the workstation.
 */
object TaskCard {
    /**
     * What a card may know of a task. [due] as the database has it: 0 for none, and seconds set when it has a time. [id] is
     * the task's own permanent id, which a backup keeps, not its row number: a page left open over a restore must not
     * complete whatever has that number now. [openSubtasks] is how many tasks a press completes besides this one.
     */
    data class Item(val title: String?, val due: Long, val id: String?, val openSubtasks: Int = 0)

    /** A start date is not the card's to say: a task that starts later is shown by when it is due, like any other. */
    fun itemOf(task: Task, openSubtasks: Int) = Item(task.title, task.dueDate, task.remoteId, openSubtasks)

    /** Pressing a row completes its task (4Link 16b; owner, 2026-12-24: "go please"). */
    val PRESS = Cards.Press(TasksCatalogue.DONE, TasksCatalogue.DONE_TASK, "Complete")

    private const val NO_TITLE = "(No title)"
    private const val ELLIPSIS = "…"
    private val BLANKS = Regex("[\\p{Cntrl}\\s]+")

    /**
     * A card's id: the kind and the thing's own permanent id, never its title, so a rename keeps the card. Null for a
     * filter that has no lasting identity (a search).
     */
    fun idOf(filter: Filter): String? = when (filter) {
        is CaldavFilter -> "list:${filter.uuid}"
        is TagFilter -> "tag:${filter.uuid}"
        is PlaceFilter -> "place:${filter.uid}"
        is CustomFilter -> "$CUSTOM${filter.id}"
        is MyTasksFilter -> "builtin:my_tasks"
        is TodayFilter -> "builtin:today"
        is RecentlyModifiedFilter -> "builtin:recently_modified"
        is SnoozedFilter -> "builtin:snoozed"
        is TimerFilter -> "builtin:timer"
        is NotificationsFilter -> "builtin:notifications"
        else -> null
    }?.takeIf(Cards::isId)

    const val CUSTOM = "filter:"

    /** 4Tasks' state namespace (spec 15c). */
    const val NAMESPACE = "4tasks"

    /**
     * A card's own state key: `4tasks.card_` and the first 12 hex digits of its id's SHA-256, since an id has characters a
     * key may not. From the id alone, so a rename keeps it.
     */
    fun stateKey(id: String): String = "$NAMESPACE.card_" + CallerIdentity.sha256Hex(id.toByteArray()).take(12)

    /** [text] on one line and within the card's 60 characters: a longer one is cut at 59 and "…". */
    fun name(text: String?): String {
        val line = text.orEmpty().replace(BLANKS, " ").trim().ifEmpty { NO_TITLE }
        if (line.length <= Cards.NAME_MAX) return line
        val cut = line.take(Cards.NAME_MAX - 1)
        // Never half an emoji.
        return (if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut) + ELLIPSIS
    }

    private enum class Section(val title: String, val band: Cards.Band?) {
        OVERDUE("Overdue", Cards.Band.DANGER), TODAY("Today", Cards.Band.CAUTION), UPCOMING("Upcoming", null), NO_DATE("No date", null)
    }

    private fun sectionOf(due: Long, now: ZonedDateTime): Section {
        if (due <= 0) return Section.NO_DATE
        val day = Instant.ofEpochMilli(due).atZone(now.zone).toLocalDate()
        val today = now.toLocalDate()
        return when {
            // As the app has it: a time that has passed, or a day that is over.
            if (Task.hasDueTime(due)) due < now.toInstant().toEpochMilli() else day < today -> Section.OVERDUE
            day == today -> Section.TODAY
            else -> Section.UPCOMING
        }
    }

    /** "Today 14:00", "Tomorrow", "Tue 29 Dec", "3 Jan 2027"; a time only when the task has one. Null for no date. */
    fun dueText(due: Long, now: ZonedDateTime, is24Hour: Boolean, locale: Locale): String? {
        if (due <= 0) return null
        val at = Instant.ofEpochMilli(due).atZone(now.zone)
        val day = dayText(at.toLocalDate(), now.toLocalDate(), locale)
        if (!Task.hasDueTime(due)) return day.take(Cards.VALUE_MAX)
        val withTime = "$day ${at.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale))}"
        // In a language with long month names the day alone still fits.
        return if (withTime.length <= Cards.VALUE_MAX) withTime else day.take(Cards.VALUE_MAX)
    }

    private fun dayText(day: LocalDate, today: LocalDate, locale: Locale): String = when (day) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEE d MMM" else "d MMM yyyy", locale))
    }

    /** The card of the list called [title], whose open tasks are [items] in the list's own order. */
    fun build(title: String, items: List<Item>, now: ZonedDateTime, is24Hour: Boolean, locale: Locale): Cards.Card {
        val bySection = items.groupBy { sectionOf(it.due, now) }
        return Cards.Card(
            title = name(title),
            status = status(items.size, bySection[Section.OVERDUE]?.size ?: 0),
            sections = Section.entries.mapNotNull { section ->
                val all = bySection[section] ?: return@mapNotNull null
                Cards.Section(
                    title = section.title,
                    headline = if (all.size > Cards.MAX_ROWS) "${Cards.MAX_ROWS} of ${all.size}" else null,
                    rows = all.take(Cards.MAX_ROWS).map {
                        Cards.Row(name(it.title), listOfNotNull(dueText(it.due, now, is24Hour, locale), subtasks(it.openSubtasks)), band = section.band, id = it.id?.takeUnless(Task::isUuidEmpty))
                    },
                )
            },
            press = PRESS,
        )
    }

    /** Said on the row because one press completes them all with it (owner, 2026-12-24). */
    private fun subtasks(open: Int): String? = when (open) {
        0 -> null
        1 -> "1 subtask"
        else -> "$open subtasks"
    }

    private fun status(tasks: Int, overdue: Int): String = when (tasks) {
        0 -> "No tasks"
        1 -> "1 task"
        else -> "$tasks tasks"
    } + if (overdue > 0) ", $overdue overdue" else ""
}
