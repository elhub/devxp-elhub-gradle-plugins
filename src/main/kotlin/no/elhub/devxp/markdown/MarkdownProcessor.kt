package no.elhub.devxp.markdown

private val marker = Regex("""<!--[ \t]*(?:vocab:|/vocab\b)[^\r\n]*?(?:-->|(?=\r?$))""", RegexOption.MULTILINE)
private val openingMarker = Regex("""<!--[ \t]*vocab:(label|definition)[ \t]+([a-zA-Z0-9_-]+)[ \t]*-->""")
private val closingMarker = Regex("""<!--[ \t]*/vocab[ \t]*-->""")
private val lineBreak = Regex("""\s*\R\s*""")

fun processMarkdown(markdown: String, lookup: (field: String, id: String) -> String): String {
    val markers = marker.findAll(markdown).iterator()
    return buildString {
        var cursor = 0
        while (markers.hasNext()) {
            val start = markers.next()
            val (field, id) = openingMarker.matchEntire(start.value)?.destructured
                ?: throw VocabularyException("Malformed or unpaired vocabulary marker: ${start.value}")
            if (!markers.hasNext()) throw VocabularyException("Unpaired vocabulary marker: ${start.value}")
            val end = markers.next()
            if (!closingMarker.matches(end.value)) {
                throw VocabularyException("Expected <!-- /vocab --> after ${start.value}, found ${end.value}")
            }

            val body = markdown.substring(start.range.last + 1, end.range.first)
            val leading = body.takeWhile { it.isWhitespace() }
            val trailing = body.drop(leading.length).takeLastWhile { it.isWhitespace() }
            val text = lookup(field, id).replace(lineBreak, " ")
                .replace("&", "&amp;").replace("<", "&lt;").replace("|", "&#124;")
            append(markdown, cursor, start.range.last + 1)
            append(leading)
            append(text)
            append(trailing)
            cursor = end.range.first
        }
        append(markdown, cursor, markdown.length)
    }
}
