package org.tasks.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.data.entity.Task
import org.tasks.time.DateTimeUtils2.currentTimeMillis

/** The number on a card's row is the number of tasks a press completes besides the row's own: checked against the press itself. */
class OpenSubtasksTest : ApiEngineTestCase() {
    private val taskDao by lazy { db.taskDao() }

    private suspend fun task(
        title: String, parent: Long = 0, completed: Long = 0, hideUntil: Long = 0, deleted: Long = 0, readOnly: Boolean = false,
    ): Long = taskDao.createNew(
        Task(title = title, parent = parent, completionDate = completed, hideUntil = hideUntil, deletionDate = deleted, readOnly = readOnly),
    )

    private suspend fun count(id: Long) = taskDao.openSubtasks().associate { it.task to it.count }[id] ?: 0

    private suspend fun openIds() = taskDao.getAll().filter { !it.isCompleted && !it.isDeleted }.map { it.id }.toSet()

    /** Presses [id] the way tasks.done does, and returns how many tasks that completed. */
    private suspend fun press(id: Long): Int {
        val before = openIds()
        engine.completeTasks(writer, listOf(id), completed = true)
        return (before - openIds()).size
    }

    private fun agrees(expected: Int, make: suspend () -> Long) = runBlocking {
        val id = make()
        assertEquals(expected, count(id))
        assertEquals(expected + 1, press(id))
        assertEquals("nothing open is left inside", 0, count(id))
    }

    @Test fun none() = agrees(0) { task("alone") }

    @Test fun one() = agrees(1) { task("p").also { task("a", it) } }

    @Test fun two() = agrees(2) { task("p").also { task("a", it); task("b", it) } }

    @Test fun aGrandchildCounts() = agrees(2) { task("p").also { task("grandchild", task("child", it)) } }

    @Test fun aCompletedOrDeletedOneDoesNot() = agrees(1) {
        task("p").also { task("open", it); task("done", it, completed = 1_000); task("gone", it, deleted = 1_000) }
    }

    @Test fun anOpenOneUnderACompletedOneDoes() = agrees(1) { task("p").also { task("open", task("done", it, completed = 1_000)) } }

    @Test fun oneHiddenUntilLaterDoes() = agrees(1) { task("p").also { task("later", it, hideUntil = currentTimeMillis() + 86_400_000) } }

    @Test fun aReadOnlyOneDoesNot() = agrees(1) { task("p").also { task("open", it); task("fixed", it, readOnly = true) } }

    /** A subtask with its own below it counts those, not its brothers or its parent, and a press on it completes no more. */
    @Test fun aMiddleRowCountsOnlyWhatIsBelowIt() = runBlocking {
        val top = task("top")
        val middle = task("middle", top)
        task("brother", top)
        task("below", middle); task("deeper", task("below too", middle))
        assertEquals(3, count(middle))
        assertEquals(5, count(top))
        assertEquals(4, press(middle))
        assertEquals("the brother is still open", 1, count(top))
    }

    @Test fun anotherFamilyIsNotCounted() = runBlocking {
        val p = task("p"); task("child", p)
        val q = task("q"); task("its own", q)
        assertEquals(mapOf(p to 1, q to 1), taskDao.openSubtasks().associate { it.task to it.count })
        assertEquals(2, press(q))
        assertEquals(1, count(p))
    }
}
