package com.fauxx.we.cart

import com.fauxx.we.group.GroupThemes
import java.security.MessageDigest

/**
 * Same Cart price tests. Everyone in a group gets the same short shopping list each week, looks
 * up the prices their grocery app shows them for it, and swaps a short code with the others. When
 * people shopping the same store at the same time see different prices, the app shows it. The
 * 2025 Consumer Reports test found three in four Instacart items had more than one price.
 *
 * No server: codes travel however the group already talks.
 */
object SameCart {

    const val ITEMS_PER_WEEK = 8
    const val PREFIX = "IATWA-CART1"

    /** Plain staples most grocery apps carry, so the same list works at any store. */
    val ITEMS: List<String> = listOf(
        "Large eggs, 12", "Whole milk, 1 gallon", "Store-brand butter, 1 lb", "Bananas, 1 lb",
        "White bread loaf", "Long-grain white rice, 2 lb", "Spaghetti, 1 lb", "Peanut butter, 16 oz",
        "Cheddar cheese block, 8 oz", "Plain Greek yogurt, 32 oz", "Ground beef 80/20, 1 lb",
        "Boneless chicken breast, 1 lb", "Russet potatoes, 5 lb", "Yellow onions, 3 lb",
        "Baby carrots, 1 lb", "Romaine hearts, 3 pack", "Gala apples, 3 lb", "Orange juice, 52 oz",
        "Ground coffee, 12 oz", "Granulated sugar, 4 lb", "All-purpose flour, 5 lb",
        "Canned black beans, 15 oz", "Canned diced tomatoes, 14.5 oz", "Toilet paper, 12 rolls",
        "Paper towels, 6 rolls", "Dish soap, 20 oz", "Laundry detergent, 50 oz",
        "Toothpaste, 4 oz", "Bottled water, 24 pack", "Frozen broccoli, 12 oz",
    )

    data class Entry(val week: Long, val store: String, val place: String, val cents: List<Int?>)

    data class ItemSpread(val item: String, val lowCents: Int, val highCents: Int, val prices: Int) {
        val differs: Boolean get() = highCents > lowCents
    }

    data class Comparison(val store: String, val place: String, val people: Int, val items: List<ItemSpread>) {
        val differing: Int get() = items.count { it.differs }
    }

    /** This week's list for a group; with no group, the public calendar's list. */
    fun weekItems(phrase: String?, week: Long): List<String> {
        val p = GroupThemes.normalizePhrase(phrase ?: GroupThemes.PUBLIC_PHRASE)
        return ITEMS.sortedBy { hex("cart|$p|$week|$it") }.take(ITEMS_PER_WEEK)
    }

    /** Store and place are cut to letters, digits and single spaces so the code stays one line. */
    fun clean(s: String): String =
        s.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().replace(Regex("\\s+"), " ").take(30)

    fun encode(e: Entry): String =
        "$PREFIX ${e.week} ${clean(e.store).replace(' ', '_')} ${clean(e.place).replace(' ', '_').ifEmpty { "-" }} " +
            e.cents.joinToString(",") { it?.toString() ?: "" }

    /** Every code found in [text], however it was pasted. */
    fun decodeAll(text: String): List<Entry> =
        Regex("$PREFIX\\s+(\\d+)\\s+(\\S+)\\s+(\\S+)\\s+([0-9,]*)").findAll(text).mapNotNull { m ->
            val cents = m.groupValues[4].split(',').map { it.toIntOrNull()?.takeIf { c -> c in 1..100_000 } }
            if (cents.size != ITEMS_PER_WEEK) return@mapNotNull null
            val place = m.groupValues[3].replace('_', ' ').let { if (it == "-") "" else it }
            Entry(m.groupValues[1].toLong(), m.groupValues[2].replace('_', ' '), place, cents)
        }.toList()

    /** "$3.49" or "3.49" or "349" in, cents out. */
    fun parsePrice(s: String): Int? {
        val t = s.trim().removePrefix("\$").trim()
        if (t.isEmpty()) return null
        return if ('.' in t) t.toBigDecimalOrNull()?.movePointRight(2)?.toInt()?.takeIf { it > 0 }
        else t.toIntOrNull()?.let { it * 100 }?.takeIf { it > 0 }
    }

    fun money(cents: Int): String = "\$%d.%02d".format(cents / 100, cents % 100)

    /**
     * Compares codes for [week]: one comparison per store and place, counting each distinct code
     * once. Only stores with at least two people are shown.
     */
    fun compare(entries: List<Entry>, phrase: String?, week: Long): List<Comparison> {
        val items = weekItems(phrase, week)
        return entries.filter { it.week == week }.distinct()
            .groupBy { it.store.lowercase() to it.place.lowercase() }
            .values.filter { it.size >= 2 }
            .map { group ->
                val spreads = items.indices.mapNotNull { i ->
                    val prices = group.mapNotNull { it.cents[i] }
                    if (prices.size < 2) null else ItemSpread(items[i], prices.min(), prices.max(), prices.size)
                }
                Comparison(group[0].store, group[0].place, group.size, spreads)
            }
            .sortedByDescending { it.differing }
    }

    private fun hex(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
