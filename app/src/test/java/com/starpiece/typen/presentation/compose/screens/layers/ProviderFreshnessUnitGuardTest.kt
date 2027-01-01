package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.input.InputHitResolver
import com.starpiece.typen.presentation.compose.screens.input.testHitMetrics
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.sourcegate.kotlinCodeOnly
import io.mockk.every
import io.mockk.mockk
import java.io.File
import org.junit.Test

/**
 * `documentProvider` 최신성 단위 가드 — 입력 계층이 문서를 provider 로 받아 호출 시점에 평가하는지 순수 단위로 잰다.
 *
 * # 왜 별도 가드인가
 *
 * [com.starpiece.typen.presentation.compose.screens.editor.GrowthPageTapCursorGuardTest] 는
 * 실 `EditorScreenHost` 조립 위에서 "탭 → 커서 귀속" **사슬 전체**를 재므로, RED 가 나도 원인이
 * provider staleness 인지 hit-test 좌표·성장 실패인지 단독으로 가려내지 못한다(그 클래스 KDoc
 * "pinch 대신 세운 대체 가드" 절이 이 클래스를 짝 가드로 적는다). 본 클래스는 provider 최신성 계약축
 * (**"provider 는 호출 시점에 평가된다"**) 만 Robolectric 없이 순수 단위로 분리해 봉인한다.
 *
 * # 두 leg
 *
 * - **leg A (동작)** — 하나의 provider 인스턴스가 호출마다 다른 [Document] 를 돌려주도록 두고
 *   [InputHitResolver.resolveHit] 를 두 번 호출한다. 두 번째 호출 결과가 **두 번째 문서**에 귀속돼야 한다.
 *   resolver 스텁이 "인자로 받은 document" 로부터 답을 만들어내므로, 관측된 `pageId` 가 곧
 *   *hop 사슬이 leaf 인자 위치에 실제로 넘긴 문서*의 신원이다. 검출 범위는 **호출 간
 *   캐시(메모이즈) 회귀**로 한정된다 — `resolveHit` 호출 자체를 캐싱해 두 번째 호출이 첫 문서
 *   page 로 귀속되면 RED 가 된다. `resolveHit` 내부 단일 호출 안에서만 벌어지는 지역 고정
 *   은 leg A 로는 가려지지 않는다 — 그 판별은 leg B 소관이다.
 * - **leg B (구조)** — 구조적 오라클을 grep 이 아니라 **실행되는 테스트**로
 *   고정한다. 값형 파라미터 잔존 0 / 지역 · 멤버 대입 고정 잔존 0(문서화된 해석 기준 포착 형태만 예외) /
 *   `EditorCanvas` 결선의 backing source 가 Compose State 역참조([androidx.compose.runtime.rememberUpdatedState])
 *   라는 세 축이다.
 *   leg B 의 세 번째 축은 `DocumentGrowthPanGuardTest` 의 pre-fix RED 재현 절차가 되돌리는 바로 그 한 행을 겨눈다 — 실제로 그 행을
 *   `documentProvider = { document }` 로 되돌려 RED 를 실측했다(ADR-0024 회귀축).
 *
 * # 오라클 독립성
 *
 * 검증 대상(`resolveHit` / 소스 텍스트)을 기대값 산출에 재사용하지 않는다 — leg A 의 기대값은
 * 테스트가 만든 두 [PageId] 리터럴이고, leg B 는 구조적 정규식 family(denylist 아님)다.
 */
class ProviderFreshnessUnitGuardTest : BaseTest() {

    // ============================================================
    // leg A — 호출 시점 평가 (동작)
    // ============================================================

    @Test
    fun `resolveHit 은 매 호출마다 provider 를 다시 읽어 최신 document 를 leaf 로 넘긴다`() {
        val firstDocument = singlePageDocument()
        val secondDocument = singlePageDocument()
        assertWithMessage("전제 — 두 fixture 의 page id 가 같으면 이 오라클은 아무것도 구별하지 못한다")
            .that(firstDocument.pages.first().id)
            .isNotEqualTo(secondDocument.pages.first().id)

        // 호출마다 다른 문서를 돌려주는 provider 1 개 — "지역 고정" 회귀가 있으면 2 회차가 1 회차
        //   문서에 묶인다.
        var handedOut = 0
        val documentProvider: () -> Document = {
            handedOut++
            if (handedOut == 1) firstDocument else secondDocument
        }

        // resolver 스텁은 **인자로 받은 document** 를 기록하고 그로부터 답을 만든다 — 기록된
        //   문서의 신원이 곧 사슬이 leaf 인자 위치에 실제로 넘긴 문서다.
        val handedToLeaf = mutableListOf<PageId>()
        val resolver = mockk<InputCoordinateResolver>(relaxed = true)
        every {
            resolver.screenPixelToPageLocalEMU(any(), any(), any(), any(), any(), any(), any())
        } answers {
            val handed = firstArg<Document>()
            handedToLeaf += handed.pages.first().id
            PageLocalHit(handed.pages.first().id, PointEMU(Emu(0), Emu(0)))
        }

        val firstHit = resolveHitAt(documentProvider, resolver)
        val secondHit = resolveHitAt(documentProvider, resolver)

        assertWithMessage("전제 — provider 가 호출당 1 회 역참조되지 않았다 (역참조 수=$handedOut)")
            .that(handedOut).isEqualTo(2)
        assertWithMessage("전제 — resolveHit 이 page hit 경로를 타지 않았다 (스텁 전제 붕괴)")
            .that(listOf(firstHit, secondHit))
            .containsExactly(HitTarget.Text, HitTarget.Text)

        assertWithMessage(
            "provider 호출 시점 평가 회귀 — 사슬이 documentProvider 를 호출 시점에 재평가하지 않는다" +
                "(지역 고정·메모이즈 회귀). leaf 인자 위치에 넘어간 문서가 호출 간 갱신되지 않았다"
        )
            .that(handedToLeaf)
            .containsExactly(firstDocument.pages.first().id, secondDocument.pages.first().id)
            .inOrder()
    }

    // ============================================================
    // leg B — 구조 (구조적 오라클의 실행 가능 고정)
    // ============================================================

    @Test
    fun `입력 폴더에 값형 document 파라미터와 provider 지역 고정이 남아있지 않다`() {
        val inputFiles = File(INPUT_SOURCE_DIRECTORY).walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()
        assertWithMessage("입력 폴더의 .kt 파일 수 — 경로가 빗나가면 아래 잔존 단언이 아무것도 읽지 않고 통과한다")
            .that(inputFiles.size).isAtLeast(MIN_INPUT_FILES)
        val source = inputFiles.joinToString("\n") { it.readText() }

        // 값형 파라미터 family — 심볼명 비결속에 더해 nullable(`Document?`) · 기본값 동반
        //   (`= …`) · 어노테이션 선행 형태를 함께 포괄한다. 이 셋은 전부 동일한 stale 회귀인데
        //   형태만 다르므로, denylist 가 아니라 "선언 줄이 값형 Document 로 끝난다" 는 구조를
        //   겨눈다. `documentProvider: () -> Document` 는 `:` 직후가 `(` 라 검출되지 않는다.
        val valueFormParams = Regex(
            """^[ \t]*(?:@\w+(?:\([^)]*\))?[ \t]+)*\w+[ \t]*:[ \t]*Document\??[ \t]*(?:=[^\n]*?)?,?[ \t]*$""",
            RegexOption.MULTILINE
        ).findAll(source).map { it.value.trim() }.toList()
        assertWithMessage(
            "provider 승격 회귀 — 입력 폴더에 값형 `<symbol>: Document` 파라미터가 " +
                "되살아났다(심볼명은 결속하지 않는다 — `document` 가 아닌 다른 이름으로 되살아나도 " +
                "동일 회귀다). 값형이면 pointerInput handler coroutine 이 기동 시점 문서에 " +
                "고정된다 (잔존=$valueFormParams)"
        ).that(valueFormParams).isEmpty()

        // 문서를 들고 있는 프로퍼티 — 처리기 · 변환은 입력 코루틴 수명이라, 생성자 프로퍼티(`private val document: Document,`)로
        //   문서를 받으면 만든 시점에 고정된다. gesture 하나 · tap 사슬의 해석 기준 네 칸만 문서를 담는다.
        val storedDocuments = inputFiles.flatMap { file ->
            STORED_DOCUMENT.findAll(kotlinCodeOnly(file.readText())).map { "${file.name}:${it.groupValues[1]}" }.toList()
        }
        assertWithMessage("문서를 담는 프로퍼티는 텍스트 조작의 해석 기준뿐이다")
            .that(storedDocuments).containsExactlyElementsIn(INTERPRETATION_BASIS_PROPERTIES)

        // documentProvider() 를 지역 변수에 고정하는 형태 전부 — 직접 대입뿐 아니라 타입 표기
        //   동반(`val d: Document = …`) · wrapper 경유(`remember { … }` / `derivedStateOf { … }`)
        //   · 구조분해 선언(`val (a, b) = …`) · `documentProvider().pages` 류 파생·체이닝형이
        //   모두 동일한 지역 고정이다. denylist 가 아닌 구조적 정규식 family — "지역 선언의
        //   초기식이 documentProvider() 호출(그 파생 포함)이다" 는 형태 자체를 겨눈다.
        //   elvis 대체값(`val d = a ?: documentProvider()`)도 같은 지역 고정이라 초기식 앞에 `… ?:` 를 허용한다.
        //   합법형(`someLeaf(documentProvider())` 처럼 leaf 인자 위치 역참조, 명명 인자
        //   `document = documentProvider()`)은 초기식 시작 앵커 때문에 검출되지 않는다.
        val localPins = Regex(
            """va[lr]\s+(?:\([^)]*\)|\w+)(?:\s*:\s*[\w<>?., ]+)?\s*=\s*""" + PIN_INITIALIZER
        ).findAll(source).map { it.value }.toList()
            // 예외 — 끌기에 걸치지 않는 한 번의 텍스트 조작(tap · 해제 tap · long-press · 다중 tap)은 편집형 칸 확정 훅
            //   (`onSelectionChanging()`) 앞에서 화면에 그려진 문서를 한 번 잡아 해석 기준으로 쓴다(EditorInputLayer
            //   `@param documentProvider` KDoc 의 예외). 다중 tap 은 사슬 첫 tap 이 잡은 문서가, 손가락 펜 켬의 손가락이
            //   넘긴 tap · 해제 tap · long-press 는 잉크 경로 첫머리가 잡은 문서가 먼저다. 그 형태(`BASIS_CAPTURE` 바로 뒤
            //   훅 호출)만 뺀다. 네 조작이 한 함수(`interpretOnce`)를 거친다.
            .filterNot { BASIS_CAPTURE.matches(it) }
        // 멤버 대입으로 고정하는 형태 — 지역 변수 대신 객체 필드(`session.doc = documentProvider()`)에 문서를 넣어 두는 것도
        //   같은 동결이다. 명명 인자 `document = documentProvider()` 는 왼쪽에 점이 없어 검출되지 않는다.
        val memberPins = Regex("""\b\w+(?:\.\w+)+\s*=\s*""" + PIN_INITIALIZER)
            .findAll(source).map { it.value }.toList()
        assertWithMessage("잉크 경로 첫머리의 해석 기준 포착(`$INK_START_CAPTURE`)은 정확히 한 곳이다 (멤버 대입=$memberPins)")
            .that(memberPins.count { it == INK_START_CAPTURE }).isEqualTo(1)
        assertWithMessage(
            "잉크 경로 첫머리의 해석 기준 포착(`$INK_START_CAPTURE`)은 편집형 칸 확정 훅 바로 앞에 둔다"
        ).that(
            Regex(Regex.escape(INK_START_CAPTURE) + """\s*\n\s*(?://[^\n]*\n\s*)*onSelectionChanging\(\)""")
                .findAll(source).count()
        ).isEqualTo(1)
        val memberPinResidue = memberPins.filterNot { it == INK_START_CAPTURE }
        assertWithMessage(
            "provider 멤버 고정 회귀 — documentProvider() (또는 그 파생·체이닝 결과)를 객체 필드에 대입해 고정했다. 문서화된 예외는 " +
                "잉크 경로 첫머리 포착 하나뿐이다 (잔존=$memberPinResidue)"
        ).that(memberPinResidue).isEmpty()
        assertWithMessage("해석 기준 포착(`${BASIS_CAPTURE.pattern}`)은 한 곳이다")
            .that(BASIS_CAPTURE.findAll(source).count()).isEqualTo(1)
        assertWithMessage("해석 기준 포착(`${BASIS_CAPTURE.pattern}`)은 편집형 칸 확정 훅 바로 앞에 둔다")
            .that(
                Regex(BASIS_CAPTURE.pattern + """\s*\n\s*(?://[^\n]*\n\s*)*callbacks\.onSelectionChanging\(\)""").findAll(source).count()
            ).isEqualTo(1)
        assertWithMessage(
            "한 번의 텍스트 조작 넷이 이미 정해진 문서를 잇는다 — tap · 해제 tap · long-press 는 잉크 경로 첫머리가 잡은 문서, " +
                "다중 tap 은 사슬 첫 tap 이 잡은 문서"
        ).that(INTERPRET_ONCE_CALL.findAll(source).map { it.groupValues[1] }.toList())
            .containsExactly("tap.inkStartBasis", "tap.inkStartBasis", "tap.inkStartBasis", "tap.chainBasis")
        assertWithMessage(
            "provider 지역 고정 회귀 — documentProvider() (또는 그 파생·체이닝 결과)를 지역 변수로 고정했다. " +
                "지역 고정은 값형 파라미터와 동일한 stale 을 되살린다 — 역참조는 leaf 인자 " +
                "위치에서만 한다 (잔존=$localPins)"
        ).that(localPins).isEmpty()

        // 문서를 고정한 좌표 변환 — 해석 기준을 잡은 조작에서만 만든다. 다른 곳에서 부르면 문서 지역 고정과 같다.
        assertWithMessage("문서를 고정한 변환(`readingFrom(`)은 해석 기준 `basis` 로 한 곳(`mappingOn`)에서만 만든다")
            .that(READING_FROM_CALL.findAll(source).map { it.groupValues[1] }.toList()).containsExactly("basis")

        // positive — 승격 자체가 살아있는지(전건 삭제로 위 세 '잔존 0' 단언 — 값형 파라미터 · 멤버 고정 · 지역 고정 — 이
        //   vacuous GREEN 이 되는 것을 차단).
        val providerParams = Regex("""documentProvider: \(\) -> Document""").findAll(source).count()
        assertWithMessage(
            "provider 파라미터가 하나도 없다 — 위 세 '잔존 0' 단언이 vacuous GREEN 이 된다"
        ).that(providerParams).isAtLeast(1)
        val leafDerefs = Regex("""documentProvider\(\)""").findAll(source).count()
        assertWithMessage("leaf 역참조가 하나도 없다 — provider 가 실제로 소비되지 않는다")
            .that(leafDerefs).isAtLeast(1)
    }

    @Test
    fun `EditorCanvas 의 documentProvider 결선 backing source 가 Compose State 역참조다`() {
        val source = File(EDITOR_CANVAS_SOURCE_PATH).readText()

        // find (단수) 는 첫 결선 하나만 보고 나머지 결선이 회귀해도 놓친다 — findAll (전수) 로
        //   소스 내 모든 `documentProvider = { ... }` 결선을 판별한다.
        val wirings = Regex("""documentProvider\s*=\s*\{\s*(\w+)\s*\}""").findAll(source).toList()
        assertWithMessage(
            "EditorCanvas 에서 documentProvider 결선을 찾지 못했다 — 결선이 제거됐거나 형태가 이탈했다"
        ).that(wirings).isNotEmpty()

        wirings.forEachIndexed { index, wiring ->
            val backingSymbol = wiring.groupValues[1]
            assertWithMessage(
                "ADR-0024 회귀 — documentProvider 결선 #$index 의 backing source 가 Compose State " +
                    "역참조가 아니라 composable 파라미터 `$backingSymbol` 직접 캡처다. 이 형태는 " +
                    "provider 형이어도 pointerInput handler coroutine 이 기동 시점 값에 고정돼 값형 " +
                    "전달과 등가로 stale 이 된다(composable 파라미터 직접 캡처 금지형 — DocumentGrowthPanGuardTest 의 " +
                    "pre-fix RED 재현 절차가 되돌리는 바로 그 지점)"
            ).that(backingSymbol).isNotEqualTo("document")

            assertWithMessage(
                "documentProvider 결선 #$index 의 backing symbol `$backingSymbol` 이 " +
                    "rememberUpdatedState 로 선언돼 있지 않다 — Compose State 역참조여야 매 invoke " +
                    "시점 최신 스냅샷을 읽는다"
            ).that(source).containsMatch("""val\s+$backingSymbol\s+by\s+rememberUpdatedState\(""")
        }
    }

    // ============================================================
    // fixtures
    // ============================================================

    private fun resolveHitAt(
        documentProvider: () -> Document,
        resolver: InputCoordinateResolver
    ): HitTarget = InputHitResolver(
        mapping = testMapping(documentProvider, resolver, 160f),
        elementControllers = null,
        lasso = null,
        anchorsProvider = { null },
        metrics = testHitMetrics(
            elementHandleHitRadiusPx = 24f,
            elementRotationHandleOffsetPx = 40f
        )
    ).resolveHit(PointPx(Px(100f), Px(100f)))

    /** page id 가 매번 새로운 1-페이지 문서 — 두 fixture 의 신원 차이가 leg A 의 판별축이다. */
    private fun singlePageDocument(): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }

    private companion object {
        /**
         * 지역 · 멤버 고정의 초기식 — `documentProvider()` 호출(wrapper 경유 · 파생 · 체이닝 포함). 앞에 수신자
         * (`mapping.documentProvider()`)나 elvis 대체값(`a ?: `)이 붙은 형태를 포함한다.
         */
        const val PIN_INITIALIZER =
            """(?:[\w.]+\s*\?:\s*)?(?:\w+\s*\{\s*)?(?:\w+\s*\.\s*)*documentProvider\(\)(?:\s*\.\s*\w+(?:\([^)]*\))?)*"""

        /** 문서 타입의 프로퍼티 · 지역 변수 선언 — 정규화 이름으로 적은 타입도 잡는다. */
        val STORED_DOCUMENT = Regex("""\bva[lr]\s+(\w+)\s*:\s*(?:\w+\.)*Document\b""")

        /** 문서를 담아도 되는 칸 — gesture 의 해석 기준 둘과 tap 사슬이 잇는 해석 기준 둘. */
        val INTERPRETATION_BASIS_PROPERTIES =
            listOf("GestureSession.kt:chainBasis", "GestureSession.kt:inkStartBasis", "TapChain.kt:basis", "TapChain.kt:basis")

        /**
         * 한 번의 텍스트 조작이 편집형 칸 확정 훅 앞에서 해석 기준 문서를 잡는 형태 — 지역 고정 금지의 문서화된 예외. 이미
         * 정해진 문서(`prior`)가 있으면 그것을 쓴다.
         */
        val BASIS_CAPTURE = Regex("""val basis = prior \?: mapping\.documentProvider\(\)""")

        /** [BASIS_CAPTURE] 를 거치는 조작과 그 `prior` — 선언(`fun interpretOnce(prior: …)`)은 걸리지 않는다. */
        val INTERPRET_ONCE_CALL = Regex("""= interpretOnce\(([^)]*)\)""")

        /**
         * 잉크 경로 첫머리가 편집형 칸 확정 훅 앞에서 해석 기준 문서를 gesture 상태에 잡는 형태 — 멤버 고정 금지의 문서화된
         * 예외. 손가락 펜 켬의 손가락은 그리기 경로의 판정(tap · long-press)이 훅 뒤 프레임에 난다.
         */
        const val INK_START_CAPTURE = "session.tap.inkStartBasis = documentProvider()"

        /** `readingFrom` 의 호출과 그 인자 — 선언(`fun readingFrom(basis: Document)`)과 KDoc 링크는 걸리지 않는다. */
        val READING_FROM_CALL = Regex("""\.readingFrom\(([^)]*)""")

        /** 편집 화면 입력 코드의 폴더 — 여기에 생기는 파일은 모두 검사한다. */
        const val INPUT_SOURCE_DIRECTORY = "src/main/java/com/starpiece/typen/presentation/compose/screens/input"

        /** [INPUT_SOURCE_DIRECTORY] 의 파일 수 하한. */
        const val MIN_INPUT_FILES = 21

        const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt"
    }
}
