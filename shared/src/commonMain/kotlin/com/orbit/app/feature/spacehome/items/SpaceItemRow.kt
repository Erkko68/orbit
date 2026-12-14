package com.orbit.app.feature.spacehome.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.orbit.app.core.designsystem.component.OrbitButton
import com.orbit.app.core.designsystem.component.OrbitExpandableRow
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.feature.item.ui.face
import com.orbit.app.feature.item.ui.itemDueLabel
import com.orbit.app.feature.item.ui.itemRecurrenceLabel
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.item_details
import orbit.shared.generated.resources.item_next_up
import orbit.shared.generated.resources.item_open_list
import orbit.shared.generated.resources.space_item_entry_count
import org.jetbrains.compose.resources.stringResource

/**
 * An item as a row of Tasks or of what is completed, a task or a list alike: what, [label], and who has it. A tap opens
 * the row in place with the rest: its description, how it repeats and what a list still needs, then its [action], such
 * as marking it done, and the way into the item. A list has no action: it finishes by ticking its entries (ADR 0008).
 */
@Composable
internal fun SpaceItemRow(
    item: SpaceItem,
    label: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    action: String?,
    onAction: () -> Unit,
    actionEnabled: Boolean,
    modifier: Modifier = Modifier,
    overdue: Boolean = false,
) {
    OrbitExpandableRow(
        title = item.title,
        expanded = expanded,
        onToggle = onToggle,
        modifier = modifier,
        label = label,
        faces = item.faces.map { it.face() },
        done = item.done,
        overdue = overdue,
    ) {
        SpaceItemDetails(item)
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm)) {
            val acts = action != null && item.checklist == null
            if (acts) OrbitButton(action, onAction, Modifier.weight(1f), enabled = actionEnabled)
            OrbitTonalButton(
                stringResource(if (item.checklist == null) Res.string.item_details else Res.string.item_open_list),
                onOpen,
                if (acts) Modifier else Modifier.weight(1f),
            )
        }
    }
}

/** What an opened row says of the item, before its actions: its description, its repeat and the entries left. */
@Composable
internal fun SpaceItemDetails(item: SpaceItem) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    item.description?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = DETAIL_LINES, overflow = TextOverflow.Ellipsis)
    }
    item.recurrence?.let { recurrence ->
        val repeat = itemRecurrenceLabel(recurrence)
        val next = item.nextUp?.let { stringResource(Res.string.item_next_up, it) }
        Text(listOfNotNull(repeat, next).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = quiet)
    }
    item.checklist?.left?.takeIf { it.isNotEmpty() }?.let { left ->
        Text(
            left.joinToString(", "),
            style = MaterialTheme.typography.bodyMedium,
            color = quiet,
            maxLines = DETAIL_LINES,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** When the item is due, with the time if it has one, and how far along a list is. [sayDay] is off under its day. */
@Composable
internal fun spaceItemLabel(item: SpaceItem, today: LocalDate?, sayDay: Boolean = true): String? = listOfNotNull(
    item.dueDate?.takeIf { sayDay }?.let { itemDueLabel(it, today) },
    item.dueTime?.toString(),
    item.checklist?.let { stringResource(Res.string.space_item_entry_count, it.total - it.left.size, it.total) },
).joinToString(" · ").ifEmpty { null }

private const val DETAIL_LINES = 3
