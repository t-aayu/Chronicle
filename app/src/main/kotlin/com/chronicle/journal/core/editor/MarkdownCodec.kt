package com.chronicle.journal.core.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.chronicle.journal.core.common.ChronicleId
import org.commonmark.Extension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser
import org.commonmark.renderer.markdown.MarkdownRenderer

enum class InlineFormat {
    BOLD,
    ITALIC,
    STRIKETHROUGH,
    CODE,
}

data class FormatRange(
    val start: Int,
    val end: Int,
    val format: InlineFormat,
)

data class LinkRange(
    val start: Int,
    val end: Int,
    val url: String,
)

data class RichTextRun(
    val text: String,
    val formats: Set<InlineFormat> = emptySet(),
    val linkUrl: String? = null,
)

enum class ListKind {
    BULLET,
    ORDERED,
    CHECKLIST,
}

sealed interface RichBlock {
    val id: String

    data class ParagraphBlock(
        override val id: String = ChronicleId.random().value,
        val runs: List<RichTextRun>,
    ) : RichBlock

    data class HeadingBlock(
        override val id: String = ChronicleId.random().value,
        val level: Int,
        val runs: List<RichTextRun>,
    ) : RichBlock

    data class ListItemBlock(
        override val id: String = ChronicleId.random().value,
        val kind: ListKind,
        val indentLevel: Int,
        val checked: Boolean = false,
        val orderNumber: Int = 1,
        val runs: List<RichTextRun>,
    ) : RichBlock

    data class BlockQuoteBlock(
        override val id: String = ChronicleId.random().value,
        val runs: List<RichTextRun>,
    ) : RichBlock

    data class CodeBlock(
        override val id: String = ChronicleId.random().value,
        val info: String,
        val code: String,
    ) : RichBlock

    data class MediaReferenceBlock(
        override val id: String = ChronicleId.random().value,
        val caption: String,
        val attachmentId: String,
    ) : RichBlock

    data class RawMarkdownBlock(
        override val id: String = ChronicleId.random().value,
        val rawMarkdown: String,
    ) : RichBlock
}

data class RichTextDocument(
    val blocks: List<RichBlock>,
    val hasUnsupportedSyntax: Boolean,
)

/**
 * Bidirectional CommonMark codec for Chronicle's supported rich-text subset.
 * Unsupported Markdown constructs are preserved verbatim as RawMarkdownBlock
 * so switching Rich Text <-> Markdown never drops user content.
 */
object MarkdownCodec {
    private val extensions: List<Extension> = listOf(
        StrikethroughExtension.create(),
        TaskListItemsExtension.create(),
    )

    private val parser: Parser = Parser.builder()
        .extensions(extensions)
        .includeSourceSpans(IncludeSourceSpans.BLOCKS)
        .build()

    private val renderer: MarkdownRenderer = MarkdownRenderer.builder()
        .extensions(extensions)
        .build()

    fun parseToRichDocument(markdown: String): RichTextDocument {
        if (markdown.isEmpty()) {
            return RichTextDocument(
                blocks = listOf(RichBlock.ParagraphBlock(runs = listOf(RichTextRun("")))),
                hasUnsupportedSyntax = false,
            )
        }

        val lines = markdown.split("\n")
        val doc = parser.parse(markdown)
        val blocks = mutableListOf<RichBlock>()
        var hasUnsupported = false

        var child = doc.firstChild
        while (child != null) {
            when (child) {
                is Paragraph -> {
                    val singleMedia = extractSingleMediaImage(child)
                    if (singleMedia != null) {
                        blocks += singleMedia
                    } else {
                        blocks += RichBlock.ParagraphBlock(runs = extractRuns(child))
                    }
                }
                is Heading -> {
                    blocks += RichBlock.HeadingBlock(
                        level = child.level.coerceIn(1, 6),
                        runs = extractRuns(child),
                    )
                }
                is BulletList -> {
                    extractListItems(child, ListKind.BULLET, indent = 0, out = blocks)
                }
                is OrderedList -> {
                    extractListItems(child, ListKind.ORDERED, indent = 0, out = blocks)
                }
                is BlockQuote -> {
                    val runs = extractQuoteRuns(child)
                    if (runs != null) {
                        blocks += RichBlock.BlockQuoteBlock(runs = runs)
                    } else {
                        hasUnsupported = true
                        blocks += RichBlock.RawMarkdownBlock(rawMarkdown = extractSource(child, lines))
                    }
                }
                is FencedCodeBlock -> {
                    blocks += RichBlock.CodeBlock(
                        info = child.info.orEmpty(),
                        code = child.literal.trimEnd('\n'),
                    )
                }
                is IndentedCodeBlock -> {
                    blocks += RichBlock.CodeBlock(
                        info = "",
                        code = child.literal.trimEnd('\n'),
                    )
                }
                is ThematicBreak, is HtmlBlock -> {
                    hasUnsupported = true
                    blocks += RichBlock.RawMarkdownBlock(rawMarkdown = extractSource(child, lines))
                }
                else -> {
                    hasUnsupported = true
                    val src = extractSource(child, lines).ifBlank { renderer.render(child).trimEnd() }
                    blocks += RichBlock.RawMarkdownBlock(rawMarkdown = src)
                }
            }
            child = child.next
        }

        if (blocks.isEmpty()) {
            blocks += RichBlock.ParagraphBlock(runs = listOf(RichTextRun("")))
        }
        return RichTextDocument(blocks = blocks, hasUnsupportedSyntax = hasUnsupported)
    }

    fun serializeToMarkdown(document: RichTextDocument): String {
        val sb = StringBuilder()
        var index = 0
        val blocks = document.blocks

        while (index < blocks.size) {
            if (index > 0) sb.append("\n\n")
            when (val block = blocks[index]) {
                is RichBlock.ParagraphBlock -> sb.append(serializeRuns(block.runs))
                is RichBlock.HeadingBlock -> {
                    sb.append("#".repeat(block.level.coerceIn(1, 6))).append(' ').append(serializeRuns(block.runs))
                }
                is RichBlock.BlockQuoteBlock -> {
                    val quoted = serializeRuns(block.runs).lines().joinToString("\n") { "> $it" }
                    sb.append(quoted)
                }
                is RichBlock.CodeBlock -> {
                    sb.append("```").append(block.info).append('\n')
                        .append(block.code).append('\n')
                        .append("```")
                }
                is RichBlock.MediaReferenceBlock -> {
                    sb.append("![").append(block.caption).append("](chronicle-media://").append(block.attachmentId).append(')')
                }
                is RichBlock.RawMarkdownBlock -> {
                    sb.append(block.rawMarkdown.trimEnd('\n'))
                }
                is RichBlock.ListItemBlock -> {
                    val listLines = mutableListOf<String>()
                    while (index < blocks.size && blocks[index] is RichBlock.ListItemBlock) {
                        val item = blocks[index] as RichBlock.ListItemBlock
                        val indent = "  ".repeat(item.indentLevel.coerceAtLeast(0))
                        val prefix = when (item.kind) {
                            ListKind.BULLET -> "- "
                            ListKind.ORDERED -> "${item.orderNumber}. "
                            ListKind.CHECKLIST -> if (item.checked) "- [x] " else "- [ ] "
                        }
                        listLines += "$indent$prefix${serializeRuns(item.runs)}"
                        index++
                    }
                    sb.append(listLines.joinToString("\n"))
                    continue
                }
            }
            index++
        }
        return sb.toString()
    }

    fun runsToPlainText(runs: List<RichTextRun>): String =
        runs.joinToString("") { it.text }

    fun toAnnotatedString(
        runs: List<RichTextRun>,
        linkColor: Color,
        codeBackground: Color,
    ): AnnotatedString = buildAnnotatedString {
        for (run in runs) {
            val start = length
            append(run.text)
            val end = length
            if (start < end) {
                val style = SpanStyle(
                    fontWeight = if (InlineFormat.BOLD in run.formats) FontWeight.Bold else null,
                    fontStyle = if (InlineFormat.ITALIC in run.formats) FontStyle.Italic else null,
                    textDecoration = when {
                        run.linkUrl != null -> TextDecoration.Underline
                        InlineFormat.STRIKETHROUGH in run.formats -> TextDecoration.LineThrough
                        else -> null
                    },
                    fontFamily = if (InlineFormat.CODE in run.formats) FontFamily.Monospace else null,
                    background = if (InlineFormat.CODE in run.formats) codeBackground else Color.Unspecified,
                    color = if (run.linkUrl != null) linkColor else Color.Unspecified,
                )
                addStyle(style, start, end)
            }
        }
    }

    fun toggleFormatOnRuns(
        runs: List<RichTextRun>,
        selectionStart: Int,
        selectionEnd: Int,
        format: InlineFormat,
    ): List<RichTextRun> {
        val plain = runsToPlainText(runs)
        val start = selectionStart.coerceIn(0, plain.length)
        val end = selectionEnd.coerceIn(start, plain.length)
        if (start == end) return runs

        val charFormats = expandFormatsPerChar(runs)
        val allHaveFormat = (start until end).all { format in charFormats[it] }
        for (i in start until end) {
            if (allHaveFormat) {
                charFormats[i].remove(format)
            } else {
                charFormats[i].add(format)
            }
        }
        val links = expandLinksPerChar(runs)
        return collapseCharsToRuns(plain, charFormats, links)
    }

    fun applyLinkOnRuns(
        runs: List<RichTextRun>,
        selectionStart: Int,
        selectionEnd: Int,
        url: String,
    ): List<RichTextRun> {
        val plain = runsToPlainText(runs)
        val start = selectionStart.coerceIn(0, plain.length)
        val end = selectionEnd.coerceIn(start, plain.length)
        if (start == end || url.isBlank()) return runs

        val charFormats = expandFormatsPerChar(runs)
        val links = expandLinksPerChar(runs)
        val trimmedUrl = url.trim()
        for (i in start until end) {
            links[i] = trimmedUrl
        }
        return collapseCharsToRuns(plain, charFormats, links)
    }

    fun updateRunsTextPreservingFormats(
        oldRuns: List<RichTextRun>,
        newText: String,
    ): List<RichTextRun> {
        val oldText = runsToPlainText(oldRuns)
        if (oldText == newText) return oldRuns
        if (newText.isEmpty()) return listOf(RichTextRun(""))
        if (oldText.isEmpty()) return listOf(RichTextRun(newText))

        val oldFormats = expandFormatsPerChar(oldRuns)
        val oldLinks = expandLinksPerChar(oldRuns)

        var prefix = 0
        while (prefix < oldText.length && prefix < newText.length && oldText[prefix] == newText[prefix]) {
            prefix++
        }
        var oldSuffix = oldText.length
        var newSuffix = newText.length
        while (oldSuffix > prefix && newSuffix > prefix && oldText[oldSuffix - 1] == newText[newSuffix - 1]) {
            oldSuffix--
            newSuffix--
        }

        val newFormats = Array(newText.length) { mutableSetOf<InlineFormat>() }
        val newLinks = arrayOfNulls<String>(newText.length)

        for (i in 0 until prefix) {
            newFormats[i].addAll(oldFormats[i])
            newLinks[i] = oldLinks[i]
        }
        val inheritedFormats = when {
            prefix > 0 -> oldFormats[prefix - 1]
            prefix < oldFormats.size -> oldFormats[prefix]
            else -> emptySet()
        }
        for (i in prefix until newSuffix) {
            newFormats[i].addAll(inheritedFormats)
        }
        val tailLen = newText.length - newSuffix
        for (k in 0 until tailLen) {
            newFormats[newSuffix + k].addAll(oldFormats[oldSuffix + k])
            newLinks[newSuffix + k] = oldLinks[oldSuffix + k]
        }

        return collapseCharsToRuns(newText, newFormats, newLinks)
    }

    private fun expandFormatsPerChar(runs: List<RichTextRun>): Array<MutableSet<InlineFormat>> {
        val total = runs.sumOf { it.text.length }
        val arr = Array(total) { mutableSetOf<InlineFormat>() }
        var idx = 0
        for (run in runs) {
            for (c in run.text) {
                arr[idx++].addAll(run.formats)
            }
        }
        return arr
    }

    private fun expandLinksPerChar(runs: List<RichTextRun>): Array<String?> {
        val total = runs.sumOf { it.text.length }
        val arr = arrayOfNulls<String>(total)
        var idx = 0
        for (run in runs) {
            for (c in run.text) {
                arr[idx++] = run.linkUrl
            }
        }
        return arr
    }

    private fun collapseCharsToRuns(
        text: String,
        formats: Array<MutableSet<InlineFormat>>,
        links: Array<String?>,
    ): List<RichTextRun> {
        if (text.isEmpty()) return listOf(RichTextRun(""))
        val result = mutableListOf<RichTextRun>()
        var runStart = 0
        for (i in 1..text.length) {
            val boundary = i == text.length ||
                formats[i] != formats[runStart] ||
                links[i] != links[runStart]
            if (boundary) {
                result += RichTextRun(
                    text = text.substring(runStart, i),
                    formats = formats[runStart].toSet(),
                    linkUrl = links[runStart],
                )
                runStart = i
            }
        }
        return result
    }

    private fun serializeRuns(runs: List<RichTextRun>): String {
        val sb = StringBuilder()
        for (run in runs) {
            if (run.text.isEmpty()) continue
            var chunk = run.text
            if (InlineFormat.CODE in run.formats) {
                chunk = "`$chunk`"
            } else {
                if (InlineFormat.BOLD in run.formats) chunk = "**$chunk**"
                if (InlineFormat.ITALIC in run.formats) chunk = "*$chunk*"
                if (InlineFormat.STRIKETHROUGH in run.formats) chunk = "~~$chunk~~"
            }
            if (run.linkUrl != null) {
                chunk = "[$chunk](${run.linkUrl})"
            }
            sb.append(chunk)
        }
        return sb.toString()
    }

    private fun extractListItems(
        listNode: Node,
        defaultKind: ListKind,
        indent: Int,
        out: MutableList<RichBlock>,
    ) {
        var orderCounter = (listNode as? OrderedList)?.markerStartNumber ?: 1
        var itemNode = listNode.firstChild
        while (itemNode != null) {
            if (itemNode is ListItem) {
                var taskMarker: TaskListItemMarker? = null
                val inlineRuns = mutableListOf<RichTextRun>()
                var child = itemNode.firstChild
                while (child != null) {
                    when (child) {
                        is TaskListItemMarker -> taskMarker = child
                        is Paragraph -> inlineRuns += extractRuns(child)
                        is BulletList -> {
                            // Flush current item before nested list
                            out += RichBlock.ListItemBlock(
                                kind = if (taskMarker != null) ListKind.CHECKLIST else defaultKind,
                                indentLevel = indent,
                                checked = taskMarker?.isChecked ?: false,
                                orderNumber = orderCounter,
                                runs = inlineRuns.ifEmpty { listOf(RichTextRun("")) }.toList(),
                            )
                            inlineRuns.clear()
                            taskMarker = null
                            extractListItems(child, ListKind.BULLET, indent + 1, out)
                        }
                        is OrderedList -> {
                            out += RichBlock.ListItemBlock(
                                kind = if (taskMarker != null) ListKind.CHECKLIST else defaultKind,
                                indentLevel = indent,
                                checked = taskMarker?.isChecked ?: false,
                                orderNumber = orderCounter,
                                runs = inlineRuns.ifEmpty { listOf(RichTextRun("")) }.toList(),
                            )
                            inlineRuns.clear()
                            taskMarker = null
                            extractListItems(child, ListKind.ORDERED, indent + 1, out)
                        }
                        else -> inlineRuns += extractRuns(child)
                    }
                    child = child.next
                }
                if (inlineRuns.isNotEmpty() || taskMarker != null) {
                    out += RichBlock.ListItemBlock(
                        kind = if (taskMarker != null) ListKind.CHECKLIST else defaultKind,
                        indentLevel = indent,
                        checked = taskMarker?.isChecked ?: false,
                        orderNumber = orderCounter,
                        runs = inlineRuns.ifEmpty { listOf(RichTextRun("")) },
                    )
                }
                if (defaultKind == ListKind.ORDERED) orderCounter++
            }
            itemNode = itemNode.next
        }
    }

    private fun extractQuoteRuns(quote: BlockQuote): List<RichTextRun>? {
        val runs = mutableListOf<RichTextRun>()
        var child = quote.firstChild
        var first = true
        while (child != null) {
            if (child !is Paragraph) return null
            if (!first) runs += RichTextRun("\n")
            runs += extractRuns(child)
            first = false
            child = child.next
        }
        return runs.ifEmpty { listOf(RichTextRun("")) }
    }

    private fun extractSingleMediaImage(paragraph: Paragraph): RichBlock.MediaReferenceBlock? {
        val img = paragraph.firstChild as? Image ?: return null
        if (img.next != null) return null
        val dest = img.destination ?: return null
        if (!dest.startsWith("chronicle-media://")) return null
        val id = dest.removePrefix("chronicle-media://")
        val caption = (img.firstChild as? Text)?.literal.orEmpty()
        return RichBlock.MediaReferenceBlock(caption = caption, attachmentId = id)
    }

    private fun extractRuns(parent: Node): List<RichTextRun> {
        val runs = mutableListOf<RichTextRun>()
        collectRuns(parent, emptySet(), null, runs)
        return runs.ifEmpty { listOf(RichTextRun("")) }
    }

    private fun collectRuns(
        node: Node,
        activeFormats: Set<InlineFormat>,
        activeLink: String?,
        out: MutableList<RichTextRun>,
    ) {
        var child = node.firstChild
        while (child != null) {
            when (child) {
                is Text -> out += RichTextRun(child.literal, activeFormats, activeLink)
                is Code -> out += RichTextRun(child.literal, activeFormats + InlineFormat.CODE, activeLink)
                is StrongEmphasis -> collectRuns(child, activeFormats + InlineFormat.BOLD, activeLink, out)
                is Emphasis -> collectRuns(child, activeFormats + InlineFormat.ITALIC, activeLink, out)
                is Strikethrough -> collectRuns(child, activeFormats + InlineFormat.STRIKETHROUGH, activeLink, out)
                is Link -> collectRuns(child, activeFormats, child.destination, out)
                is SoftLineBreak, is HardLineBreak -> out += RichTextRun("\n", activeFormats, activeLink)
                is TaskListItemMarker -> Unit // handled by list extractor
                else -> collectRuns(child, activeFormats, activeLink, out)
            }
            child = child.next
        }
    }

    private fun extractSource(node: Node, lines: List<String>): String {
        val spans = node.sourceSpans
        if (spans.isEmpty()) return ""
        val firstLine = spans.first().lineIndex
        val lastLine = spans.last().lineIndex
        return lines.subList(
            firstLine.coerceIn(0, lines.lastIndex),
            (lastLine + 1).coerceIn(0, lines.size),
        ).joinToString("\n")
    }
}
