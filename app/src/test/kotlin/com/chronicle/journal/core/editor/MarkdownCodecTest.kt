package com.chronicle.journal.core.editor

import com.chronicle.journal.core.common.ChronicleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownCodecTest {
    @Test
    fun parseAndSerialize_preservesSupportedFormattingHindiAndEmoji() {
        val mediaId = ChronicleId.random().value
        val markdown = """
            ## Morning Note — प्रातःकाल

            Today was **focused**, *calm*, and ~~rushed~~ with `inline()`.

            Mixed Hindi-English: आज का दिन अच्छा रहा 🇮🇳📝

            - Bullet one
              - Nested bullet
            - [x] Done task
            - [ ] Open task

            > Steadfastness in small things.

            ```kotlin
            val x = 42
            ```

            ![Parade](chronicle-media://$mediaId)
        """.trimIndent()

        val doc = MarkdownCodec.parseToRichDocument(markdown)
        assertFalse(doc.hasUnsupportedSyntax)

        val serialized = MarkdownCodec.serializeToMarkdown(doc)
        val reparsed = MarkdownCodec.parseToRichDocument(serialized)
        val reserialized = MarkdownCodec.serializeToMarkdown(reparsed)

        assertEquals(serialized, reserialized)
        assertTrue(serialized.contains("## Morning Note — प्रातःकाल"))
        assertTrue(serialized.contains("**focused**"))
        assertTrue(serialized.contains("*calm*"))
        assertTrue(serialized.contains("~~rushed~~"))
        assertTrue(serialized.contains("`inline()`"))
        assertTrue(serialized.contains("- [x] Done task"))
        assertTrue(serialized.contains("chronicle-media://$mediaId"))
        assertTrue(serialized.contains("आज का दिन अच्छा रहा 🇮🇳📝"))
    }

    @Test
    fun parseAndSerialize_preservesUnsupportedMarkdownWithoutSilentLoss() {
        val markdownWithHtmlAndHr = """
            Regular paragraph.

            ---

            <div>Preserved raw HTML</div>
        """.trimIndent()

        val doc = MarkdownCodec.parseToRichDocument(markdownWithHtmlAndHr)
        assertTrue(doc.hasUnsupportedSyntax)
        assertTrue(doc.blocks.any { it is RichBlock.RawMarkdownBlock })

        val serialized = MarkdownCodec.serializeToMarkdown(doc)
        assertTrue(serialized.contains("---"))
        assertTrue(serialized.contains("<div>Preserved raw HTML</div>"))
    }

    @Test
    fun toggleFormatOnRuns_togglesBoldAndPreservesText() {
        val runs = listOf(RichTextRun("Hello Chronicle"))
        val bolded = MarkdownCodec.toggleFormatOnRuns(runs, 6, 15, InlineFormat.BOLD)
        assertEquals("Hello Chronicle", MarkdownCodec.runsToPlainText(bolded))
        assertTrue(bolded.any { it.text == "Chronicle" && InlineFormat.BOLD in it.formats })

        val unbolded = MarkdownCodec.toggleFormatOnRuns(bolded, 6, 15, InlineFormat.BOLD)
        assertTrue(unbolded.all { InlineFormat.BOLD !in it.formats })
    }
}
