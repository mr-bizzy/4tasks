package org.tasks.fourlink

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.tasks.filters.Filter
import org.tasks.filters.FilterListItem
import org.tasks.filters.NavigationDrawerSubheader
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cards_explanation

/** Settings' Cards tab: a switch for each list and filter, all off until the user says otherwise. The tab's page lays it out and scrolls it. */
@Composable
fun CardsPage(cards: TaskCards) {
    // A list may have been made, renamed or deleted while Settings was behind.
    var visits by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        visits++
        onPauseOrDispose { }
    }
    val items by produceState(emptyList<FilterListItem>(), visits) { value = withContext(Dispatchers.IO) { cards.pickerItems() } }
    var on by remember { mutableStateOf(cards.on) }
    var full by remember { mutableStateOf(false) }
    val known = remember(items) { items.filterIsInstance<Filter>().mapNotNull(TaskCard::idOf) }

    FamilyCard(title = null, body = stringResource(Res.string.cards_explanation))
    for (item in items) {
        if (item is NavigationDrawerSubheader) {
            Text(item.title.orEmpty(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        val filter = item as? Filter ?: continue
        val id = TaskCard.idOf(filter) ?: continue
        val flip = {
            if (cards.switch(known, id, id !in on)) on = cards.on else full = true
        }
        FamilyCard(
            title = filter.title,
            onClick = flip,
            trailing = { Switch(checked = id in on, onCheckedChange = { flip() }) },
        )
    }
    if (full) {
        AlertDialog(
            onDismissRequest = { full = false },
            text = { Text(CardSwitches.FULL) },
            confirmButton = { TextButton(onClick = { full = false }) { Text("OK") } },
        )
    }
}
