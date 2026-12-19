package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.DirectorySort
import com.example.data.Guest
import com.example.data.RecordFilter
import com.example.i18n.LocalAppStrings
import com.example.ui.HomestayUiState
import com.example.ui.components.GuestSummaryCard

@Composable
fun DirectoryScreen(
    uiState: HomestayUiState,
    onQueryChange: (String) -> Unit,
    onCityFilterChange: (String?) -> Unit,
    onYearFilterChange: (String?) -> Unit,
    onRecordFilterChange: (RecordFilter) -> Unit,
    onSortChange: (DirectorySort) -> Unit,
    onOpenGuestProfile: (String) -> Unit,
    onUpdateGuest: (Guest, String, String, String, String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var editingGuest by remember { mutableStateOf<Guest?>(null) }

    editingGuest?.let { target ->
        EditGuestDialog(
            guest = target,
            onDismiss = { editingGuest = null },
            onSave = { name, family, marathi, city, phone, notes ->
                onUpdateGuest(target, name, family, marathi, city, phone, notes)
                editingGuest = null
            }
        )
    }

    val results = uiState.directoryResults
    val cities = uiState.uniqueCities
    val years = uiState.uniqueYears

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = strings.directoryTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = strings.searchResultsCount(results.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Search input
        item {
            OutlinedTextField(
                value = uiState.directoryQuery,
                onValueChange = onQueryChange,
                placeholder = { Text(strings.directorySearchHint) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (uiState.directoryQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings.close
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("directory_search_input")
            )
        }

        // Record & Repeat visitor filters + sort row
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = uiState.directoryRecordFilter == RecordFilter.ALL,
                        onClick = { onRecordFilterChange(RecordFilter.ALL) },
                        label = { Text(strings.filterAll) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("dir_filter_all")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.directoryRecordFilter == RecordFilter.REPEAT_ONLY,
                        onClick = { onRecordFilterChange(RecordFilter.REPEAT_ONLY) },
                        label = { Text(strings.filterRepeatOnly) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                        ),
                        modifier = Modifier.testTag("dir_filter_repeat")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.directoryRecordFilter == RecordFilter.REAL_ONLY,
                        onClick = { onRecordFilterChange(RecordFilter.REAL_ONLY) },
                        label = { Text(strings.filterRealOnly) },
                        modifier = Modifier.testTag("dir_filter_real")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.directoryRecordFilter == RecordFilter.DEMO_ONLY,
                        onClick = { onRecordFilterChange(RecordFilter.DEMO_ONLY) },
                        label = { Text(strings.filterDemoOnly) },
                        modifier = Modifier.testTag("dir_filter_demo")
                    )
                }
            }
        }

        // Year Filter Chips
        if (years.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = uiState.directoryYearFilter == null,
                            onClick = { onYearFilterChange(null) },
                            label = { Text(strings.allYears) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier.testTag("dir_year_all")
                        )
                    }
                    items(years) { year ->
                        FilterChip(
                            selected = uiState.directoryYearFilter == year,
                            onClick = {
                                onYearFilterChange(if (uiState.directoryYearFilter == year) null else year)
                            },
                            label = { Text(year) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier.testTag("dir_year_$year")
                        )
                    }
                }
            }
        }

        // City Filter Chips
        if (cities.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = uiState.directoryCityFilter == null,
                            onClick = { onCityFilterChange(null) },
                            label = { Text(strings.allCities) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        )
                    }
                    items(cities) { city ->
                        FilterChip(
                            selected = uiState.directoryCityFilter == city,
                            onClick = {
                                onCityFilterChange(if (uiState.directoryCityFilter == city) null else city)
                            },
                            label = { Text(city) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier.testTag("dir_city_${city.lowercase()}")
                        )
                    }
                }
            }
        }

        // Sort Pills
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val sorts = listOf(
                    DirectorySort.RECENT to strings.sortRecent,
                    DirectorySort.MOST_VISITS to strings.sortMostVisits,
                    DirectorySort.HIGHEST_BILL to strings.sortHighestBill,
                    DirectorySort.NAME to strings.sortName
                )
                items(sorts) { (sort, label) ->
                    FilterChip(
                        selected = uiState.directorySort == sort,
                        onClick = { onSortChange(sort) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("dir_sort_${sort.name.lowercase()}")
                    )
                }
            }
        }

        if (results.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Group,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = strings.noMatchesTitle,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = strings.noMatchesSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(results, key = { it.id }) { guest ->
                GuestSummaryCard(
                    guest = guest,
                    onClick = { onOpenGuestProfile(guest.id) },
                    onEditClick = { editingGuest = guest }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}
