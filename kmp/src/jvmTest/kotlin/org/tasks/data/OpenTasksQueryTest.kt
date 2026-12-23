package org.tasks.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.TaskListTest
import org.tasks.preferences.OpenTasksQueryPreferences
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import com.todoroo.astrid.core.SortHelper

/** What a 4Link card reads of a list: the tasks still to do, in the list's own sort order, ungrouped. */
class OpenTasksQueryTest : TaskListTest() {
    private val now = currentTimeMillis()
    private val day = 86_400_000L

    private fun titles(sort: Int? = null) = runBlocking {
        val base = preferences(showCompleted = true).apply { showHidden = true; sort?.let { sortMode = it } }
        taskDao.fetchTasks(TaskListQuery.getQuery(OpenTasksQueryPreferences(base), filter)).map { it.title }
    }

    @Test
    fun leavesOutCompletedHiddenAndDeleted() = runBlocking {
        newTask("open")
        newTask("started", hideUntil = now - day)
        newTask("done", completed = true)
        newTask("later", hideUntil = now + day)
        taskDao.update(newTask("deleted").copy(deletionDate = now))
        assertEquals(setOf("open", "started"), titles().toSet())
    }

    @Test
    fun keepsTheListsOwnOrder() = runBlocking {
        newTask("b", dueDate = now + day)
        newTask("c", dueDate = now - day)
        newTask("a")
        assertEquals(listOf("c", "b", "a"), titles(SortHelper.SORT_DUE))
        assertEquals(listOf("a", "b", "c"), titles(SortHelper.SORT_ALPHA))
    }
}
