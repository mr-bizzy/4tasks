# Order: Cards gets its own tab in Settings (0.1.23, 151250)

PM order, 2026-12-24. Owner, first-hand, on not finding the row: "why not give it its own page in
settings?" Worktree `4tasks-impl`, branch `cards-0123` from main. Same hard rules as before.

## What

1. Settings gets a tab "Cards", between "Look" and "Backups" (Accounts, Tasks, Look, Cards,
   Backups, Advanced, About). The tab IS the page: a short line of explanation ("Show a list as a
   card on a 4Keys page. Only the titles and due dates of the lists you switch on are given to
   4Keys.") and then the lists and filters with a switch each, exactly what `CardsActivity` shows
   now, with the same 16 limit and the same refusal in words.
2. The row "Cards for key pads and pages" at the bottom of the Accounts tab goes. `CardsActivity`
   may stay as the tab's content host or go, whichever is cleaner; nothing else may open a second,
   different-looking copy of the page.
3. Wherever the app has a non-tabbed form of Settings (narrow phone layout, if it differs), Cards
   is reachable there in the same position among the entries.
4. Nothing about what is offered over 4Link changes. Version 0.1.23 (151250).

## Proof

Unit tests still green. Emulator, RELEASE build over 0.1.22: screenshots of the Cards tab at a
phone width and at a wide (desktop/DeX-like) width, showing the tab row and the switches, saved to
`/tmp/claude-1000/s/331141137824/scratchpad/tasks-cards-tab/`; a switch flipped there still pings
the list key; switches set in 0.1.22 are still on after the update. Report what you ran and what
you did not.
