package app.philosophyreader.data.backup

import app.philosophyreader.data.FolderTree
import app.philosophyreader.data.db.ConceptItemType
import app.philosophyreader.data.db.ItemType
import app.philosophyreader.data.sep.SepExtractor

/** Notes, highlights and concepts as Markdown files with YAML frontmatter. */
object MarkdownExporter {
    fun export(b: Backup, titles: Map<String, String>, authors: Map<String, List<String>>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val slugs = (b.annotations.map { it.slug } + b.entryNotes.filter { it.body.isNotBlank() }.map { it.slug } + b.bookmarks.map { it.slug }).distinct()
        for (slug in slugs) {
            val title = titles[slug] ?: slug
            val anns = b.annotations.filter { it.slug == slug }.sortedWith(compareBy({ it.sectionId }, { it.start }))
            val note = b.entryNotes.firstOrNull { it.slug == slug }?.body.orEmpty()
            val bms = b.bookmarks.filter { it.slug == slug }
            val folders = bms.flatMap { bm ->
                b.folderItems.filter { it.itemType == ItemType.BOOKMARK && it.itemId == bm.id }.map { FolderTree.path(b.folders, it.folderId) }
            }.distinct().sorted()
            val sb = StringBuilder()
            sb.append("---\n")
            sb.append("title: ").append(yaml(title)).append('\n')
            sb.append("slug: ").append(slug).append('\n')
            sb.append("url: ").append(SepExtractor.entryUrl(slug)).append('\n')
            sb.append("authors: ").append(list(authors[slug] ?: emptyList())).append('\n')
            sb.append("folders: ").append(list(folders)).append('\n')
            sb.append("---\n\n# ").append(title).append("\n\n")
            if (note.isNotBlank()) sb.append("## My notes\n\n").append(note.trim()).append("\n\n")
            bms.filter { it.note.isNotBlank() }.forEach {
                sb.append("> Bookmark").append(if (it.sectionTitle.isNotBlank()) " (${it.sectionTitle})" else "").append(": ").append(it.note).append("\n\n")
            }
            if (anns.isNotEmpty()) {
                sb.append("## Highlights\n\n")
                var lastSection: String? = null
                for (a in anns) {
                    if (a.sectionTitle != lastSection) {
                        lastSection = a.sectionTitle
                        sb.append("### ").append(a.sectionTitle.ifBlank { "Preamble" }).append("\n\n")
                    }
                    sb.append("> ").append(a.quote.replace(Regex("""\s+"""), " ").trim()).append('\n')
                    val tags = listOfNotNull(a.color, if (a.status == "detached") "detached" else null)
                    if (tags.isNotEmpty()) sb.append(">\n> — ").append(tags.joinToString(", ")).append('\n')
                    sb.append('\n')
                    if (a.note.isNotBlank()) sb.append(a.note.trim()).append("\n\n")
                }
            }
            out["entries/${safe(slug)}.md"] = sb.toString()
        }
        for (c in b.concepts) {
            val items = b.conceptItems.filter { it.conceptId == c.id }
            val folders = b.folderItems.filter { it.itemType == ItemType.CONCEPT && it.itemId == c.id }.map { FolderTree.path(b.folders, it.folderId) }
            val sb = StringBuilder()
            sb.append("---\ntitle: ").append(yaml(c.name)).append("\ntype: concept\nfolders: ").append(list(folders)).append("\n---\n\n")
            sb.append("# ").append(c.name).append("\n\n")
            if (c.summary.isNotBlank()) sb.append(c.summary.trim()).append("\n\n")
            for ((type, label) in listOf(ConceptItemType.PASSAGE to "Passages", ConceptItemType.DEFINITION to "Definitions", ConceptItemType.EXPLANATION to "Explanations")) {
                val xs = items.filter { it.type == type }
                if (xs.isEmpty()) continue
                sb.append("## ").append(label).append("\n\n")
                for (i in xs) {
                    sb.append("> ").append(i.text.replace("\n", "\n> ")).append('\n')
                    val src = listOfNotNull(i.entryTitle?.let { t -> "[$t](${SepExtractor.entryUrl(i.slug ?: "")})" }, i.sectionTitle?.takeIf { it.isNotBlank() }, i.source.takeIf { it.isNotBlank() })
                    if (src.isNotEmpty()) sb.append(">\n> — ").append(src.joinToString(", ")).append('\n')
                    sb.append('\n')
                }
            }
            out["concepts/${safe(c.name)}.md"] = sb.toString()
        }
        return out
    }

    private fun yaml(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    private fun list(xs: List<String>) = if (xs.isEmpty()) "[]" else xs.joinToString(", ", "[", "]") { yaml(it) }
    fun safe(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "untitled" }.take(80)
}
