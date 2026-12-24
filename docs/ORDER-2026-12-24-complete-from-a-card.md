# Order: a task can be completed from its card's row (0.1.25, 151254)

PM order, 2026-12-24. Owner, first-hand: "go please" to completing tasks from the 4Keys page.
Worktree `4tasks-impl`, branch `cards-0125` from main. Same hard rules as before. Start only when
I have sent you the 4link commit for library 1.4 (branch `card-row-press`, merged to 4link main).

## What

1. Move the `4link` submodule to the commit I name (library 1.4, section 16b: a row's `id`, a
   card's `press`).
2. A new catalogue function `tasks.done`, version 1.0: input `{ "task": "<text>" }`, required;
   effect as `tasks.complete` declares (a change, not a delete); `"origin": "user"` (section 3d),
   so no model is ever offered it. It completes exactly the task whose permanent id that text
   names, as ticking it in the app does (a repeating task moves to its next date; subtasks as the
   app does). Unknown, already completed or deleted: the refusal sentences `tasks.complete` uses.
   It never matches by title. Family callers only, as cards are. `tasks.complete` is unchanged.
3. Every row of every card carries `id`: the task's permanent id as text (at most 100
   characters; the same id `tasks.done` takes; never the title). Every card carries
   `"press": { "function": "tasks.done", "argument": "task", "label": "Complete" }`.
4. Completing a task that is on a card changes that card's content, so its key is touched as now.
5. The Cards tab's explanation says "on this device", not "on this phone" (owner's wording for the
   family: a device may be a tablet or desktop). It is a Compose resource string: a plain
   apostrophe, no backslash; look at it on screen.
6. Version 0.1.25 (151254). R8 as before.

## Proof

Unit tests: `tasks.done` for a known, unknown, completed and deleted id, a repeating task, a text
that equals another task's title, a non-family caller; every row has an id and every card the
press; `Cards.pressOf(card, catalogue)` returns `tasks.done` and `pressArguments` builds
`{ "task": "<id>" }`; `tasks.done` never appears in a model-facing list. Emulator, RELEASE build
over 0.1.24 with your test subscriber: read a card, invoke `tasks.done` with a row's id and origin
user, see the task completed in the app, one ping for that card's key and the row gone from the
re-read card; a repeating task reappears with its next date; a screenshot of the Cards tab's text.
Report what you ran and what you did not.
