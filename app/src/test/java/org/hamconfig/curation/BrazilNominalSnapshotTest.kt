package org.hamconfig.curation

import java.security.MessageDigest
import org.hamconfig.simplex.SimplexProductionTrust
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Immutable research-snapshot checks only. No active policy, engine, UI or RF decision. */
class BrazilNominalSnapshotTest {
    private val edition21 = "2026-12-31.1"
    private val edition22 = "2026-12-31.2"

    private fun bytes(edition: String, name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/test-data/br-nominal/$edition/$name")) {
            "missing $edition/$name"
        }.use { it.readBytes() }

    private fun text(edition: String, name: String): String = bytes(edition, name).decodeToString()

    private fun sha256(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    private fun records(edition: String, name: String): List<List<String>> =
        text(edition, name).trimEnd().lines().drop(1).map { it.split('\t') }

    private data class Segment(
        val id: String,
        val low: Long,
        val high: Long,
        val modes: String,
        val application: String,
    )

    private fun segments(edition: String): List<Segment> =
        records(edition, "segments.tsv").map { cells ->
            assertEquals(5, cells.size)
            Segment(cells[0], cells[1].toLong(), cells[2].toLong(), cells[3], cells[4])
        }

    private fun expectations(edition: String): List<Triple<String, Long, String>> =
        records(edition, "expectations.tsv").map { cells ->
            assertEquals(3, cells.size)
            Triple(cells[0], cells[1].toLong(), cells[2])
        }

    private fun findingsFor(edition: String): Map<Pair<Char, Long>, String> {
        val rows = segments(edition)
        val oracle = expectations(edition)
        assertEquals(rows.map { it.id }, oracle.map { it.first })

        fun finding(hz: Long, calling: Boolean = false): String {
            if (rows.any { hz == it.low || hz == it.high }) return "UNKNOWN"
            val row = rows.singleOrNull { hz > it.low && hz < it.high } ?: return "OUTSIDE"
            return when {
                row.application == "guarda" -> "GUARD"
                row.application.startsWith("X:RPT") -> "REPEATER"
                row.application == "X:SAT" -> "SATELLITE"
                'F' !in row.modes -> "MODE"
                row.application.startsWith("P:") -> "PRIORITY"
                row.application == "CH FM 146.520" && hz == 146520000L ->
                    if (calling) "CALLING" else "CALL_ONLY"
                row.application in setOf("—", "CH FM 146.520") && !calling -> "OPEN"
                else -> "UNKNOWN"
            }
        }

        val bands = listOf(
            listOf(144000, 144025, 144110, 144150, 144180, 144275, 144300, 144360, 144400,
                144500, 144600, 144900, 145000, 145100, 145200, 145500, 145565, 145575,
                145790, 145800, 146000, 146390, 146600, 146990, 147400, 147590, 148000),
            listOf(430000, 432000, 432025, 432100, 432300, 432400, 432420, 433000, 433050,
                433150, 434000, 435000, 438000, 439000, 440000),
        )
        val result = mutableMapOf<Pair<Char, Long>, String>()
        for (coer in "ABC") {
            fun probe(hz: Long, expected: String) {
                check(result.put(coer to hz, finding(hz)) == null)
                assertEquals("COER $coer at $hz Hz in $edition", expected, finding(hz))
            }
            for ((index, edges) in bands.withIndex()) {
                val band = oracle.filter { it.first.first() == "VU"[index] }
                assertEquals(edges.size - 1, band.size)
                for ((i, edge) in edges.withIndex()) {
                    val hz = edge * 1000L
                    probe(hz - 1, band.getOrNull(i - 1)?.third ?: "OUTSIDE")
                    probe(hz, "UNKNOWN")
                    probe(hz + 1, band.getOrNull(i)?.third ?: "OUTSIDE")
                }
                for ((id, center, expected) in band) {
                    val row = rows.single { it.id == id }
                    check(center in (row.low + 1) until row.high)
                    probe(center, expected)
                }
            }
        }
        assertEquals(498, result.size)
        return result
    }

    @Test
    fun checksumsAndBaselineEditionAreImmutable() {
        val checksums = text(edition22, "checksums.sha256")
        assertEquals(
            "checksums.sha256",
            "af313e46fb80d6ff60b979fa593e5cb1af8354670be0f90e07bbd5b48e7899b4",
            sha256(checksums.toByteArray()),
        )
        val entries = checksums.trimEnd().lines().associate { line ->
            val match = Regex("^([0-9a-f]{64})  (.+)$").matchEntire(line)
            assertNotNull("bad checksum line: $line", match)
            match!!.groupValues[2] to match.groupValues[1]
        }
        val expectedFiles = setOf(
            "README.md", "CHANGELOG.md", "reconciliation.md", "encoding-contract.md",
            "reviewer-checklist.md", "segments.tsv", "expectations.tsv", "sources.tsv",
            "coverage.tsv", "cases.tsv", "review-status.tsv",
        )
        assertEquals(expectedFiles, entries.keys)
        entries.forEach { (name, expected) ->
            assertEquals(name, expected, sha256(bytes(edition22, name)))
        }

        // Pin the untouched previous edition, including files not hashed by its old test.
        assertEquals(
            "2b9c16aeface0a5180fd6bce69546ecb52adb1b2513ac5ea41d802ae90c58e77",
            sha256(bytes(edition21, "README.md")),
        )
        assertEquals(
            "37c65a431a03acec160162eb9262767339702cc1651936cb05c6444c80ecef36",
            sha256(bytes(edition21, "segments.tsv")),
        )
        assertEquals(
            "0ca64320cf4672cdc945e54d8ffea7660b130f16f24226c23de75077de951492",
            sha256(bytes(edition21, "expectations.tsv")),
        )
        assertEquals(
            "92a0c21667af7850736ab8316608e4640d0c08464b327a1068d82232352f29c6",
            sha256(bytes(edition21, "sources.tsv")),
        )
        assertEquals(sha256(bytes(edition21, "segments.tsv")), sha256(bytes(edition22, "segments.tsv")))
        assertEquals(sha256(bytes(edition21, "expectations.tsv")), sha256(bytes(edition22, "expectations.tsv")))
    }

    @Test
    fun sourceLedgerPreservesPriorEvidenceAndKeepsHashSubjectsExplicit() {
        val header = text(edition22, "sources.tsv").lineSequence().first().split('\t')
        assertEquals(17, header.size)
        val sources = records(edition22, "sources.tsv").associateBy { it[0] }
        assertEquals(16, sources.size)

        val prior = records(edition21, "sources.tsv")
        assertEquals(9, prior.size)
        for (cells in prior) {
            val current = sources[cells[0]] ?: error("missing prior source ${cells[0]}")
            assertEquals("${cells[0]} sha256", cells[1], current[6])
            assertEquals("${cells[0]} url", cells[2], current[4])
        }

        val newIds = setOf(
            "ato926-transcription", "bse11471596-transcription", "ato3448-transcription",
            "ato926-arpa-pdf", "ato926-sei-preview-pdf", "ato3448-official-pdf", "cp39-2026",
        )
        assertEquals(newIds, sources.keys - prior.map { it[0] }.toSet())

        val originalTranscription = sources.getValue("ato926-transcription")
        assertEquals("53200", originalTranscription[5])
        assertEquals("08ac63bf7e5c283bc8efbd270241b36caa90f7b2b2af2dcc27109d59c6e0d55a", originalTranscription[6])
        assertTrue(originalTranscription[1].contains("transcription"))
        assertTrue(originalTranscription[7].contains("not the PDF/HTML"))
        assertEquals("maintainer", originalTranscription[10])

        val ato3448Transcription = sources.getValue("ato3448-transcription")
        assertEquals("58448", ato3448Transcription[5])
        assertEquals("5ebd8d9311b816ab6bf8f000b5b9f635aadd22f71bace6cc9621848fce75fb32", ato3448Transcription[6])
        assertTrue(ato3448Transcription[7].contains("not the PDF/HTML"))

        // Missing bytes remain explicit '-' instead of invented digests.
        for (id in listOf("dou826", "dou926", "bse11471596-transcription", "ato3448-official-pdf", "cp39-2026")) {
            assertEquals(id, "-", sources.getValue(id)[6])
        }
        // Prior HTML/BSE hashes are not relabelled as PDF hashes.
        val sei = sources.getValue("sei11471596")
        assertEquals("d474b5ce8215997bf65a15b330349a3b035d19dc14301b2971adbf3c490d96d1", sei[6])
        assertTrue(sei[1].contains("HTML"))
        assertEquals("-", sei[5])
        assertTrue(sei[9].contains("direct browser opening of the SEI publication succeeded"))
        assertEquals(
            "https://github.com/guionardo/ham-config/issues/34#issuecomment-8259253529",
            sei[16],
        )
        assertTrue(sources.getValue("ato3448")[1].contains("HTML"))
        assertEquals("-", sources.getValue("dou826")[6])
        assertEquals("-", sources.getValue("dou926")[6])
        assertEquals(16, sources.values.count { it.size == header.size })
    }

    @Test
    fun tableRowsBoundariesAndLineCountsAreStable() {
        val rows = segments(edition22)
        assertEquals(40, rows.size)
        assertEquals(26, rows.count { it.id.startsWith("V") })
        assertEquals(14, rows.count { it.id.startsWith("U") })
        assertEquals((1..26).map { "V%02d".format(it) } + (1..14).map { "U%02d".format(it) }, rows.map { it.id })
        rows.forEach { row ->
            assertTrue(row.id, row.low > 0L && row.high > row.low)
            assertTrue(row.id, row.modes.all { it in "CSAFVDO-" })
            assertTrue(row.id, row.application.isNotBlank())
        }
        assertEquals("CSD", rows.single { it.id == "V04" }.modes)
        assertEquals("CSD", rows.single { it.id == "U07" }.modes)
        assertEquals("CH FM 146.520", rows.single { it.id == "V22" }.application)
        assertEquals("guarda", rows.single { it.id == "V19" }.application)

        val starts = rows.map { it.low }.toSet()
        val ends = rows.map { it.high }.toSet()
        val edges = starts + ends
        assertEquals(42, edges.size)
        assertEquals(38, (starts intersect ends).size)
        assertEquals(4, (starts - ends).size + (ends - starts).size)

        val oracle = expectations(edition22)
        assertEquals(40, oracle.size)
        val counts = oracle.groupingBy { it.third }.eachCount()
        assertEquals(8, counts["OPEN"])
        assertEquals(5, counts["PRIORITY"])
        assertEquals(27, oracle.size - 8 - 5)
        assertEquals(
            setOf("V10", "V16", "V18", "V22", "V25", "U01", "U10", "U13"),
            oracle.filter { it.third == "OPEN" }.map { it.first }.toSet(),
        )
        assertEquals(
            setOf("V09", "V12", "V13", "V14", "U09"),
            oracle.filter { it.third == "PRIORITY" }.map { it.first }.toSet(),
        )
    }

    @Test
    fun bothEditionsProduceTheSame498DocumentProbes() {
        val old = findingsFor(edition21)
        val current = findingsFor(edition22)
        assertEquals(498, old.size)
        assertEquals(498, current.size)
        assertEquals(old, current)
        val rows = segments(edition22)
        val exactBoundaries = (rows.map { it.low } + rows.map { it.high }).toSet()
        assertEquals(42, exactBoundaries.size)
        for (coer in "ABC") {
            exactBoundaries.forEach { hz ->
                assertEquals("exact boundary $hz", "UNKNOWN", current[coer to hz])
            }
        }
    }

    @Test
    fun coverageSpecListsAll42UnresolvedBoundariesWithoutLegalProhibition() {
        val rows = segments(edition22)
        val byStart = rows.associateBy { it.low }
        val byEnd = rows.associateBy { it.high }
        val coverage = records(edition22, "coverage.tsv")
        assertEquals(10, coverage.first().size)
        assertEquals(42, coverage.size)
        val seen = mutableSetOf<Long>()
        var internal = 0
        var external = 0
        for (cells in coverage) {
            assertEquals(10, cells.size)
            val hz = cells[0].toLong()
            assertTrue("duplicate boundary $hz", seen.add(hz))
            val edgeType = cells[2]
            if (edgeType == "internal") {
                internal++
                val left = byEnd.getValue(hz)
                val right = byStart.getValue(hz)
                assertEquals(left.id, cells[3])
                assertEquals(right.id, cells[4])
                assertTrue(cells[9].contains("not a legal prohibition"))
            } else {
                external++
                assertTrue(edgeType == "external-low" || edgeType == "external-high")
                val leftId = cells[3]
                val rightId = cells[4]
                assertTrue((leftId == "-") != (rightId == "-"))
                assertTrue(cells[9].contains("not a legal prohibition"))
            }
            assertEquals("UNKNOWN", cells[6])
            assertEquals("UNKNOWN", cells[7])
            assertEquals("BOUNDARY_UNRESOLVED", cells[8])
            assertEquals(if (hz < 200_000_000L) "VHF" else "UHF", cells[1])
            assertTrue(cells[5].startsWith("ato926 table " + (if (hz < 200_000_000L) "XV" else "XVII")))
        }
        assertEquals(42, seen.size)
        assertEquals(38, internal)
        assertEquals(4, external)
        assertEquals((rows.map { it.low } + rows.map { it.high }).toSet(), seen)
    }

    @Test
    fun purposeConditionAndBoundaryCasesAreSeparateFromCompleteDecisions() {
        val cells = records(edition22, "cases.tsv")
        assertEquals(10, cells.first().size)
        assertEquals(19, cells.size)
        val rows = segments(edition22)
        val oracle = expectations(edition22)

        fun documentFinding(hz: Long, calling: Boolean): String {
            if (rows.any { hz == it.low || hz == it.high }) return "UNKNOWN"
            val row = rows.singleOrNull { hz > it.low && hz < it.high } ?: return "OUTSIDE"
            return when {
                row.application == "guarda" -> "GUARD"
                row.application.startsWith("X:RPT") -> "REPEATER"
                row.application == "X:SAT" -> "SATELLITE"
                'F' !in row.modes -> "MODE"
                row.application.startsWith("P:") -> "PRIORITY"
                row.application == "CH FM 146.520" && hz == 146520000L ->
                    if (calling) "CALLING" else "CALL_ONLY"
                row.application in setOf("—", "CH FM 146.520") && !calling -> "OPEN"
                else -> "UNKNOWN"
            }
        }

        val ids = mutableSetOf<String>()
        val byId = mutableMapOf<String, List<String>>()
        for (row in cells) {
            assertEquals(10, row.size)
            assertTrue("duplicate case ${row[0]}", ids.add(row[0]))
            byId[row[0]] = row
            val hz = row[1].toLong()
            assertTrue(hz > 0L)
            val calling = row[4] == "CALLING"
            assertEquals(row[0], documentFinding(hz, calling), row[6])
            assertTrue(row[0], row[8].isNotBlank())
            assertTrue(row[0], row[9].isNotBlank())
            val decision = row[7]
            assertTrue(row[0], decision.isNotBlank())
            assertTrue("positive decision invented in ${row[0]}", decision.contains("NO_POSITIVE") ||
                decision.contains("RESTRICTED") || decision.contains("NEEDS_INFORMATION") ||
                decision.contains("OUTSIDE_SCOPE") || decision.contains("NOT_COMPATIBLE") ||
                decision.contains("CONDITIONAL_NO_POSITIVE"))
        }

        val required = setOf(
            "EDGE_V01_EXTERNAL_LOW", "EDGE_V09_V10", "EDGE_V18_V19",
            "EDGE_V26_EXTERNAL_HIGH", "EDGE_U01_EXTERNAL_LOW", "EDGE_U11_U12",
            "EDGE_U14_EXTERNAL_HIGH", "INTERIOR_V04_NO_FM", "INTERIOR_V09_PRIORITY",
            "INTERIOR_V11_REPEATER", "INTERIOR_V18_OPEN_KNOWN",
            "INTERIOR_V18_OPEN_UNKNOWN_CONTEXT", "INTERIOR_V18_RASTER_UNKNOWN",
            "INTERIOR_V19_GUARD", "INTERIOR_V22_CALL_CONVERSATION",
            "INTERIOR_V22_CALL_EXPLICIT", "INTERIOR_U07_NO_FM",
            "INTERIOR_U12_SATELLITE", "OUTSIDE_HF_14200",
        )
        assertEquals(required, ids)

        val approvedTable = mapOf(
            144500000L to "UNKNOWN", 145600000L to "OPEN", 145790000L to "UNKNOWN",
            145795000L to "GUARD", 435000000L to "UNKNOWN", 436000000L to "SATELLITE",
            440000000L to "UNKNOWN",
        )
        approvedTable.forEach { (hz, expected) ->
            assertTrue("missing approved case $hz", cells.any { it[1] == hz.toString() && it[6] == expected })
        }
        assertEquals("CALL_ONLY", byId.getValue("INTERIOR_V22_CALL_CONVERSATION")[6])
        assertEquals("CALLING", byId.getValue("INTERIOR_V22_CALL_EXPLICIT")[6])
        assertEquals("CONDITIONAL_NO_POSITIVE_NON_INTERFERENCE_EVIDENCE_MISSING",
            byId.getValue("INTERIOR_V09_PRIORITY")[7])
        assertEquals("NEEDS_INFORMATION_NO_POSITIVE",
            byId.getValue("INTERIOR_V18_OPEN_UNKNOWN_CONTEXT")[7])
        assertEquals("NO_POSITIVE_RASTER_APPLICABILITY_UNKNOWN",
            byId.getValue("INTERIOR_V18_RASTER_UNKNOWN")[7])
        assertEquals("14200000", byId.getValue("OUTSIDE_HF_14200")[1])
        assertEquals("OUTSIDE", byId.getValue("OUTSIDE_HF_14200")[6])
        assertEquals("OPEN", oracle.single { it.first == "V18" }.third)
    }

    @Test
    fun reviewerSignoffRemainsPendingForAllSourcesRowsAndRequirements() {
        val sourceIds = records(edition22, "sources.tsv").map { it[0] }.toSet()
        val rowIds = segments(edition22).map { it.id }.toSet()
        val snapshotFiles = setOf(
            "README.md", "CHANGELOG.md", "reconciliation.md", "encoding-contract.md",
            "reviewer-checklist.md", "segments.tsv", "expectations.tsv", "sources.tsv",
            "coverage.tsv", "cases.tsv", "review-status.tsv", "checksums.sha256",
        )
        val rowLocator = Regex("^ato926 table (XV|XVII) (V\\d{2}|U\\d{2})$")
        val cells = records(edition22, "review-status.tsv")
        assertEquals(9, cells.first().size)
        assertEquals(8 + sourceIds.size + rowIds.size, cells.size)

        val nRows = cells.filter { it[0] == "N" }.associateBy { it[1] }
        assertEquals((1..8).map { "N%02d".format(it) }.toSet(), nRows.keys)
        val sourceRows = cells.filter { it[0] == "SOURCE" }.associateBy { it[1] }
        assertEquals(sourceIds, sourceRows.keys)
        val rowRows = cells.filter { it[0] == "ROW" }.associateBy { it[1] }
        assertEquals(rowIds, rowRows.keys)

        for (row in cells) {
            assertEquals(9, row.size)
            assertTrue(row[2].isNotBlank())
            assertTrue(row[3].isNotBlank())
            assertTrue(row[4].isNotBlank())
            assertEquals("reviewer must be blank for ${row[1]}", "", row[5])
            assertEquals("reviewedAt must be blank for ${row[1]}", "", row[6])
            assertEquals("decision must be blank for ${row[1]}", "", row[7])
            assertTrue(row[2].contains("PENDING") || row[2].contains("DEFERRED") ||
                row[2].contains("ADVISORY_ABSENT") || row[2].contains("PARTIAL") ||
                row[2].contains("AGENT_FIDELITY"))
            for (rawRef in row[3].split(';')) {
                val ref = rawRef.trim()
                assertTrue("blank evidenceRef in ${row[0]} ${row[1]}", ref.isNotEmpty())
                val locator = rowLocator.matchEntire(ref)
                if (locator != null) {
                    assertEquals("ROW", row[0])
                    assertTrue("ato926" in sourceIds)
                    assertEquals(row[1], locator.groupValues[2])
                    assertEquals(if (row[1].startsWith("V")) "XV" else "XVII", locator.groupValues[1])
                } else {
                    val resolves = ref in sourceIds || (
                        ref in snapshotFiles &&
                            javaClass.getResource("/test-data/br-nominal/$edition22/$ref") != null
                        )
                    assertTrue("unresolved evidenceRef '$ref' in ${row[0]} ${row[1]}", resolves)
                }
            }
        }
        assertTrue(nRows.getValue("N04")[2].contains("PRODUCT_SCOPE_APPROVED_BY_MAINTAINER"))
        assertTrue(nRows.getValue("N04")[2].contains("PENDING"))
        assertEquals("DEFERRED_NOT_EVALUATED", nRows.getValue("N05")[2])
        assertEquals("ADVISORY_ABSENT", nRows.getValue("N07")[2])
        assertEquals("PENDING_INDEPENDENT_ORACLE_AND_SIGNOFF", nRows.getValue("N08")[2])
        assertTrue(rowRows.values.all { it[2] == "PENDING_INDEPENDENT_ROW_SIGNOFF" })
        assertTrue(sourceRows.values.all { it[2] == "PENDING_INDEPENDENT_SOURCE_REVIEW" })

        val checklist = text(edition22, "reviewer-checklist.md")
        assertFalse(checklist.contains("ato926-html"))
        assertFalse(checklist.contains("ato3448-html"))
        assertTrue(checklist.contains("Legal/normative endpoint inclusivity may remain unresolved"))
        assertTrue(checklist.contains("not prerequisites for domestic declared-class coverage"))
        val reconciliation = text(edition22, "reconciliation.md")
        assertTrue(reconciliation.contains("SP `PR2 AA e ZZ`"))
        assertFalse(reconciliation.contains("PR `PR2 AA e ZZ`"))
    }

    @Test
    fun snapshotIsNotActivatedOrForcedIntoThe31PolicySchema() {
        assertTrue(SimplexProductionTrust.approvedReleases.isEmpty())
        assertNull(javaClass.getResourceAsStream("/test-data/br-nominal/$edition22/policy.json"))
        val contract = text(edition22, "encoding-contract.md")
        assertTrue(contract.contains("lowInclusive=false, highInclusive=false"))
        assertTrue(contract.contains("PARTIAL"))
        assertTrue(contract.contains("COVERAGE_CURRENT_PARTIAL"))
        assertTrue(contract.contains("NORMATIVE_NO_NORMATIVE_RASTER"))
        assertTrue(contract.contains("requiredConditions"))
        assertTrue(contract.contains("declaredConditions"))
        assertTrue(contract.contains("ApplicationPurpose.CALLING"))
        assertTrue(contract.contains("No policy JSON"))
        assertTrue(contract.contains("Retain TSV/reference data"))
        assertTrue(contract.contains("not a tested engine"))
        assertTrue(contract.contains("synthetic contract proof belongs to future contract work"))
        assertFalse(contract.contains("Unresolved raster applicability has no representation"))
        val readme = text(edition22, "README.md")
        assertTrue(readme.contains("Unqualified, test only. Zero active coverage."))
        assertTrue(readme.contains("G1-G5 remain pending"))
        assertTrue(readme.contains("conservative generic raster"))
        assertFalse(readme.contains("cannot represent unresolved raster applicability"))
    }
}
