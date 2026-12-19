package com.example.data

data class DemoGuestSeed(
    val id: String,
    val name: String,
    val familyName: String,
    val nameMarathi: String,
    val city: String,
    val phone: String,
    val notes: String,
    val visits: List<DemoVisitSeed>
)

data class DemoVisitSeed(
    val id: String,
    val checkInDate: String,
    val checkOutDate: String,
    val guestCount: Long,
    val notes: String
)

/**
 * Clearly labeled demonstration records (saved with sampleData = true in Firestore)
 * kept strictly separate from real homestay guest records.
 */
object SampleData {
    val demoGuests: List<DemoGuestSeed> = listOf(
        DemoGuestSeed(
            id = "demo_deshmukh_pune",
            name = "Deshmukh Family",
            familyName = "Deshmukh",
            nameMarathi = "देशमुख कुटुंब",
            city = "Pune",
            phone = "9822011223",
            notes = "Prefers ground-floor garden room. Loves homemade thalipeeth for breakfast.",
            visits = listOf(
                DemoVisitSeed(
                    id = "demo_v_deshmukh_1",
                    checkInDate = "2025-10-20",
                    checkOutDate = "2025-10-24",
                    guestCount = 4L,
                    notes = "Diwali vacation stay. Requested extra blankets."
                ),
                DemoVisitSeed(
                    id = "demo_v_deshmukh_2",
                    checkInDate = "2026-05-12",
                    checkOutDate = "2026-05-15",
                    guestCount = 5L,
                    notes = "Summer trip with grandparents. Early morning check-in."
                ),
                DemoVisitSeed(
                    id = "demo_v_deshmukh_3",
                    checkInDate = "2026-11-08",
                    checkOutDate = "2026-11-11",
                    guestCount = 4L,
                    notes = "Second Diwali celebration here. Very polite family."
                )
            )
        ),
        DemoGuestSeed(
            id = "demo_kulkarni_mumbai",
            name = "Suresh Kulkarni",
            familyName = "Kulkarni",
            nameMarathi = "सुरेश कुलकर्णी",
            city = "Mumbai",
            phone = "9819044556",
            notes = "Vegetarian meals only. Enjoys quiet veranda seating in the morning.",
            visits = listOf(
                DemoVisitSeed(
                    id = "demo_v_kulkarni_1",
                    checkInDate = "2025-07-18",
                    checkOutDate = "2025-07-20",
                    guestCount = 2L,
                    notes = "Monsoon weekend getaway from Dadar."
                ),
                DemoVisitSeed(
                    id = "demo_v_kulkarni_2",
                    checkInDate = "2026-08-14",
                    checkOutDate = "2026-08-17",
                    guestCount = 3L,
                    notes = "Independence Day long weekend. Bought homemade pickle."
                )
            )
        ),
        DemoGuestSeed(
            id = "demo_patil_kolhapur",
            name = "Patil Family",
            familyName = "Patil",
            nameMarathi = "पाटील कुटुंब",
            city = "Kolhapur",
            phone = "9422077889",
            notes = "Arrives by car, needs shaded parking. Friendly with kids.",
            visits = listOf(
                DemoVisitSeed(
                    id = "demo_v_patil_1",
                    checkInDate = "2026-12-04",
                    checkOutDate = "2026-12-06",
                    guestCount = 6L,
                    notes = "Family reunion weekend. Requested bonfire evening."
                )
            )
        ),
        DemoGuestSeed(
            id = "demo_joshi_nashik",
            name = "Anjali Joshi",
            familyName = "Joshi",
            nameMarathi = "अंजली जोशी",
            city = "Nashik",
            phone = "",
            notes = "Referred by Deshmukh family. Enjoys herbal tea and gardening.",
            visits = listOf(
                DemoVisitSeed(
                    id = "demo_v_joshi_1",
                    checkInDate = "2026-01-24",
                    checkOutDate = "2026-01-26",
                    guestCount = 2L,
                    notes = "Peaceful winter stay. Wants to visit again during mango season."
                )
            )
        ),
        DemoGuestSeed(
            id = "demo_shinde_thane",
            name = "Shinde Family",
            familyName = "Shinde",
            nameMarathi = "शिंदे कुटुंब",
            city = "Thane",
            phone = "9765033441",
            notes = "Late evening check-in usually. Prefers mild spice level in meals.",
            visits = listOf(
                DemoVisitSeed(
                    id = "demo_v_shinde_1",
                    checkInDate = "2025-12-26",
                    checkOutDate = "2025-12-29",
                    guestCount = 4L,
                    notes = "Year-end holiday with children."
                ),
                DemoVisitSeed(
                    id = "demo_v_shinde_2",
                    checkInDate = "2026-10-02",
                    checkOutDate = "2026-10-04",
                    guestCount = 4L,
                    notes = "Gandhi Jayanti weekend stay."
                )
            )
        ),
        DemoGuestSeed(
            id = "demo_gokhale_satara",
            name = "Gokhale Couple",
            familyName = "Gokhale",
            nameMarathi = "गोखले दांपत्य",
            city = "Satara",
            phone = "9850099112",
            notes = "Senior citizens — prefers minimal stairs and warm drinking water.",
            visits = listOf(
                DemoVisitSeed(
                    id = "demo_v_gokhale_1",
                    checkInDate = "2026-11-21",
                    checkOutDate = "2026-11-23",
                    guestCount = 2L,
                    notes = "Short relaxing trip. Left lovely note in guestbook."
                )
            )
        )
    )
}
