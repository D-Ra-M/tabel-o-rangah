package ru.dram.tabel.nativeapp.ranking

import org.junit.Assert.assertEquals
import org.junit.Test

class ParityTest {
    private val names = listOf("", "А", "  ", "\uFEFF", "Б", "\u001C", "名", "\u00A0")

    // The reference also writes empty cells and zero fractions such as " 4,00 ".
    private fun count(text: String) = text.trim().takeWhile { it in '0'..'9' }.ifEmpty { "0" }.toInt()

    private fun compareTable(line: String, number: Int): Int {
        val (input, expected) = line.split('\t')
        val rows = input.split('|').filter { it.isNotEmpty() }.map { row ->
            val fields = row.split(':')
            calculate(names[fields.first().toInt()], fields.drop(1).map(::count))
        }
        val actual = rank(rows).joinToString("|") {
            val empty = if (it.result.empty) 1 else 0
            "${it.index}:${it.place}:${it.medal}:$empty:${it.result.count}:${it.result.score}"
        }
        assertEquals("Seed 370002, table $number", expected, actual)
        return rows.size
    }

    @Test(timeout = 180_000)
    fun compareWithVersion37() {
        val process = ProcessBuilder("node", System.getProperty("ranking.reference"))
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        var tables = 0
        var rows = 0
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach {
                    tables++
                    rows += compareTable(it, tables)
                }
            }
            assertEquals(0, process.waitFor())
            assertEquals(100_000, tables)
            println("v3.7 parity OK. Tables = $tables, rows = $rows, seed = 370002")
        } finally {
            process.destroy()
        }
    }
}
