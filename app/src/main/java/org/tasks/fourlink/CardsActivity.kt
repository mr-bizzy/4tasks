package org.tasks.fourlink

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tasks.filters.Filter
import org.tasks.filters.FilterListItem
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.injection.ThemedInjectingAppCompatActivity
import org.tasks.themes.TasksSettingsTheme
import javax.inject.Inject

/** "Cards for key pads and pages": a switch for each list and filter, all off until the user says otherwise. */
@AndroidEntryPoint
class CardsActivity : ThemedInjectingAppCompatActivity() {
    @Inject lateinit var cards: TaskCards

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TasksSettingsTheme(theme = tasksTheme.themeBase.index, primary = themeColor.primaryColor) {
                val items by produceState(emptyList<FilterListItem>()) { value = withContext(Dispatchers.IO) { cards.pickerItems() } }
                var on by remember { mutableStateOf(cards.on) }
                var full by remember { mutableStateOf(false) }
                val known = remember(items) { items.filterIsInstance<Filter>().mapNotNull(TaskCard::idOf) }
                FamilyScreen(title = "Cards for key pads and pages", onBack = { finish() }) {
                    FamilyCard(
                        title = null,
                        body = "Switch on a list and our other apps on this phone, such as 4Keys, may show it as a card, on a key " +
                            "pad or a page. A card shows the titles and due dates of the tasks still to do, never the notes, and cannot change " +
                            "anything. No other developer's app can read one.",
                    )
                    for (item in items) {
                        if (item is NavigationDrawerSubheader) {
                            Text(item.title.orEmpty(), style = MaterialTheme.typography.titleSmall)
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
                }
                if (full) {
                    AlertDialog(
                        onDismissRequest = { full = false },
                        text = { Text(CardSwitches.FULL) },
                        confirmButton = { TextButton(onClick = { full = false }) { Text("OK") } },
                    )
                }
            }
        }
    }
}
