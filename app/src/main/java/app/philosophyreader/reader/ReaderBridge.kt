package app.philosophyreader.reader

import kotlinx.serialization.Serializable

/*
 * Message protocol between ReaderViewModel and assets/reader/reader.js.
 * JS → Kotlin messages arrive as JSON objects with a "type" field:
 *   ready, loaded{results, sections}, progress{block, frac, percent, sectionId}, sectionRead{id},
 *   scrollDir{dir, atTop}, selection{sel}, selectionCleared, link{...}, annotationTap{id, rect},
 *   tap{x, y, width}, jumped{from}, anchored{result}, ttsBlocks{blocks}
 * Kotlin → JS: Reader.receive({type: load|settings|addAnnotation|updateAnnotation|removeAnnotation|
 *   jump|restore|clearSelection|setRead|ttsBlocks|ttsAt|anchorNow, ...})
 */

@Serializable data class JsRect(val left: Float = 0f, val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f)
@Serializable data class JsViewport(val width: Float = 0f, val height: Float = 0f)
@Serializable data class JsAnchor(val block: Int = 0, val frac: Float = 0f)

@Serializable
data class SelectionInfo(
    val sectionId: String,
    val sectionTitle: String = "",
    val quote: String,
    val prefix: String = "",
    val suffix: String = "",
    val start: Int,
    val end: Int,
    val text: String,
    val paragraph: String = "",
    val block: Int = -1,
    val rect: JsRect = JsRect(),
    val viewport: JsViewport = JsViewport(),
)

@Serializable
data class LinkMsg(
    val kind: String,
    val id: String = "",
    val slug: String = "",
    val frag: String = "",
    val page: String = "",
    val href: String = "",
    val text: String = "",
    val rect: JsRect = JsRect(),
)

@Serializable
data class AnchorResult(val id: String, val status: String, val sectionId: String? = null, val start: Int? = null, val end: Int? = null)

@Serializable
data class JsAnnotation(
    val id: String,
    val sectionId: String,
    val quote: String,
    val prefix: String,
    val suffix: String,
    val start: Int,
    val end: Int,
    val color: String?,
    val hasNote: Boolean,
)

@Serializable data class TtsBlock(val b: Int, val text: String)

@Serializable
data class JsJump(val annotationId: String? = null, val anchor: String? = null, val sectionId: String? = null, val block: Int? = null, val frac: Float? = null)
