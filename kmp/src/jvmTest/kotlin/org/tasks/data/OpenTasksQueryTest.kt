package org.tasks.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.TaskListTest
import org.tasks.filters.Filter
import org.tasks.filters.RecentlyModifiedFilter
import org.tasks.preferences.OpenTasksQueryPreferences
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import com.todoroo.astrid.core.SortHelper

/** What a 4Link card reads of a list: the tasks still to do, in the list's own sort order, ungrouped. */
class OpenTasksQueryTest : TaskListTest() {
    private val now = currentTimeMillis()
    private val day = 86_400_000L

    private fun titles(sort: Int? = null, filter: Filter = this.filter) = runBlocking {
        val base = preferences(showCompleted = true).apply { showHidden = false; sort?.let { sortMode = it } }
        taskDao.fetchOpenTasks(OpenTasksQueryPreferences(base), filter).map { it.title }
    }

    @Test
    fun leavesOutCompletedAndDeletedOnly() = runBlocking {
        newTask("open")
        newTask("started", hideUntil = now - day)
        newTask("done", completed = true)
        newTask("later", hideUntil = now + day)
        taskDao.update(newTask("deleted").copy(deletionDate = now))
        assertEquals(setOf("open", "started", "later"), titles().toSet())
    }

    /** "Recently modified" has its own query, which knows nothing of the preferences: it finds completed ones too. */
    @Test
    fun aFilterThatIsItsOwnQueryShowsTheSame() = runBlocking {
        newTask("open")
        newTask("done", completed = true)
        newTask("later", hideUntil = now + 7 * day)
        taskDao.update(newTask("deleted").copy(deletionDate = now))
        val recent = RecentlyModifiedFilter("Recently modified")
        taskDao.getAll().forEach { taskDao.update(it.copy(modificationDate = now)) }
        assertEquals(setOf("open", "done", "later"), taskDao.fetchTasks(preferences(), recent).map { it.title }.toSet())
        assertEquals(setOf("open", "later"), titles(filter = recent).toSet())
    }

    @Test
    fun aSubtaskThatStartsLaterIsShown() = runBlocking {
        val parent = newTask("parent")
        newTask("child", parent = parent.id, hideUntil = now + day)
        assertEquals(listOf("parent", "child"), titles())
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
