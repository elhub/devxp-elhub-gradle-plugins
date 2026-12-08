package no.elhub.devxp.markdown

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class MarkdownProcessorTest : FunSpec({
    test("updates inline headings and multiline definitions preserving markers and whitespace") {
        val markdown = "### <!-- vocab:label authorization_grant_status_active -->Old<!-- /vocab -->\r\n\r\n" +
            "<!-- vocab:definition authorization_grant_status_active -->\r\nOld definition.\r\n<!-- /vocab -->"
        val updated = processMarkdown(markdown) { field, id ->
            id shouldBe "authorization_grant_status_active"
            if (field == "label") "Active" else "Currently valid."
        }
        updated shouldBe markdown.replace(">Old<", ">Active<").replace("Old definition.", "Currently valid.")
        processMarkdown(updated) { field, _ ->
            if (field == "label") "Active" else "Currently valid."
        } shouldBe updated
    }

    test("leaves unmarked Markdown unchanged without looking up values") {
        val markdown = "# Heading\n\n<!-- comment -->\nText."
        processMarkdown(markdown) { _, _ -> error("Unexpected lookup") } shouldBe markdown
    }

    test("normalizes line breaks and escapes HTML and table delimiters") {
        processMarkdown("<!-- vocab:label address --><!-- /vocab -->") { _, _ ->
            "A & B\r\n  <place> | unit"
        } shouldBe "<!-- vocab:label address -->A &amp; B &lt;place> &#124; unit<!-- /vocab -->"
    }

    test("rejects malformed, nested, unsupported and unpaired markers") {
        listOf(
            "<!-- vocab:label address -->old",
            "<!-- /vocab -->",
            "<!-- vocab:unknown address -->old<!-- /vocab -->",
            "<!-- vocab:label ../address -->old<!-- /vocab -->",
            "<!-- vocab:label address -->old<!-- vocab:label address --><!-- /vocab -->",
            "<!-- vocab:label address\nold<!-- /vocab -->",
            "<!-- vocab:label address -->old<!-- /vocab",
        ).forEach { markdown ->
            shouldThrow<VocabularyException> { processMarkdown(markdown) { _, _ -> "Address" } }
        }
    }
})
