package org.tasks.preferences

import com.todoroo.astrid.core.SortHelper

/**
 * [base]'s own sort order with every task still to do: no completed ones, but those that start later too, as the widget
 * shows them (owner, 2026-12-24), and no grouping, for a reader that makes its own sections (a 4Link card).
 */
class OpenTasksQueryPreferences(base: QueryPreferences) : QueryPreferences by base {
    override var groupMode = SortHelper.GROUP_NONE
    override var showHidden = true
    override var showCompleted = false
    override var showCompletedSubtasks = false
}
