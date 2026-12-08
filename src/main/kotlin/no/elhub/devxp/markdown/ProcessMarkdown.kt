package no.elhub.devxp.markdown

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

@UntrackedTask(because = "Updates source Markdown in place using live vocabulary data.")
abstract class ProcessMarkdown : DefaultTask() {
    @get:Internal
    abstract val projectDirectory: DirectoryProperty

    @get:Input
    abstract val vocabularyUrl: Property<String>

    @get:Input
    abstract val language: Property<String>

    @TaskAction
    fun process() {
        val root = projectDirectory.get().asFile.toPath()
        val pages = mutableListOf<File>()
        val readme = root.resolve("README.md")
        if (Files.isRegularFile(readme, NOFOLLOW_LINKS)) pages.add(readme.toFile())
        val docs = root.resolve("docs")
        if (Files.isDirectory(docs, NOFOLLOW_LINKS)) {
            Files.walk(docs).use { paths ->
                paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) && it.toString().endsWith(".md") }
                    .sorted()
                    .forEach { pages.add(it.toFile()) }
            }
        }
        val vocabulary = Vocabulary(vocabularyUrl.get(), language.get())
        val changes = pages.mapNotNull { page ->
            val original = page.readText()
            val updated = try {
                processMarkdown(original, vocabulary::lookup)
            } catch (exception: VocabularyException) {
                throw VocabularyException("$page: ${exception.message}", exception)
            }
            if (updated == original) null else page to updated
        }
        changes.forEach { (page, updated) -> page.writeText(updated) }
        logger.lifecycle("Updated ${changes.size} Markdown file(s).")
    }
}
