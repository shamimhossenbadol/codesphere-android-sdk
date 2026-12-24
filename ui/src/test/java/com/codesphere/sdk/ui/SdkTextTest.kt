package com.codesphere.sdk.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class SdkTextTest {
    private val texts: Map<String, List<String>> = run {
        val arrays = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/texts.xml"))
            .getElementsByTagName("string-array")
        (0 until arrays.length).map { arrays.item(it) as Element }.associate { array ->
            val items = array.getElementsByTagName("item")
            array.getAttribute("name") to (0 until items.length).map { items.item(it).textContent }
        }
    }

    @Test
    fun `every text is in English and then in Bangla`() {
        val pairs = texts.filterKeys { !it.startsWith("cs_donation_sources") && !it.startsWith("cs_donation_quotes") }
        assertTrue(pairs.size > 30)
        for ((name, items) in pairs) {
            assertEquals(name, 2, items.size)
            assertTrue(name, items[0].none(::isBanglaLetter))
            assertTrue(name, items[1].any(::isBanglaLetter))
            assertEquals(name, "%1" in items[0], "%1" in items[1])
        }
    }

    @Test
    fun `every quote has its source in both languages`() {
        for (name in listOf("cs_donation_sources", "cs_donation_quotes")) {
            assertEquals(5, texts.getValue(name + "_en").size)
            assertEquals(5, texts.getValue(name + "_bn").size)
        }
    }

    @Test
    fun `the language name in the app theme picks the texts`() {
        for (name in listOf("bn", "BAN", "Bangla", "bengali", "বাংলা")) assertTrue(name, isBangla(name))
        for (name in listOf("en", "ENG", "English", "")) assertFalse(name, isBangla(name))
    }

    @Test
    fun `numbers use the digits of the language`() {
        val digits = texts.getValue("cs_digits")
        assertEquals("017-2", "017-2".inDigits(digits[0]))
        assertEquals("০১৭-২", "017-2".inDigits(digits[1]))
    }

    private fun isBanglaLetter(letter: Char) = letter in '\u0980'..'\u09FF'
}
