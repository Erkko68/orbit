package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_add
import orbit.shared.generated.resources.ic_remove
import org.jetbrains.compose.resources.painterResource

private val SignSize = 24.dp
private val SignIcon = 16.dp

/** Which way money goes for the person of a row: they get it back, or they owe it. */
enum class OrbitAmountSign { Plus, Minus }

/**
 * A row of an [OrbitGroup] about money, as Tricount lists it: [title] over [supporting], if any, the [amount] at the end,
 * and a [leading] face when it is about a person. A [sign] says which way a balance goes, as [OrbitAmount] shows it.
 * Tapping the row opens it when [onClick] is set. [done] tints it as a ticked row: money that has already moved, such as
 * a reimbursement in the ledger.
 */
@Composable
fun OrbitAmountRow(
    title: String,
    supporting: String?,
    amount: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    sign: OrbitAmountSign? = null,
    done: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    OrbitGroupRow(modifier.semantics(mergeDescendants = true) {}, onClick = onClick, done = done) {
        leading?.invoke()
        // A long name or a large text size takes the whole width: the amount then goes under it, never squeezing it.
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(OrbitSpacing.xs),
        ) {
            Column(Modifier.padding(vertical = OrbitSpacing.xs)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supporting != null) Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OrbitAmount(amount, sign, Modifier.align(Alignment.CenterVertically).padding(end = OrbitSpacing.xs))
        }
    }
}

/**
 * An [amount] in the data type. With a [sign] a small disc follows it, teal with a plus for money to get back and coral
 * with a minus for money owed, so colour never says it alone.
 */
@Composable
fun OrbitAmount(amount: String, sign: OrbitAmountSign?, modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = amount, style = OrbitTheme.data.large, color = MaterialTheme.colorScheme.onSurface, softWrap = false)
        sign?.let { AmountSign(it) }
    }
}

@Composable
private fun AmountSign(sign: OrbitAmountSign) {
    val plus = sign == OrbitAmountSign.Plus
    val colors = OrbitTheme.colors
    Box(
        Modifier.size(SignSize).background(if (plus) colors.credit else colors.debit, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (plus) Res.drawable.ic_add else Res.drawable.ic_remove),
            contentDescription = null,
            modifier = Modifier.size(SignIcon),
            tint = Ink,
        )
    }
}
