package org.tasks.data

/** How many tasks inside [task], at any depth, completing it would complete with it. */
data class OpenSubtasks(val task: Long, val count: Int)
