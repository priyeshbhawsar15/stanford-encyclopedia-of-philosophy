package app.philosophyreader.data.sep

import java.time.LocalDate

/** SEP's quarterly fixed editions (Winter = Dec–Feb, Spring = Mar–May, Summer = Jun–Aug, Fall = Sep–Nov). */
object Editions {
    data class Edition(val season: Int, val year: Int) : Comparable<Edition> {
        val code: String get() = listOf("win", "spr", "sum", "fall")[season] + year
        val label: String get() = listOf("Winter", "Spring", "Summer", "Fall")[season] + " " + year
        private val ordinal: Int get() = year * 4 + (if (season == 0) 3 else season - 1)
        override fun compareTo(other: Edition) = ordinal.compareTo(other.ordinal)
    }

    fun of(date: LocalDate): Edition = when (date.monthValue) {
        12 -> Edition(0, date.year)
        1, 2 -> Edition(0, date.year - 1)
        in 3..5 -> Edition(1, date.year)
        in 6..8 -> Edition(2, date.year)
        else -> Edition(3, date.year)
    }

    fun next(e: Edition): Edition = when (e.season) {
        1 -> Edition(2, e.year)
        2 -> Edition(3, e.year)
        3 -> Edition(0, e.year)
        else -> Edition(1, e.year + 1)
    }

    fun previous(e: Edition): Edition = when (e.season) {
        0 -> Edition(3, e.year)
        1 -> Edition(0, e.year - 1)
        2 -> Edition(1, e.year)
        else -> Edition(2, e.year)
    }

    fun archiveUrl(slug: String, e: Edition) = "$SEP_BASE/archives/${e.code}/entries/$slug/"

    /** Citation in SEP's recommended format, using the current edition's archive URL. */
    fun citation(authors: List<String>, title: String, slug: String, today: LocalDate = LocalDate.now()): String {
        val e = of(today)
        val names = authors.mapIndexed { i, n ->
            if (i == 0) {
                val parts = n.trim().split(" ")
                if (parts.size > 1) parts.last() + ", " + parts.dropLast(1).joinToString(" ") else n
            } else n
        }
        val who = when (names.size) {
            0 -> ""
            1 -> names[0]
            else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
        return (if (who.isNotEmpty()) "$who, " else "") +
            "\"$title\", The Stanford Encyclopedia of Philosophy (${e.label} Edition), " +
            "Edward N. Zalta & Uri Nodelman (eds.), URL = <${archiveUrl(slug, e)}>."
    }

    /** Archived edition that first contains the version modified on [modified]; live URL if none yet. */
    fun archiveForVersion(slug: String, modified: String?, today: LocalDate = LocalDate.now()): String {
        val d = modified?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return SepExtractor.entryUrl(slug)
        val ed = next(of(d))
        return if (ed <= of(today)) archiveUrl(slug, ed) else SepExtractor.entryUrl(slug)
    }
}
