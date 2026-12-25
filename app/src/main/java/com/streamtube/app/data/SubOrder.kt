package com.streamtube.app.data

import com.streamtube.app.data.db.Subscription
import java.text.Collator

/** The orders for the subscribed channels. The chosen one holds on every page that lists them. */
enum class SubOrder(val key: String, val label: String, val detail: String) {
    Name("az", "A to Z", "By name"),
    NameBack("za", "Z to A", "By name, turned round"),
    Latest("latest", "Newest videos", "Channels with the latest upload first"),
    Added("added", "Recently followed", "The channels you added last first"),
    Oldest("oldest", "First followed", "The channels you added first");

    val byName get() = this == Name || this == NameBack

    /** [latest] has each channel's newest upload by its address, for [Latest]. */
    fun sort(channels: List<Subscription>, latest: Map<String, Long> = emptyMap()): List<Subscription> {
        // The language's own order: É beside E, capitals beside small letters.
        val words = Collator.getInstance().apply { strength = Collator.SECONDARY }
        val name = channels.map { it to words.getCollationKey(plain(it.name)) }
            .sortedWith(compareBy<Pair<Subscription, java.text.CollationKey>> { letter(it.first.name) == OTHER }.thenBy { it.second }).map { it.first }
        return when (this) {
            Name -> name
            NameBack -> name.asReversed()
            Latest -> name.sortedByDescending { latest[it.channelUrl] ?: 0 }
            Added -> name.sortedByDescending { it.subscribedAt }
            Oldest -> name.sortedBy { it.subscribedAt }
        }
    }

    companion object {
        const val OTHER = "#"

        fun of(key: String) = entries.firstOrNull { it.key == key } ?: Name

        /** The heading a name goes under: its first letter without an accent, or # for digits and signs. */
        fun letter(name: String): String {
            val first = plain(name)
            if (first.isEmpty()) return OTHER
            val char = String(Character.toChars(first.codePointAt(0)))
            if (!Character.isLetter(first.codePointAt(0))) return OTHER
            val bare = java.text.Normalizer.normalize(char, java.text.Normalizer.Form.NFD)
            return String(Character.toChars(bare.codePointAt(0))).uppercase()
        }

        /** Without the signs and pictures some names begin with. */
        private fun plain(name: String): String {
            var i = 0
            while (i < name.length && !Character.isLetterOrDigit(name.codePointAt(i))) i += Character.charCount(name.codePointAt(i))
            return name.substring(i)
        }
    }
}
