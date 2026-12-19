package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val activeHomestayId: String = "",
    val language: String = "en",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Homestay(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "Our Family Homestay",
    val memberUids: List<String> = emptyList(),
    val allowedEmails: List<String> = emptyList(),
    val defaultLanguage: String = "en",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Guest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val memberUids: List<String> = emptyList(),
    val allowedEmails: List<String> = emptyList(),
    val name: String = "",
    val familyName: String = "",
    val nameMarathi: String = "",
    val city: String = "",
    val phone: String = "",
    val notes: String = "",
    val sampleData: Boolean = false,
    val visitCount: Long = 0L,
    val totalBillAmount: Long = 0L,
    val lastVisitDate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val repeatVisitor: Boolean
        get() = visitCount >= 2L
}

@Keep
@IgnoreExtraProperties
data class Visit(
    @DocumentId val id: String = "",
    val userId: String = "",
    val memberUids: List<String> = emptyList(),
    val allowedEmails: List<String> = emptyList(),
    val guestId: String = "",
    val guestName: String = "",
    val guestCity: String = "",
    val checkInDate: String = "",
    val checkOutDate: String = "",
    val guestCount: Long = 1L,
    val billAmount: Long = 0L,
    val notes: String = "",
    val sampleData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class DuplicateReason {
    PHONE_MATCH,
    NAME_MATCH,
    FAMILY_CITY_MATCH
}

data class DuplicateMatch(
    val guest: Guest,
    val reason: DuplicateReason
)

enum class RecordFilter {
    ALL,
    REAL_ONLY,
    DEMO_ONLY,
    REPEAT_ONLY
}

enum class DirectorySort {
    RECENT,
    MOST_VISITS,
    HIGHEST_BILL,
    NAME
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
