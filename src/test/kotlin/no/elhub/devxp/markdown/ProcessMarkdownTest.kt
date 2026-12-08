package no.elhub.devxp.markdown

import com.sun.net.httpserver.HttpServer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testkit.runner.GradleRunner
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class ProcessMarkdownTest : FunSpec({
    val root = Files.createTempDirectory("markdown").toFile()
    val requests = AtomicInteger()
    var status = 200
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/concepts/address.jsonld") { exchange ->
            requests.incrementAndGet()
            val response = conceptJson().toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(status, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        start()
    }
    val baseUrl = "http://127.0.0.1:${server.address.port}/concepts"
    val label = "<!-- vocab:label address -->Old<!-- /vocab -->"
    val definition = "<!-- vocab:definition address -->Old<!-- /vocab -->"
    val project = ProjectBuilder.builder().withProjectDir(root).build()
    val task = project.tasks.create("processMarkdown", ProcessMarkdown::class.java).apply {
        projectDirectory.set(root)
        vocabularyUrl.set(baseUrl)
        language.set("en")
    }
    beforeTest {
        root.resolve("README.md").writeText(label)
        root.resolve("docs/nested").mkdirs()
        root.resolve("docs/nested/page.md").writeText(definition)
        requests.set(0)
        status = 200
    }
    afterSpec {
        server.stop(0)
        root.deleteRecursively()
    }

    test("updates README and nested docs while fetching each concept once per run") {
        val ignored = root.resolve("docs/ignored.txt").apply { writeText(label) }
        task.process()
        root.resolve("README.md").readText() shouldBe label.replace("Old", "Address")
        root.resolve("docs/nested/page.md").readText() shouldBe definition.replace("Old", "A physical place.")
        ignored.readText() shouldBe label
        requests.get() shouldBe 1
        task.process()
        requests.get() shouldBe 2
    }

    test("does not write any files when a later file contains an invalid marker") {
        root.resolve("docs/nested/page.md").writeText("<!-- vocab:label address -->")
        val exception = shouldThrow<VocabularyException> { task.process() }
        exception.message shouldContain "page.md"
        root.resolve("README.md").readText() shouldBe label
    }

    test("reports HTTP errors and preserves files") {
        status = 503
        val exception = shouldThrow<VocabularyException> { task.process() }
        exception.message shouldContain "HTTP 503"
        root.resolve("README.md").readText() shouldBe label
        root.resolve("docs/nested/page.md").readText() shouldBe definition
    }

    test("runs from kotlin-core with property overrides and configuration cache") {
        root.resolve("settings.gradle.kts").writeText("""rootProject.name = "markdown-test"""")
        root.resolve("build.gradle.kts").writeText("""plugins { id("no.elhub.devxp.kotlin-core") }""")
        val runner = GradleRunner.create().withProjectDir(root).withPluginClasspath().withArguments(
            "processMarkdown",
            "-PvocabularyUrl=$baseUrl",
            "-PvocabularyLanguage=no",
            "--configuration-cache",
            "-Dplatform.random.idempotence.check.rate=0"
        )
        root.resolve("docs/nested/page.md").writeText(label)
        runner.build().output shouldContain "Updated 2 Markdown file(s)."
        root.resolve("README.md").readText() shouldBe label.replace("Old", "Adresse")
        runner.build().output shouldContain "Reusing configuration cache."
        requests.get() shouldBe 2
    }
})
