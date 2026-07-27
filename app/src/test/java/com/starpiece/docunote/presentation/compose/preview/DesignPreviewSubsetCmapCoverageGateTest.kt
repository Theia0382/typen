package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 커밋 `docs/design-preview/index.html` `.stage` 서브트리가 실제로 쓰는 문자 전수가 커밋
 * 서브셋 폰트의 cmap(사이드카 `docs/design-preview/fonts/subset-cmap.txt` 경유, 라벨 파일
 * 신뢰 금지)에 포함되는지 검증한다(축①).
 *
 * **사이드카 형식**: `face=<regular|bold>` 행 다음 `sha256=<hex>` 행, 그 뒤로 그 면의
 * 코드포인트를 4자리 이상 대문자 hex 로 1행 1항 나열한다. 두 면을 순서대로 반복한다.
 * fonttools(`fontTools.ttLib.TTFont.getBestCmap()`)로 커밋 woff2 를 직접 읽어 산출한
 * 손전사 자산이다(폰트 자산 예외 지위 — C5 `preview-contract.md:76-81`, `pyftsubset` 계열
 * 수동 절차와 동형).
 *
 * **이 Stage 의 축 범위**: regular/bold **각 면에 대해 각각** census ⊆ (그 면의 cmap ∪
 * [FALLBACK_ALLOWLIST]) 만 단언한다(축①) — 면간 코드포인트 목록 동일성 기계 대조·woff2
 * SHA-256 결속·서브셋 패밀리 적용 표면(`.stage` 폐쇄) 격상·위장 주입 census 는 사이드카
 * 재산출과 함께 후속 축이 담당한다(잔여 축은 이 파일에 아직 없다 — 사이드카의 `sha256=` 헤더는
 * 이 시점엔 소비되지 않는다).
 *
 * **[FALLBACK_ALLOWLIST]**: 한글 8종(`산·초·과·는·코·롤·꼴·준`) — 원본 `NotoSansKR-*.otf`
 * 에는 존재하지만 현재 커밋 서브셋(292 entries, `pyftsubset` 수동 재추출 이전 상태)에는
 * 없다. 목표 상태는 이 목록이 공집합이 되는 것(재추출 완료 시점)이며, 그 전까지 이 8종만
 * 명시 사유와 함께 통과시킨다 — denylist 가 아니라 폐쇄 allowlist(신규 진입 즉시 RED)다.
 */
class DesignPreviewSubsetCmapCoverageGateTest {

    private val repoRoot: File by lazy { DesignPreviewFontEmbed.findRepoRoot() }
    private val indexHtml: String by lazy { File(repoRoot, INDEX_HTML_PATH).readText(Charsets.UTF_8) }
    private val sidecarText: String by lazy { File(repoRoot, SIDECAR_PATH).readText(Charsets.UTF_8) }
    private val faces: Map<String, FaceCmap> by lazy { parseSidecar(sidecarText) }

    @Test
    fun `축① census가 regular 면 cmap 및 허용목록 안에 있다`() {
        assertMissing("regular")
    }

    @Test
    fun `축① census가 bold 면 cmap 및 허용목록 안에 있다`() {
        assertMissing("bold")
    }

    private fun assertMissing(face: String) {
        val faceCmap = requireNotNull(faces[face]) { "사이드카에 face=$face 항목이 없음" }
        val census = DesignPreviewSubsetCensus.stageCodePoints(indexHtml)
        val missing = census.filterNot { it in faceCmap.codePoints || it in FALLBACK_ALLOWLIST }
        assertWithMessage(
            "cmap 우주 폐쇄 위반($face) — 사이드카 cmap 과 FALLBACK_ALLOWLIST 어디에도 없는 문자 " +
                "${missing.size}건: ${missing.joinToString(", ") { "U+%04X".format(it) }}"
        ).that(missing).isEmpty()
    }

    @Test
    fun `위장 문자 주입은 검출된다(자기검증 RED)`() {
        val faceCmap = requireNotNull(faces["regular"])
        // 실제 census 대신 cmap·허용목록 어디에도 없는 위장 코드포인트(U+E000, 사설 영역)를 직접
        // 구성해 판정 함수가 이를 놓치지 않는지 확인한다 — census 함수 자체가 아니라 ⊆ 판정
        // 로직의 위장 검출을 검증하는 별도 축이다.
        val forgedCensus = setOf(0x0020, 0xE000)
        val missing = forgedCensus.filterNot { it in faceCmap.codePoints || it in FALLBACK_ALLOWLIST }
        assertWithMessage("위장 코드포인트 주입이 검출되지 않음 — 판정이 vacuous 하다")
            .that(missing)
            .containsExactly(0xE000)
    }

    private data class FaceCmap(val sha256: String, val codePoints: Set<Int>)

    private fun parseSidecar(text: String): Map<String, FaceCmap> {
        val result = mutableMapOf<String, FaceCmap>()
        var currentFace: String? = null
        var currentSha: String? = null
        var currentPoints: MutableSet<Int>? = null

        fun flush() {
            val face = currentFace ?: return
            result[face] = FaceCmap(
                sha256 = requireNotNull(currentSha) { "면 $face 의 sha256 헤더가 없음" },
                codePoints = currentPoints.orEmpty()
            )
        }

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("face=") -> {
                    flush()
                    currentFace = line.removePrefix("face=")
                    currentSha = null
                    currentPoints = mutableSetOf()
                }
                line.startsWith("sha256=") -> currentSha = line.removePrefix("sha256=")
                else -> {
                    val points = requireNotNull(currentPoints) { "face= 헤더 이전에 코드포인트 행이 나타남: $line" }
                    points += line.toInt(16)
                }
            }
        }
        flush()
        return result
    }

    companion object {
        private const val INDEX_HTML_PATH = "docs/design-preview/index.html"
        private const val SIDECAR_PATH = "docs/design-preview/fonts/subset-cmap.txt"

        /**
         * 한글 8종 — 현재 커밋 서브셋에 부재(원본 otf 에는 존재). 후속 서브셋 재추출이
         * 이 목록을 공집합으로 만든다 — 그 시점 이 상수는 제거 대상이다.
         */
        private val FALLBACK_ALLOWLIST: Set<Int> = setOf(
            0xC0B0, // 산
            0xCD08, // 초
            0xACFC, // 과
            0xB294, // 는
            0xCF54, // 코
            0xB864, // 롤
            0xAF34, // 꼴
            0xC900 // 준
        )
    }
}
