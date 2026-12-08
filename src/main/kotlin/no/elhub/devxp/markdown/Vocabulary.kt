package no.elhub.devxp.markdown

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.gradle.api.GradleException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

class VocabularyException(message: String, cause: Throwable? = null) : GradleException(message, cause)

private const val CONCEPT_BASE = "https://vocabulary.elhub.no/concepts/"
private const val SKOS = "http://www.w3.org/2004/02/skos/core#"

internal class Vocabulary(private val baseUrl: String, private val language: String) {
    private val concepts = mutableMapOf<String, JsonObject>()

    init {
        val uri = try {
            URI(baseUrl)
        } catch (exception: java.net.URISyntaxException) {
            throw VocabularyException("Invalid vocabulary URL '$baseUrl'", exception)
        }
        if (uri.scheme !in listOf("http", "https") || uri.host == null || uri.query != null || uri.fragment != null) {
            throw VocabularyException("Vocabulary URL must be an HTTP(S) base URL without a query or fragment: '$baseUrl'")
        }
        if (language.isBlank()) throw VocabularyException("Vocabulary language must not be blank")
    }

    fun lookup(field: String, id: String): String {
        val url = "${baseUrl.trimEnd('/')}/$id.jsonld"
        val concept = concepts.getOrPut(id) {
            val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", "application/ld+json, application/json")
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw VocabularyException("$url: HTTP ${connection.responseCode}")
                }
                val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseConcept(json, id, url)
            } catch (exception: IOException) {
                throw VocabularyException("$url: failed to fetch vocabulary concept", exception)
            } finally {
                connection.disconnect()
            }
        }
        return vocabularyText(concept, field, language, "$url ($CONCEPT_BASE$id)")
    }
}

internal fun parseConcept(json: String, id: String, source: String): JsonObject {
    val nodes = try {
        Json.parseToJsonElement(json) as? JsonArray
            ?: throw VocabularyException("$source: expected an expanded JSON-LD array")
    } catch (exception: SerializationException) {
        throw VocabularyException("$source: invalid JSON-LD", exception)
    }
    val concepts = mutableMapOf<String, JsonObject>()
    for (node in nodes) {
        val concept = node as? JsonObject
            ?: throw VocabularyException("$source: expected an object in the JSON-LD array")
        val uri = (concept["@id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw VocabularyException("$source: expected an @id on each JSON-LD object")
        if (concepts.put(uri, concept) != null) {
            throw VocabularyException("$source: duplicate concept '$uri'")
        }
    }
    return concepts["$CONCEPT_BASE$id"]
        ?: throw VocabularyException("$source: unknown vocabulary concept '$CONCEPT_BASE$id'")
}

internal fun vocabularyText(concept: JsonObject, field: String, language: String, source: String): String {
    val property = when (field) {
        "label" -> "prefLabel"
        "definition" -> "definition"
        else -> throw VocabularyException("$source: unsupported vocabulary field '$field'")
    }
    val values = (concept["$SKOS$property"] as? JsonArray).orEmpty()
    return values.filterIsInstance<JsonObject>()
        .filter { (it["@language"] as? JsonPrimitive)?.takeIf { value -> value.isString }?.content.equals(language, true) }
        .singleOrNull()
        ?.let { (it["@value"] as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: throw VocabularyException("$source: expected exactly one non-blank $field in '$language'")
}
