package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DirectorySort
import com.example.data.DuplicateMatch
import com.example.data.Guest
import com.example.data.Homestay
import com.example.data.HomestayRepository
import com.example.data.ImportBundle
import com.example.data.LanguagePreferences
import com.example.data.RecordFilter
import com.example.data.SearchUtils
import com.example.data.SpreadsheetImporter
import com.example.data.Visit
import com.example.i18n.AppLanguage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomestayUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
    val homestay: Homestay? = null,
    val guests: List<Guest> = emptyList(),
    val visits: List<Visit> = emptyList(),
    val searchQuery: String = "",
    val searchFilter: RecordFilter = RecordFilter.ALL,
    val directoryQuery: String = "",
    val directoryCityFilter: String? = null,
    val directoryYearFilter: String? = null,
    val directoryRecordFilter: RecordFilter = RecordFilter.ALL,
    val directorySort: DirectorySort = DirectorySort.RECENT,
    val duplicateMatches: List<DuplicateMatch> = emptyList(),
    val lastSavedGuestId: String? = null,
    val language: AppLanguage = AppLanguage.EN,
    val userDisplayName: String = "",
    val userEmail: String = ""
) {
    val visitsByGuestId: Map<String, List<Visit>>
        get() = visits.groupBy { it.guestId }
            .mapValues { (_, list) -> list.sortedByDescending { it.checkInDate } }

    val recentVisits: List<Visit>
        get() = visits.sortedWith(
            compareByDescending<Visit> { it.checkInDate }
                .thenByDescending { it.createdAt?.seconds ?: 0L }
        ).take(8)

    val hasDemoData: Boolean
        get() = guests.any { it.sampleData } || visits.any { it.sampleData }

    val realGuestCount: Int
        get() = guests.count { !it.sampleData }

    val demoGuestCount: Int
        get() = guests.count { it.sampleData }

    val realVisitCount: Int
        get() = visits.count { !it.sampleData }

    val repeatVisitorCount: Int
        get() = guests.count { !it.sampleData && it.visitCount >= 2L }.let { real ->
            if (real > 0 || !hasDemoData) real else guests.count { it.visitCount >= 2L }
        }

    val totalRevenue: Long
        get() = visits.filter { !it.sampleData }.sumOf { it.billAmount }

    val revenueByYear: Map<String, Long>
        get() = visits
            .filter { !it.sampleData && it.checkInDate.length >= 4 }
            .groupBy { it.checkInDate.take(4) }
            .mapValues { (_, list) -> list.sumOf { it.billAmount } }
            .toSortedMap(compareByDescending { it })

    val uniqueYears: List<String>
        get() = visits
            .filter { it.checkInDate.length >= 4 }
            .map { it.checkInDate.take(4) }
            .distinct()
            .sortedDescending()

    val uniqueCities: List<String>
        get() = SearchUtils.extractUniqueCities(guests)

    val searchResults: List<Guest>
        get() = SearchUtils.filterGuests(
            guests = guests,
            visitsByGuestId = visitsByGuestId,
            rawQuery = searchQuery,
            recordFilter = searchFilter
        ).sortedByDescending { it.lastVisitDate }

    val directoryResults: List<Guest>
        get() {
            val filtered = SearchUtils.filterGuests(
                guests = guests,
                visitsByGuestId = visitsByGuestId,
                rawQuery = directoryQuery,
                recordFilter = directoryRecordFilter,
                cityFilter = directoryCityFilter,
                yearFilter = directoryYearFilter
            )
            return when (directorySort) {
                DirectorySort.RECENT -> filtered.sortedByDescending { it.lastVisitDate }
                DirectorySort.MOST_VISITS -> filtered.sortedWith(
                    compareByDescending<Guest> { it.visitCount }
                        .thenByDescending { it.totalBillAmount }
                        .thenByDescending { it.lastVisitDate }
                )
                DirectorySort.HIGHEST_BILL -> filtered.sortedWith(
                    compareByDescending<Guest> { it.totalBillAmount }
                        .thenByDescending { it.visitCount }
                        .thenByDescending { it.lastVisitDate }
                )
                DirectorySort.NAME -> filtered.sortedBy { it.name.lowercase() }
            }
        }
}

class HomestayViewModel(
    private val appContext: Context,
    private val repository: HomestayRepository,
    private val languagePreferences: LanguagePreferences,
    val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        HomestayUiState(
            userDisplayName = userDisplayName.ifBlank { "Family Host" },
            userEmail = userEmail
        )
    )
    val uiState: StateFlow<HomestayUiState> = _uiState.asStateFlow()

    private var dataObserveJob: Job? = null

    init {
        viewModelScope.launch {
            languagePreferences.languageFlow.collect { lang ->
                _uiState.update { it.copy(language = lang) }
            }
        }
        bootstrap()
    }

    fun bootstrap() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val currentLang = try {
                languagePreferences.languageFlow.first()
            } catch (_: Exception) {
                AppLanguage.EN
            }
            val result = repository.bootstrapUserAndHomestay(
                context = appContext,
                uid = currentUserId,
                displayName = userDisplayName,
                email = userEmail,
                preferredLanguageCode = currentLang.code
            )
            result.fold(
                onSuccess = { (homestay, autoImported) ->
                    _uiState.update {
                        it.copy(
                            homestay = homestay,
                            feedbackMessage = if (autoImported) {
                                "Loaded Riddhi Home Stay (2023–2026) guest records."
                            } else {
                                it.feedbackMessage
                            }
                        )
                    }
                    startObserving(homestay.id)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.localizedMessage ?: "Unable to connect to your family guest book."
                        )
                    }
                }
            )
        }
    }

    private fun startObserving(homestayId: String) {
        dataObserveJob?.cancel()
        dataObserveJob = viewModelScope.launch {
            combine(
                repository.observeHomestay(homestayId),
                repository.observeGuests(homestayId, currentUserId),
                repository.observeVisits(homestayId, currentUserId)
            ) { homestay, guests, visits ->
                Triple(homestay, guests, visits)
            }.catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = rootError.localizedMessage ?: "Error syncing guest records."
                    )
                }
            }.collect { (homestay, guests, visits) ->
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        errorMessage = null,
                        homestay = homestay ?: current.homestay,
                        guests = guests,
                        visits = visits
                    )
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateSearchFilter(filter: RecordFilter) {
        _uiState.update { it.copy(searchFilter = filter) }
    }

    fun updateDirectoryQuery(query: String) {
        _uiState.update { it.copy(directoryQuery = query) }
    }

    fun updateDirectoryCityFilter(city: String?) {
        _uiState.update { it.copy(directoryCityFilter = city) }
    }

    fun updateDirectoryYearFilter(year: String?) {
        _uiState.update { it.copy(directoryYearFilter = year) }
    }

    fun updateDirectoryRecordFilter(filter: RecordFilter) {
        _uiState.update { it.copy(directoryRecordFilter = filter) }
    }

    fun updateDirectorySort(sort: DirectorySort) {
        _uiState.update { it.copy(directorySort = sort) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearLastSavedGuest() {
        _uiState.update { it.copy(lastSavedGuestId = null) }
    }

    fun dismissDuplicates() {
        _uiState.update { it.copy(duplicateMatches = emptyList()) }
    }

    /**
     * Checks for similar existing guests before creating a new guest profile.
     * Returns true if potential duplicates were found (user must explicitly choose).
     */
    fun checkDuplicates(
        name: String,
        familyName: String,
        marathiName: String,
        city: String,
        phone: String
    ): Boolean {
        val matches = SearchUtils.findPotentialDuplicates(
            existingGuests = _uiState.value.guests,
            name = name,
            familyName = familyName,
            marathiName = marathiName,
            city = city,
            phone = phone
        )
        _uiState.update { it.copy(duplicateMatches = matches) }
        return matches.isNotEmpty()
    }

    fun saveNewGuestAndVisit(
        name: String,
        familyName: String,
        nameMarathi: String,
        city: String,
        phone: String,
        checkInDate: String,
        checkOutDate: String,
        guestCount: Long,
        billAmount: Long,
        notes: String,
        onSaved: (String) -> Unit
    ) {
        val homestay = _uiState.value.homestay ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, duplicateMatches = emptyList()) }
            val result = repository.addNewGuestAndVisit(
                homestay = homestay,
                name = name,
                familyName = familyName,
                nameMarathi = nameMarathi,
                city = city,
                phone = phone,
                checkInDate = checkInDate,
                checkOutDate = checkOutDate,
                guestCount = guestCount,
                billAmount = billAmount,
                notes = notes
            )
            result.fold(
                onSuccess = { guestId ->
                    _uiState.update { it.copy(isSaving = false, lastSavedGuestId = guestId) }
                    onSaved(guestId)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Failed to save visit."
                        )
                    }
                }
            )
        }
    }

    fun saveVisitForExistingGuest(
        guest: Guest,
        checkInDate: String,
        checkOutDate: String,
        guestCount: Long,
        billAmount: Long,
        notes: String,
        onSaved: (String) -> Unit
    ) {
        val homestay = _uiState.value.homestay ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, duplicateMatches = emptyList()) }
            val result = repository.addVisitToExistingGuest(
                homestay = homestay,
                guest = guest,
                checkInDate = checkInDate,
                checkOutDate = checkOutDate,
                guestCount = guestCount,
                billAmount = billAmount,
                notes = notes
            )
            result.fold(
                onSuccess = { guestId ->
                    _uiState.update { it.copy(isSaving = false, lastSavedGuestId = guestId) }
                    onSaved(guestId)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Failed to add visit."
                        )
                    }
                }
            )
        }
    }

    fun updateGuestDetails(
        guest: Guest,
        name: String,
        familyName: String,
        nameMarathi: String,
        city: String,
        phone: String,
        notes: String
    ) {
        val homestay = _uiState.value.homestay ?: return
        val linkedVisits = _uiState.value.visitsByGuestId[guest.id].orEmpty()
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.updateGuestDetails(
                homestayId = homestay.id,
                guest = guest,
                linkedVisits = linkedVisits,
                name = name,
                familyName = familyName,
                nameMarathi = nameMarathi,
                city = city,
                phone = phone,
                notes = notes
            )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, feedbackMessage = "Guest details updated") }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Failed to update guest."
                        )
                    }
                }
            )
        }
    }

    fun updateVisit(
        guest: Guest,
        visit: Visit,
        checkInDate: String,
        checkOutDate: String,
        guestCount: Long,
        billAmount: Long,
        notes: String
    ) {
        val homestay = _uiState.value.homestay ?: return
        val allGuestVisits = _uiState.value.visitsByGuestId[guest.id].orEmpty()
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.updateVisit(
                homestayId = homestay.id,
                guest = guest,
                visit = visit,
                allGuestVisits = allGuestVisits,
                checkInDate = checkInDate,
                checkOutDate = checkOutDate,
                guestCount = guestCount,
                billAmount = billAmount,
                notes = notes
            )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, feedbackMessage = "Visit updated") }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Failed to update visit."
                        )
                    }
                }
            )
        }
    }

    fun deleteVisit(guest: Guest, visit: Visit) {
        val homestay = _uiState.value.homestay ?: return
        val remaining = _uiState.value.visitsByGuestId[guest.id].orEmpty()
            .filterNot { it.id == visit.id }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.deleteVisit(homestay.id, guest, visit, remaining)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, feedbackMessage = "Visit removed") }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Failed to remove visit."
                        )
                    }
                }
            )
        }
    }

    fun deleteGuest(guest: Guest, onDeleted: () -> Unit) {
        val homestay = _uiState.value.homestay ?: return
        val linked = _uiState.value.visitsByGuestId[guest.id].orEmpty()
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.deleteGuestAndVisits(homestay.id, guest, linked)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, feedbackMessage = "Guest profile deleted") }
                    onDeleted()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Failed to delete guest."
                        )
                    }
                }
            )
        }
    }

    fun updateHomestayName(newName: String) {
        val homestay = _uiState.value.homestay ?: return
        viewModelScope.launch {
            val result = repository.updateHomestayName(homestay.id, newName)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(feedbackMessage = "Homestay name updated") }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.localizedMessage ?: "Failed to update name.")
                    }
                }
            )
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            languagePreferences.setLanguage(language)
            repository.saveLanguagePreference(
                uid = currentUserId,
                homestayId = _uiState.value.homestay?.id,
                languageCode = language.code
            )
        }
    }

    fun addFamilyEmail(email: String) {
        val state = _uiState.value
        val homestay = state.homestay ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.addFamilyEmail(homestay, state.guests, state.visits, email)
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(isSaving = false, feedbackMessage = "Authorized email added for family sharing")
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Could not add family email."
                        )
                    }
                }
            )
        }
    }

    fun removeFamilyEmail(email: String) {
        val state = _uiState.value
        val homestay = state.homestay ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.removeFamilyEmail(homestay, state.guests, state.visits, email)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, feedbackMessage = "Email removed") }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Could not remove email."
                        )
                    }
                }
            )
        }
    }

    fun loadDemoData(successMessage: String) {
        val homestay = _uiState.value.homestay ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.loadDemoData(homestay)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, feedbackMessage = successMessage) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Could not load demo data."
                        )
                    }
                }
            )
        }
    }

    fun clearDemoData(successMessage: String) {
        val state = _uiState.value
        val homestay = state.homestay ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.clearDemoData(homestay.id, state.guests, state.visits)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, feedbackMessage = successMessage) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Could not clear demo data."
                        )
                    }
                }
            )
        }
    }

    fun importBundledRiddhiRecords(successFormatter: (Int, Int) -> String) {
        val homestay = _uiState.value.homestay ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val bundle = try {
                withContext(Dispatchers.IO) {
                    SpreadsheetImporter.loadBundledRiddhiRecords(appContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = e.localizedMessage ?: "Could not load bundled records."
                    )
                }
                return@launch
            }
            importBundleInternal(homestay, bundle, successFormatter)
        }
    }

    fun importCsvUri(
        uri: Uri,
        emptyErrorMessage: String,
        readingErrorMessage: String,
        successFormatter: (Int, Int) -> String
    ) {
        val homestay = _uiState.value.homestay ?: return
        val existingGuests = _uiState.value.guests
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val bundle = try {
                withContext(Dispatchers.IO) {
                    SpreadsheetImporter.parseCsvUri(appContext, uri, existingGuests)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, errorMessage = readingErrorMessage) }
                return@launch
            }
            if (bundle.visits.isEmpty()) {
                _uiState.update { it.copy(isSaving = false, errorMessage = emptyErrorMessage) }
                return@launch
            }
            importBundleInternal(homestay, bundle, successFormatter)
        }
    }

    private suspend fun importBundleInternal(
        homestay: Homestay,
        bundle: ImportBundle,
        successFormatter: (Int, Int) -> String
    ) {
        val result = repository.importBundle(homestay, bundle)
        result.fold(
            onSuccess = { (guestCount, visitCount) ->
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        feedbackMessage = successFormatter(guestCount, visitCount)
                    )
                }
            },
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = error.localizedMessage ?: "Could not import spreadsheet records."
                    )
                }
            }
        )
    }

    override fun onCleared() {
        super.onCleared()
        dataObserveJob?.cancel()
    }
}
