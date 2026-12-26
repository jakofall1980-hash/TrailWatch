package com.shaun.trailwatch.data

/**
 * Fun nickname for every trail Shaun finds (and for user-marked trails).
 * Deterministic: same trail always gets the same nickname, no storage needed.
 * A user's own nickname (saved in MarkedTrailsStore) always wins over this.
 */
object TrailNicknames {
    private val adjectives = listOf(
        "Dusty", "Speedy", "Wobbly", "Sunny", "Muddy", "Cheeky", "Breezy",
        "Rocky", "Sleepy", "Turbo", "Golden", "Rusty", "Happy", "Wild"
    )
    private val nounsByCategory = mapOf(
        "MTB" to listOf("Kangaroo", "Wombat", "Goanna", "Bandicoot", "Echidna", "Wallaby"),
        "Rail Trail" to listOf("Express", "Locomotive", "Caboose", "Station Master", "Old Steamer"),
        "Bike" to listOf("Magpie", "Kookaburra", "Cockatoo", "Lorikeet", "Rosella", "Galah"),
        "Walk" to listOf("Platypus", "Koala", "Possum", "Turtle", "Frog", "Bilby")
    )

    /** The trail's built-in fun nickname, e.g. "The Dusty Kangaroo". */
    fun forTrail(trail: Trail): String = variant(trail, 0)

    /** Alternative nicknames to cycle through when the user taps "Nickname". */
    fun alternatives(trail: Trail): List<String> = (0 until 8).map { variant(trail, it) }.distinct()

    private fun variant(trail: Trail, offset: Int): String {
        val nouns = nounsByCategory[trail.category] ?: nounsByCategory.getValue("Walk")
        val seed = (trail.name.lowercase() + "|" + trail.category).hashCode()
        val adj = adjectives[Math.floorMod(seed + offset * 7, adjectives.size)]
        val noun = nouns[Math.floorMod(seed / 13 + offset * 3, nouns.size)]
        return "The $adj $noun"
    }
}
