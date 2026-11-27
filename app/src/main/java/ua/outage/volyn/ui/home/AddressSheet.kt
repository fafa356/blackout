package ua.outage.volyn.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.ui.theme.AccentColor
import ua.outage.volyn.ui.theme.TextMuted
import ua.outage.volyn.ui.theme.TextPrimary
import ua.outage.volyn.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddressSheet(
    state: HomeScreenState,
    format: FormatScheduleTextUseCase,
    onCityChange: (String) -> Unit,
    onStreetChange: (String) -> Unit,
    onFind: (String, String) -> Unit,
    onHouse: (String) -> Unit,
    onLabel: (String) -> Unit,
    onSave: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (AddressProfile) -> Unit,
    onSwitch: (String) -> Unit,
    onDelete: (String) -> Unit,
    onManualQueue: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = state.addressSheet
    if (!sheetState.open) return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (sheetState.step) {
                AddressStep.LIST -> ListStep(state, format, onAdd, onEdit, onSwitch, onDelete)
                AddressStep.ADD -> AddStep(state, format, onCityChange, onStreetChange, onFind, onManualQueue)
                AddressStep.HOUSE -> HouseStep(state, format, onFind, onHouse)
                AddressStep.NAME -> NameStep(state, format, onLabel, onSave)
            }
        }
    }
}

@Composable
private fun ListStep(
    state: HomeScreenState,
    format: FormatScheduleTextUseCase,
    onAdd: () -> Unit,
    onEdit: (AddressProfile) -> Unit,
    onSwitch: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    Title(format.addressesTitle())
    state.addresses.forEach { address ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSwitch(address.id) }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = address.label.ifBlank { format.streetLine(address) },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (address.id == state.activeAddressId) AccentColor else TextPrimary,
                )
                Text(
                    text = "${address.city} · ${format.streetLine(address)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { onEdit(address) }) {
                Text(text = "⋯", style = MaterialTheme.typography.titleLarge, color = TextSecondary)
            }
            IconButton(onClick = { onDelete(address.id) }) {
                Icon(Icons.Filled.Delete, contentDescription = format.addressDelete(), tint = TextMuted)
            }
        }
    }
    PrimaryButton(text = format.addressAdd(), onClick = onAdd)
}

@Composable
private fun AddStep(
    state: HomeScreenState,
    format: FormatScheduleTextUseCase,
    onCityChange: (String) -> Unit,
    onStreetChange: (String) -> Unit,
    onFind: (String, String) -> Unit,
    onManualQueue: (String) -> Unit,
) {
    val sheet = state.addressSheet
    Title(format.addressPrompt())
    OutlinedTextField(
        value = sheet.city,
        onValueChange = onCityChange,
        label = { Text(format.addressCityHint()) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = sheet.street,
        onValueChange = onStreetChange,
        label = { Text(format.addressStreetHint()) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    PrimaryButton(
        text = format.addressCheck(),
        enabled = !sheet.loading && sheet.city.isNotBlank() && sheet.street.isNotBlank(),
    ) { onFind(sheet.city, sheet.street) }

    sheet.error?.let {
        Text(text = it, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
    }
    // Option A: manual queue is reachable only from "address not found".
    if (sheet.noMatch) {
        Text(text = format.manualQueue(), style = MaterialTheme.typography.labelLarge, color = TextMuted)
        state.queues
            .filter { it.operator == OperatorId.VOLYNOBLENERGO }
            .sortedBy { it.code }
            .forEach { queue ->
                Text(
                    text = format.queueLabel(queue.code),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AccentColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onManualQueue(queue.id) }
                        .padding(vertical = 8.dp),
                )
            }
    }
}

@Composable
private fun HouseStep(
    state: HomeScreenState,
    format: FormatScheduleTextUseCase,
    onFind: (String, String) -> Unit,
    onHouse: (String) -> Unit,
) {
    val sheet = state.addressSheet
    Title(format.addressHouseHint())
    sheet.candidates.forEach { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onHouse(row.houses.firstOrNull().orEmpty()) }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.houses.take(4).joinToString(", "),
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = row.queueId?.substringAfter(':')?.let(format::queueLabel)
                    ?: format.addressExempt(),
                style = MaterialTheme.typography.labelLarge,
                color = if (row.queueId == null) TextMuted else AccentColor,
            )
        }
    }
    if (sheet.candidates.isEmpty()) {
        Text(text = format.addressNotFound(), style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
        TextButton(onClick = { onFind(sheet.city, sheet.street) }) {
            Text(text = format.addressCheck())
        }
    }
}

@Composable
private fun NameStep(
    state: HomeScreenState,
    format: FormatScheduleTextUseCase,
    onLabel: (String) -> Unit,
    onSave: () -> Unit,
) {
    val sheet = state.addressSheet
    Title(format.addressSave())
    OutlinedTextField(
        value = sheet.label,
        onValueChange = onLabel,
        label = { Text(format.addressNameHint()) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val summary = listOfNotNull(
        sheet.city.takeIf { it.isNotBlank() },
        "${sheet.street}, ${sheet.house}".takeIf { sheet.street.isNotBlank() },
        sheet.manualQueueId?.substringAfter(':')?.let(format::queueLabel),
    ).joinToString(" · ")
    Text(text = summary, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
    sheet.error?.let {
        Text(text = it, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
    }
    PrimaryButton(text = format.addressSave(), onClick = onSave)
}

@Composable
private fun Title(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
}

@Composable
private fun PrimaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentColor,
            contentColor = Color(0xFF000000),
        ),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}
