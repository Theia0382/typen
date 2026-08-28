package com.starpiece.docunote.presentation.export

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `PdfExporterImpl` 의 페이지별 페이지 박스 배선 소스 드리프트 게이트 + 재-layout 채택
 * 결선 게이트 (XP-3).
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `pdfPageSizePt` 는 순수 함수라 단위 오라클(`PdfExporterPageSizeTest`)이 EMU→pt 계산 자체는
 * 봉인한다. 그러나 `PdfDocument`/`PageInfo` 는 android graphics 타입이라 `export` 본문의
 * `onPageBegin` 결선(콜백이 전달하는 `Page` 를 실제로 바인딩해 `pdfPageSizePt` 로 넘기는가)은
 * 그 오라클이 덮지 못한다 — "함수는 추출했는데 배선을 잊은" 결함이 T13 GREEN 을 그대로 얻는다.
 * 그 공백을 소스 텍스트의 구조적 정규식으로 메운다 (선례
 * `EditorFocusWiringSourceGateTest` — 같은 파일을 같은 방식으로 스캔한다).
 *
 * # 오라클 성격
 *
 * denylist 가 아니라 구조적 형태 매칭이다 — 첫 페이지 고정 산출로 되돌리는 변경은 표현을
 * 어떻게 고르든 매칭 실패로 드러난다. 값·동작 자체는 재지 않는다 (그건 T13 소관).
 *
 * # XP-3 — 재-layout 채택 결선 (약한 증거)
 *
 * [PdfRenderingStackFactoryRelayoutGuardTest](XP-1) 가 `create()` 산출의 행동을 실측하지만,
 * "그 산출이 실제로 렌더에 쓰이는가"(`renderDocument` 결선)와 "조립 순서가 laid-out 문서를
 * `PositionCalculator` 에 먼저 넘기는가"(C10)는 소스 텍스트로만 값싸게 pin 할 수 있다.
 * `PositionCalculatorImpl` 은 `private val document` 라 스택 외부에서 보유 인스턴스를 단언할
 * 수단이 없으므로, 행동 오라클(전역 hitTest 로 귀착 페이지 대조) 대신 조립 순서를 문자열
 * 수준에서 pin 한다 — 재배열이 일어나면 이 게이트가 먼저 잡는다. 실질 판정은 XP-1 + 실기기
 * N1 이 담당한다.
 */
class PdfExporterWiringSourceGateTest {

    private val pdfExporterImplSource: String by lazy { File(PDF_EXPORTER_IMPL_SOURCE_PATH).readText() }
    private val pdfRenderingStackFactorySource: String by lazy { File(PDF_RENDERING_STACK_FACTORY_SOURCE_PATH).readText() }
    private val thumbnailRenderingStackFactorySource: String by lazy { File(THUMBNAIL_RENDERING_STACK_FACTORY_SOURCE_PATH).readText() }

    /** onPageBegin 콜백이 Page 파라미터를 실제로 바인딩한다 (더 이상 `_` 로 폐기하지 않는다). */
    @Test
    fun onPageBeginBindsThePageParameter() {
        assertWithMessage(
            "PdfExporterImpl 소스에서 onPageBegin = { page, 형태의 결선을 찾지 못했다 — Page" +
                " 파라미터가 여전히 `_` 로 폐기되고 있거나 콜백 형태가 이탈했다"
        )
            .that(pdfExporterImplSource)
            .containsMatch("""onPageBegin\s*=\s*\{\s*page\s*,""")
    }

    /**
     * `onPageBegin` 콜백 블록 안에서 `pdfPageSizePt(page)` 결선이 `PageInfo.Builder` 조립과
     * 같은 블록에 있다 — 둘 사이 중첩(호출 인자로 직접 전달)까지는 요구하지 않는다. 순수
     * fun 을 destructure 해 named val 로 넘기는 형태도, 매 호출마다 재계산하는 형태도 둘 다
     * "결선됨" 이며 이 둘을 가르는 것은 구현 취향이지 결함 여부가 아니다.
     *
     * 블록 추출은 `PageSettingsWiringSourceGateTest` 의 G-I 와 동일한 종결자 기반 관용구다 —
     * 고정 문자 수 창(과거 `{0,600}?`)이 아니라 실제 종결 지점(20칸 들여쓰기 `},`)까지 인덱스로
     * 잘라낸다. 콜백 본문이 길어져도 근거 없이 잘리거나 매치 자체가 실패하지 않는다.
     */
    @Test
    fun pageInfoBuilderIsWiredToPdfPageSizePt() {
        val marker = Regex("""onPageBegin\s*=\s*\{\s*page\s*,""").find(pdfExporterImplSource)
        assertWithMessage(
            "PdfExporterImpl 소스에서 onPageBegin = { page, 형태의 결선 시작점을 찾지 못했다 —" +
                " Page 파라미터가 여전히 `_` 로 폐기되고 있거나 콜백 형태가 이탈했다"
        ).that(marker).isNotNull()

        val startIdx = marker?.range?.first ?: -1
        val blockEnd = if (startIdx >= 0) {
            pdfExporterImplSource.indexOf("\n                    },", startIdx)
        } else {
            -1
        }
        assertWithMessage(
            "onPageBegin = { page, ... }, 콜백 블록의 종결 지점(20칸 들여쓰기 닫는 중괄호+콤마)을" +
                " 찾지 못했다 — 블록 형태가 이탈했다"
        ).that(blockEnd).isAtLeast(0)

        val block = if (startIdx < 0 || blockEnd < 0) {
            null
        } else {
            pdfExporterImplSource.substring(startIdx, blockEnd)
        }
        assertWithMessage(
            "PdfExporterImpl 소스에서 onPageBegin = { page, ... }, 콜백 블록 전체를 찾지 못했다" +
                " — 형태(들여쓰기 20칸 닫힘)가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "onPageBegin 콜백 블록 안에 pdfPageSizePt(page) 결선이 없다 — 순수 fun 은 추출됐어도" +
                " 실제 조립에 쓰이지 않으면 첫 페이지 고정 산출과 동일한 결함이다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""pdfPageSizePt\(\s*page\s*\)""")

        assertWithMessage(
            "onPageBegin 콜백 블록 안에 PdfDocument.PageInfo.Builder( 조립이 없다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""PdfDocument\.PageInfo\.Builder\(""")

        assertWithMessage(
            "PdfDocument.PageInfo.Builder( 의 첫 두 인자가 pdfPageSizePt(page) 의 destructure 결과" +
                " (pageWidthPt, pageHeightPt) 로 결선돼 있지 않다 — pdfPageSizePt 호출과 Builder 조립이" +
                " 각자 존재해도 인자로 이어지지 않으면 Builder 가 임의 리터럴을 받는 배선 결함이" +
                " 여전히 GREEN 을 통과한다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""PdfDocument\.PageInfo\.Builder\(\s*pageWidthPt\s*,\s*pageHeightPt\s*,""")
    }

    /**
     * `PdfExporterImpl.kt` 소스 전역(파일 전체 — export 함수 본문 안으로 국한하지 않는다)에서
     * 첫 페이지(`document.pages.first`/`firstOrNull`)로 페이지 크기를 산출하는 형태가 0 건이다.
     */
    @Test
    fun exportBodyHasNoFirstPageSizeDerivation() {
        val matches = Regex("""document\s*\.\s*pages\s*\.\s*(first|firstOrNull)""")
            .findAll(pdfExporterImplSource)
            .map { it.value }
            .toList()
        assertWithMessage(
            "PdfExporterImpl.kt 소스 전역에 document.pages.first/firstOrNull 형태가 잔존한다 — 첫" +
                " 페이지 고정 산출이 되돌아왔다(빈 문서 fail-fast 는 document.pages.isNotEmpty() 이므로" +
                " 이 family 에 걸리지 않는다) — 실제 매치=$matches"
        )
            .that(matches)
            .isEmpty()
    }

    /**
     * XP-3⑴ — `PdfExporterImpl.kt` 전역에서 `renderDocument(document = stack.document` 결선을
     * 찾고, legacy 재-layout warm-up wrapper 문자열이 부재함을 확인한다 (KDoc 산문 포함 —
     * 재-layout warm-up 잔여 호출이 되돌아오면 즉시 걸린다).
     *
     * # zero-residue family ⓐ 자기지시 회피
     *
     * 검사 대상 심볼을 이 파일에 리터럴로 그대로 적으면 (repo 전역 잔여 0 을 요구하는)
     * family ⓐ 스윕 자신이 이 검사 코드를 오탐 히트로 잡는다 — 검사기가 자기 존재로 스스로의
     * 판정 우주를 오염시키는 자기지시 문제다. [LEGACY_WRAPPER_SYMBOL] 은 그 심볼을 문자열
     * 조각으로 나눠 이어 붙여 구성한다 — 이 파일의 원시 텍스트에는 그 심볼이 연속 토큰으로
     * 등장하지 않으면서, 런타임에는 정확히 그 심볼을 잡는 검사가 된다 (선례
     * `EditorLoadWiringSourceGateTest.LEGACY_WRAPPER_SYMBOL` — 동일 기법). 본 단언의 현재
     * 지위는 그 wrapper 가 이미 삭제된 legacy 심볼이므로, export 경로에서 그 재도입(호출 또는
     * 산문 언급)이 되돌아오는 것만 잡는 회귀 가드다 — legacy wrapper 부재 자체의 처분은
     * `LayoutEngine.kt`/`LayoutEngineImpl.kt` 쪽이 소유한다.
     */
    @Test
    fun renderDocumentIsWiredToStackDocumentAndLegacyRecalculationWrapperIsAbsent() {
        assertWithMessage(
            "PdfExporterImpl.kt 소스에서 renderDocument(document = stack.document 결선을 찾지" +
                " 못했다 — 렌더 대상이 stack.document(laid-out 산출)가 아니게 됐다"
        )
            .that(pdfExporterImplSource)
            .containsMatch("""renderDocument\s*\(\s*document\s*=\s*stack\.document""")

        assertWithMessage(
            "PdfExporterImpl.kt 소스에 legacy 재계산 wrapper($LEGACY_WRAPPER_SYMBOL) 문자열이" +
                " 잔존한다 — 재-layout warm-up 을 스택 밖에서 재호출하는 잉여 코드가 되돌아왔다" +
                " (create() 내부가 이미 수행한다)"
        )
            .that(pdfExporterImplSource)
            .doesNotContain(LEGACY_WRAPPER_SYMBOL)
    }

    /**
     * XP-3⑵ — 두 팩토리(`PdfRenderingStackFactory`·`ThumbnailRenderingStackFactory`) 의
     * `create()` 안에서 `layoutDocument(` 호출이 `PositionCalculatorImpl(` 결선보다 **선행**하고,
     * 그 결과가 laid-out 심볼(`laidOutDocument`)로 `PositionCalculatorImpl` 의 `document` 인자에
     * 전달됨을 pin 한다 (C10 — PositionCalculator hold 문서 = 렌더 대상 동일 인스턴스).
     */
    @Test
    fun bothFactoriesAssembleLayoutDocumentBeforePositionCalculatorWithLaidOutSymbol() {
        for ((label, source) in listOf(
            "PdfRenderingStackFactory" to pdfRenderingStackFactorySource,
            "ThumbnailRenderingStackFactory" to thumbnailRenderingStackFactorySource,
        )) {
            val layoutDocumentIdx = source.indexOf("layoutDocument(")
            val positionCalculatorIdx = source.indexOf("PositionCalculatorImpl(")

            assertWithMessage("$label 소스에서 layoutDocument( 호출을 찾지 못했다")
                .that(layoutDocumentIdx).isAtLeast(0)
            assertWithMessage("$label 소스에서 PositionCalculatorImpl( 조립을 찾지 못했다")
                .that(positionCalculatorIdx).isAtLeast(0)
            assertWithMessage(
                "$label 의 layoutDocument( 호출이 PositionCalculatorImpl( 조립보다 선행하지" +
                    " 않는다 — C10(PositionCalculator hold 분열)이 재발한다"
            )
                .that(layoutDocumentIdx).isLessThan(positionCalculatorIdx)

            assertWithMessage(
                "$label 의 PositionCalculatorImpl( 조립이 laid-out 심볼(laidOutDocument) 을" +
                    " document 인자로 받지 않는다"
            )
                .that(source)
                .containsMatch("""PositionCalculatorImpl\(\s*\n\s*document\s*=\s*laidOutDocument""")
        }
    }

    private companion object {
        // 심볼을 문자 조각으로 분리 조립 — 이 파일 원시 텍스트에 연속 토큰으로 남지 않게 하기
        // 위함이다 (클래스 KDoc "zero-residue family ⓐ 자기지시 회피" 참조).
        private val LEGACY_WRAPPER_SYMBOL: String = listOf("calculate", "Layout").joinToString(separator = "")

        private const val PDF_EXPORTER_IMPL_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/export/PdfExporterImpl.kt"
        private const val PDF_RENDERING_STACK_FACTORY_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/export/PdfRenderingStackFactory.kt"
        private const val THUMBNAIL_RENDERING_STACK_FACTORY_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/library/thumbnail/ThumbnailRenderingStackFactory.kt"
    }
}
