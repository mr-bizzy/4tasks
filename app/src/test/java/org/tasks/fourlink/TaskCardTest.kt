package org.tasks.fourlink

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.Filter
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task
import org.tasks.filters.CaldavFilter
import org.tasks.filters.CustomFilter
import org.tasks.filters.MyTasksFilter
import org.tasks.filters.SearchFilter
import org.tasks.filters.TagFilter
import org.tasks.filters.TimerFilter
import org.tasks.filters.TodayFilter
import uk.mr_biz.fourlink.Cards
import uk.mr_biz.fourlink.Cards.Band
import uk.mr_biz.fourlink.State
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** A list as a card (4Link section 16; order 2026-12-23): sections, bands, dates and limits. */
class TaskCardTest {
    private val zone = ZoneId.of("Europe/London")
    private val now = LocalDateTime.of(2026, 12, 23, 14, 0).atZone(zone)

    /** As the database keeps them: a time has a second, a day alone is noon with none. */
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = LocalDateTime.of(y, m, d, h, min, 1).atZone(zone).toInstant().toEpochMilli()
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun card(vararg items: Pair<String?, Long>, title: String = "Shopping") =
        TaskCard.build(title, items.mapIndexed { i, (name, due) -> TaskCard.Item(name, due, "id$i") }, now, true, Locale.UK)

    private fun sectionOf(due: Long) = card("x" to due).sections.single().let { it.title to it.rows.single().band }

    @Test fun `each boundary falls in its section, with its band`() {
        assertEquals("Overdue" to Band.DANGER, sectionOf(at(2026, 12, 23, 13, 59)))   // a minute ago
        assertEquals("Today" to Band.CAUTION, sectionOf(at(2026, 12, 23, 14, 1)))
        assertEquals("Today" to Band.CAUTION, sectionOf(at(2026, 12, 23, 23, 59)))
        assertEquals("Today" to Band.CAUTION, sectionOf(day(2026, 12, 23)))           // all day today is not over at noon
        assertEquals("Overdue" to Band.DANGER, sectionOf(day(2026, 12, 22)))
        assertEquals("Upcoming" to null, sectionOf(at(2026, 12, 24, 0, 0)))
        assertEquals("Upcoming" to null, sectionOf(day(2026, 12, 24)))
        assertEquals("No date" to null, sectionOf(0))
    }

    @Test fun `midnight moves today to overdue and tomorrow to today`() {
        val items = listOf(TaskCard.Item("a", day(2026, 12, 23), "1"), TaskCard.Item("b", day(2026, 12, 24), "2"))
        fun titles(hour: LocalDateTime) = TaskCard.build("L", items, hour.atZone(zone), true, Locale.UK).sections.map { it.title }
        assertEquals(listOf("Today", "Upcoming"), titles(LocalDateTime.of(2026, 12, 23, 23, 59, 59)))
        assertEquals(listOf("Overdue", "Today"), titles(LocalDateTime.of(2026, 12, 24, 0, 0)))
    }

    @Test fun `sections come in order, the list's own order within each`() {
        val c = card("n1" to 0, "u" to day(2027, 1, 3), "o1" to day(2026, 12, 1), "t" to day(2026, 12, 23), "n2" to 0, "o2" to day(2026, 11, 1))
        assertEquals(listOf("Overdue", "Today", "Upcoming", "No date"), c.sections.map { it.title })
        assertEquals(listOf(listOf("o1", "o2"), listOf("t"), listOf("u"), listOf("n1", "n2")), c.sections.map { s -> s.rows.map { it.name } })
        assertEquals("6 tasks, 2 overdue", c.status)
    }

    @Test fun `the status in plain words`() {
        assertEquals("No tasks", card().status)
        assertTrue(card().sections.isEmpty())
        assertEquals("1 task", card("a" to 0).status)
        assertEquals("1 task, 1 overdue", card("a" to day(2026, 1, 1)).status)
    }

    @Test fun `dates in short words, and none for no date`() {
        fun text(due: Long, h24: Boolean = true) = TaskCard.dueText(due, now, h24, Locale.UK)
        assertEquals("Today 14:00", text(at(2026, 12, 23, 14, 0)))
        assertEquals("Today 2:00 pm", text(at(2026, 12, 23, 14, 0), h24 = false))
        assertEquals("Today", text(day(2026, 12, 23)))
        assertEquals("Tomorrow", text(day(2026, 12, 24)))
        assertEquals("Yesterday 09:05", text(at(2026, 12, 22, 9, 5)))
        assertEquals("Tue 29 Dec", text(day(2026, 12, 29)))
        assertEquals("3 Jan 2027", text(day(2027, 1, 3)))
        assertNull(text(0))
        assertEquals(emptyList<String>(), card("a" to 0).sections.single().rows.single().values)
    }

    @Test fun `a date fits its 24 characters in every language of the phone`() {
        for (locale in Locale.getAvailableLocales()) for (month in 1..12) for (h24 in listOf(true, false)) for (year in listOf(2026, 2027)) {
            val text = TaskCard.dueText(at(year, month, 28, 12, 45), now, h24, locale)!!
            assertTrue("$locale $text", text.length in 1..Cards.VALUE_MAX)
        }
    }

    @Test fun `a long title is cut at 59 and an ellipsis, a title of 60 is whole`() {
        assertEquals("x".repeat(60), TaskCard.name("x".repeat(60)))
        assertEquals("x".repeat(59) + "…", TaskCard.name("x".repeat(61)))
        val emoji = TaskCard.name("x".repeat(58) + "🎄🎄")
        assertEquals("x".repeat(58) + "…", emoji)   // never half an emoji
        assertEquals("two lines", TaskCard.name(" two\n\tlines "))
        assertEquals("(No title)", TaskCard.name(" "))
        assertEquals("(No title)", card(null to 0).sections.single().rows.single().name)
        assertEquals(60, card(title = "L".repeat(90)).title!!.length)
    }

    @Test fun `more than eight in a section says so, eight does not`() {
        val eight = card(*Array(8) { "t$it" to 0L }).sections.single()
        assertNull(eight.headline)
        assertEquals(8, eight.rows.size)
        val eleven = card(*Array(11) { "t$it" to 0L })
        assertEquals("8 of 11", eleven.sections.single().headline)
        assertEquals((0..7).map { "t$it" }, eleven.sections.single().rows.map { it.name })
        assertEquals("11 tasks", eleven.status)
    }

    /** Eight rows in each section, every title at 60 of the widest characters, the longest dates. */
    private fun worst() = TaskCard.build(
        "字".repeat(80),
        (1..99).flatMap { i ->
            listOf(at(2026, 9, 30, 12, 45), at(2026, 12, 23, 22, 45), at(2027, 9, 30, 12, 45), 0L).map { TaskCard.Item("字".repeat(70) + i, it, "9".repeat(100), 1_000) }
        },
        now, false, Locale.UK,
    )

    @Test fun `our cards read back whole, the worst one too`() {
        for (c in listOf(card(), card("a" to day(2026, 12, 1), "b" to at(2026, 12, 23, 18, 0), "c" to 0), worst())) {
            val drops = mutableListOf<String>()
            val text = Cards.toText(c, drops::add)!!
            assertEquals(c, Cards.parse(text, drops::add))
            assertTrue(drops.toString(), drops.isEmpty())
        }
    }

    private fun names(o: JSONObject) = o.keys().asSequence().toSet()

    @Test fun `nothing but titles, dates, ids and the one press`() {
        val o = JSONObject(Cards.toText(card("a" to day(2026, 12, 1), "b" to 0))!!)
        assertEquals(setOf("title", "status", "sections", "press"), names(o))
        val sections = o.getJSONArray("sections")
        assertEquals(setOf("title", "rows"), names(sections.getJSONObject(0)))
        assertEquals(setOf("name", "values", "band", "id"), names(sections.getJSONObject(0).getJSONArray("rows").getJSONObject(0)))
        assertEquals(setOf("name", "id"), names(sections.getJSONObject(1).getJSONArray("rows").getJSONObject(0)))
    }

    @Test fun `an id is the thing's own, so a rename keeps it`() {
        fun list(name: String) = CaldavFilter(calendar = CaldavCalendar(uuid = "abc", account = "acc", name = name), account = CaldavAccount(uuid = "acc"))
        assertEquals("list:abc", TaskCard.idOf(list("Old")))
        assertEquals(TaskCard.idOf(list("Old")), TaskCard.idOf(list("New")))
        assertEquals("tag:t1", TaskCard.idOf(TagFilter(TagData(remoteId = "t1", name = "Home"))))
        assertEquals("filter:7", TaskCard.idOf(CustomFilter(Filter(id = 7, title = "F", sql = ""))))
        assertEquals("builtin:my_tasks", TaskCard.idOf(MyTasksFilter("Meine Aufgaben")))
        assertFalse(TaskCard.idOf(TimerFilter("T")) == TaskCard.idOf(MyTasksFilter("T")))
        assertEquals("builtin:today", TaskCard.idOf(TodayFilter("Today")))
        assertNull(TaskCard.idOf(SearchFilter("q", "q")))
    }

    @Test fun `each list has its own state key, a valid one that a rename keeps`() {
        fun list(uuid: String, name: String) =
            CaldavFilter(calendar = CaldavCalendar(uuid = uuid, account = "acc", name = name), account = CaldavAccount(uuid = "acc"))
        fun key(uuid: String, name: String) = TaskCard.stateKey(TaskCard.idOf(list(uuid, name))!!)
        assertEquals(key("abc", "Old"), key("abc", "New"))
        assertFalse(key("abc", "Same") == key("abd", "Same"))
        val ids = (1..5_000).flatMap { listOf("list:$it", "tag:$it", "filter:$it", "place:$it") } + "builtin:my_tasks" + "list:${"É/".repeat(90)}"
        val keys = ids.map(TaskCard::stateKey)
        assertEquals(ids.size, keys.toSet().size)
        assertTrue(keys.all { State.isOwnName("4tasks", it) })
    }

    @Test fun `every row can be pressed, and the press completes by that row's id`() {
        val c = Cards.parse(Cards.toText(card("Milk" to 0, "Milk" to day(2026, 12, 1), null to day(2027, 1, 1))))!!
        val rows = c.sections.flatMap { it.rows }
        assertEquals(setOf("id0", "id1", "id2"), rows.map { it.id }.toSet())
        assertEquals(Cards.Press("tasks.done", "task", "Complete"), c.press)
        val ignored = mutableListOf<String>()
        val f = Cards.pressOf(c, TasksCatalogue.OFFERED, ignored::add)!!
        assertEquals("tasks.done", f.id)
        assertTrue(f.userOnly)
        assertTrue(ignored.isEmpty())
        val arguments = Cards.pressArguments(c.press!!, rows.first())!!
        assertEquals("""{"task":"${rows.first().id}"}""", arguments.toString())
        assertNull(uk.mr_biz.fourlink.Validation.problem(f, arguments.toString()))
        assertNull(uk.mr_biz.fourlink.Validation.problem(f, JSONObject().put("task", "9".repeat(Cards.ROW_ID_MAX)).toString()))
        assertEquals("an empty card has the press too", c.press, card().press)
    }

    @Test fun `a task that never got a permanent id is shown and cannot be pressed`() {
        for (none in listOf(null, "", "0")) {
            val c = TaskCard.build("L", listOf(TaskCard.Item("old", 0, none)), now, true, Locale.UK)
            assertNull(c.sections.single().rows.single().id)
        }
    }

    private fun row(due: Long, openSubtasks: Int) =
        TaskCard.build("L", listOf(TaskCard.Item("Parent", due, "1", openSubtasks)), now, true, Locale.UK).sections.single().rows.single()

    @Test fun `a row says how many open subtasks a press completes with it`() {
        val dated = at(2026, 12, 23, 18, 0)
        assertEquals(listOf("Today 18:00", "1 subtask"), row(dated, 1).values)
        assertEquals(listOf("Today 18:00", "2 subtasks"), row(dated, 2).values)
        assertEquals(listOf("2 subtasks"), row(0, 2).values)
        assertEquals("without any it is the row it was", listOf("Today 18:00"), row(dated, 0).values)
        assertEquals(emptyList<String>(), row(0, 0).values)
    }

    @Test fun `the values keep to the library's limits`() {
        for (due in listOf(0L, at(2027, 9, 30, 12, 45))) {
            val c = TaskCard.build("L", listOf(TaskCard.Item("P", due, "1", Int.MAX_VALUE)), now, false, Locale.UK)
            val drops = mutableListOf<String>()
            assertEquals(c, Cards.parse(Cards.toText(c, drops::add), drops::add))
            assertTrue(drops.toString(), drops.isEmpty())
            assertTrue(c.sections.single().rows.single().values.let { v -> v.size <= Cards.MAX_VALUES && v.all { it.length <= Cards.VALUE_MAX } })
        }
    }

    @Test fun `a task that starts later is on the card by its due date, and counted`() {
        val start = day(2026, 12, 30)
        fun task(title: String, due: Long) = Task(title = title, dueDate = due, hideUntil = start, remoteId = title)
        val tasks = listOf(
            task("overdue", day(2026, 12, 1)), task("today", day(2026, 12, 23)), task("upcoming", day(2027, 1, 3)), task("none", 0),
            Task(title = "ordinary", remoteId = "ordinary"),
        )
        val c = TaskCard.build("L", tasks.map { TaskCard.itemOf(it, 0) }, now, true, Locale.UK)
        assertEquals(
            listOf("Overdue" to listOf("overdue"), "Today" to listOf("today"), "Upcoming" to listOf("upcoming"), "No date" to listOf("none", "ordinary")),
            c.sections.map { s -> s.title to s.rows.map { it.name } },
        )
        assertEquals("5 tasks, 1 overdue", c.status)
        assertEquals("the start date is nowhere on the row", listOf(listOf("Tue 1 Dec"), listOf("Today"), listOf("3 Jan 2027"), emptyList(), emptyList()),
            c.sections.flatMap { s -> s.rows.map { it.values } })
    }
}
