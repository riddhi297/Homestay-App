package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min

object SearchUtils {

    private fun normalize(text: String): String =
        text.trim()
            .lowercase(Locale.getDefault())
            .replace(Regex("\\s+"), " ")

    private fun digitsOnly(phone: String): String =
        phone.filter { it.isDigit() }

    /**
     * Normal search matching guest name, Marathi name, family surname, city, phone number,
     * notes, or any linked visit date (YYYY-MM-DD / year / month prefix).
     */
    fun filterGuests(
        guests: List<Guest>,
        visitsByGuestId: Map<String, List<Visit>>,
        rawQuery: String,
        recordFilter: RecordFilter = RecordFilter.ALL,
        cityFilter: String? = null,
        yearFilter: String? = null
    ): List<Guest> {
        val query = normalize(rawQuery)
        val queryDigits = digitsOnly(rawQuery)

        return guests.filter { guest ->
            val passesFilter = when (recordFilter) {
                RecordFilter.ALL -> true
                RecordFilter.REAL_ONLY -> !guest.sampleData
                RecordFilter.DEMO_ONLY -> guest.sampleData
                RecordFilter.REPEAT_ONLY -> guest.visitCount >= 2L
            }
            if (!passesFilter) return@filter false

            if (!cityFilter.isNullOrBlank() && !normalize(guest.city).contains(normalize(cityFilter))) {
                return@filter false
            }

            val guestVisits = visitsByGuestId[guest.id].orEmpty()
            if (!yearFilter.isNullOrBlank()) {
                val hasVisitInYear = guestVisits.any { it.checkInDate.startsWith(yearFilter) } ||
                    guest.lastVisitDate.startsWith(yearFilter)
                if (!hasVisitInYear) return@filter false
            }

            if (query.isEmpty()) return@filter true

            val textMatches = listOf(
                guest.name,
                guest.familyName,
                guest.nameMarathi,
                guest.city,
                guest.notes,
                guest.lastVisitDate,
                guest.totalBillAmount.takeIf { it > 0L }?.toString().orEmpty()
            ).any { normalize(it).contains(query) }

            val phoneMatches = queryDigits.length >= 3 &&
                digitsOnly(guest.phone).contains(queryDigits)

            val dateOrBillMatches = guestVisits.any { visit ->
                normalize(visit.checkInDate).contains(query) ||
                    normalize(visit.checkOutDate).contains(query) ||
                    normalize(visit.notes).contains(query) ||
                    (queryDigits.length >= 3 && visit.billAmount > 0L && visit.billAmount.toString().contains(queryDigits))
            }

            textMatches || phoneMatches || dateOrBillMatches
        }
    }

    /**
     * Duplicate check before creating a new guest profile.
     * Never merges records automatically; returns matches with clear human-readable reason.
     */
    fun findPotentialDuplicates(
        existingGuests: List<Guest>,
        name: String,
        familyName: String,
        marathiName: String,
        city: String,
        phone: String
    ): List<DuplicateMatch> {
        val normName = normalize(name)
        val normFamily = normalize(familyName)
        val normMarathi = normalize(marathiName)
        val normCity = normalize(city)
        val phoneDigits = digitsOnly(phone)

        if (normName.isBlank() && phoneDigits.length < 7) return emptyList()

        val matches = mutableListOf<DuplicateMatch>()
        for (guest in existingGuests) {
            val gPhoneDigits = digitsOnly(guest.phone)
            if (phoneDigits.length >= 7 && gPhoneDigits.length >= 7 &&
                (gPhoneDigits == phoneDigits || gPhoneDigits.takeLast(8) == phoneDigits.takeLast(8))
            ) {
                matches.add(DuplicateMatch(guest, DuplicateReason.PHONE_MATCH))
                continue
            }

            val gName = normalize(guest.name)
            val gMarathi = normalize(guest.nameMarathi)
            val gFamily = normalize(guest.familyName)
            val gCity = normalize(guest.city)

            val marathiMatch = normMarathi.length >= 2 && gMarathi.isNotBlank() &&
                (gMarathi == normMarathi || gMarathi.contains(normMarathi) || normMarathi.contains(gMarathi))

            val exactOrCloseName = normName.length >= 3 && (
                gName == normName ||
                    (gName.contains(normName) && normName.length >= 4) ||
                    (normName.contains(gName) && gName.length >= 4) ||
                    levenshteinSimilarity(gName, normName) >= 0.78
                )

            if (marathiMatch || exactOrCloseName) {
                matches.add(DuplicateMatch(guest, DuplicateReason.NAME_MATCH))
                continue
            }

            val effectiveFamily = normFamily.ifBlank { normName.split(" ").lastOrNull().orEmpty() }
            val guestEffectiveFamily = gFamily.ifBlank { gName.split(" ").lastOrNull().orEmpty() }
            val sameCity = normCity.isNotBlank() && gCity.isNotBlank() &&
                (gCity.contains(normCity) || normCity.contains(gCity))
            if (sameCity && effectiveFamily.length >= 4 &&
                guestEffectiveFamily.equals(effectiveFamily, ignoreCase = true)
            ) {
                matches.add(DuplicateMatch(guest, DuplicateReason.FAMILY_CITY_MATCH))
            }
        }
        return matches.take(5)
    }

    private fun levenshteinSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (abs(a.length - b.length) > 6) return 0.0
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        val maxLen = maxOf(a.length, b.length)
        return 1.0 - (dp[a.length][b.length].toDouble() / maxLen.toDouble())
    }

    fun formatDisplayDate(isoDate: String): String {
        if (isoDate.isBlank()) return "—"
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val parsed: Date? = parser.parse(isoDate)
            if (parsed != null) {
                SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(parsed)
            } else {
                isoDate
            }
        } catch (_: Exception) {
            isoDate
        }
    }

    fun calculateNights(checkInIso: String, checkOutIso: String): Long {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val inDate = parser.parse(checkInIso) ?: return 1L
            val outDate = parser.parse(checkOutIso) ?: return 1L
            val diffMs = outDate.time - inDate.time
            maxOf(1L, TimeUnit.MILLISECONDS.toDays(diffMs))
        } catch (_: Exception) {
            1L
        }
    }

    fun todayIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun addDaysIso(baseIso: String, days: Int): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = parser.parse(baseIso) ?: Date()
            val shifted = Date(date.time + TimeUnit.DAYS.toMillis(days.toLong()))
            parser.format(shifted)
        } catch (_: Exception) {
            todayIso()
        }
    }

    fun extractUniqueCities(guests: List<Guest>): List<String> =
        guests.map { it.city.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { normalize(it) }
            .sortedBy { it.lowercase(Locale.getDefault()) }

    fun formatInr(amount: Long): String {
        val formatter = java.text.NumberFormat.getCurrencyInstance(Locale("en", "IN"))
        formatter.maximumFractionDigits = 0
        return formatter.format(amount)
    }

    fun initialsFor(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> "G"
            parts.size == 1 -> parts[0].take(2).uppercase(Locale.getDefault())
            else -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.getDefault())
        }
    }
}
