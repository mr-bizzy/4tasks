# Order: a card also shows tasks with a future start date (0.1.27, 151257)

PM order, 2026-12-24. Owner, first-hand: "5. yes" to "Should cards also show tasks with a future
start date, as the widget does?". Worktree `4tasks-impl`, branch `cards-0127` from main
(3b9a0db673 plus this order). Same hard rules: your own emulator on port 5584 only, never another
session's emulator or a 100.x device, never `~/keys`, push nothing.

## What

1. A card shows an open task whose start date ("hide until") is still in the future, as the
   widget does by default (`WidgetPreferences.showHidden`, default true). Today `TaskCards.card`
   leaves them out twice: through `OpenTasksQueryPreferences` and through the
   `it.hideUntil <= nowMillis` filter. Both go for cards. No new switch.
2. Completed and deleted tasks stay out, exactly as now.
3. Such a task goes in the section its DUE date gives it (Overdue, Today, Upcoming, No date); the
   start date is not shown and adds no value to the row. Status counts ("4 tasks, 4 overdue")
   include it.
4. Nothing else changes: ids, the press, `tasks.done`, the subtask count, the Cards tab, the
   catalogue. A card's key is touched when its content changes, as now; a start date passing no
   longer changes a card, so if there is a timer or ping only for that, tell me and leave it.
5. Version 0.1.27 (151257). R8 as before.

## Proof

Unit tests: a task starting tomorrow is on its card, in the section its due date gives; one with
no due date is under No date; a completed or deleted one is not shown; the count in the status
includes it; a filter that is its own query (the comment in `TaskCards.card` names the case)
shows it too. Emulator, RELEASE build over 0.1.26 with your test subscriber: a list with one
ordinary task and one starting next week, the card shows both and the widget of the same list
shows the same two. Report what you ran and what you did not.
