package de.sununtouch.smartsunrise.docs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Checks the user manual in `docs/manual`, one Markdown file per language, against itself, the other language and the
 * texts of the app and of its bridge app.
 *
 * Unit tests run in the `app` directory, so the repository root is one level up. The Gradle test task lists
 * `docs/manual` as an input, so that a change of the text alone runs this test again.
 */
class ManualTest {

    /** A manual file and the folder of the `strings.xml` of the same language. */
    private class Language(val code: String, val valuesDir: String) {
        val file = File(MANUAL_DIR, "$code.md")
        val text: String by lazy { file.readText().replace("\r\n", "\n") }
    }

    private val languages = listOf(Language("en", "values"), Language("de", "values-de"))

    @Test
    fun `both languages have the same numbered chapters`() {
        val counts = languages.map { language ->
            val numbers = chapterHeadings(language.text).map { it.first }
            assertEquals("${language.code}: chapters are numbered 1, 2, 3 …", (1..numbers.size).toList(), numbers)
            numbers.size
        }
        assertTrue("the manual has chapters", counts.first() > 0)
        assertEquals("both languages have as many chapters", counts.first(), counts.last())
    }

    @Test
    fun `both languages show the same pictures in the same order`() {
        val names = languages.map { language ->
            val blocks = Regex("<picture>").findAll(language.text).count()
            val found = PICTURE.findAll(language.text).map { match ->
                val (folder, name) = match.destructured
                assertEquals("${language.code}: $name comes from the folder of its language", language.code, folder)
                listOf("light", "dark").forEach { theme ->
                    val picture = File(MANUAL_DIR, "images/$folder/$name-$theme.png")
                    assertTrue("${language.code}: ${picture.name} is a file", picture.isFile)
                }
                name
            }.toList()
            assertEquals("${language.code}: every picture has a light and a dark file and a description", blocks, found.size)
            assertEquals("${language.code}: pictures are unique", found.distinct(), found)
            found
        }
        assertTrue("the manual shows pictures", names.first().isNotEmpty())
        assertEquals(names.first(), names.last())
    }

    @Test
    fun `the contents link every chapter`() {
        languages.forEach { language ->
            val links = LINK.findAll(language.text).map { it.groupValues[1] }.toSet()
            chapterHeadings(language.text).forEach { (_, heading) ->
                val anchor = "#" + slug(heading)
                assertTrue("${language.code}: the contents link $anchor", anchor in links)
            }
        }
    }

    @Test
    fun `every link reaches a heading or a file`() {
        languages.forEach { language ->
            val ownAnchors = anchors(language.text)
            LINK.findAll(language.text).map { it.groupValues[1] }.forEach { target ->
                when {
                    target.startsWith("http://") || target.startsWith("https://") -> Unit
                    target.startsWith("#") ->
                        assertTrue("${language.code}: $target is a heading", target.drop(1) in ownAnchors)
                    else -> {
                        val path = target.substringBefore('#')
                        val linked = File(language.file.parentFile, path)
                        assertTrue("${language.code}: $target is a file", linked.isFile)
                        val anchor = target.substringAfter('#', "")
                        if (anchor.isNotEmpty() && path.endsWith(".md")) {
                            assertTrue("${language.code}: $target is a heading", anchor in anchors(linked.readText()))
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `bold text is a text of the app in the same language`() {
        languages.forEach { language ->
            // The remote control chapter also names the screens of the bridge app, which has texts of its own.
            val texts = listOf("src/main/res", BRIDGE_RES).flatMap { appTexts(File("$it/${language.valuesDir}/strings.xml")) }
            val bold = BOLD.findAll(language.text).map { it.groupValues[1].collapseSpaces() }.toList()
            assertTrue("${language.code}: the manual names parts of the app", bold.isNotEmpty())
            val unknown = bold.filter { name -> texts.none { name in it } }.distinct()
            assertEquals("${language.code}: bold text that the app does not show", emptyList<String>(), unknown)
        }
    }

    @Test
    fun `the readme points to both languages`() {
        val readme = File(MANUAL_DIR, "../../README.md").readText()
        languages.forEach { assertTrue("README links ${it.code}.md", "docs/manual/${it.code}.md" in readme) }
    }

    /** The chapters, `## 1. Title`, as their number and their whole heading text. */
    private fun chapterHeadings(markdown: String): List<Pair<Int, String>> =
        headings(markdown).mapNotNull { (level, text) ->
            if (level != 2) return@mapNotNull null
            CHAPTER.matchEntire(text)?.let { it.groupValues[1].toInt() to text }
        }

    /** All headings outside of code blocks, as their level and text. */
    private fun headings(markdown: String): List<Pair<Int, String>> {
        var inCode = false
        return markdown.lines().mapNotNull { line ->
            if (line.trimStart().startsWith("```")) inCode = !inCode
            if (inCode) return@mapNotNull null
            HEADING.matchEntire(line)?.let { it.groupValues[1].length to it.groupValues[2].trim() }
        }
    }

    /** The anchors GitHub and Forgejo give the headings of [markdown], with `-1`, `-2` … for repeated ones. */
    private fun anchors(markdown: String): Set<String> {
        val seen = mutableMapOf<String, Int>()
        return headings(markdown).map { (_, text) ->
            val base = slug(text)
            val count = seen.getOrDefault(base, 0)
            seen[base] = count + 1
            if (count == 0) base else "$base-$count"
        }.toSet()
    }

    /** The anchor of a heading: lower case, without punctuation, with a hyphen for each space. */
    private fun slug(heading: String): String =
        heading.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}\\p{Pc} -]"), "").replace(' ', '-')

    /** Every text of a `strings.xml`: strings, plurals and arrays, unescaped as the app shows them. */
    private fun appTexts(file: File): List<String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        return listOf("string", "item").flatMap { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).map { (nodes.item(it) as Element).textContent.unescapeAndroid().collapseSpaces() }
        }
    }

    private fun String.unescapeAndroid(): String = replace("\\'", "'")
        .replace("\\\"", "\"")
        .replace("\\n", " ")
        .replace("\\u00a0", " ")
        .replace('\u00A0', ' ')

    private fun String.collapseSpaces(): String = trim().replace(Regex("\\s+"), " ")

    private companion object {
        val MANUAL_DIR = File("../docs/manual")
        const val BRIDGE_RES = "../bridge/src/main/res"
        val HEADING = Regex("(#{1,6})\\s+(.+)")
        val CHAPTER = Regex("(\\d+)\\.\\s+.+")
        val LINK = Regex("\\[[^\\]]*]\\(([^)\\s]+)\\)")
        val BOLD = Regex("\\*\\*(.+?)\\*\\*", RegexOption.DOT_MATCHES_ALL)

        /** A picture of the manual: the light one for a light colour scheme, else the dark one; both of one name. */
        val PICTURE = Regex(
            "<picture>\\s*<source media=\"\\(prefers-color-scheme: light\\)\" " +
                "srcset=\"images/([a-z]+)/([a-z0-9-]+)-light\\.png\">\\s*" +
                "<img src=\"images/\\1/\\2-dark\\.png\"[^>]*\\salt=\"[^\"]+\"[^>]*>\\s*</picture>",
        )
    }
}
