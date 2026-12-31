package org.hamconfig.curation

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Documentary cross-check only. No engine, radio grid, or authorization decision. */
class BrazilNominalEvidenceTest {
    private fun records(name: String, digest: String): List<List<String>> {
        val path = "/test-data/br-nominal/2026-12-31.1/$name.tsv"
        val bytes = checkNotNull(javaClass.getResourceAsStream(path)).use { it.readBytes() }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
        assertEquals(name, digest, hash.joinToString("") { "%02x".format(it) })
        return bytes.decodeToString().trimEnd().lines().drop(1).map { it.split('\t') }
    }

    private data class Row(val id: String, val low: Long, val high: Long, val modes: String, val use: String)

    private val rows = records("segments", "37c65a431a03acec160162eb9262767339702cc1651936cb05c6444c80ecef36")
        .map { (id, low, high, modes, use) -> Row(id, low.toLong(), high.toLong(), modes, use) }

    // Independent transcription of table edges in kHz. Never round the probes.
    private val bands = listOf(
        listOf(144000, 144025, 144110, 144150, 144180, 144275, 144300, 144360, 144400,
            144500, 144600, 144900, 145000, 145100, 145200, 145500, 145565, 145575,
            145790, 145800, 146000, 146390, 146600, 146990, 147400, 147590, 148000),
        listOf(430000, 432000, 432025, 432100, 432300, 432400, 432420, 433000, 433050,
            433150, 434000, 435000, 438000, 439000, 440000),
    )

    private fun finding(hz: Long, calling: Boolean = false): String {
        if (rows.any { hz == it.low || hz == it.high }) return "UNKNOWN"
        val row = rows.singleOrNull { hz > it.low && hz < it.high } ?: return "OUTSIDE"
        return when {
            row.use == "guarda" -> "GUARD"
            row.use.startsWith("X:RPT") -> "REPEATER"
            row.use == "X:SAT" -> "SATELLITE"
            'F' !in row.modes -> "MODE"
            row.use.startsWith("P:") -> "PRIORITY"
            row.use == "CH FM 146.520" && hz == 146520000L -> if (calling) "CALLING" else "CALL_ONLY"
            row.use in setOf("—", "CH FM 146.520") && !calling -> "OPEN"
            else -> "UNKNOWN"
        }
    }

    @Test
    fun compareBothTablesForEachDeclaredCoerClass() {
        assertEquals(9, records("sources", "92a0c21667af7850736ab8316608e4640d0c08464b327a1068d82232352f29c6").size)
        val oracle = records("expectations", "0ca64320cf4672cdc945e54d8ffea7660b130f16f24226c23de75077de951492")
        assertEquals(40, rows.size)
        assertEquals(rows.map { it.id }, oracle.map { it.first() })
        val cases = mutableSetOf<Pair<Char, Long>>()
        for (coer in "ABC") {
            fun probe(hz: Long, expected: String) {
                check(cases.add(coer to hz))
                assertEquals("COER $coer at $hz Hz", expected, finding(hz))
            }
            for ((index, edges) in bands.withIndex()) {
                val band = oracle.filter { it.first().first() == "VU"[index] }
                assertEquals(edges.size - 1, band.size)
                for ((i, edge) in edges.withIndex()) {
                    val hz = edge * 1000L
                    probe(hz - 1, band.getOrNull(i - 1)?.last() ?: "OUTSIDE")
                    probe(hz, "UNKNOWN")
                    probe(hz + 1, band.getOrNull(i)?.last() ?: "OUTSIDE")
                }
                for ((id, center, expected) in band) {
                    val row = rows.single { it.id == id }
                    check(center.toLong() in (row.low + 1) until row.high)
                    probe(center.toLong(), expected)
                }
            }
        }
        assertEquals(498, cases.size)
    }

    @Test
    fun callingAndSatelliteExceptionsStayLocal() {
        assertEquals("OPEN", finding(146519999))
        assertEquals("CALL_ONLY", finding(146520000))
        assertEquals("CALLING", finding(146520000, calling = true))
        assertEquals("OPEN", finding(146520001))
        assertEquals("MODE", finding(144002500))
        assertEquals("PRIORITY", finding(144490000))
        assertEquals("MODE", finding(432350000))
        assertEquals("OUTSIDE", finding(14200000))
    }
}
