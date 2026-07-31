package com.starpiece.docunote.presentation.compose.preview

/**
 * 비압축 sfnt(TrueType/OpenType) 바이너리에서 `head`·`hhea`·`OS/2`·`hmtx` 테이블을 직접 판독한다.
 *
 * 앱 내장 폰트 자산(`app/src/main/assets/fonts/` 아래의 `.otf` 파일)은 WOFF/WOFF2 압축이 아닌 원본 sfnt
 * 컨테이너이므로 표준 라이브러리만으로 파싱할 수 있다. 이 파서는 라인박스 비율(`ascender`·
 * `descender`)·hmtx 판독(글리프 advance width)이 필요한 여러 축이 공유하는 단일 시설이다 —
 * 라인박스 비율 값 파생, hmtx greedy 해석 오라클, cmap 교차 검증이 모두 같은 파서를 소비한다.
 */
object SfntMetricsParser {

    /**
     * sfnt 자산 하나에서 판독한 메트릭.
     *
     * @param unitsPerEm `head.unitsPerEm`
     * @param ascender `hhea.ascender`
     * @param descender `hhea.descender` (음수)
     * @param lineGap `hhea.lineGap`
     * @param fsSelection `OS/2.fsSelection` (bit7 = `USE_TYPO_METRICS`)
     * @param usWinAscent `OS/2.usWinAscent`
     * @param usWinDescent `OS/2.usWinDescent`
     * @param advanceWidths `hmtx` 의 glyph 별 advance width (long horizontal metric 구간만 —
     *   `numOfLongHorMetrics` 이후 글리프는 sfnt 규약상 마지막 advance width 를 그대로 공유한다)
     * @param numGlyphs `maxp.numGlyphs`
     */
    data class SfntMetrics(
        val unitsPerEm: Int,
        val ascender: Int,
        val descender: Int,
        val lineGap: Int,
        val fsSelection: Int,
        val usWinAscent: Int,
        val usWinDescent: Int,
        val advanceWidths: IntArray,
        val numGlyphs: Int
    ) {
        /** `OS/2.fsSelection` bit7 — 활성 시 브라우저가 typo 메트릭을 라인박스 원천으로 쓴다. */
        val useTypoMetrics: Boolean get() = (fsSelection and USE_TYPO_METRICS_BIT) != 0

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SfntMetrics) return false
            return unitsPerEm == other.unitsPerEm &&
                ascender == other.ascender &&
                descender == other.descender &&
                lineGap == other.lineGap &&
                fsSelection == other.fsSelection &&
                usWinAscent == other.usWinAscent &&
                usWinDescent == other.usWinDescent &&
                advanceWidths.contentEquals(other.advanceWidths) &&
                numGlyphs == other.numGlyphs
        }

        override fun hashCode(): Int {
            var result = unitsPerEm
            result = 31 * result + ascender
            result = 31 * result + descender
            result = 31 * result + lineGap
            result = 31 * result + fsSelection
            result = 31 * result + usWinAscent
            result = 31 * result + usWinDescent
            result = 31 * result + advanceWidths.contentHashCode()
            result = 31 * result + numGlyphs
            return result
        }

        companion object {
            private const val USE_TYPO_METRICS_BIT = 0x80
        }
    }

    private data class TableRecord(val tag: String, val offset: Int, val length: Int)

    /**
     * 비압축 sfnt 바이트열을 파싱해 [SfntMetrics] 를 반환한다.
     *
     * @throws IllegalArgumentException 테이블 디렉토리에 `head`/`hhea`/`OS/2`/`hmtx`/`maxp` 중
     *   하나라도 없거나, 바이트열이 sfnt 테이블 디렉토리 구조를 갖추지 않은 경우
     */
    fun parse(bytes: ByteArray): SfntMetrics {
        require(bytes.size >= 12) { "sfnt 헤더(12바이트) 보다 짧은 바이트열이다 (${bytes.size}바이트)" }
        val numTables = readUInt16(bytes, 4)
        val tables = buildMap {
            for (i in 0 until numTables) {
                val recordOffset = 12 + i * 16
                val tag = String(bytes, recordOffset, 4, Charsets.US_ASCII)
                val offset = readUInt32(bytes, recordOffset + 8)
                val length = readUInt32(bytes, recordOffset + 12)
                put(tag, TableRecord(tag, offset, length))
            }
        }

        val head = requireTable(tables, "head")
        val hhea = requireTable(tables, "hhea")
        val os2 = requireTable(tables, "OS/2")
        val maxp = requireTable(tables, "maxp")
        val hmtx = requireTable(tables, "hmtx")

        val unitsPerEm = readUInt16(bytes, head.offset + HEAD_UNITS_PER_EM_OFFSET)

        val ascender = readInt16(bytes, hhea.offset + HHEA_ASCENDER_OFFSET)
        val descender = readInt16(bytes, hhea.offset + HHEA_DESCENDER_OFFSET)
        val lineGap = readInt16(bytes, hhea.offset + HHEA_LINE_GAP_OFFSET)
        val numOfLongHorMetrics = readUInt16(bytes, hhea.offset + HHEA_NUM_H_METRICS_OFFSET)

        val fsSelection = readUInt16(bytes, os2.offset + OS2_FS_SELECTION_OFFSET)
        val usWinAscent = readUInt16(bytes, os2.offset + OS2_US_WIN_ASCENT_OFFSET)
        val usWinDescent = readUInt16(bytes, os2.offset + OS2_US_WIN_DESCENT_OFFSET)

        val numGlyphs = readUInt16(bytes, maxp.offset + MAXP_NUM_GLYPHS_OFFSET)

        val advanceWidths = IntArray(numOfLongHorMetrics) { i ->
            readUInt16(bytes, hmtx.offset + i * HMTX_LONG_HOR_METRIC_SIZE)
        }

        return SfntMetrics(
            unitsPerEm = unitsPerEm,
            ascender = ascender,
            descender = descender,
            lineGap = lineGap,
            fsSelection = fsSelection,
            usWinAscent = usWinAscent,
            usWinDescent = usWinDescent,
            advanceWidths = advanceWidths,
            numGlyphs = numGlyphs
        )
    }

    private fun requireTable(tables: Map<String, TableRecord>, tag: String): TableRecord =
        requireNotNull(tables[tag]) { "sfnt 테이블 디렉토리에 '$tag' 테이블이 없다" }

    private fun readUInt16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun readInt16(bytes: ByteArray, offset: Int): Int =
        readUInt16(bytes, offset).toShort().toInt()

    private fun readUInt32(bytes: ByteArray, offset: Int): Int {
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        val b2 = bytes[offset + 2].toInt() and 0xFF
        val b3 = bytes[offset + 3].toInt() and 0xFF
        return (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }

    // head 테이블 필드 오프셋 (OpenType 사양 고정 레이아웃)
    private const val HEAD_UNITS_PER_EM_OFFSET = 18

    // hhea 테이블 필드 오프셋
    private const val HHEA_ASCENDER_OFFSET = 4
    private const val HHEA_DESCENDER_OFFSET = 6
    private const val HHEA_LINE_GAP_OFFSET = 8
    private const val HHEA_NUM_H_METRICS_OFFSET = 34

    // OS/2 테이블 필드 오프셋 (version 0 이상 공통 구간)
    private const val OS2_FS_SELECTION_OFFSET = 62
    private const val OS2_US_WIN_ASCENT_OFFSET = 74
    private const val OS2_US_WIN_DESCENT_OFFSET = 76

    // maxp 테이블 필드 오프셋
    private const val MAXP_NUM_GLYPHS_OFFSET = 4

    // hmtx longHorMetric 레코드 크기 (advanceWidth uint16 + lsb int16)
    private const val HMTX_LONG_HOR_METRIC_SIZE = 4
}
