package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * cmap 부재 심볼·이모지의 SVG 아이콘 전환이 두 파서(`DomStubTreeParser`/`PreviewHtmlBoxParser`)의
 * 태그 우주에 `svg`/`path` 를 증설한 뒤에도 그 우주가 여전히 폐쇄적임을 검증한다 — 커밋
 * `docs/design-preview/index.html` 의 `<svg>`/`<path>` 총량을 구조적 정규식(축 A)과
 * [DomStubTreeParser] 실 순회(축 B) 양쪽에서 독립적으로 세어 대조한다(자기 대조 아님 — 서로
 * 다른 두 코드 경로가 같은 값에 도달하는지 확인하는 parity).
 *
 * 총량 **1050** = 선택 여부와 무관하게 항상 emit 되는 아이콘 인스턴스 940 건
 * ([ALWAYS_EMITTED_ICON_INSTANCES] — cmap 부재 14종 글리프 미러 580 + 탭 밴드 아이콘 360,
 * D5=A1 — `Icons.Filled.Home` 등은 선택 상태에 반응하지 않는 상시 아이콘이다) + 전 세그먼트
 * 선택 항목의 Check/도구 아이콘 110 건(`chrome-segment
 * chrome-segment--selected` 총수와 동치 — 별도 축으로 재확인. DRAW 펜 타입 세그먼트는 D4=A로
 * 선택 시에도 Check 대신 도구 아이콘을 보이지만 SVG 1건이라는 사실 자체는 불변이다).
 */
class DesignPreviewSvgMarkupStructureGateTest {

    private val repoRoot: File by lazy { DesignPreviewFontEmbed.findRepoRoot() }
    private val indexHtml: String by lazy {
        File(repoRoot, "docs/design-preview/index.html").readText(Charsets.UTF_8)
    }

    @Test
    fun `svg path 총량이 1050건이고 두 독립 축이 일치한다`() {
        val regexSvgOpen = Regex("""<svg\b""").findAll(indexHtml).count()
        val regexPathOpen = Regex("""<path\b""").findAll(indexHtml).count()
        val regexSvgClose = Regex("""</svg>""").findAll(indexHtml).count()
        val regexPathClose = Regex("""</path>""").findAll(indexHtml).count()

        assertWithMessage("<svg> 여는/닫는 태그 수 불일치").that(regexSvgOpen).isEqualTo(regexSvgClose)
        assertWithMessage("<path> 여는/닫는 태그 수 불일치").that(regexPathOpen).isEqualTo(regexPathClose)
        assertWithMessage("svg/path 총량 pin 위반").that(regexSvgOpen).isEqualTo(EXPECTED_TOTAL)
        assertWithMessage("svg/path 총량 pin 위반").that(regexPathOpen).isEqualTo(EXPECTED_TOTAL)

        val stub = DomStubTreeParser.parseBody(indexHtml)
        val (stubSvgCount, stubPathCount) = countTags(stub)
        assertWithMessage(
            "축 A(정규식 $regexSvgOpen) 와 축 B(DomStubTreeParser 순회 $stubSvgCount) 의 svg 총량 불일치"
        ).that(stubSvgCount).isEqualTo(regexSvgOpen)
        assertWithMessage(
            "축 A(정규식 $regexPathOpen) 와 축 B(DomStubTreeParser 순회 $stubPathCount) 의 path 총량 불일치"
        ).that(stubPathCount).isEqualTo(regexPathOpen)
    }

    @Test
    fun `chrome-segment--selected 총수가 svg 초과분(1050-940=110 — 선택 반응 아이콘)과 일치한다`() {
        val selectedCount = Regex("""chrome-segment chrome-segment--selected""").findAll(indexHtml).count()
        assertWithMessage("선택 세그먼트 총수(Check/도구 아이콘 인스턴스)가 110 이 아니다")
            .that(selectedCount)
            .isEqualTo(EXPECTED_TOTAL - ALWAYS_EMITTED_ICON_INSTANCES)
    }

    @Test
    fun `PreviewHtmlBoxParser는 svg path를 non-positioned로 투과한다(예외 없음)`() {
        // svg/path 는 인라인 좌표도 class 기하 테이블도 없어 positioned 판정을 받지 않는다 —
        // 파싱 자체가 예외 없이 끝나는 것으로 투과를 실증한다(스모크).
        val stages = PreviewHtmlBoxParser.parse(indexHtml)
        assertWithMessage("스테이지가 하나도 파싱되지 않음").that(stages).isNotEmpty()
    }

    @Test
    fun `허용 태그 밖 위장 태그는 여전히 검출된다(자기검증 RED)`() {
        // svg/path 증설이 우주를 무제한으로 넓히지 않았음을 확인한다 — 실재하지 않는
        // 임의 태그(canvas)를 위장 주입하면 여전히 즉시 예외로 검출돼야 한다.
        val forged = indexHtml.replaceFirst("<svg", "<canvas><svg")
        var threw = false
        try {
            DomStubTreeParser.parseBody(forged)
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertWithMessage("위장 태그(<canvas>) 주입이 검출되지 않음 — 허용 태그 우주가 vacuous 하다")
            .that(threw)
            .isTrue()
    }

    private fun countTags(node: DomStubTreeParser.DomStubNode): Pair<Int, Int> {
        var svg = if (node.tag == "svg") 1 else 0
        var path = if (node.tag == "path") 1 else 0
        for (child in node.children) {
            val (childSvg, childPath) = countTags(child)
            svg += childSvg
            path += childPath
        }
        return svg to path
    }

    companion object {
        private const val EXPECTED_TOTAL = 1050

        /**
         * 선택 상태와 무관하게 **항상** emit 되는 아이콘 인스턴스 총수 — cmap 부재 글리프
         * 미러 580 건 + 탭 밴드 아이콘 360 건(4탭 × 18스테이지 × 5밀도, D5=A1 로 신설).
         * 후자는 cmap 부재 글리프가 아니므로 이 값을 cmap 커버리지 근거로 읽으면 안 된다.
         */
        private const val ALWAYS_EMITTED_ICON_INSTANCES = 940
    }
}
