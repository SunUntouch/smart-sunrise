package de.sununtouch.smartsunrise.docs

import de.sununtouch.smartsunrise.domain.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Checks the translated texts of the app and of its bridge app against the English ones.
 *
 * German has to be complete, every other language may be translated in part: Lint cannot tell them apart, so its check
 * for missing translations is off and this test asks for German. It also covers what Lint does not look at, such as the
 * placeholders in plurals, as a wrong one would crash the app when the text is shown.
 *
 * Unit tests run in the `app` directory. The Gradle test task lists both resource folders as inputs, so that a change
 * of a text alone runs this test again.
 */
class TranslationsTest {

    /**
     * One text of a `strings.xml`.
     *
     * @property quantity The quantity of a plural (`one`, `other` …), null for a plain string.
     */
    private data class Text(val name: String, val quantity: String?, val value: String)

    /** The texts of one of the two apps. */
    private class Texts(val app: String, private val resDir: File) {
        val english: List<Text> = read(File(resDir, "values"))

        /** The texts of every translation, by the name of its folder such as `values-de`. */
        val translations: Map<String, List<Text>> = resDir.listFiles().orEmpty()
            .filter { it.name.startsWith("values-") && File(it, STRINGS).isFile }
            .associate { it.name to read(it) }

        /** The language tags in `locales_config.xml`, which are the languages that go into the APK. */
        val shippedLanguages: List<String> = elements(File(resDir, "xml/locales_config.xml"), "locale")
            .map { it.getAttribute("android:name") }

        private fun read(folder: File): List<Text> {
            val file = File(folder, STRINGS)
            val strings = (elements(file, "string") + elements(file, "string-array")).filter { it.getAttribute("translatable") != "false" }
                .map { Text(it.getAttribute("name"), null, it.textContent) }
            val plurals = elements(file, "plurals").flatMap { plural ->
                val items = plural.getElementsByTagName("item")
                (0 until items.length).map { items.item(it) as Element }
                    .map { Text(plural.getAttribute("name"), it.getAttribute("quantity"), it.textContent) }
            }
            return strings + plurals
        }

        private fun elements(file: File, tag: String): List<Element> {
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName(tag)
            return (0 until nodes.length).map { nodes.item(it) as Element }
        }
    }

    private val apps = listOf(Texts("app", File("src/main/res")), Texts("bridge", File("../bridge/src/main/res")))

    @Test
    fun `German has every text`() {
        val missing = apps.flatMap { texts ->
            assertTrue("${texts.app}: there are English texts", texts.english.isNotEmpty())
            val german = texts.translations.getValue("values-de").map { it.name }.toSet()
            (texts.english.map { it.name }.distinct() - german).map { "${texts.app} $it" }
        }
        assertEquals("texts without a German translation", emptyList<String>(), missing)
    }

    @Test
    fun `no translation is blank`() {
        val blank = problems { _, text -> text.value.isBlank() }
        assertEquals("blank texts, which would show nothing instead of the English text", emptyList<String>(), blank)
    }

    @Test
    fun `every translated plural has the quantity other`() {
        val missing = apps.flatMap { texts ->
            texts.translations.flatMap { (folder, translated) ->
                translated.filter { it.quantity != null }.groupBy { it.name }
                    .filterValues { items -> items.none { it.quantity == OTHER } }
                    .keys.map { "${texts.app} $folder $it" }
            }
        }
        assertEquals("Android needs it and crashes without", emptyList<String>(), missing)
    }

    @Test
    fun `every translation has the placeholders of the English text`() {
        val wrong = problems { english, text ->
            val expected = placeholders(english.value)
            // Without placeholders the text is shown as it is, so "100 % sicher" or "100%ig" are fine.
            if (expected.isEmpty()) return@problems POSITIONAL in text.value
            val found = placeholders(text.value)
            // A quantity such as "one" may spell its number out ("one lap"), but "other" needs all of them.
            val fits = if (text.quantity == null || text.quantity == OTHER) found == expected else expected.containsAll(found)
            // Only a text with placeholders is formatted, and a lone percent sign breaks that.
            !fits || '%' in PLACEHOLDER.replace(text.value.replace("%%", ""), "")
        }
        assertEquals("texts with other placeholders than in English", emptyList<String>(), wrong)
    }

    @Test
    fun `every language of an app has texts, and the settings offer the languages of the app`() {
        apps.forEach { texts ->
            assertTrue("${texts.app}: English and German", texts.shippedLanguages.containsAll(listOf("en", "de")))
            (texts.shippedLanguages - "en").forEach { tag ->
                // Android knows two forms of a folder name: values-pt-rBR and values-b+pt+BR.
                val folders = listOf("values-" + tag.replace("-", "-r"), "values-b+" + tag.replace('-', '+'))
                assertTrue("${texts.app}: $tag has a folder $folders", folders.any { it in texts.translations })
            }
        }
        val offered = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }.map { it.tag }
        assertEquals(apps.first().shippedLanguages.sorted(), offered.sorted())
    }

    /** The translated texts for which [isWrong] holds, given the English text and the translated one. */
    private fun problems(isWrong: (english: Text, text: Text) -> Boolean): List<String> = apps.flatMap { texts ->
        // Another language can have quantities that English does not know, so all of them compare with "other".
        val english = texts.english.filter { it.quantity == null || it.quantity == OTHER }.associateBy { it.name }
        texts.translations.flatMap { (folder, translated) ->
            // A text that is gone in English is an error of Lint (ExtraTranslation).
            translated.filter { text -> english[text.name]?.let { isWrong(it, text) } ?: false }
                .map { listOfNotNull(texts.app, folder, it.name, it.quantity).joinToString(" ") }
        }
    }

    /** The placeholders of [text] as position and type, such as `1d`. Without a position they count from the left. */
    private fun placeholders(text: String): Set<String> {
        var next = 1
        return PLACEHOLDER.findAll(text.replace("%%", "")).map { match ->
            val (position, type) = match.destructured
            (position.ifEmpty { "${next++}" }) + type
        }.toSet()
    }

    private companion object {
        const val STRINGS = "strings.xml"
        const val OTHER = "other"
        val POSITIONAL = Regex("""%\d+\$""")
        val PLACEHOLDER = Regex("""%(?:(\d+)\$)?[-#+0,(]*\d*(?:\.\d+)?([a-zA-Z])""")
    }
}
