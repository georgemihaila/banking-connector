package com.example.moneymatterconnector.destination.csv

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvFormatTest {

    @Test
    fun aPlainFieldIsNotQuoted() {
        assertEquals("Shop", CsvFormat.escape("Shop"))
        assertEquals("", CsvFormat.escape(""))
    }

    @Test
    fun aFieldWithACommaQuoteOrLineBreakIsQuotedAndItsQuotesAreDoubled() {
        assertEquals("\"Food, groceries\"", CsvFormat.escape("Food, groceries"))
        assertEquals("\"say \"\"hi\"\"\"", CsvFormat.escape("say \"hi\""))
        assertEquals("\"line one\nline two\"", CsvFormat.escape("line one\nline two"))
        assertEquals("\"a\r\nb\"", CsvFormat.escape("a\r\nb"))
    }

    @Test
    fun aLineJoinsEscapedFieldsWithCommas() {
        assertEquals("a,\"b,c\",d", CsvFormat.line(listOf("a", "b,c", "d")))
    }

    @Test
    fun parsingReadsBackWhatWasWritten() {
        val fields = listOf("", "plain", "com,ma", "quo\"te", "multi\r\nline", "two\nlines", " spaced ", "ünïcode €")

        val rows = CsvFormat.parse(CsvFormat.line(fields) + CsvFormat.NEWLINE)

        assertEquals(listOf(fields), rows)
    }

    @Test
    fun parsingAcceptsCrLfAndLfAndDoesNotAddAnEmptyRowAtTheEnd() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), CsvFormat.parse("a,b\r\nc,d\r\n"))
        assertEquals(listOf(listOf("a", "b"), listOf("c")), CsvFormat.parse("a,b\nc"))
        assertEquals(emptyList<List<String>>(), CsvFormat.parse(""))
    }

    @Test
    fun aQuotedEmptyFieldIsKept() {
        assertEquals(listOf(listOf("")), CsvFormat.parse("\"\""))
        assertEquals(listOf(listOf("a", "b\nc")), CsvFormat.parse("a,\"b\nc\""))
    }
}
