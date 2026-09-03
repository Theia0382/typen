package com.starpiece.docunote.di

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `EditorEngine.rebindLayoutEngine` 결선의 소스 드리프트 게이트 (T-12e) — 값 오라클이 재지
 * 못하는 **구조** 세 가지를 소스 텍스트로 pin 한다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * [com.starpiece.docunote.domain.editor.EditorEngineImplRebindLayoutEngineGuardTest] 는
 * `rebindLayoutEngine` 이 협력자 참조를 실제로 바꾸는가(값)를 검증하지만, 다음 세 구조는 값
 * 오라클로 재현할 수 없다 — 매 컴파일마다 조용히 되돌아갈 수 있는 형태 규율이다.
 *
 * - **⑵**(Stage 20 이 이 파일에 추가) — `EditorViewModel.adoptRelayout` 안에서
 *   `rebindLayoutEngine` 호출이 `setDocument` 보다 앞선 소스 인덱스에 있는가.
 * - **⑶** — `EditorEngineImpl` 이 `LayoutEngine`(구현체 `LayoutEngineImpl` 포함) 타입
 *   프로퍼티를 정확히 1개만 갖는가(제2 가변 필드·지역 캡처로의 우회 봉쇄). 메서드 파라미터
 *   위치의 `: LayoutEngine` 은 계수에서 제외한다 — `rebindLayoutEngine(layoutEngine:
 *   LayoutEngine)` 자신의 파라미터가 그 자리에 있기 때문에, 파라미터까지 세면 이 게이트가 이
 *   Stage 자신의 커밋에서 항상 RED 가 된다. **임계값을 1 에서 2 로 완화해 통과시키는 수선은
 *   금지** — 그 순간 "제2 필드 금지" 술어 자체가 사라진다. 애노테이션 선행·구체 타입은
 *   [PROPERTY_DECLARATION_PATTERN] 이, 타입 생략 대입은 [TYPE_OMITTED_ASSIGNMENT_PATTERN] 이
 *   별도로 잡는다.
 * - **⑷** — `EditorEngine.rebindLayoutEngine` 이 default body 없는 abstract 시그니처인가.
 *   default no-op 는 이번에 고치는 결함(구세대 참조 잔존)과 같은 술어라 default 로 되돌아가면
 *   그 자체가 회귀다(ADR-0061 의 default 정책과 같은 근거).
 */
class EditorEngineRebindWiringSourceGateTest {

    private val editorEngineSource: String by lazy { File(EDITOR_ENGINE_SOURCE_PATH).readText() }
    private val editorEngineImplSource: String by lazy { File(EDITOR_ENGINE_IMPL_SOURCE_PATH).readText() }
    private val editorViewModelSource: String by lazy { File(EDITOR_VIEW_MODEL_SOURCE_PATH).readText() }

    /**
     * T-12e ⑵ — `EditorViewModel.adoptRelayout` 본문 안에서 `editorEngine.rebindLayoutEngine(...)`
     * 호출이 `setDocument(...)` 호출보다 앞선 소스 인덱스에 있는가.
     *
     * 값 오라클([EditorViewModelTest] 의 T-12d, `verifyOrder`)이 이미 순서를 재지만, 그 오라클은
     * 몸체 안 두 호출문의 **텍스트 상 선후**가 아니라 mockk 가 관측한 **호출 발생 순서**를 잰다 —
     * 몸체 안에서 두 줄의 위치를 서로 바꾸면서 각 줄 위에 조건부 재배치(둘 다 여전히 호출되지만
     * 순서가 값으로는 우연히 유지되는 형태)를 넣어도 T-12d 는 잡지 못하는 반면, 이 게이트는 소스
     * 텍스트의 실제 배치 규율을 pin 한다.
     */
    @Test
    fun adoptRelayoutCallsRebindLayoutEngineBeforeSetDocument() {
        val bodyMatch = ADOPT_RELAYOUT_BODY_PATTERN.find(editorViewModelSource)
        assertWithMessage(
            "EditorViewModel.kt 에서 fun adoptRelayout(document: Document, layoutEngine:" +
                " LayoutEngine) 본문을 찾지 못했다"
        ).that(bodyMatch).isNotNull()

        val body = bodyMatch!!.groupValues[1]
        // 함수명까지만 재면 본문이 editorEngine.rebindLayoutEngine(someOtherEngine) 로 바뀌어도
        // 통과한다 — 인자(layoutEngine)까지 문자 그대로 pin 한다.
        val rebindIndex = body.indexOf("editorEngine.rebindLayoutEngine(layoutEngine)")
        val setDocumentIndex = body.indexOf("setDocument(")

        assertWithMessage(
            "EditorViewModel.kt 의 adoptRelayout 본문에서 editorEngine.rebindLayoutEngine(layoutEngine)" +
                " 호출을 찾지 못했다 — 실제 본문=$body"
        ).that(rebindIndex).isAtLeast(0)
        assertWithMessage(
            "EditorViewModel.kt 의 adoptRelayout 본문에서 setDocument(...) 호출을 찾지 못했다 —" +
                " 실제 본문=$body"
        ).that(setDocumentIndex).isAtLeast(0)
        assertWithMessage(
            "EditorViewModel.kt 의 adoptRelayout 본문에서 rebindLayoutEngine 호출이" +
                " setDocument 호출보다 뒤에 있다 — 재바인딩이 늦어지면 setDocument 가 촉발하는" +
                " combine 재개 구간에서 구세대 편집 엔진이 신세대 각인 문서를 볼 수 있다" +
                " (rebindIndex=$rebindIndex, setDocumentIndex=$setDocumentIndex)"
        ).that(rebindIndex).isLessThan(setDocumentIndex)
    }

    /**
     * T-12e ⑶ — `EditorEngineImpl` 에 `LayoutEngine` 타입(구현체 `LayoutEngineImpl` 포함)
     * 프로퍼티 선언이 정확히 1건.
     *
     * 술어는 "선언" 이 아니라 "프로퍼티 선언" 으로 좁힌다 — `private var layoutEngine:
     * LayoutEngine` 1건이 [PROPERTY_DECLARATION_PATTERN] 매치의 전부여야 한다. 애노테이션
     * 선행(`@Volatile private var …`)과 구체 타입(`: LayoutEngineImpl`)으로의 우회도 이 패턴이
     * 함께 잡는다 — 타입을 아예 생략하고 기존 필드를 대입하는 형태는 이 패턴의 영역 밖이며
     * [editorEngineImplHasNoTypeOmittedLayoutEngineAssignment] 가 별도로 잠근다.
     */
    @Test
    fun editorEngineImplHasExactlyOneLayoutEngineTypedProperty() {
        val propertyMatches = PROPERTY_DECLARATION_PATTERN.findAll(editorEngineImplSource).map { it.value.trim() }.toList()

        assertWithMessage(
            "EditorEngineImpl.kt 에 LayoutEngine 타입 프로퍼티 선언이 정확히 1건이어야 한다" +
                " (private var layoutEngine: LayoutEngine) — 실제 매치=$propertyMatches. 2건 이상이면" +
                " 제2 가변 필드가 생긴 것이고, 0건이면 layoutEngine 이 private var 로 가변화되지" +
                " 않은 것이다"
        ).that(propertyMatches).hasSize(1)

        assertWithMessage(
            "EditorEngineImpl.kt 의 LayoutEngine 프로퍼티는 private var layoutEngine 정확히" +
                " 그 형태여야 한다 — 실제 매치=$propertyMatches"
        ).that(propertyMatches.single()).matches("""private\s+var\s+layoutEngine\s*:\s*LayoutEngine""")
    }

    /**
     * T-12e ⑶′ — `EditorEngineImpl` 클래스 본문에 `layoutEngine` 을 타입 생략으로 대입하는
     * var/val 선언이 없다.
     *
     * [PROPERTY_DECLARATION_PATTERN] 은 `: LayoutEngine` 명시 타입 선언만 잰다 —
     * `private var shadowEngine = layoutEngine` 처럼 타입 표기를 생략하고 기존 필드를 그대로
     * 옮겨 담는 제2 가변 필드는 그 패턴을 우회한다. 이 술어가 그 우회를 별도로 잠근다.
     */
    @Test
    fun editorEngineImplHasNoTypeOmittedLayoutEngineAssignment() {
        val assignmentMatches = TYPE_OMITTED_ASSIGNMENT_PATTERN.findAll(editorEngineImplSource).map { it.value.trim() }.toList()

        assertWithMessage(
            "EditorEngineImpl.kt 에 layoutEngine 을 타입 생략으로 대입하는 var/val 선언이 있다 —" +
                " 실제 매치=$assignmentMatches. private var layoutEngine: LayoutEngine 명시 타입" +
                " 프로퍼티(생성자 파라미터)만 통과해야 한다"
        ).that(assignmentMatches).isEmpty()
    }

    /**
     * T-12e ⑷ — `EditorEngine.rebindLayoutEngine` 시그니처 뒤에 `{` 나 `=` 가 오지 않는다
     * (default body 없는 abstract 멤버).
     */
    @Test
    fun rebindLayoutEngineIsAbstractWithNoDefaultBody() {
        val match = ABSTRACT_SIGNATURE_PATTERN.find(editorEngineSource)
        assertWithMessage(
            "EditorEngine.kt 에서 fun rebindLayoutEngine(layoutEngine: LayoutEngine) 시그니처를" +
                " 찾지 못했다"
        ).that(match).isNotNull()

        val trailer = editorEngineSource.substring(match!!.range.last + 1).trimStart().take(1)
        assertWithMessage(
            "EditorEngine.kt 의 rebindLayoutEngine 시그니처 뒤에 '$trailer' 가 이어진다 — default" +
                " body({) 나 expression body(=) 가 붙으면 무동작 fallback 이 생겨 구세대 참조" +
                " 잔존과 같은 결함이 default 로 되돌아온다"
        ).that(trailer).isNotEqualTo("{")
        assertWithMessage("EditorEngine.kt 의 rebindLayoutEngine 시그니처 뒤에 expression body(=) 가 없어야 한다")
            .that(trailer).isNotEqualTo("=")
    }

    private companion object {
        private const val EDITOR_ENGINE_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt"
        private const val EDITOR_ENGINE_IMPL_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt"
        private const val EDITOR_VIEW_MODEL_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt"

        // adoptRelayout 은 파라미터 목록에 중첩 괄호가 없으므로 첫 ")" 까지가 시그니처, 몸체는
        // 중첩 "{" 가 없으므로 첫 "}" 까지가 전부다.
        private val ADOPT_RELAYOUT_BODY_PATTERN =
            Regex("""fun\s+adoptRelayout\([^)]*\)\s*\{([^}]*)\}""")

        // 프로퍼티 선언만 매치 — 메서드 파라미터 위치의 ": LayoutEngine" 은 줄 시작(들여쓰기 뒤)
        // val/var 가 아니므로 매치되지 않는다. 애노테이션(@Volatile 등) 선행은 선택 반복 그룹으로
        // 흡수하고, 가시성 수식어(private/internal/protected)와 lateinit 도 선택 그룹으로
        // 흡수한다 — private 만 요구하면 다른 가시성·lateinit·애노테이션 선행 형태의 제2 가변
        // 필드가 계수에서 새어 나간다. 타입은 LayoutEngine 과 구현체 LayoutEngineImpl 을 함께
        // 잰다 — LayoutEngine\b 단독이면 \b 가 "Engine" 과 "Impl" 사이에서 성립하지 않아
        // LayoutEngineImpl 타입 필드가 계수를 통째로 우회한다.
        private val PROPERTY_DECLARATION_PATTERN =
            Regex(
                """(?m)^\s*(?:@\w+(?:\([^)]*\))?\s+)*(?:private\s+|internal\s+|protected\s+)?""" +
                    """(?:lateinit\s+)?va[lr]\s+\w+\s*:\s*LayoutEngine(?:Impl)?\b"""
            )

        // T-12e ⑶′ — 타입 표기 없이 "= layoutEngine" 으로 초기화되는 var/val 선언을 잰다.
        // PROPERTY_DECLARATION_PATTERN 은 ": LayoutEngine" 명시 타입만 요구하므로, 타입을 생략한
        // 채 기존 layoutEngine 필드를 그대로 대입하는 제2 가변 필드는 그 패턴을 우회한다.
        // "layoutEngine" 뒤에 (개행 포함 공백 다음) "." 이 오면 layoutEngine.method(...) 형태의
        // 지역 val(체이닝 호출) 이므로 부정 lookahead 로 제외한다 — 그 형태는 본문 전역에 다수
        // 존재하는 정상 사용이라, 제외하지 않으면 이 게이트가 항상 거짓 RED 다.
        private val TYPE_OMITTED_ASSIGNMENT_PATTERN =
            Regex(
                """(?m)^\s*(?:@\w+(?:\([^)]*\))?\s+)*(?:private\s+|internal\s+|protected\s+)?""" +
                    """(?:lateinit\s+)?va[lr]\s+\w+\s*=\s*layoutEngine\b(?!\s*\.)"""
            )

        private val ABSTRACT_SIGNATURE_PATTERN =
            Regex("""fun\s+rebindLayoutEngine\(layoutEngine:\s*LayoutEngine\)""")
    }
}
