# Order: 4Tasks announces when its LIST of cards changes (0.1.22, 151248)

PM order, 2026-12-23. Follows `ORDER-2026-12-23-cards.md` (owner's yes to cards). Worktree
`4tasks-impl`, branch `cards-0122` from main (ec5c6529df plus this order). Same hard rules.

## Why

Measured by the 4Keys team against 0.1.21: a card switched on in 4Tasks while a 4Keys page is
open is not noticed until the page reloads. 4Link 1.3 (4link main 2d7f6e3, section 16a) adds a
state key for the list of cards.

## What

1. Move the `4link` submodule to 2d7f6e3 (library 1.3).
2. `cards.list` is ALWAYS in 4Tasks' catalogue (replacing 0.1.21's "unknown function while no
   card is on"). With none on it answers an empty array. Its reply always carries
   `"state": "4tasks.cards"` (use `Cards.handleList(cards, state)`).
3. Declare `4tasks.cards` as the process starts, as section 16a requires, whether or not any card
   is on. Touch it when a card is switched on or off, when a switched-on list is renamed or
   deleted, and when the order of the offered cards changes. Never for a card's content (the
   per-card keys do that, unchanged).
4. `cards.get` and the per-card keys stay exactly as in 0.1.21. Family only, as now.
5. Version 0.1.22 (151248). R8 as before.

## Proof

Unit tests: the list key is declared at start with no card on; each of the events in 3 touches it
once and a content change does not; the reply shape with none and with two cards; `parseListing`
reads it. Emulator, RELEASE build over 0.1.21 with your test subscriber, one `state.subscribe`
holding the list key and the card keys: with no card on, switch one on and see one ping for
`4tasks.cards` and the card in the re-read list; switch it off and see the list ping; rename a
list; existing functions and a reminder still work; no crash. Report what you ran and what you
did not.
