# Order: a card row says how many open subtasks its task has (0.1.26, 151255)

PM order, 2026-12-24. Owner, first-hand: "Go" to my proposal 5126, points 1 to 3.
Worktree `4tasks-impl`, branch `cards-0126` from main (2e01990218). Same hard rules as before:
your own emulator on port 5584 only, never another session's emulator or a 100.x device, never
`~/keys`, push nothing.

## Why

Completing a parent from a card also completes its open subtasks, as a tick in the app does
(measured by the 4Keys team against 0.1.25). The row and the device's question name only the
parent, so the person cannot tell that one press completes several tasks.

## What

1. A card row whose task has one or more OPEN (not completed, not deleted) subtasks, at any
   depth, carries one more value saying how many: `1 subtask`, `2 subtasks`. It comes after the
   due date value where there is one, and is the only value where there is none. English plural
   by count; put the words in the same place the card's other words live.
2. A row keeps to the library's limits: at most 3 values, each at most 24 characters. If a row
   already has 3 values, tell me which rows those are before choosing what to drop; do not drop
   the date.
3. A task with no open subtasks, and every subtask row, is exactly as in 0.1.25. No indenting, no
   mark on a subtask row.
4. The count is of what `tasks.done` would complete with the parent, so a test must show the two
   agree: count N on the row, press, N + 1 tasks completed.
5. When a subtask is completed, added, deleted or moved, the parent's row changes, so every card
   holding the parent has its key touched, as for any other content change.
6. No change to `tasks.done`, to what completing a repeating parent does to its subtasks, to the
   catalogue, the Cards tab or its text. Version 0.1.26 (151255). R8 as before.

## Proof

Unit tests: a parent with 1, 2 and 0 open subtasks; a completed subtask is not counted; a
grandchild is counted; a dated and an undated parent; the values stay within 3 x 24; point 4.
Emulator, RELEASE build over 0.1.25 with your test subscriber: read a card holding a parent with
two open subtasks and see the value; complete one subtask in the app, see one ping for that
card's key and `1 subtask` on the re-read; `tasks.done` on the parent, then parent and subtask
both completed in the app. Report what you ran and what you did not.
