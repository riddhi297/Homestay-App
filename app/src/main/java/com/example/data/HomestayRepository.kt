package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class HomestayRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing guest records.")
    }

    private fun currentEmailLower(): String =
        auth.currentUser?.email?.trim()?.lowercase().orEmpty()

    private fun homestayRef(homestayId: String) =
        db.collection("homestays").document(homestayId)

    private fun guestsRef(homestayId: String) =
        homestayRef(homestayId).collection("guests")

    private fun visitsRef(homestayId: String) =
        homestayRef(homestayId).collection("visits")

    private suspend fun commitChunked(operations: List<(WriteBatch) -> Unit>) {
        if (operations.isEmpty()) return
        operations.chunked(320).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { it(batch) }
            batch.commit().await()
        }
    }

    companion object {
        private val DEFAULT_FAMILY_EMAILS = listOf(
            "riddhihadkar05@gmail.com",
            "homestayriddhi@gmail.com"
        )
        private const val ACCESS_PREFS_NAME = "homestay_access_prefs"
    }

    /**
     * Ensures the signed-in family member has a UserProfile and is linked to Riddhi Home Stay:
     * 1. Existing active homestay where memberUids contains uid.
     * 2. Invited homestay where allowedEmails contains verified email (joins & syncs memberUids).
     * 3. Otherwise creates Riddhi Home Stay and imports the real 2023–2026 records once.
     */
    suspend fun bootstrapUserAndHomestay(
        context: Context,
        uid: String,
        displayName: String,
        email: String,
        preferredLanguageCode: String
    ): Result<Pair<Homestay, Boolean>> {
        val emailLower = email.trim().lowercase()
        val safeName = displayName.trim().ifBlank { "Family Host" }.take(120)
        val safeLang = if (preferredLanguageCode == "mr") "mr" else "en"
        val userDocRef = db.collection("users").document(uid)

        return try {
            require(uid == requireUserId()) { "Session mismatch; please sign in again." }

            val userSnap = userDocRef.get().await()
            val existingActiveId = if (userSnap.exists()) {
                userSnap.getString("activeHomestayId").orEmpty()
            } else {
                ""
            }

            if (!userSnap.exists()) {
                val profilePayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "language" to safeLang,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (emailLower.isNotBlank()) profilePayload["email"] = emailLower
                userDocRef.set(profilePayload).await()
            }

            // Try existing active homestay
            if (existingActiveId.isNotBlank()) {
                val activeSnap = try {
                    homestayRef(existingActiveId).get().await()
                } catch (_: Exception) {
                    null
                }
                val activeHomestay = activeSnap?.toObject(
                    Homestay::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (activeHomestay != null && activeHomestay.id.isNotBlank()) {
                    val memberSynced = ensureMemberSynced(activeHomestay, uid, emailLower)
                    val emailSynced = ensureDefaultFamilyEmailsAuthorized(context, memberSynced, uid)
                    val autoImported = maybeImportBundledIfEmpty(context, emailSynced, uid)
                    return Result.success(emailSynced to autoImported)
                }
            }

            // Check any homestay where this user is already a member
            val memberQuery = db.collection("homestays")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val existingMemberHomestay = memberQuery.toObjects(
                Homestay::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).firstOrNull()
            if (existingMemberHomestay != null) {
                userDocRef.update(
                    mapOf(
                        "activeHomestayId" to existingMemberHomestay.id,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                val emailSynced = ensureDefaultFamilyEmailsAuthorized(context, existingMemberHomestay, uid)
                val autoImported = maybeImportBundledIfEmpty(context, emailSynced, uid)
                return Result.success(emailSynced to autoImported)
            }

            // Look for invited homestay via verified Google email
            if (emailLower.isNotBlank() && auth.currentUser?.isEmailVerified == true) {
                val inviteQuery = db.collection("homestays")
                    .whereArrayContains("allowedEmails", emailLower)
                    .get()
                    .await()
                val invitedHomestay = inviteQuery.toObjects(
                    Homestay::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).firstOrNull()
                if (invitedHomestay != null) {
                    val synced = ensureMemberSynced(invitedHomestay, uid, emailLower)
                    userDocRef.update(
                        mapOf(
                            "activeHomestayId" to synced.id,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    return Result.success(synced to false)
                }
            }

            // First-time setup: create Riddhi Home Stay and import real 2023–2026 spreadsheet data
            val newDocRef = db.collection("homestays").document()
            val initialEmailList = buildList {
                if (emailLower.isNotBlank()) add(emailLower)
                addAll(DEFAULT_FAMILY_EMAILS)
            }.map { it.trim().lowercase() }.distinct().take(5)
                .ifEmpty { listOf("owner-$uid@family.local") }

            val payload = mapOf(
                "ownerId" to uid,
                "name" to "Riddhi Home Stay",
                "memberUids" to listOf(uid),
                "allowedEmails" to initialEmailList,
                "defaultLanguage" to safeLang,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            newDocRef.set(payload).await()

            userDocRef.update(
                mapOf(
                    "activeHomestayId" to newDocRef.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            markDefaultFamilyEmailsSeeded(context, newDocRef.id)

            val createdHomestay = Homestay(
                id = newDocRef.id,
                ownerId = uid,
                name = "Riddhi Home Stay",
                memberUids = listOf(uid),
                allowedEmails = initialEmailList,
                defaultLanguage = safeLang
            )

            val bundle = SpreadsheetImporter.loadBundledRiddhiRecords(context)
            importBundle(createdHomestay, bundle)

            Result.success(createdHomestay to true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "homestays")
            Result.failure(e)
        }
    }

    private fun seededPrefKey(homestayId: String): String =
        "default_family_emails_v1_$homestayId"

    private fun markDefaultFamilyEmailsSeeded(context: Context, homestayId: String) {
        context.applicationContext
            .getSharedPreferences(ACCESS_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(seededPrefKey(homestayId), true)
            .apply()
    }

    /**
     * Grants access to default requested family emails (e.g. homestayriddhi@gmail.com) once
     * for an existing owner homestay so the owner does not need to manually type them in Settings.
     * Once marked seeded locally, later manual removals in Settings are respected.
     */
    private suspend fun ensureDefaultFamilyEmailsAuthorized(
        context: Context,
        homestay: Homestay,
        uid: String
    ): Homestay {
        if (homestay.ownerId != uid || homestay.id.isBlank()) return homestay
        val prefs = context.applicationContext.getSharedPreferences(ACCESS_PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(seededPrefKey(homestay.id), false)) return homestay

        val mergedEmails = (homestay.allowedEmails + DEFAULT_FAMILY_EMAILS)
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)

        val currentLower = homestay.allowedEmails.map { it.trim().lowercase() }
        val homestayNeedsUpdate = mergedEmails.any { it !in currentLower }

        val ops = mutableListOf<(WriteBatch) -> Unit>()
        if (homestayNeedsUpdate) {
            ops.add { batch ->
                batch.update(
                    homestayRef(homestay.id),
                    mapOf(
                        "allowedEmails" to mergedEmails,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }

        val guestDocs = guestsRef(homestay.id)
            .whereArrayContains("memberUids", uid)
            .get()
            .await()
        guestDocs.documents.forEach { doc ->
            val existingEmails = (doc.get("allowedEmails") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
                .map { it.trim().lowercase() }
            val nextEmails = (existingEmails + DEFAULT_FAMILY_EMAILS)
                .filter { it.isNotBlank() }
                .distinct()
                .take(5)
            if (nextEmails.any { it !in existingEmails }) {
                ops.add { batch ->
                    batch.update(
                        doc.reference,
                        mapOf(
                            "allowedEmails" to nextEmails,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
        }

        val visitDocs = visitsRef(homestay.id)
            .whereArrayContains("memberUids", uid)
            .get()
            .await()
        visitDocs.documents.forEach { doc ->
            val existingEmails = (doc.get("allowedEmails") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
                .map { it.trim().lowercase() }
            val nextEmails = (existingEmails + DEFAULT_FAMILY_EMAILS)
                .filter { it.isNotBlank() }
                .distinct()
                .take(5)
            if (nextEmails.any { it !in existingEmails }) {
                ops.add { batch ->
                    batch.update(
                        doc.reference,
                        mapOf(
                            "allowedEmails" to nextEmails,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
        }

        if (ops.isNotEmpty()) {
            commitChunked(ops)
        }
        markDefaultFamilyEmailsSeeded(context, homestay.id)
        return homestay.copy(allowedEmails = mergedEmails)
    }

    /**
     * If the user previously opened Milestone 1 (only demo rows or empty), import the real
     * Riddhi Home Stay 2023–2026 dataset once (using deterministic IDs so duplicates cannot happen).
     */
    private suspend fun maybeImportBundledIfEmpty(
        context: Context,
        homestay: Homestay,
        uid: String
    ): Boolean {
        return try {
            val checkReal = guestsRef(homestay.id)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val hasAnyReal = checkReal.documents.any { doc -> doc.getBoolean("sampleData") == false }
            if (!hasAnyReal) {
                if (homestay.name == "Our Family Homestay") {
                    homestayRef(homestay.id).update(
                        mapOf("name" to "Riddhi Home Stay", "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }
                val bundle = SpreadsheetImporter.loadBundledRiddhiRecords(context)
                importBundle(homestay, bundle).isSuccess
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun importBundle(
        homestay: Homestay,
        bundle: ImportBundle
    ): Result<Pair<Int, Int>> {
        val path = "homestays/${homestay.id}/guests"
        return try {
            val uid = requireUserId()
            val members = (homestay.memberUids + uid).distinct().take(5)
            val emails = homestay.allowedEmails.ifEmpty {
                listOf(currentEmailLower().ifBlank { "owner-$uid@family.local" })
            }.take(5)

            val ops = mutableListOf<(WriteBatch) -> Unit>()

            bundle.guests.forEach { g ->
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("memberUids", members)
                    put("allowedEmails", emails)
                    put("name", g.name.take(120))
                    if (g.familyName.isNotBlank()) put("familyName", g.familyName.take(100))
                    put("city", g.city.take(100))
                    if (g.phone.isNotBlank()) put("phone", g.phone.take(30))
                    put("sampleData", false)
                    put("visitCount", g.visitCount.coerceIn(0L, 10000L))
                    put("totalBillAmount", g.totalBillAmount.coerceIn(0L, 100000000L))
                    put("lastVisitDate", g.lastVisitDate)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                val docRef = guestsRef(homestay.id).document(g.id)
                ops.add { batch -> batch.set(docRef, payload) }
            }

            bundle.visits.forEach { v ->
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("memberUids", members)
                    put("allowedEmails", emails)
                    put("guestId", v.guestId)
                    put("guestName", v.guestName.take(120))
                    put("guestCity", v.guestCity.take(100))
                    put("checkInDate", v.date)
                    put("checkOutDate", v.date)
                    put("guestCount", v.guestCount.coerceIn(1L, 50L))
                    put("billAmount", v.billAmount.coerceIn(0L, 10000000L))
                    if (v.note.isNotBlank()) put("notes", v.note.take(1000))
                    put("sampleData", false)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                val docRef = visitsRef(homestay.id).document(v.id)
                ops.add { batch -> batch.set(docRef, payload) }
            }

            commitChunked(ops)
            Result.success(bundle.guests.size to bundle.visits.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun ensureMemberSynced(
        homestay: Homestay,
        uid: String,
        emailLower: String
    ): Homestay {
        if (uid in homestay.memberUids) return homestay
        if (homestay.memberUids.size >= 5) return homestay

        val updatedMembers = (homestay.memberUids + uid).distinct().take(5)
        homestayRef(homestay.id).update(
            mapOf(
                "memberUids" to updatedMembers,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        if (emailLower.isNotBlank()) {
            val guestDocs = guestsRef(homestay.id)
                .whereArrayContains("allowedEmails", emailLower)
                .get()
                .await()
            val visitDocs = visitsRef(homestay.id)
                .whereArrayContains("allowedEmails", emailLower)
                .get()
                .await()

            val ops = mutableListOf<(WriteBatch) -> Unit>()
            guestDocs.documents.forEach { doc ->
                val current = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                if (uid !in current) {
                    val merged = (current + uid).distinct().take(5)
                    ops.add { batch ->
                        batch.update(
                            doc.reference,
                            mapOf("memberUids" to merged, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                }
            }
            visitDocs.documents.forEach { doc ->
                val current = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                if (uid !in current) {
                    val merged = (current + uid).distinct().take(5)
                    ops.add { batch ->
                        batch.update(
                            doc.reference,
                            mapOf("memberUids" to merged, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                }
            }
            commitChunked(ops)
        }

        return homestay.copy(memberUids = updatedMembers)
    }

    fun observeHomestay(homestayId: String): Flow<Homestay?> {
        val path = "homestays/$homestayId"
        return homestayRef(homestayId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject(
                    Homestay::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.GET, path)
                throw error
            }
    }

    fun observeGuests(homestayId: String, uid: String): Flow<List<Guest>> {
        val path = "homestays/$homestayId/guests"
        return guestsRef(homestayId)
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Guest::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, path)
                throw error
            }
    }

    fun observeVisits(homestayId: String, uid: String): Flow<List<Visit>> {
        val path = "homestays/$homestayId/visits"
        return visitsRef(homestayId)
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Visit::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, path)
                throw error
            }
    }

    private fun logIfStillSignedIn(error: Throwable, op: OperationType, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception) ?: return
        if (auth.currentUser != null) {
            handleFirestoreError(toLog, op, path)
        }
    }

    suspend fun addNewGuestAndVisit(
        homestay: Homestay,
        name: String,
        familyName: String,
        nameMarathi: String,
        city: String,
        phone: String,
        checkInDate: String,
        checkOutDate: String,
        guestCount: Long,
        billAmount: Long,
        notes: String
    ): Result<String> {
        val path = "homestays/${homestay.id}/guests"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(120)
            val cleanCity = city.trim().take(100)
            val cleanFamily = familyName.trim().take(100)
            val cleanMarathi = nameMarathi.trim().take(120)
            val cleanPhone = phone.trim().take(30)
            val cleanNotes = notes.trim().take(1000)
            val safeGuestCount = guestCount.coerceIn(1L, 50L)
            val safeBill = billAmount.coerceIn(0L, 10000000L)

            require(cleanName.isNotEmpty()) { "Guest name is required." }

            val members = (homestay.memberUids + uid).distinct().take(5)
            val emails = homestay.allowedEmails.ifEmpty {
                listOf(currentEmailLower().ifBlank { "owner-$uid@family.local" })
            }.take(5)

            val guestDoc = guestsRef(homestay.id).document()
            val visitDoc = visitsRef(homestay.id).document()

            val guestPayload = buildMap<String, Any> {
                put("userId", uid)
                put("memberUids", members)
                put("allowedEmails", emails)
                put("name", cleanName)
                if (cleanFamily.isNotEmpty()) put("familyName", cleanFamily)
                if (cleanMarathi.isNotEmpty()) put("nameMarathi", cleanMarathi)
                put("city", cleanCity)
                if (cleanPhone.isNotEmpty()) put("phone", cleanPhone)
                if (cleanNotes.isNotEmpty()) put("notes", cleanNotes)
                put("sampleData", false)
                put("visitCount", 1L)
                put("totalBillAmount", safeBill)
                put("lastVisitDate", checkInDate)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val visitPayload = buildMap<String, Any> {
                put("userId", uid)
                put("memberUids", members)
                put("allowedEmails", emails)
                put("guestId", guestDoc.id)
                put("guestName", cleanName)
                put("guestCity", cleanCity)
                put("checkInDate", checkInDate)
                put("checkOutDate", checkOutDate)
                put("guestCount", safeGuestCount)
                put("billAmount", safeBill)
                if (cleanNotes.isNotEmpty()) put("notes", cleanNotes)
                put("sampleData", false)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.set(guestDoc, guestPayload)
            batch.set(visitDoc, visitPayload)
            batch.commit().await()

            Result.success(guestDoc.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addVisitToExistingGuest(
        homestay: Homestay,
        guest: Guest,
        checkInDate: String,
        checkOutDate: String,
        guestCount: Long,
        billAmount: Long,
        notes: String
    ): Result<String> {
        val path = "homestays/${homestay.id}/visits"
        return try {
            val uid = requireUserId()
            require(guest.id.isNotBlank()) { "Guest ID is required." }

            val cleanNotes = notes.trim().take(1000)
            val safeGuestCount = guestCount.coerceIn(1L, 50L)
            val safeBill = billAmount.coerceIn(0L, 10000000L)
            val members = (homestay.memberUids + guest.memberUids + uid).distinct().take(5)
            val emails = (homestay.allowedEmails + guest.allowedEmails).distinct().take(5)
                .ifEmpty { listOf(currentEmailLower().ifBlank { "owner-$uid@family.local" }) }

            val visitDoc = visitsRef(homestay.id).document()
            val visitPayload = buildMap<String, Any> {
                put("userId", uid)
                put("memberUids", members)
                put("allowedEmails", emails)
                put("guestId", guest.id)
                put("guestName", guest.name.take(120))
                put("guestCity", guest.city.take(100))
                put("checkInDate", checkInDate)
                put("checkOutDate", checkOutDate)
                put("guestCount", safeGuestCount)
                put("billAmount", safeBill)
                if (cleanNotes.isNotEmpty()) put("notes", cleanNotes)
                put("sampleData", guest.sampleData)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val nextLastDate = maxOf(guest.lastVisitDate, checkInDate)
            val nextCount = guest.visitCount + 1L
            val nextTotalBill = guest.totalBillAmount + safeBill

            val batch = db.batch()
            batch.set(visitDoc, visitPayload)
            batch.update(
                guestsRef(homestay.id).document(guest.id),
                mapOf(
                    "visitCount" to nextCount,
                    "totalBillAmount" to nextTotalBill,
                    "lastVisitDate" to nextLastDate,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            Result.success(guest.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGuestDetails(
        homestayId: String,
        guest: Guest,
        linkedVisits: List<Visit>,
        name: String,
        familyName: String,
        nameMarathi: String,
        city: String,
        phone: String,
        notes: String
    ): Result<Unit> {
        val path = "homestays/$homestayId/guests/${guest.id}"
        return try {
            requireUserId()
            val cleanName = name.trim().take(120)
            val cleanCity = city.trim().take(100)
            require(cleanName.isNotEmpty()) { "Guest name is required." }

            val updateMap = mapOf(
                "name" to cleanName,
                "familyName" to familyName.trim().take(100),
                "nameMarathi" to nameMarathi.trim().take(120),
                "city" to cleanCity,
                "phone" to phone.trim().take(30),
                "notes" to notes.trim().take(1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val ops = mutableListOf<(WriteBatch) -> Unit>()
            ops.add { batch -> batch.update(guestsRef(homestayId).document(guest.id), updateMap) }
            if (cleanName != guest.name || cleanCity != guest.city) {
                linkedVisits.forEach { visit ->
                    ops.add { batch ->
                        batch.update(
                            visitsRef(homestayId).document(visit.id),
                            mapOf(
                                "guestName" to cleanName,
                                "guestCity" to cleanCity,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVisit(
        homestayId: String,
        guest: Guest,
        visit: Visit,
        allGuestVisits: List<Visit>,
        checkInDate: String,
        checkOutDate: String,
        guestCount: Long,
        billAmount: Long,
        notes: String
    ): Result<Unit> {
        val path = "homestays/$homestayId/visits/${visit.id}"
        return try {
            requireUserId()
            val safeCount = guestCount.coerceIn(1L, 50L)
            val safeBill = billAmount.coerceIn(0L, 10000000L)
            val latestDate = allGuestVisits
                .map { if (it.id == visit.id) checkInDate else it.checkInDate }
                .maxOrNull()
                .orEmpty()
            val nextTotalBill = allGuestVisits.sumOf {
                if (it.id == visit.id) safeBill else it.billAmount
            }

            val batch = db.batch()
            batch.update(
                visitsRef(homestayId).document(visit.id),
                mapOf(
                    "checkInDate" to checkInDate,
                    "checkOutDate" to checkOutDate,
                    "guestCount" to safeCount,
                    "billAmount" to safeBill,
                    "notes" to notes.trim().take(1000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                guestsRef(homestayId).document(guest.id),
                mapOf(
                    "lastVisitDate" to latestDate,
                    "totalBillAmount" to nextTotalBill,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteVisit(
        homestayId: String,
        guest: Guest,
        visitToDelete: Visit,
        remainingVisits: List<Visit>
    ): Result<Unit> {
        val path = "homestays/$homestayId/visits/${visitToDelete.id}"
        return try {
            requireUserId()
            val latestDate = remainingVisits.maxOfOrNull { it.checkInDate }.orEmpty()
            val nextTotalBill = remainingVisits.sumOf { it.billAmount }
            val batch = db.batch()
            batch.delete(visitsRef(homestayId).document(visitToDelete.id))
            batch.update(
                guestsRef(homestayId).document(guest.id),
                mapOf(
                    "visitCount" to remainingVisits.size.toLong(),
                    "totalBillAmount" to nextTotalBill,
                    "lastVisitDate" to latestDate,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteGuestAndVisits(
        homestayId: String,
        guest: Guest,
        linkedVisits: List<Visit>
    ): Result<Unit> {
        val path = "homestays/$homestayId/guests/${guest.id}"
        return try {
            requireUserId()
            val ops = mutableListOf<(WriteBatch) -> Unit>()
            linkedVisits.forEach { visit ->
                ops.add { batch -> batch.delete(visitsRef(homestayId).document(visit.id)) }
            }
            ops.add { batch -> batch.delete(guestsRef(homestayId).document(guest.id)) }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateHomestayName(homestayId: String, newName: String): Result<Unit> {
        val path = "homestays/$homestayId"
        return try {
            requireUserId()
            val clean = newName.trim().take(120)
            require(clean.isNotEmpty()) { "Homestay name cannot be empty." }
            homestayRef(homestayId).update(
                mapOf("name" to clean, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveLanguagePreference(
        uid: String,
        homestayId: String?,
        languageCode: String
    ): Result<Unit> {
        val safeLang = if (languageCode == "mr") "mr" else "en"
        return try {
            require(uid == requireUserId())
            db.collection("users").document(uid).update(
                mapOf("language" to safeLang, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            if (!homestayId.isNullOrBlank()) {
                homestayRef(homestayId).update(
                    mapOf("defaultLanguage" to safeLang, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun addFamilyEmail(
        homestay: Homestay,
        guests: List<Guest>,
        visits: List<Visit>,
        rawEmail: String
    ): Result<Unit> {
        val path = "homestays/${homestay.id}"
        return try {
            val uid = requireUserId()
            require(homestay.ownerId == uid) { "Only the primary homestay owner can add family emails." }
            val cleanEmail = rawEmail.trim().lowercase()
            require(cleanEmail.contains("@") && cleanEmail.contains(".")) {
                "Please enter a valid Google email address."
            }
            if (cleanEmail in homestay.allowedEmails) return Result.success(Unit)
            require(homestay.allowedEmails.size < 5) {
                "Maximum 5 authorized family emails allowed."
            }

            val updatedEmails = (homestay.allowedEmails + cleanEmail).distinct().take(5)
            val ops = mutableListOf<(WriteBatch) -> Unit>()
            ops.add { batch ->
                batch.update(
                    homestayRef(homestay.id),
                    mapOf("allowedEmails" to updatedEmails, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            guests.forEach { guest ->
                ops.add { batch ->
                    batch.update(
                        guestsRef(homestay.id).document(guest.id),
                        mapOf("allowedEmails" to updatedEmails, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            visits.forEach { visit ->
                ops.add { batch ->
                    batch.update(
                        visitsRef(homestay.id).document(visit.id),
                        mapOf("allowedEmails" to updatedEmails, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFamilyEmail(
        homestay: Homestay,
        guests: List<Guest>,
        visits: List<Visit>,
        emailToRemove: String
    ): Result<Unit> {
        val path = "homestays/${homestay.id}"
        return try {
            val uid = requireUserId()
            require(homestay.ownerId == uid) { "Only the primary homestay owner can remove family emails." }
            val updatedEmails = homestay.allowedEmails.filterNot { it.equals(emailToRemove, ignoreCase = true) }
            require(updatedEmails.isNotEmpty()) { "At least one authorized email must remain." }

            val ops = mutableListOf<(WriteBatch) -> Unit>()
            ops.add { batch ->
                batch.update(
                    homestayRef(homestay.id),
                    mapOf("allowedEmails" to updatedEmails, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            guests.forEach { guest ->
                ops.add { batch ->
                    batch.update(
                        guestsRef(homestay.id).document(guest.id),
                        mapOf("allowedEmails" to updatedEmails, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            visits.forEach { visit ->
                ops.add { batch ->
                    batch.update(
                        visitsRef(homestay.id).document(visit.id),
                        mapOf("allowedEmails" to updatedEmails, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun loadDemoData(homestay: Homestay): Result<Unit> {
        val path = "homestays/${homestay.id}/guests"
        return try {
            val uid = requireUserId()
            val members = (homestay.memberUids + uid).distinct().take(5)
            val emails = homestay.allowedEmails.ifEmpty {
                listOf(currentEmailLower().ifBlank { "owner-$uid@family.local" })
            }.take(5)

            val ops = mutableListOf<(WriteBatch) -> Unit>()
            SampleData.demoGuests.forEach { seed ->
                val latestDate = seed.visits.maxOfOrNull { it.checkInDate }.orEmpty()
                val guestPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("memberUids", members)
                    put("allowedEmails", emails)
                    put("name", seed.name)
                    put("familyName", seed.familyName)
                    put("nameMarathi", seed.nameMarathi)
                    put("city", seed.city)
                    if (seed.phone.isNotEmpty()) put("phone", seed.phone)
                    put("notes", seed.notes)
                    put("sampleData", true)
                    put("visitCount", seed.visits.size.toLong())
                    put("totalBillAmount", 0L)
                    put("lastVisitDate", latestDate)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                val gRef = guestsRef(homestay.id).document(seed.id)
                ops.add { batch -> batch.set(gRef, guestPayload) }

                seed.visits.forEach { vSeed ->
                    val visitPayload = mapOf(
                        "userId" to uid,
                        "memberUids" to members,
                        "allowedEmails" to emails,
                        "guestId" to seed.id,
                        "guestName" to seed.name,
                        "guestCity" to seed.city,
                        "checkInDate" to vSeed.checkInDate,
                        "checkOutDate" to vSeed.checkOutDate,
                        "guestCount" to vSeed.guestCount,
                        "billAmount" to 0L,
                        "notes" to vSeed.notes,
                        "sampleData" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    val vRef = visitsRef(homestay.id).document(vSeed.id)
                    ops.add { batch -> batch.set(vRef, visitPayload) }
                }
            }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun clearDemoData(
        homestayId: String,
        guests: List<Guest>,
        visits: List<Visit>
    ): Result<Unit> {
        val path = "homestays/$homestayId/guests"
        return try {
            requireUserId()
            val ops = mutableListOf<(WriteBatch) -> Unit>()
            visits.filter { it.sampleData }.forEach { visit ->
                ops.add { batch -> batch.delete(visitsRef(homestayId).document(visit.id)) }
            }
            guests.filter { it.sampleData }.forEach { guest ->
                ops.add { batch -> batch.delete(guestsRef(homestayId).document(guest.id)) }
            }
            commitChunked(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
