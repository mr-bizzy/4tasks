package org.tasks.fourlink

import uk.mr_biz.fourlink.Cards
import uk.mr_biz.fourlink.Catalogue
import uk.mr_biz.fourlink.Effect
import uk.mr_biz.fourlink.FunctionSpec
import uk.mr_biz.fourlink.Schema
import uk.mr_biz.fourlink.State

/**
 * What 4Tasks offers other apps over 4Link (docs/4LINK-SPEC.md). Every string is
 * written for an AI model: plain, and within the spec's limits (title 60,
 * description 300). The schema subset has no arrays, so lists come back as text.
 * There is no delete function in phase 1.
 */
object TasksCatalogue {
    const val APP = "4Tasks"

    const val ADD = "tasks.add"
    const val LIST = "tasks.list"
    const val COMPLETE = "tasks.complete"
    const val LISTS = "lists.list"

    /** Completes the task a card's row names. For the user's own press only, so no model is offered it (4Link 3d). */
    const val DONE = "tasks.done"
    /** Its one argument: the row's id. */
    const val DONE_TASK = "task"

    /** tasks.add's argument for 4Dictate's hand-over of a dictation made while the phone was locked. */
    const val NOTE = "note"

    /** Longest title or note accepted; also the schema's maxLength. */
    const val TITLE_MAX = 200
    /**
     * About an hour of speech. A dictated note must just work, so this is generous: whatever is advertised here the door really accepts (the library checks
     * arguments against this catalogue, and nothing below it limits the length). A Google Tasks list keeps the first 8,192 characters on Google's side and the
     * whole note here (docs/SYNC-DESIGN.md, "Long notes").
     */
    const val NOTES_MAX = 50_000
    const val LIST_NAME_MAX = 60
    const val WHEN_MAX = 25

    private const val WHEN_HELP = "Local time with no zone: YYYY-MM-DD, or YYYY-MM-DDTHH:MM."

    /** What a person or a model may ask for. */
    val CATALOGUE = Catalogue(
        app = APP,
        functions = listOf(
            FunctionSpec(
                id = ADD, version = "1.1", title = "Add a task or reminder",
                description = "Creates a task. title is what to do, in the user's words. due is when it is due and " +
                    "reminder is when to be notified, both local time. For \"remind me at 3\" send both. " +
                    "Omit list for the default list. For a note (\"make a note\", \"jot down\") send list \"Notes\".",
                effect = Effect.CREATE,
                input = Schema.Obj(
                    properties = linkedMapOf(
                        "title" to Schema.Str(TITLE_MAX, description = "What to do, as a short clean sentence."),
                        "notes" to Schema.Str(NOTES_MAX, description = "Extra detail. For a note or anything long the user dictated, use their own words.", fromSpeech = true),
                        "due" to Schema.Str(WHEN_MAX, description = "When it is due. $WHEN_HELP A date alone means all day."),
                        "reminder" to Schema.Str(WHEN_MAX, description = "When to notify. Needs a time: YYYY-MM-DDTHH:MM, local."),
                        "list" to Schema.Str(LIST_NAME_MAX, description = "Name of an existing list; \"the shopping list\" finds \"Shopping\". Leave out for the default."),
                        "allow_past" to Schema.Bool(description = "True only if the user asked for a reminder time already past."),
                        // Not for a model to fill: 4Dictate sets it itself, and the function's description does not mention it.
                        NOTE to Schema.Bool(description = "Only for 4Dictate handing over a dictation made while the phone was locked; leave out otherwise."),
                    ),
                    required = setOf("title"),
                ),
                output = Schema.Obj(
                    linkedMapOf(
                        "id" to Schema.Num(description = "The new task's id."),
                        "summary" to Schema.Str(description = "One line saying what was created."),
                    ),
                ),
            ),
            FunctionSpec(
                id = LIST, version = "1.0", title = "List tasks",
                description = "Lists open tasks, soonest due first, up to 50. Narrow by list name and by due_from and " +
                    "due_to (inclusive local dates or date-times). Set include_completed to also see finished tasks.",
                effect = Effect.READ,
                input = Schema.Obj(
                    linkedMapOf(
                        "list" to Schema.Str(LIST_NAME_MAX, description = "Only this list. Leave out for all lists."),
                        "due_from" to Schema.Str(WHEN_MAX, description = "Only tasks due on or after this. $WHEN_HELP"),
                        "due_to" to Schema.Str(WHEN_MAX, description = "Only tasks due on or before this. A date alone means the end of that day."),
                        "include_completed" to Schema.Bool(description = "True to include finished tasks."),
                    ),
                ),
                output = Schema.Obj(
                    linkedMapOf(
                        "count" to Schema.Num(description = "How many tasks match in all."),
                        "tasks" to Schema.Str(description = "One line per task: id, title, when due, list."),
                    ),
                ),
            ),
            FunctionSpec(
                id = COMPLETE, version = "1.0", title = "Mark a task done",
                description = "Completes one task. Send the task's id, or part of its title, which must match exactly " +
                    "one open task. A repeating task moves to its next date instead of staying done.",
                effect = Effect.CHANGE,
                input = Schema.Obj(
                    linkedMapOf(
                        "id" to Schema.Num(description = "The task's id, if known."),
                        "title" to Schema.Str(TITLE_MAX, description = "Part of the task's title, as the user said it."),
                    ),
                ),
                output = Schema.Obj(linkedMapOf("summary" to Schema.Str(description = "One line saying what was completed."))),
            ),
            FunctionSpec(
                id = LISTS, version = "1.0", title = "List the task lists",
                description = "Returns the names of the user's task lists, so a list can be named when adding or finding tasks.",
                effect = Effect.READ,
                output = Schema.Obj(
                    linkedMapOf(
                        "count" to Schema.Num(description = "How many lists there are."),
                        "lists" to Schema.Str(description = "The list names, separated by commas."),
                    ),
                ),
            ),
        ),
    )

    private val DONE_SPEC = FunctionSpec(
        id = DONE, version = "1.0", title = "Complete a task on a card",
        description = "Completes the task a card's row names, for a control surface. A repeating task moves to its next date.",
        effect = Effect.CHANGE,
        input = Schema.Obj(
            mapOf(DONE_TASK to Schema.Str(Cards.ROW_ID_MAX, description = "The row's id, exactly as the card gave it.")),
            required = setOf(DONE_TASK),
        ),
        output = Schema.Obj(mapOf("summary" to Schema.Str(description = "One line saying what was completed."))),
        userOnly = true,
    )

    /**
     * Everything the door answers: [CATALOGUE], and the cards with their state (4Link sections 15 and 16) for our own
     * apps' surfaces. Always the same, card or no card: a surface reads the catalogue once and may call only what it read
     * there, so what appeared later would never be asked for.
     */
    val OFFERED: Catalogue =
        CATALOGUE.copy(functions = CATALOGUE.functions + listOf(Cards.LIST_SPEC, Cards.GET_SPEC, State.GET_SPEC, State.SUBSCRIBE_SPEC, DONE_SPEC))
}
