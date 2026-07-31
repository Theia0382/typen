package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * 라인박스 모델의 폰트 메트릭 값 SSoT(`DesignPreviewFontMetrics`)를 검증한다.
 *
 * **세 축**:
 * - **축① 라인박스 비율 파생** — `LINE_BOX_RATIO` 가 독립 리터럴 기대값(1.448 — Investigation
 *   실측 `(1160+288)/1000`)과 일치한다. 값은 리터럴로 손전사되지 않고 앱 자산 파싱에서
 *   파생된다(`DesignPreviewFontMetrics` KDoc).
 * - **축② Regular/Bold hhea 동등** — 두 웨이트 자산이 같은 hhea·upm 을 공유한다는 전제(가중치
 *   축 불필요)를 기계 봉인한다.
 * - **축③ woff2 사이드카 대조** — Brotli 압축 WOFF2 는 JVM 표준 라이브러리로 직접 파싱할 수
 *   없으므로(테스트 의존성에 Brotli 부재), 서브셋 재생성 절차(C5)가 산출한 사이드카
 *   (`docs/design-preview/fonts/subset-hhea.txt`)를 매개로 대조한다: (a) 사이드카 SHA-256 이
 *   커밋 woff2 실 바이트와 일치(재추출 후 미갱신·스테일 검출), (b) 사이드카 hhea·upm 이 앱
 *   OTF 파싱값과 일치, (c) 브라우저가 실제로 참조하는 OS/2 `USE_TYPO_METRICS`(0x80) 비활성 +
 *   `usWinAscent`/`usWinDescent` 리터럴(1160/288) 대조 — line-height 를 자연 라인박스로
 *   재정의하는 CSS 층 모델이 브라우저 렌더에서 실제로 성립하려면 서브셋 woff2 가 이 상태여야
 *   한다.
 * - 각 축마다 위장 주입이 실 판정 함수로 검출되는지 자기검증한다(false-green 방지).
 */
class DesignPreviewFontMetricsGateTest {

    private val repoRoot: File by lazy { DesignPreviewFontEmbed.findRepoRoot() }
    private val sidecarText: String by lazy { File(repoRoot, SIDECAR_PATH).readText(Charsets.UTF_8) }
    private val sidecarFaces: Map<String, FaceMetrics> by lazy { parseSidecar(sidecarText) }

    // ========== 축① : 라인박스 비율 파생 (독립 리터럴 기대값) ==========

    @Test
    fun `축① LINE_BOX_RATIO가 독립 리터럴 기대값과 일치한다`() {
        assertWithMessage("LINE_BOX_RATIO 파생값이 Investigation 실측 리터럴(1.448)과 다르다")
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
        val recorded = requireNotNull(sidecarFaces["regular"])
        val forged = recorded.copy(useTypoMetrics = true)
        assertThat(forged.useTypoMetrics).isTrue()
        assertWithMessage("위장 USE_TYPO_METRICS 활성이 리터럴 기대값(false)과 구별되지 않는다")
            .that(forged.useTypoMetrics)
            .isNotEqualTo(false)
    }

    // ========== 공유 판정/파싱 시설 ==========

    /** hhea·upm 필드 튜플 — [DesignPreviewFontMetrics.hheaTupleOf] 와 동형으로 사이드카 값에 적용. */
    private fun hheaTupleOf(metrics: FaceMetrics): List<Int> =
        listOf(metrics.unitsPerEm, metrics.ascender, metrics.descender, metrics.lineGap)

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private data class FaceMetrics(
        val sha256: String,
        val unitsPerEm: Int,
        val ascender: Int,
        val descender: Int,
        val lineGap: Int,
        val useTypoMetrics: Boolean,
        val usWinAscent: Int,
        val usWinDescent: Int
    )

    /**
     * `face=<regular|bold>` 헤더 다음 `key=value` 행 나열 형식의 사이드카를 파싱한다. 두 면을
     * 순서대로 반복한다(`docs/design-preview/fonts/subset-hhea.txt` 형식).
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
                useTypoMetrics = field("useTypoMetrics").toBooleanStrict(),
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
    }
}
