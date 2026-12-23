# Order: 4Tasks offers its lists as cards (4Link section 16), 0.1.21 (151246)

PM order, 2026-12-23. Owner, first-hand: "1. yes" to stage A: one card per project he ticks in
4Tasks, on the 4Keys web page, look-only, refreshing as tasks change. Work only in the worktree
`4tasks-impl`, branch `cards-0121` from main. `JAVA_HOME=/opt/android-studio/jbr` (Java 25; the
kmp tests need `JAVA_TOOL_OPTIONS=-Dnet.bytebuddy.experimental=true`). Your own emulator port
only, never the owner's devices, never 5554/5556/5558/5580, never ~/keys, push nothing.

## 0. First: the 4Link library

0.1 Move the `4link` submodule from 60b2896 to 4link main 638da2e (library 1.2: State v2 and
cards). That is a large step: read `4link/docs/4LINK-SPEC.md` sections 10, 15 and 16 and
`docs/STATE-V2-DRAFT.md`, adapt 4Tasks' provider and tests to whatever the library changed, and
list every change you had to make. Do not edit the submodule's code.

0.2 The model filter: any place 4Tasks offers discovered functions to a model or lists them to a
user must leave out `cards.*` and `art.*` (section 15a). Say what you found.

## 1. The cards

1.1 A setting, off by default: Settings, on the tab where "Apps allowed to use 4Tasks" lives, a
row "Cards for key pads and pages" opening a page that lists his lists and filters (as the
widget's list picker does) with a switch each. At most 16 may be on; the 17th is refused in words.
Nothing is offered by 4Link until one is on. In the backup file like other settings.

1.2 `cards.list`: one card per switched-on list, in the picker's order. `id`: stable for that list
(a prefix for its kind plus its own permanent id, at most 200 characters, never the title).
`title`: the list's name. `state`: `4tasks.cards` (one key for all cards).

1.3 `cards.get`: `title` the list's name; `status` such as "7 tasks, 2 overdue" (plain words,
"No tasks" when empty). Sections in this order, each left out when empty, at most 8 rows each,
in the list's own sort order within a section: "Overdue", "Today", "Upcoming" (dated later),
"No date". A row: `name` the task's title (over 60 characters: cut at 59 and "…");
`values`: one value, the due date in short words fitting 24 characters ("Today 14:00",
"Tomorrow", "Tue 29 Dec", "3 Jan 2027"; nothing for "No date"); `band`: `danger` in Overdue,
`caution` in Today, none otherwise. When a section holds more than 8, its `headline` says
"8 of N". No `level`, no `picture`, no `bands`, no `actions` in this order (look-only).
Which tasks: incomplete, not deleted, not hidden until later; what the home-screen widget shows
for that list with its default options. Never notes, never anything but title and due date.

1.4 Refresh: touch `4tasks.cards` when a task or a list that could change any offered card
changes (added, edited, completed, deleted, synced in), at most once a second, and once at local
midnight (Today/Overdue move). Not on a timer otherwise. No card on: no touches.

1.5 Family callers only (the library's gate). Unknown id: as the library's helper answers.

1.6 Version 0.1.21 (151246), no "-beta". Keep the R8 rules of 0.1.20 working: add only what the
new library code needs, with reasons.

## 2. Proof

Unit tests: the section and band rules at each boundary (due a minute ago, today, tomorrow, none),
long titles, more than 8 in a section, 17 switches, ids stable across a rename, the once-a-second
limit, nothing offered with no switch on, and `Cards.parse` reading your card with nothing dropped.
Emulator, RELEASE build installed over a 0.1.20 release with data: data intact, the existing
4Link functions still answer (tasks.add, tasks.list, tasks.complete, lists.list), cards.list and
cards.get from the repo's 4Link caller for two switched-on lists, a completed task leading to one
ping and a changed card, reminders and the widget still working, no crash. Also write to
`/tmp/claude-1000/s/331141137824/scratchpad/tasks-cards/` the exact JSON of (a) an ordinary card
and (b) the worst card you can make (8-row sections, 60-character titles, longest date values),
for the 4Keys team's drawing test. Report what you ran and what you did not.
