package com.rosestudios.derech.data

/**
 * Words people type, mapped to OpenStreetMap categories, so "petrol station", "gas", "cash machine",
 * "chemist" or "coffee near me" list every place of that kind nearby instead of matching names.
 */
object CategoryWords {
    private data class Entry(val words: List<String>, val cat: Category)

    private fun c(id: String, label: String, vararg tags: Pair<String, String>) = Category(id, label, tags.toList())

    private val entries = listOf(
        Entry(listOf("petrol", "petrol station", "petrol stations", "gas station", "gas", "fuel", "filling station", "garage petrol", "diesel"), c("petrol", "Petrol stations", "amenity" to "fuel")),
        Entry(listOf("atm", "atms", "cash machine", "cash machines", "cashpoint", "cash point", "cash"), c("atms", "ATMs", "amenity" to "atm")),
        Entry(listOf("bank", "banks"), c("atms", "Banks", "amenity" to "bank")),
        Entry(listOf("pharmacy", "pharmacies", "chemist", "chemists", "drugstore"), c("pharmacies", "Pharmacies", "amenity" to "pharmacy")),
        Entry(listOf("hospital", "hospitals", "a&e", "a and e", "emergency room"), c("pharmacies", "Hospitals", "amenity" to "hospital")),
        Entry(listOf("doctor", "doctors", "gp", "surgery", "clinic"), c("pharmacies", "Doctors", "amenity" to "doctors", "amenity" to "clinic")),
        Entry(listOf("dentist", "dentists"), c("pharmacies", "Dentists", "amenity" to "dentist")),
        Entry(listOf("supermarket", "supermarkets", "grocery", "groceries", "food shop"), c("groceries", "Supermarkets", "shop" to "supermarket")),
        Entry(listOf("convenience store", "corner shop", "off licence", "offie", "shop", "shops"), c("groceries", "Shops", "shop" to "convenience", "shop" to "supermarket")),
        Entry(listOf("bakery", "bakeries", "baker"), c("coffee", "Bakeries", "shop" to "bakery")),
        Entry(listOf("coffee", "cafe", "cafes", "café", "coffee shop", "coffee shops"), c("coffee", "Coffee", "amenity" to "cafe")),
        Entry(listOf("restaurant", "restaurants", "food", "places to eat", "dinner", "lunch"), c("restaurants", "Restaurants", "amenity" to "restaurant")),
        Entry(listOf("fast food", "takeaway", "takeaways", "take away", "burger", "chips", "kebab"), c("restaurants", "Fast food", "amenity" to "fast_food")),
        Entry(listOf("pub", "pubs", "bar", "bars"), c("restaurants", "Pubs and bars", "amenity" to "pub", "amenity" to "bar")),
        Entry(listOf("hotel", "hotels", "b&b", "bed and breakfast", "hostel"), c("hotels", "Hotels", "tourism" to "hotel", "tourism" to "guest_house", "tourism" to "hostel")),
        Entry(listOf("parking", "car park", "car parks", "parking lot"), c("parking", "Parking", "amenity" to "parking")),
        Entry(listOf("ev charging", "ev charger", "charging station", "charging point", "electric car charging", "chargers"), c("ev", "EV charging", "amenity" to "charging_station")),
        Entry(listOf("car wash", "carwash"), c("carwash", "Car washes", "amenity" to "car_wash")),
        Entry(listOf("toilet", "toilets", "loo", "loos", "wc", "public toilets", "restroom", "bathroom"), c("toilets", "Toilets", "amenity" to "toilets")),
        Entry(listOf("post office", "post offices"), c("atms", "Post offices", "amenity" to "post_office")),
        Entry(listOf("post box", "postbox", "letter box", "mailbox"), c("atms", "Post boxes", "amenity" to "post_box")),
        Entry(listOf("bus stop", "bus stops"), c("transit", "Bus stops", "highway" to "bus_stop")),
        Entry(listOf("train station", "train stations", "railway station", "station", "stations"), c("transit", "Stations", "railway" to "station")),
        Entry(listOf("tube", "tube station", "underground", "metro"), c("transit", "Underground stations", "station" to "subway")),
        Entry(listOf("taxi", "taxis", "taxi rank", "cab"), c("transit", "Taxi ranks", "amenity" to "taxi")),
        Entry(listOf("park", "parks", "green space"), c("parks", "Parks", "leisure" to "park")),
        Entry(listOf("playground", "playgrounds"), c("parks", "Playgrounds", "leisure" to "playground")),
        Entry(listOf("gym", "gyms", "fitness"), c("parks", "Gyms", "leisure" to "fitness_centre")),
        Entry(listOf("swimming pool", "pool", "swimming"), c("parks", "Swimming pools", "leisure" to "swimming_pool")),
        Entry(listOf("library", "libraries"), c("hotels", "Libraries", "amenity" to "library")),
        Entry(listOf("police", "police station"), c("pharmacies", "Police", "amenity" to "police")),
        Entry(listOf("museum", "museums"), c("hotels", "Museums", "tourism" to "museum")),
        Entry(listOf("cinema", "cinemas", "movies"), c("hotels", "Cinemas", "amenity" to "cinema")),
        Entry(listOf("bike shop", "bicycle shop", "cycle shop"), c("parking", "Bike shops", "shop" to "bicycle")),
        Entry(listOf("bike parking", "bicycle parking", "cycle parking"), c("parking", "Bike parking", "amenity" to "bicycle_parking")),
        Entry(listOf("bike hire", "bike share", "santander bikes", "boris bikes", "cycle hire"), c("parking", "Bike hire", "amenity" to "bicycle_rental")),
        Entry(listOf("drinking water", "water fountain", "water"), c("toilets", "Drinking water", "amenity" to "drinking_water")),
        Entry(listOf("synagogue", "synagogues", "shul"), c("hotels", "Synagogues", "religion" to "jewish")),
        Entry(listOf("church", "churches"), c("hotels", "Churches", "religion" to "christian")),
        Entry(listOf("mosque", "mosques"), c("hotels", "Mosques", "religion" to "muslim")),
    )

    private val filler = Regex("\\b(near me|nearby|near here|around here|close by|closest|nearest|near|around|in the area|open now|open)\\b")

    /** The category the user means, if the whole query is a category (plus words like "near me"). */
    fun match(query: String): Category? {
        val q = query.lowercase().replace(filler, " ").replace(Regex("[^\\p{L}\\p{N}&' ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (q.isBlank()) return null
        return entries.firstOrNull { e -> e.words.any { it == q } }?.cat
    }
}
