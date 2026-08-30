package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 라인박스 모델의 폰트 메트릭 값 SSoT(`DesignPreviewFontMetrics`)를 검증한다.
 *
 * **세 축**:
 * - **축① 라인박스 비율 파생** — `LINE_BOX_RATIO` 가 독립 리터럴 기대값(1.448 = 폰트 자산 실측
 *   `(1160 + 288) / 1000`)과 일치한다. 값은 리터럴로 손전사되지 않고 앱 자산 파싱에서
 *   파생된다(`DesignPreviewFontMetrics` KDoc). 파서가 판독하는 OS/2·maxp·hmtx 필드도 앱 자산
 *   실측 리터럴로 함께 봉인해, 테이블 오프셋 오값이 이 축에서 fail-loud 로 드러나게 한다.
 * - **축② Regular/Bold hhea 동등** — 두 웨이트 자산이 같은 hhea·upm 을 공유한다는 전제(가중치
 *   축 불필요)를 기계 봉인한다.
 * - **축③ woff2 사이드카 대조** — Brotli 압축 WOFF2 는 JVM 표준 라이브러리로 직접 파싱할 수
 *   없으므로(테스트 의존성에 Brotli 부재), 서브셋 재생성 절차(C5)가 산출한 사이드카
 *   (`docs/design-preview/fonts/subset-hhea.txt`)를 매개로 대조한다: (a) 사이드카 SHA-256 이
 *   커밋 woff2 실 바이트와 일치(재추출 후 미갱신·스테일 검출), (b) 사이드카 hhea·upm 이 앱
 *   OTF 파싱값과 일치, (c) 사이드카 `fsSelection` **raw 비트값**(0x40/0x20, `DesignPreviewFontMetricsGateTest`
 *   앱 OTF 축 리터럴·계약 C5 서술과 동일 표기)이 앱 OTF 파싱값과 일치하고, 그 값의
 *   `USE_TYPO_METRICS`(bit7=0x80) 가 비활성이며 `usWinAscent`/`usWinDescent` 리터럴(1160/288)
 *   과도 대조된다 — line-height 를 자연 라인박스로 재정의하는 CSS 층 모델이 브라우저 렌더에서
 *   실제로 성립하려면 서브셋 woff2 가 이 상태여야 한다. 사이드카는 파생 boolean 이 아니라 raw
 *   비트값을 기록해, "가중치별 fsSelection 이 다르다(0x40/0x20)"는 사실 자체가 사이드카
 *   문면에서 사라지지 않는다(파생 boolean 표기였다면 두 웨이트가 같은 `useTypoMetrics=false`
 *   로 뭉개져 이 차이가 소거됐다).
 * - 각 축마다 위장 주입이 실 판정 함수로 검출되는지 자기검증한다(false-green 방지).
 */
class DesignPreviewFontMetricsGateTest {

    private val repoRoot: File by lazy { DesignPreviewFontEmbed.findRepoRoot() }
    private val sidecarText: String by lazy { File(repoRoot, SIDECAR_PATH).readText(Charsets.UTF_8) }
    private val sidecarFaces: Map<String, FaceMetrics> by lazy { parseSidecar(sidecarText) }

    // ========== 축① : 라인박스 비율 파생 (독립 리터럴 기대값) ==========

    @Test
    fun `축① LINE_BOX_RATIO가 독립 리터럴 기대값과 일치한다`() {
        assertWithMessage("LINE_BOX_RATIO 파생값이 폰트 자산 실측 리터럴(1.448)과 다르다")
            .that(DesignPreviewFontMetrics.LINE_BOX_RATIO)
            .isWithin(1e-9)
            .of(EXPECTED_LINE_BOX_RATIO)
    }

    @Test
    fun `축① 앱 자산의 hhea upm 원값이 리터럴 기대값과 일치한다`() {
        val regular = DesignPreviewFontMetrics.regular
        assertWithMessage("Regular 자산 unitsPerEm 리터럴 불일치").that(regular.unitsPerEm).isEqualTo(1000)
        assertWithMessage("Regular 자산 ascender 리터럴 불일치").that(regular.ascender).isEqualTo(1160)
        assertWithMessage("Regular 자산 descender 리터럴 불일치").that(regular.descender).isEqualTo(-288)
    }

    @Test
    fun `축① 위장 메트릭을 파생식에 통과시키면 비율이 달라진다(자기검증 RED)`() {
        val forged = DesignPreviewFontMetrics.regular.let { it.copy(ascender = it.ascender + 100) }
        assertWithMessage("위장 ascender 를 넣어도 파생 비율이 그대로다 — 파생식이 입력을 소비하지 않는다")
            .that(DesignPreviewFontMetrics.lineBoxRatioOf(forged))
            .isNotEqualTo(DesignPreviewFontMetrics.LINE_BOX_RATIO)
        assertWithMessage("실 판정 경로가 파생식을 경유하지 않는다")
            .that(DesignPreviewFontMetrics.lineBoxRatioOf(DesignPreviewFontMetrics.regular))
            .isEqualTo(DesignPreviewFontMetrics.LINE_BOX_RATIO)
    }

    /**
     * 파서가 판독하는 나머지 테이블(OS/2·maxp·hmtx)의 오프셋 봉인 — 이 축이 없으면 오프셋 상수가
     * 전부 오값이어도 라인박스 비율 축(hhea 3필드)만으로는 어떤 가드도 RED 가 되지 않는다.
     * 기대값은 앱 자산 실측 리터럴이다(Regular/Bold 는 weight class 차이로 fsSelection 만 갈린다).
     */
    @Test
    fun `축① 앱 자산의 OS2 maxp hmtx 판독값이 리터럴 기대값과 일치한다`() {
        val regular = DesignPreviewFontMetrics.regular
        val bold = DesignPreviewFontMetrics.bold
        assertWithMessage("Regular fsSelection 리터럴 불일치(OS/2 오프셋 의심)").that(regular.fsSelection).isEqualTo(0x40)
        assertWithMessage("Bold fsSelection 리터럴 불일치(OS/2 오프셋 의심)").that(bold.fsSelection).isEqualTo(0x20)
        assertWithMessage("Regular usWinAscent 리터럴 불일치").that(regular.usWinAscent).isEqualTo(1160)
        assertWithMessage("Regular usWinDescent 리터럴 불일치").that(regular.usWinDescent).isEqualTo(288)
        assertWithMessage("Regular numGlyphs 리터럴 불일치(maxp 오프셋 의심)").that(regular.numGlyphs).isEqualTo(24964)
        assertWithMessage("Regular advanceWidths 개수가 numGlyphs 와 다르다(hmtx 판독 의심)")
            .that(regular.advanceWidths.size).isEqualTo(24964)
        assertWithMessage("Regular glyph 0 advance width 리터럴 불일치").that(regular.advanceWidths[0]).isEqualTo(1000)
    }

    /**
     * cmap(Windows BMP format 4) 판독과 코드포인트→advance width 조회의 봉인 —
     * 해석 오라클([SwitchRowLineWrapOracle])이 폭 산정에 쓰는 경로다. 오라클이 실제로 조회하는
     * 문자 전수가 cmap 에 존재하는지(누락 시 fail-loud 로 터지는지)와, 대표 문자의 advance width
     * 가 독립 리터럴 기대값과 일치하는지를 함께 확인한다.
     */
    @Test
    fun `축① cmap 판독과 코드포인트별 advance width 가 리터럴 기대값과 일치한다`() {
        val regular = DesignPreviewFontMetrics.regular
        // 앱 자산 실측 리터럴 — 한글 음절과 ASCII 공백 두 계열을 함께 pin 해 cmap 조회가
        // 특정 계열에만 맞는 상태를 배제한다.
        assertWithMessage("한글 음절 advance width 리터럴 불일치").that(regular.advanceWidthOf('가'.code)).isEqualTo(920)
        assertWithMessage("ASCII 공백 advance width 가 한글 음절과 같다 — cmap 조회가 코드포인트를 구분하지 못한다")
            .that(regular.advanceWidthOf(' '.code)).isLessThan(920)

        // 오라클이 조회하는 문자 전수가 cmap 에 존재해야 한다(누락은 조회 시점에 fail-loud).
        var checkedChars = 0
        for (slot in SwitchRowLineWrapOracle.SLOTS) {
            for (ch in slot.text) {
                assertWithMessage("오라클 슬롯 문자 '$ch' 의 advance width 가 양수가 아니다")
                    .that(regular.advanceWidthOf(ch.code)).isGreaterThan(0)
                checkedChars++
            }
        }
        assertWithMessage("오라클 슬롯 문자 검사 수가 0 이다 — 스코프 붕괴").that(checkedChars).isGreaterThan(40)
    }

    @Test
    fun `축① cmap 미등재 코드포인트는 fail-loud 로 터진다(자기검증)`() {
        // 서로게이트 상위 영역의 미할당 코드포인트 — BMP format 4 cmap 에 실릴 수 없다.
        val thrown = runCatching { DesignPreviewFontMetrics.regular.advanceWidthOf(0xDB80) }.exceptionOrNull()
        assertWithMessage("cmap 미등재 코드포인트가 무음으로 처리됐다 — 폭 0 오염 통로")
            .that(thrown).isNotNull()
    }

    // ========== 축② : Regular/Bold hhea 동등 게이트 ==========

    @Test
    fun `축② Regular Bold hhea upm이 동등하다`() {
        val regularTuple = DesignPreviewFontMetrics.hheaTupleOf(DesignPreviewFontMetrics.regular)
        val boldTuple = DesignPreviewFontMetrics.hheaTupleOf(DesignPreviewFontMetrics.bold)
        assertWithMessage(
            "Regular/Bold hhea·upm 불일치 — 가중치 축이 라인박스 비율에 영향을 준다는 뜻이므로 " +
                "'weight 축 불요' 전제가 깨진다"
        ).that(regularTuple).isEqualTo(boldTuple)
    }

    @Test
    fun `축② 위장 hhea 불일치는 검출된다(자기검증 RED)`() {
        val regular = DesignPreviewFontMetrics.regular
        val forgedBold = DesignPreviewFontMetrics.bold.copy(ascender = DesignPreviewFontMetrics.bold.ascender + 1)

        val regularTuple = DesignPreviewFontMetrics.hheaTupleOf(regular)
        val forgedBoldTuple = DesignPreviewFontMetrics.hheaTupleOf(forgedBold)
        assertWithMessage("위장 hhea 불일치가 검출되지 않음 — 동등 판정이 vacuous 하다")
            .that(regularTuple)
            .isNotEqualTo(forgedBoldTuple)
    }

    // ========== 축③ : woff2 사이드카 대조 ==========

    @Test
    fun `축③ 사이드카 SHA-256이 커밋 woff2 실 바이트와 일치한다`() {
        for (face in listOf("regular", "bold")) {
            val recorded = requireNotNull(sidecarFaces[face]) { "사이드카에 face=$face 항목이 없음" }
            val fontFile = File(repoRoot, "$FONT_DIR/notosans-kr-subset-$face.woff2")
            check(fontFile.isFile) { "서브셋 폰트 파일을 찾지 못함: ${fontFile.path}" }
            val actualSha = sha256Hex(fontFile.readBytes())
            assertWithMessage(
                "$face 면 사이드카 SHA-256 불일치 — 재추출 후 사이드카 미갱신 또는 스테일 상태"
            ).that(recorded.sha256).isEqualTo(actualSha)
        }
    }

    @Test
    fun `축③ 위장 사이드카 SHA는 검출된다(자기검증 RED)`() {
        val lines = sidecarText.lines().toMutableList()
        val faceLineIndex = lines.indexOfFirst { it.trim() == "face=regular" }
        check(faceLineIndex >= 0) { "사이드카에 face=regular 행이 없음" }
        val shaLineIndex = faceLineIndex + 1
        check(lines[shaLineIndex].trim().startsWith("sha256=")) {
            "face=regular 다음 행이 sha256= 이 아님 — 사이드카 형식 가정이 깨짐"
        }
        lines[shaLineIndex] = "sha256=" + "0".repeat(64)
        val forgedFaces = parseSidecar(lines.joinToString("\n"))
        val forgedRegular = requireNotNull(forgedFaces["regular"])

        val fontFile = File(repoRoot, "$FONT_DIR/notosans-kr-subset-regular.woff2")
        val actualSha = sha256Hex(fontFile.readBytes())
        assertWithMessage("위장 SHA 불일치가 검출되지 않음 — SHA 결속 판정이 vacuous 하다")
            .that(forgedRegular.sha256)
            .isNotEqualTo(actualSha)
    }

    @Test
    fun `축③ 사이드카 hhea upm이 앱 OTF 파싱값과 일치한다`() {
        assertHheaMatchesAppOtf("regular", DesignPreviewFontMetrics.regular)
        assertHheaMatchesAppOtf("bold", DesignPreviewFontMetrics.bold)
    }

    private fun assertHheaMatchesAppOtf(face: String, appOtf: SfntMetricsParser.SfntMetrics) {
        val recorded = requireNotNull(sidecarFaces[face]) { "사이드카에 face=$face 항목이 없음" }
        assertWithMessage("$face 면 사이드카 hhea·upm 튜플이 앱 OTF 파싱값과 다르다")
            .that(hheaTupleOf(recorded))
            .isEqualTo(DesignPreviewFontMetrics.hheaTupleOf(appOtf))
    }

    @Test
    fun `축③ 위장 사이드카 hhea 불일치는 검출된다(자기검증 RED)`() {
        val recorded = requireNotNull(sidecarFaces["regular"])
        val forged = recorded.copy(ascender = recorded.ascender + 1)
        assertWithMessage("위장 hhea 불일치가 검출되지 않음 — 대조 판정이 vacuous 하다")
            .that(hheaTupleOf(forged))
            .isNotEqualTo(DesignPreviewFontMetrics.hheaTupleOf(DesignPreviewFontMetrics.regular))
    }

    @Test
    fun `축③ 사이드카 fsSelection raw 값이 앱 OTF 파싱값과 일치한다`() {
        assertWithMessage("regular 면 사이드카 fsSelection 이 앱 OTF 파싱값(0x40)과 다르다")
            .that(sidecarFaces.getValue("regular").fsSelection)
            .isEqualTo(DesignPreviewFontMetrics.regular.fsSelection)
        assertWithMessage("bold 면 사이드카 fsSelection 이 앱 OTF 파싱값(0x20)과 다르다")
            .that(sidecarFaces.getValue("bold").fsSelection)
            .isEqualTo(DesignPreviewFontMetrics.bold.fsSelection)
    }

    @Test
    fun `축③ 위장 사이드카 fsSelection 불일치는 검출된다(자기검증 RED)`() {
        val recorded = requireNotNull(sidecarFaces["regular"])
        val forged = recorded.copy(fsSelection = recorded.fsSelection + 1)
        assertWithMessage("위장 fsSelection 불일치가 검출되지 않음 — 대조 판정이 vacuous 하다")
            .that(forged.fsSelection)
            .isNotEqualTo(DesignPreviewFontMetrics.regular.fsSelection)
    }

    @Test
    fun `축③ USE_TYPO_METRICS 비활성과 usWin 리터럴이 대조된다`() {
        for (face in listOf("regular", "bold")) {
            val recorded = requireNotNull(sidecarFaces[face]) { "사이드카에 face=$face 항목이 없음" }
            assertWithMessage("$face 면 USE_TYPO_METRICS(0x80)가 비활성이 아니다 — 자연 라인박스 전제 위반")
                .that(recorded.useTypoMetrics)
                .isFalse()
            assertWithMessage("$face 면 usWinAscent 리터럴(1160) 불일치").that(recorded.usWinAscent).isEqualTo(1160)
            assertWithMessage("$face 면 usWinDescent 리터럴(288) 불일치").that(recorded.usWinDescent).isEqualTo(288)
        }
    }

    @Test
    fun `축③ 위장 USE_TYPO_METRICS 활성은 검출된다(자기검증 RED)`() {
        // 실경로 위조 — 사이드카 텍스트를 고쳐 실제 parseSidecar 에 통과시킨다(값 직접 세팅 금지).
        // bit7(0x80) 만 얹어 가중치 비트(0x40)는 보존한다 — raw 표기라 파생 boolean 문자열이 아니라
        // 비트 자체를 조작해야 위조가 성립한다.
        val forgedText = sidecarText.replace("fsSelection=0x40", "fsSelection=0xC0")
        assertWithMessage("사이드카에 fsSelection=0x40 행이 없어 위조가 성립하지 않는다")
            .that(forgedText).isNotEqualTo(sidecarText)
        val forgedFaces = parseSidecar(forgedText)
        val forgedRegular = requireNotNull(forgedFaces["regular"])
        assertWithMessage("위장 USE_TYPO_METRICS 활성이 파싱 결과에서 리터럴 기대값(false)과 구별되지 않는다")
            .that(forgedRegular.useTypoMetrics)
            .isNotEqualTo(false)
        assertThat(sidecarFaces.getValue("regular").useTypoMetrics).isFalse()
    }

    // ========== 공유 판정/파싱 시설 ==========

    /** hhea·upm 필드 튜플 — [DesignPreviewFontMetrics.hheaTupleOf] 와 동형으로 사이드카 값에 적용. */
    private fun hheaTupleOf(metrics: FaceMetrics): List<Int> =
        listOf(metrics.unitsPerEm, metrics.ascender, metrics.descender, metrics.lineGap)

    /** 사이드카 SHA-256 결속의 단일 구현([DesignPreviewFontSidecar]) 위임 — 해시 산출 이원화 방지. */
    private fun sha256Hex(bytes: ByteArray): String = DesignPreviewFontSidecar.sha256Hex(bytes)

    private data class FaceMetrics(
        val sha256: String,
        val unitsPerEm: Int,
        val ascender: Int,
        val descender: Int,
        val lineGap: Int,
        val fsSelection: Int,
        val usWinAscent: Int,
        val usWinDescent: Int
    ) {
        /** `OS/2.fsSelection` bit7 — [SfntMetricsParser.SfntMetrics.useTypoMetrics] 와 동일 비트. */
        val useTypoMetrics: Boolean get() = (fsSelection and USE_TYPO_METRICS_BIT) != 0
    }

    /**
     * `face=<regular|bold>` 헤더 다음 `key=value` 행 나열 형식의 사이드카를 파싱한다. 두 면을
     * 순서대로 반복한다(`docs/design-preview/fonts/subset-hhea.txt` 형식). `fsSelection` 은
     * `0x` 접두 16진 raw 값으로 기록된다(앱 OTF 축 표기·계약 C5 서술과 SSoT 통일 — 파생
     * boolean 이 아니다).
     */
    private fun parseSidecar(text: String): Map<String, FaceMetrics> {
        val result = mutableMapOf<String, FaceMetrics>()
        var currentFace: String? = null
        var fields = mutableMapOf<String, String>()

        fun flush() {
            val face = currentFace ?: return
            fun field(key: String) = requireNotNull(fields[key]) { "면 $face 의 '$key' 필드가 없음" }
            result[face] = FaceMetrics(
                sha256 = field("sha256"),
                unitsPerEm = field("unitsPerEm").toInt(),
                ascender = field("ascender").toInt(),
                descender = field("descender").toInt(),
                lineGap = field("lineGap").toInt(),
                fsSelection = field("fsSelection").let {
                    require(it.startsWith("0x")) { "면 $face 의 fsSelection 이 raw 0x 표기가 아님: $it" }
                    it.removePrefix("0x").toInt(16)
                },
                usWinAscent = field("usWinAscent").toInt(),
                usWinDescent = field("usWinDescent").toInt()
            )
        }

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("face=")) {
                flush()
                currentFace = line.removePrefix("face=")
                fields = mutableMapOf()
            } else {
                val separatorIndex = line.indexOf('=')
                check(separatorIndex > 0) { "사이드카 행이 key=value 형식이 아님: $line" }
                fields[line.substring(0, separatorIndex)] = line.substring(separatorIndex + 1)
            }
        }
        flush()
        return result
    }

    companion object {
        private const val SIDECAR_PATH = "docs/design-preview/fonts/subset-hhea.txt"
        private const val FONT_DIR = "docs/design-preview/fonts"
        private const val EXPECTED_LINE_BOX_RATIO = 1.448

        /** `OS/2.fsSelection` bit7 — [SfntMetricsParser.SfntMetrics.useTypoMetrics] 와 동일 비트. */
        private const val USE_TYPO_METRICS_BIT = 0x80
    }
}
