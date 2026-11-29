# Chronicle — Markdown and Rich-Text Editor Contract

**Canonical Representation:** CommonMark-compliant UTF-8 Markdown (`journal_entries.markdownBody`).

## 1. Supported Rich-Text Subset
The Phase 1A rich-text editor operates on the same logical document as Markdown mode and supports lossless bidirectional conversion for:
- Paragraphs & line breaks
- Headings (`#` through `######`)
- Bold (`**text**`), Italics (`*text*`), Strikethrough (`~~text~~`)
- Ordered lists (`1. `) and Unordered lists (`- `) including nested lists
- Checklists / Task lists (`- [ ] `, `- [x] `)
- Block quotations (`> `)
- Inline links (`[label](url)`)
- Code blocks (fenced ```` ``` ````) and inline code (`` `code` ``)
- Inline media references (`![caption](chronicle-media://<attachment-uuid>)`)

## 2. Critical Invariants
1. **Lossless Mode Switching:** Switching `Markdown <-> Rich Text` must never silently drop supported formatting or corrupt Unicode (Hindi Devanagari, English-Hindi mixed text, Emoji, ZWJ sequences).
2. **Unsupported Markdown Preservation:** Any Markdown construct not natively rendered by a rich-text widget (e.g., tables, footnotes, HTML blocks) must be preserved verbatim as an opaque/raw Markdown block rather than stripped.
3. **Stable Media References:** Inline media uses `chronicle-media://<uuid>`—never temporary `content://` or `/data/user/0/...` file paths.
4. **No Proprietary Lock-In:** Canonical content is plain Markdown; exports remain readable in any standard text/Markdown viewer.

## 3. Revision Retention & Phase 0 Feasibility Spike Results
- **Revision Retention (`OD-005`):** Default 100 revisions per entry; preserves original published revision, latest 20 revisions, pinned revisions (pinned may exceed 100), and externally referenced revisions.
- **Selected Parser:** `org.commonmark:commonmark` (Apache-2.0, pure JVM/Android, zero native dependencies) + `commonmark-ext-gfm-strikethrough` + `commonmark-ext-task-list-items`.
- **Rejected Alternatives:**
  - *Proprietary rich-text JSON/HTML editors* (violates Markdown-canonical and portability contracts).
  - *Regex-only Markdown converters* (corrupts nested lists, escaping, and mixed Devanagari/Emoji).
- **Verified in Phase 0 Spike (`MarkdownRoundTripSpike`):** Tested headings, bold/italic/strikethrough, nested lists, checklists, blockquotes, links, fenced code, inline `chronicle-media://` references, Hindi Devanagari (`"आज का दिन बहुत अच्छा रहा — सुबह की परेड के बाद नोट्स लिखे।"`), mixed English-Hindi, and Emoji (`"🇮🇳 📝✨"`).
- **Known Limitations:** Complex GFM tables and raw HTML blocks are preserved as raw source blocks in Rich Text mode rather than rendered as interactive widgets in Phase 1A.
