package no.elhub.devxp.markdown

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

internal fun conceptJson(
    labels: String = """{"@value":"Address","@language":"en"},{"@value":"Adresse","@language":"no"}"""
): String = """
    [{
        "@id": "https://vocabulary.elhub.no/concepts/address",
        "http://www.w3.org/2004/02/skos/core#prefLabel": [$labels],
        "http://www.w3.org/2004/02/skos/core#definition": [
            {"@value":"A physical place.","@language":"en"}
        ]
    }]
""".trimIndent()

class VocabularyTest : FunSpec({
    test("selects concept by canonical URI and exact case-insensitive language") {
        val concept = parseConcept(conceptJson(), "address", "test")
        vocabularyText(concept, "label", "EN", "test") shouldBe "Address"
        vocabularyText(concept, "label", "no", "test") shouldBe "Adresse"
        vocabularyText(concept, "definition", "en", "test") shouldBe "A physical place."
    }

    test("rejects invalid JSON-LD, absent IDs, missing concepts and duplicates") {
        val objectJson = Json.parseToJsonElement(conceptJson()).jsonArray[0].jsonObject.toString()
        listOf("invalid", "{}", "[1]", "[{}]", "[]", "[$objectJson,$objectJson]").forEach { json ->
            shouldThrow<VocabularyException> { parseConcept(json, "address", "test") }
        }
    }

    test("rejects absent, blank, non-string and ambiguous translations without fallback") {
        listOf(
            "",
            """{"@value":"Adresse","@language":"no"}""",
            """{"@value":"  ","@language":"en"}""",
            """{"@value":12,"@language":"en"}""",
            """{"@value":"A","@language":"en"},{"@value":"B","@language":"EN"}""",
        ).forEach { labels ->
            val concept = parseConcept(conceptJson(labels), "address", "test")
            shouldThrow<VocabularyException> { vocabularyText(concept, "label", "en", "test") }
        }
    }

    test("rejects invalid service settings") {
        listOf("file:///tmp", "not a URL", "https://example.com?query=x", "https://example.com#fragment").forEach { url ->
            shouldThrow<VocabularyException> { Vocabulary(url, "en") }
        }
        shouldThrow<VocabularyException> { Vocabulary("https://example.com", "") }
    }
})
