package com.chronicle.journal.core.editor

import org.commonmark.Extension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.Node
import org.commonmark.parser.Parser
import org.commonmark.renderer.markdown.MarkdownRenderer

/**
 * Phase 0 technical feasibility spike validating CommonMark parsing and deterministic
 * Markdown round-trip rendering for Chronicle's supported subset, including Hindi,
 * mixed English-Hindi, Emoji, nested lists, checklists, and chronicle-media:// references.
 */
object MarkdownSpike {
    private val extensions: List<Extension> = listOf(
        StrikethroughExtension.create(),
        TaskListItemsExtension.create(),
    )

    private val parser: Parser = Parser.builder()
        .extensions(extensions)
        .build()

    private val markdownRenderer: MarkdownRenderer = MarkdownRenderer.builder()
        .extensions(extensions)
        .build()

    fun parse(markdown: String): Node = parser.parse(markdown)

    fun roundTrip(markdown: String): String {
        val document = parse(markdown)
        return markdownRenderer.render(document)
    }

    fun extractChronicleMediaIds(markdown: String): List<String> {
        val regex = Regex("""chronicle-media://([0-9a-fA-F-]{36})""")
        return regex.findAll(markdown).map { it.groupValues[1] }.toList()
    }
}
