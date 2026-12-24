package org.tasks.data

import com.todoroo.astrid.api.PermaSql
import org.tasks.data.dao.TaskDao
import org.tasks.data.db.SuspendDbUtils.eachChunk
import org.tasks.data.entity.Task
import org.tasks.data.sql.Field
import org.tasks.data.sql.Query
import org.tasks.filters.Filter
import org.tasks.preferences.OpenTasksQueryPreferences
import org.tasks.preferences.QueryPreferences

suspend fun TaskDao.fetchTasks(preferences: QueryPreferences, filter: Filter): List<TaskContainer> =
    fetchTasks(TaskListQuery.getQuery(preferences, filter))

/** The tasks still to do in [filter], in its order. Some filters are their own query, which [preferences] do not reach, so the rule is said again here. */
suspend fun TaskDao.fetchOpenTasks(preferences: OpenTasksQueryPreferences, filter: Filter): List<Task> =
    fetchTasks(preferences, filter)
        .map(TaskContainer::task)
        .filter { !it.isCompleted && !it.isDeleted }

suspend fun TaskDao.setCollapsed(preferences: QueryPreferences, filter: Filter, collapsed: Boolean) {
    fetchTasks(preferences, filter)
        .filter { if (collapsed) it.hasChildren() && !it.isCollapsed else it.isCollapsed }
        .map(TaskContainer::id)
        .eachChunk { setCollapsed(it, collapsed) }
}

suspend fun TaskDao.fetchFiltered(filter: Filter): List<Task> = fetchFiltered(filter.sql!!)

suspend fun TaskDao.fetchFiltered(queryTemplate: String): List<Task> {
    val query = getQuery(queryTemplate, Task.FIELDS)
    val tasks = fetchTasks(query)
    return tasks.map(TaskContainer::task)
}

suspend fun TaskDao.count(filter: Filter): Int = countSql(filter.sql!!)

suspend fun TaskDao.countSql(sql: String): Int = count(getQuery(sql, Field.COUNT))

suspend fun TaskDao.countCompletedSql(sql: String): Int {
    val completedSql = sql.replace("tasks.completed<=0", "tasks.completed>0")
    return if (completedSql != sql) {
        count(getQuery(completedSql, Field.COUNT))
    } else {
        0
    }
}

private fun getQuery(queryTemplate: String, vararg fields: Field): String =
    Query.select(*fields)
        .withQueryTemplate(PermaSql.replacePlaceholdersForQuery(queryTemplate))
        .from(Task.TABLE)
        .toString()
