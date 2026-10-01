package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import com.starpiece.docunote.presentation.layout.FontResolver
import java.io.File

/**
 * [LayoutTabDisplayBudgetGuardTest] 의 문자열 폭 모델 입력 — 앱 내장 SANS Regular 폰트의 advance
 * width 판독, Compose 와 같은 sp → dp 사상, 대상 실기기의 글꼴 크기 단계.
 *
 * 폭 모델은 `advance / unitsPerEm × fontSizeDp + trackingDp` 를 문자 단위로 합산한다(가드의
 * `textWidthDp`). 이 객체는 그 산식이 쓰는 입력만 제공하며, 판정 예산은 가드가 가진다.
 */
internal object LayoutTabTextWidthSupport {

    /**
     * 대상 실기기(가로 태블릿)의 설정 > 글꼴 크기 9단계가 실제로 보고하는 `font_scale` 값
     * (`settings get system font_scale` 로 단계마다 실측한 값). 가드는 이 단계 밖의 배율을 쓰지 않는다.
     */
    val FONT_SCALES: List<Double> = listOf(0.8, 0.9, 1.0, 1.08, 1.15, 1.3, 1.5, 1.7, 2.0)

    /** 앱 main 자산 디렉터리 — Gradle 단위 테스트의 작업 디렉터리(`:app` 모듈 루트) 기준 상대 경로. */
    private const val MAIN_ASSETS_DIR = "src/main/assets"

    /** 앱 내장 SANS Regular 자산(`FontResolver.ASSET_NOTO_SANS_CJK_REGULAR`)의 advance 메트릭. */
    val sansRegular: SfntAdvanceMetrics by lazy {
        val file = File(MAIN_ASSETS_DIR, FontResolver.ASSET_NOTO_SANS_CJK_REGULAR)
        check(file.isFile) { "앱 내장 폰트 자산을 찾지 못했다: ${file.absolutePath}" }
        SfntAdvanceParser.parse(file.readBytes())
    }

    /**
     * [sp] 를 [fontScale] 에서의 dp 로 사상한다 — Compose `Density` 와 같은 산식이다. 비선형 배율
     * 구간이면 compose-ui 의 [FontScaleConverterFactory] 변환기를 그대로 쓰고(경계값을 손으로 옮기지
     * 않는다), 그 밖에서는 `sp × fontScale` 이다.
     */
    fun spToDp(sp: Double, fontScale: Double): Double {
        val f = fontScale.toFloat()
        if (!FontScaleConverterFactory.isNonLinearFontScalingActive(f)) return sp * fontScale
        val converter = FontScaleConverterFactory.forScale(f)
            ?: error(
                "FontScaleConverterFactory.forScale($fontScale) 가 null 을 반환했다 — " +
                    "isNonLinearFontScalingActive 판정과 forScale 결과가 불일치한다"
            )
        return converter.convertSpToDp(sp.toFloat()).toDouble()
    }
}

/**
 * sfnt 자산 하나의 advance 판독 결과.
 *
 * @param unitsPerEm `head.unitsPerEm`
 * @param advanceWidths `hmtx` 의 long horizontal metric 구간 advance width (`hhea.numberOfHMetrics` 개)
 * @param cmap Windows BMP Unicode(format 4) 서브테이블의 코드포인트 → glyph 인덱스
 */
internal class SfntAdvanceMetrics(
    val unitsPerEm: Int,
    private val advanceWidths: IntArray,
    private val cmap: Map<Int, Int>
) {
    /**
     * [codePoint] 의 advance width(font unit). glyph 인덱스가 [advanceWidths] 길이 이상이면 sfnt
     * 규약대로 마지막 advance width 를 공유한다.
     *
     * @throws NoSuchElementException [codePoint] 가 cmap 에 없을 때 — 판독하지 못한 문자를 폭 0 으로
     *   넘기면 가드가 실제보다 좁은 폭으로 통과하므로 실패시킨다
     */
    fun advanceWidthOf(codePoint: Int): Int {
        val glyphId = cmap[codePoint]
            ?: throw NoSuchElementException("cmap 에 코드포인트 U+%04X 의 glyph 매핑이 없다".format(codePoint))
        return if (glyphId < advanceWidths.size) advanceWidths[glyphId] else advanceWidths.last()
    }
}

/**
 * 비압축 sfnt(TrueType/OpenType) 바이트열에서 `head`·`hhea`·`hmtx`·`cmap` 만 판독한다. 앱 내장 폰트
 * 자산(`src/main/assets/fonts/` 아래 `.otf` 파일)은 WOFF 압축이 아닌 원본 sfnt 컨테이너다.
 */
internal object SfntAdvanceParser {

    private data class TableRecord(val offset: Int, val length: Int)

    /**
     * @throws IllegalArgumentException 헤더가 짧거나, `head`/`hhea`/`hmtx`/`cmap` 중 하나가 없거나,
     *   `cmap` 에 Windows BMP Unicode(format 4) 서브테이블이 없을 때
     */
    fun parse(bytes: ByteArray): SfntAdvanceMetrics {
        require(bytes.size >= 12) { "sfnt 헤더(12바이트) 보다 짧은 바이트열이다 (${bytes.size}바이트)" }
        val numTables = readUInt16(bytes, 4)
        val tables = buildMap {
            for (i in 0 until numTables) {
                val recordOffset = 12 + i * 16
                val tag = String(bytes, recordOffset, 4, Charsets.US_ASCII)
                put(tag, TableRecord(readUInt32(bytes, recordOffset + 8), readUInt32(bytes, recordOffset + 12)))
            }
        }
        val head = requireTable(tables, "head")
        val hhea = requireTable(tables, "hhea")
        val hmtx = requireTable(tables, "hmtx")
        val cmapTable = requireTable(tables, "cmap")

        val numberOfHMetrics = readUInt16(bytes, hhea.offset + HHEA_NUM_H_METRICS_OFFSET)
        return SfntAdvanceMetrics(
            unitsPerEm = readUInt16(bytes, head.offset + HEAD_UNITS_PER_EM_OFFSET),
            advanceWidths = IntArray(numberOfHMetrics) { i ->
                readUInt16(bytes, hmtx.offset + i * HMTX_LONG_HOR_METRIC_SIZE)
            },
            cmap = parseCmap(bytes, cmapTable.offset)
        )
    }

    /**
     * `cmap` 에서 format 4 서브테이블을 우선순위 `platformID=3,encodingID=1` → `platformID=0` 로 골라
     * 코드포인트 → glyph 인덱스 맵으로 판독한다.
     */
    private fun parseCmap(bytes: ByteArray, cmapTableOffset: Int): Map<Int, Int> {
        val numSubtables = readUInt16(bytes, cmapTableOffset + 2)
        var chosenOffset = -1
        var chosenPriority = Int.MAX_VALUE
        for (i in 0 until numSubtables) {
            val recordOffset = cmapTableOffset + 4 + i * 8
            val platformId = readUInt16(bytes, recordOffset)
            val encodingId = readUInt16(bytes, recordOffset + 2)
            val subtableOffset = cmapTableOffset + readUInt32(bytes, recordOffset + 4)
            if (readUInt16(bytes, subtableOffset) != CMAP_FORMAT_4) continue
            val priority = when {
                platformId == 3 && encodingId == 1 -> 0
                platformId == 0 -> 1
                else -> 2
            }
            if (priority < chosenPriority) {
                chosenPriority = priority
                chosenOffset = subtableOffset
            }
        }
        require(chosenOffset >= 0) { "cmap 테이블 디렉토리에서 Windows BMP Unicode format 4 서브테이블을 찾지 못했다" }
        return parseCmapFormat4(bytes, chosenOffset)
    }

    /** cmap format 4(Segment mapping to delta values) 서브테이블 판독. */
    private fun parseCmapFormat4(bytes: ByteArray, offset: Int): Map<Int, Int> {
        val segCountX2 = readUInt16(bytes, offset + CMAP4_SEG_COUNT_X2_OFFSET)
        val segCount = segCountX2 / 2
        val endCodeBase = offset + CMAP4_END_CODE_BASE_OFFSET
        // endCode[segCount] + reservedPad(uint16) 다음이 startCode[segCount] 시작.
        val startCodeBase = endCodeBase + segCountX2 + 2
        val idDeltaBase = startCodeBase + segCountX2
        val idRangeOffsetBase = idDeltaBase + segCountX2

        val result = mutableMapOf<Int, Int>()
        for (seg in 0 until segCount) {
            val endCode = readUInt16(bytes, endCodeBase + seg * 2)
            val startCode = readUInt16(bytes, startCodeBase + seg * 2)
            if (startCode == 0xFFFF && endCode == 0xFFFF) continue // 종료 세그먼트(sfnt 규약 고정값)
            val idDelta = readInt16(bytes, idDeltaBase + seg * 2)
            val idRangeOffsetFieldOffset = idRangeOffsetBase + seg * 2
            val idRangeOffsetValue = readUInt16(bytes, idRangeOffsetFieldOffset)
            for (codePoint in startCode..endCode) {
                val glyphId = if (idRangeOffsetValue == 0) {
                    (codePoint + idDelta) and 0xFFFF
                } else {
                    val glyphIndexAddress =
                        idRangeOffsetFieldOffset + idRangeOffsetValue + 2 * (codePoint - startCode)
                    val rawGlyphId = readUInt16(bytes, glyphIndexAddress)
                    if (rawGlyphId == 0) 0 else (rawGlyphId + idDelta) and 0xFFFF
                }
                if (glyphId != 0) result[codePoint] = glyphId
            }
        }
        return result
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

    // OpenType 사양 고정 레이아웃 필드 오프셋
    private const val HEAD_UNITS_PER_EM_OFFSET = 18
    private const val HHEA_NUM_H_METRICS_OFFSET = 34

    // hmtx longHorMetric 레코드 크기 (advanceWidth uint16 + lsb int16)
    private const val HMTX_LONG_HOR_METRIC_SIZE = 4

    private const val CMAP_FORMAT_4 = 4
    private const val CMAP4_SEG_COUNT_X2_OFFSET = 6
    private const val CMAP4_END_CODE_BASE_OFFSET = 14
}
