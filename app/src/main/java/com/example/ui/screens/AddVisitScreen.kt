package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.Guest
import com.example.data.SearchUtils
import com.example.i18n.LocalAppStrings
import com.example.ui.HomestayUiState
import com.example.ui.components.DuplicateCheckDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddVisitScreen(
    uiState: HomestayUiState,
    preselectedGuest: Guest?,
    onClearPreselectedGuest: () -> Unit,
    onCheckDuplicates: (name: String, family: String, marathi: String, city: String, phone: String) -> Boolean,
    onDismissDuplicates: () -> Unit,
    onSaveNewGuestAndVisit: (
        name: String,
        family: String,
        marathi: String,
        city: String,
        phone: String,
        checkIn: String,
        checkOut: String,
        count: Long,
        billAmount: Long,
        notes: String,
        onSaved: (String) -> Unit
    ) -> Unit,
    onSaveVisitForExistingGuest: (
        guest: Guest,
        checkIn: String,
        checkOut: String,
        count: Long,
        billAmount: Long,
        notes: String,
        onSaved: (String) -> Unit
    ) -> Unit,
    onViewSavedProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current

    var name by remember(preselectedGuest?.id) { mutableStateOf(preselectedGuest?.name.orEmpty()) }
    var familyName by remember(preselectedGuest?.id) { mutableStateOf(preselectedGuest?.familyName.orEmpty()) }
    var marathiName by remember(preselectedGuest?.id) { mutableStateOf(preselectedGuest?.nameMarathi.orEmpty()) }
    var city by remember(preselectedGuest?.id) { mutableStateOf(preselectedGuest?.city.orEmpty()) }
    var phone by remember(preselectedGuest?.id) { mutableStateOf(preselectedGuest?.phone.orEmpty()) }
    var checkInDate by remember { mutableStateOf(SearchUtils.todayIso()) }
    var checkOutDate by remember { mutableStateOf(SearchUtils.addDaysIso(SearchUtils.todayIso(), 2)) }
    var guestCount by remember { mutableLongStateOf(2L) }
    var billAmountInput by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var savedGuestId by remember { mutableStateOf<String?>(null) }
    val parsedBillAmount = billAmountInput.filter { it.isDigit() }.toLongOrNull() ?: 0L

    var showCheckInPicker by remember { mutableStateOf(false) }
    var showCheckOutPicker by remember { mutableStateOf(false) }

    if (showCheckInPicker) {
        IsoDatePickerDialog(
            initialIso = checkInDate,
            onDismiss = { showCheckInPicker = false },
            onDateSelected = { selected ->
                checkInDate = selected
                if (checkOutDate < selected) {
                    checkOutDate = SearchUtils.addDaysIso(selected, 1)
                }
                showCheckInPicker = false
            }
        )
    }

    if (showCheckOutPicker) {
        IsoDatePickerDialog(
            initialIso = checkOutDate,
            onDismiss = { showCheckOutPicker = false },
            onDateSelected = { selected ->
                checkOutDate = selected
                showCheckOutPicker = false
            }
        )
    }

    // Duplicate Check Dialog — NEVER merges automatically
    if (uiState.duplicateMatches.isNotEmpty()) {
        DuplicateCheckDialog(
            matches = uiState.duplicateMatches,
            onChooseExisting = { existing ->
                onSaveVisitForExistingGuest(
                    existing,
                    checkInDate,
                    checkOutDate,
                    guestCount,
                    parsedBillAmount,
                    notes
                ) { guestId ->
                    savedGuestId = guestId
                }
            },
            onCreateNewAnyway = {
                onSaveNewGuestAndVisit(
                    name,
                    familyName,
                    marathiName,
                    city,
                    phone,
                    checkInDate,
                    checkOutDate,
                    guestCount,
                    parsedBillAmount,
                    notes
                ) { guestId ->
                    savedGuestId = guestId
                }
            },
            onDismiss = onDismissDuplicates
        )
    }

    if (savedGuestId != null) {
        val targetId = savedGuestId!!
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = strings.visitSavedSuccess,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${preselectedGuest?.name ?: name} · ${SearchUtils.formatDisplayDate(checkInDate)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = {
                            savedGuestId = null
                            onViewSavedProfile(targetId)
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("saved_view_profile_button")
                    ) {
                        Text(strings.viewGuestProfile)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            savedGuestId = null
                            name = ""
                            familyName = ""
                            marathiName = ""
                            city = ""
                            phone = ""
                            billAmountInput = ""
                            notes = ""
                            guestCount = 2L
                            checkInDate = SearchUtils.todayIso()
                            checkOutDate = SearchUtils.addDaysIso(SearchUtils.todayIso(), 2)
                            onClearPreselectedGuest()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("saved_add_another_button")
                    ) {
                        Text(strings.addAnotherVisit)
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text(
                text = strings.addVisitTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = strings.addVisitSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (preselectedGuest != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.addingVisitForPrefix,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        val preCity = preselectedGuest.city.ifBlank { strings.cityNotAddedYet }
                        Text(
                            text = "${preselectedGuest.name} ($preCity)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    TextButton(onClick = onClearPreselectedGuest) {
                        Text(strings.changeGuest)
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (preselectedGuest == null) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; validationError = null },
                        label = { Text(strings.guestNameField) },
                        placeholder = { Text(strings.guestNameHint) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_visit_name_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = familyName,
                            onValueChange = { familyName = it },
                            label = { Text(strings.familyNameLabel) },
                            placeholder = { Text(strings.familyNameHint) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = marathiName,
                            onValueChange = { marathiName = it },
                            label = { Text(strings.marathiNameLabel) },
                            placeholder = { Text(strings.marathiNameHint) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it; validationError = null },
                        label = { Text(strings.cityField) },
                        placeholder = { Text(strings.cityHint) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_visit_city_input")
                    )

                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("${strings.phoneField} (${strings.optionalTag})") },
                        placeholder = { Text(strings.phoneHint) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_visit_phone_input")
                    )
                }

                // Check-in / Check-out date selectors (tap opens M3 DatePicker)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DateSelectorBox(
                        label = strings.checkInLabel,
                        displayValue = SearchUtils.formatDisplayDate(checkInDate),
                        onClick = { showCheckInPicker = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_visit_checkin_button")
                    )
                    DateSelectorBox(
                        label = strings.checkOutLabel,
                        displayValue = SearchUtils.formatDisplayDate(checkOutDate),
                        onClick = { showCheckOutPicker = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_visit_checkout_button")
                    )
                }

                // Number of guests stepper (large 48.dp touch targets)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = strings.guestsCountLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = strings.nightsLabel(SearchUtils.calculateNights(checkInDate, checkOutDate)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = { if (guestCount > 1L) guestCount -= 1L },
                                enabled = guestCount > 1L,
                                modifier = Modifier.testTag("add_visit_guests_minus")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease guests")
                            }
                            Text(
                                text = guestCount.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.width(32.dp),
                                textAlign = TextAlign.Center
                            )
                            FilledTonalIconButton(
                                onClick = { if (guestCount < 50L) guestCount += 1L },
                                enabled = guestCount < 50L,
                                modifier = Modifier.testTag("add_visit_guests_plus")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase guests")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = billAmountInput,
                    onValueChange = { raw -> billAmountInput = raw.filter { it.isDigit() }.take(8) },
                    label = { Text("${strings.billAmountField} (${strings.optionalTag})") },
                    placeholder = { Text(strings.billAmountHint) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_visit_bill_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("${strings.visitNotesField} (${strings.optionalTag})") },
                    placeholder = { Text(strings.visitNotesHint) },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_visit_notes_input")
                )

                if (validationError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        Button(
            onClick = {
                validationError = null
                if (checkOutDate < checkInDate) {
                    validationError = strings.checkDatesError
                    return@Button
                }
                if (preselectedGuest != null) {
                    onSaveVisitForExistingGuest(
                        preselectedGuest,
                        checkInDate,
                        checkOutDate,
                        guestCount,
                        parsedBillAmount,
                        notes
                    ) { guestId ->
                        savedGuestId = guestId
                    }
                } else {
                    if (name.trim().isEmpty()) {
                        validationError = strings.requiredNameError
                        return@Button
                    }
                    val hasDupes = onCheckDuplicates(name, familyName, marathiName, city, phone)
                    if (!hasDupes) {
                        onSaveNewGuestAndVisit(
                            name,
                            familyName,
                            marathiName,
                            city,
                            phone,
                            checkInDate,
                            checkOutDate,
                            guestCount,
                            parsedBillAmount,
                            notes
                        ) { guestId ->
                            savedGuestId = guestId
                        }
                    }
                }
            },
            enabled = !uiState.isSaving,
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .testTag("save_visit_button")
        ) {
            if (uiState.isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.5.dp
                )
            } else {
                Text(
                    text = strings.saveVisitButton,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
fun DateSelectorBox(
    label: String,
    displayValue: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = displayValue,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsoDatePickerDialog(
    initialIso: String,
    onDismiss: () -> Unit,
    onDateSelected: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val initialMillis = remember(initialIso) {
        try {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(initialIso)?.time
        } catch (_: Exception) {
            null
        }
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis != null) {
                        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        onDateSelected(fmt.format(Date(millis)))
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    ) {
        DatePicker(state = state)
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline
)
