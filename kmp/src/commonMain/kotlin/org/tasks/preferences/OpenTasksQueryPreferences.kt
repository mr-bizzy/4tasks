package org.tasks.preferences

import com.todoroo.astrid.core.SortHelper

/**
 * [base]'s own sort order with only the tasks still to do: no completed ones, none hidden until a later start date,
 * and no grouping, for a reader that makes its own sections (a 4Link card).
 */
class OpenTasksQueryPreferences(base: QueryPreferences) : QueryPreferences by base {
    override var groupMode = SortHelper.GROUP_NONE
    override var showHidden = false
    override var showCompleted = false
    override var showCompletedSubtasks = false
}
