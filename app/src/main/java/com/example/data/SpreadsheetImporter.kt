package com.example.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.MessageDigest
import java.util.Locale

data class ImportedGuestRecord(
    val id: String,
    val name: String,
    val familyName: String,
    val city: String,
    val phone: String,
    val visitCount: Long,
    val totalBillAmount: Long,
    val lastVisitDate: String
)

data class ImportedVisitRecord(
    val id: String,
    val guestId: String,
    val guestName: String,
    val guestCity: String,
    val date: String,
    val billAmount: Long,
    val guestCount: Long,
    val note: String
)

data class ImportBundle(
    val sourceLabel: String,
    val guests: List<ImportedGuestRecord>,
    val visits: List<ImportedVisitRecord>,
    val totalBill: Long
)

object SpreadsheetImporter {

    private const val BUNDLED_ASSET_NAME = "riddhi_homestay_records.json"

    fun loadBundledRiddhiRecords(context: Context): ImportBundle {
        val jsonText = context.applicationContext.assets
            .open(BUNDLED_ASSET_NAME)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

        val root = JSONObject(jsonText)
        val guestsArr = root.getJSONArray("guests")
        val visitsArr = root.getJSONArray("visits")

        val guests = buildList(guestsArr.length()) {
            for (i in 0 until guestsArr.length()) {
                val obj = guestsArr.getJSONObject(i)
                add(
                    ImportedGuestRecord(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        familyName = obj.optString("familyName", ""),
                        city = obj.optString("city", ""),
                        phone = obj.optString("phone", ""),
                        visitCount = obj.optLong("visitCount", 0L),
                        totalBillAmount = obj.optLong("totalBillAmount", 0L),
                        lastVisitDate = obj.optString("lastVisitDate", "")
                    )
                )
            }
        }

        val visits = buildList(visitsArr.length()) {
            for (i in 0 until visitsArr.length()) {
                val obj = visitsArr.getJSONObject(i)
                add(
                    ImportedVisitRecord(
                        id = obj.getString("id"),
                        guestId = obj.getString("guestId"),
                        guestName = obj.getString("guestName"),
                        guestCity = obj.optString("guestCity", ""),
                        date = obj.getString("date"),
                        billAmount = obj.optLong("bill", 0L),
                        guestCount = 1L,
                        note = obj.optString("note", "")
                    )
                )
            }
        }

        return ImportBundle(
            sourceLabel = "Riddhi Home Stay (2023–2026)",
            guests = guests,
            visits = visits,
            totalBill = root.optLong("totalBill", visits.sumOf { it.billAmount })
        )
    }

    /**
     * Parses a user-selected CSV file (like future yearly Riddhi Home Stay sheets) using
     * RFC-4180 quote handling. Auto-detects Booking Date / Name / Bill / City / Phone columns.
     */
    fun parseCsvUri(context: Context, uri: Uri, existingGuests: List<Guest>): ImportBundle {
        val rawLines = context.contentResolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readLines()
        }.orEmpty()

        val rows = rawLines.map { parseCsvLine(it) }.filter { row -> row.any { it.isNotBlank() } }
        var dateIdx = 1
        var nameIdx = 2
        var billIdx = 3
        var cityIdx = -1
        var phoneIdx = -1
        var notesIdx = -1
        var srIdx = 0
        var startRow = 0

        for (i in rows.indices.take(5)) {
            val lower = rows[i].map { it.trim().lowercase(Locale.getDefault()) }
            val hasDateHeader = lower.any { it.contains("date") }
            val hasNameHeader = lower.any { it.contains("name") || it.contains("customer") || it.contains("guest") }
            if (hasDateHeader && hasNameHeader) {
                srIdx = lower.indexOfFirst { it.contains("sr") || it.contains("sno") }
                dateIdx = lower.indexOfFirst { it.contains("date") }
                nameIdx = lower.indexOfFirst { it.contains("name") || it.contains("customer") || it.contains("guest") }
                billIdx = lower.indexOfFirst { it.contains("bill") || it.contains("amount") || it.contains("total") }
                cityIdx = lower.indexOfFirst { it.contains("city") || it.contains("town") || it.contains("place") }
                phoneIdx = lower.indexOfFirst { it.contains("phone") || it.contains("mobile") || it.contains("contact") }
                notesIdx = lower.indexOfFirst { it.contains("note") || it.contains("remark") }
                startRow = i + 1
                break
            }
        }

        val existingByNormName = existingGuests.associateBy { normalize(it.name) }
        val guestAccumulator = linkedMapOf<String, MutableGuestAcc>()
        val visits = mutableListOf<ImportedVisitRecord>()

        for (i in startRow until rows.size) {
            val row = rows[i]
            val dateRaw = row.getOrNull(dateIdx)?.trim().orEmpty()
            val nameRaw = row.getOrNull(nameIdx)?.trim().orEmpty()
            if (dateRaw.isEmpty() || nameRaw.isEmpty()) continue
            if (nameRaw.lowercase(Locale.getDefault()).startsWith("total")) continue
            if (dateRaw.lowercase(Locale.getDefault()).startsWith("total")) continue

            val isoDate = parseFlexibleDate(dateRaw) ?: continue
            val cleanName = nameRaw.replace(Regex("\\s+"), " ").trim()
            val norm = normalize(cleanName)
            val bill = row.getOrNull(billIdx)
                ?.replace(",", "")
                ?.replace("₹", "")
                ?.trim()
                ?.toDoubleOrNull()
                ?.toLong()
                ?.coerceAtLeast(0L) ?: 0L
            val city = if (cityIdx >= 0) row.getOrNull(cityIdx)?.trim().orEmpty().take(100) else ""
            val phone = if (phoneIdx >= 0) row.getOrNull(phoneIdx)?.trim().orEmpty().take(30) else ""
            val sr = if (srIdx >= 0) row.getOrNull(srIdx)?.trim().orEmpty() else ""
            val extraNote = if (notesIdx >= 0) row.getOrNull(notesIdx)?.trim().orEmpty() else ""

            val existingGuest = existingByNormName[norm]
            val guestId = existingGuest?.id ?: "csv_g_${sha1Short(norm)}"
            val acc = guestAccumulator.getOrPut(guestId) {
                val tokens = cleanName.split(" ")
                val family = if (cleanName.contains("&") || cleanName.contains(",") || tokens.size < 2) {
                    existingGuest?.familyName.orEmpty()
                } else {
                    existingGuest?.familyName?.ifBlank { tokens.last() } ?: tokens.last()
                }
                MutableGuestAcc(
                    id = guestId,
                    name = existingGuest?.name ?: cleanName,
                    familyName = family,
                    city = city.ifBlank { existingGuest?.city.orEmpty() },
                    phone = phone.ifBlank { existingGuest?.phone.orEmpty() },
                    visitCount = existingGuest?.visitCount ?: 0L,
                    totalBillAmount = existingGuest?.totalBillAmount ?: 0L,
                    lastVisitDate = existingGuest?.lastVisitDate.orEmpty()
                )
            }
            acc.visitCount += 1L
            acc.totalBillAmount += bill
            if (city.isNotBlank() && acc.city.isBlank()) acc.city = city
            if (phone.isNotBlank() && acc.phone.isBlank()) acc.phone = phone
            if (isoDate > acc.lastVisitDate) acc.lastVisitDate = isoDate

            val noteParts = buildList {
                if (sr.isNotBlank()) add("Sr no $sr (CSV import)") else add("CSV import")
                if (extraNote.isNotBlank()) add(extraNote)
            }
            val visitHash = sha1Short("$guestId|$isoDate|$bill|$sr|$i")
            visits.add(
                ImportedVisitRecord(
                    id = "csv_v_$visitHash",
                    guestId = guestId,
                    guestName = acc.name,
                    guestCity = acc.city,
                    date = isoDate,
                    billAmount = bill,
                    guestCount = 1L,
                    note = noteParts.joinToString(" · ").take(1000)
                )
            )
        }

        val guests = guestAccumulator.values.map {
            ImportedGuestRecord(
                id = it.id,
                name = it.name,
                familyName = it.familyName,
                city = it.city,
                phone = it.phone,
                visitCount = it.visitCount,
                totalBillAmount = it.totalBillAmount,
                lastVisitDate = it.lastVisitDate
            )
        }

        return ImportBundle(
            sourceLabel = "CSV Spreadsheet",
            guests = guests,
            visits = visits,
            totalBill = visits.sumOf { it.billAmount }
        )
    }

    private data class MutableGuestAcc(
        val id: String,
        val name: String,
        val familyName: String,
        var city: String,
        var phone: String,
        var visitCount: Long,
        var totalBillAmount: Long,
        var lastVisitDate: String
    )

    private fun normalize(text: String): String =
        text.trim().lowercase(Locale.getDefault()).replace(Regex("\\s+"), " ")

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    private fun parseFlexibleDate(raw: String): String? {
        val cleaned = raw.trim()
        val iso = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").matchEntire(cleaned)
        if (iso != null) {
            val (y, m, d) = iso.destructured
            return "%04d-%02d-%02d".format(y.toInt(), m.toInt(), d.toInt())
        }
        val dmy = Regex("^(\\d{1,2})[-/](\\d{1,2})[-/](\\d{2,4})$").matchEntire(cleaned)
        if (dmy != null) {
            val (dStr, mStr, yStr) = dmy.destructured
            var y = yStr.toInt()
            if (y < 100) y += 2000
            val m = mStr.toInt()
            val d = dStr.toInt()
            if (m in 1..12 && d in 1..31 && y in 2000..2100) {
                return "%04d-%02d-%02d".format(y, m, d)
            }
        }
        return null
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
