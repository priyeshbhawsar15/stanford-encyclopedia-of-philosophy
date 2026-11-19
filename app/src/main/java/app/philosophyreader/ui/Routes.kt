package app.philosophyreader.ui

import kotlinx.serialization.Serializable

sealed interface Route {
    @Serializable data object Home : Route
    @Serializable data object Search : Route
    @Serializable data object Library : Route
    @Serializable data object Notebook : Route
    @Serializable data object Settings : Route
    @Serializable data object History : Route
    @Serializable data class Concept(val id: Long) : Route

    /** page = "" for the entry itself, or a same-entry page such as "supplement1.html". */
    @Serializable
    data class Reader(
        val slug: String,
        val page: String = "",
        val sectionId: String = "",
        val annotationId: String = "",
        val anchor: String = "",
    ) : Route
}
