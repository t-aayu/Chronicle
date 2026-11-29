package com.chronicle.journal.core.editor

import com.chronicle.journal.core.common.ChronicleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownSpikeTest {
    @Test
    fun roundTrip_preservesHindiEnglishEmojiListsAndMediaRefs() {
        val mediaId = ChronicleId.random().value
        val source = buildString {
            appendLine("# Morning Reflection — प्रातःकालीन चिंतन")
            appendLine()
            appendLine("Today's parade went well with **discipline**, *clarity*, and ~~hesitation~~.")
            appendLine()
            appendLine("Mixed Hindi-English: आज का दिन बहुत अच्छा रहा — notes written in English & हिन्दी। 🇮🇳📝")
            appendLine()
            appendLine("- First item")
            appendLine("  - Nested item")
            appendLine("- [x] Completed checklist item")
            appendLine("- [ ] Pending checklist item")
            appendLine()
            appendLine("> Steadfastness in small things.")
            appendLine()
            appendLine("![Parade Ground](chronicle-media://$mediaId)")
        }

        val rendered = MarkdownSpike.roundTrip(source)
        val reRendered = MarkdownSpike.roundTrip(rendered)

        // Deterministic idempotence after canonical CommonMark normalization
        assertEquals(rendered, reRendered)
        assertTrue(rendered.contains("प्रातःकालीन चिंतन"))
        assertTrue(rendered.contains("हिन्दी। 🇮🇳📝"))
        assertTrue(rendered.contains("**discipline**"))
        assertTrue(rendered.contains("*clarity*"))
        assertTrue(rendered.contains("~~hesitation~~"))
        assertTrue(rendered.contains("chronicle-media://$mediaId"))
        assertEquals(listOf(mediaId), MarkdownSpike.extractChronicleMediaIds(rendered))
    }
}
