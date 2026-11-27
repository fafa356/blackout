package ua.outage.volyn.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.ui.theme.AccentColor
import ua.outage.volyn.ui.theme.LineColor
import ua.outage.volyn.ui.theme.TextPrimary
import ua.outage.volyn.ui.theme.TextSecondary

/** Quick switch between saved places. Hidden when there is only one address. */
@Composable
fun AddressChips(
    addresses: List<AddressProfile>,
    activeId: String?,
    format: FormatScheduleTextUseCase,
    onSwitch: (String) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (addresses.size < 2) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(addresses, key = { it.id }) { address ->
            val selected = address.id == activeId
            AssistChip(
                onClick = { onSwitch(address.id) },
                label = {
                    Text(
                        text = address.label.ifBlank { format.streetLine(address) },
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = if (selected) AccentColor else LineColor,
                    labelColor = if (selected) TextPrimary else TextSecondary,
                ),
            )
        }
        item {
            AssistChip(
                onClick = onAdd,
                label = { Text(text = format.addressAdd(), style = MaterialTheme.typography.labelLarge) },
                leadingIcon = {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = TextSecondary)
                },
                colors = AssistChipDefaults.assistChipColors(containerColor = LineColor),
            )
        }
    }
}
