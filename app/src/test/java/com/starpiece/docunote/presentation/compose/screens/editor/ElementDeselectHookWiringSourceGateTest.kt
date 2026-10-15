package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `ElementControllerSet` 생성 결선 **소스 드리프트** 게이트 — element 선택 해제 시 크로스
 * type 상대편 controller 를 실제로 해제하는 hook(`onDeselectShape` / `onDeselectImage`)이
 * 편집 세션 조립(`rememberEditorSessionParts`, `EditorSessionParts.kt`) 안에서 여전히 VM 메서드에 결선돼 있는지를 자동
 * 증거로 닫는다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `ElementControllerSet` 은 hook 이 결선되지 않으면 기본값(`{ controller.deselect() }` 형태의
 * 대상 controller 자기 자신 호출)으로 조용히 되돌아간다 — 컴파일은 그대로 성공하고
 * `ElementControllerSetTest` 는 **테스트가 주입한** hook 만 재므로, 프로덕션 결선이 기본값으로
 * 회귀해도 그 가드는 GREEN 이다. 실 편집 화면 기동은 device instrumented 영역이라
 * DevContainer 에서 실행할 수 없으므로, 그 공백을 소스 텍스트의 구조적 정규식으로 메운다(선례
 * `EditorComposingFinalizeWiringSourceGateTest` — 같은 파일을 같은 방식으로 스캔한다).
 *
 * # 오라클 성격
 *
 * "결선이 VM 메서드를 인자로 넘기는가" 만 재고 값·동작은 재지 않는다(그건
 * `ElementControllerSetTest` 소관). denylist 가 아니라 **구조적 형태 매칭**이므로, 결선을
 * 리터럴·상수·별도 사본으로 바꾸는 변경은 표현을 어떻게 고르든 매칭 실패로 드러난다. 파일 전역
 * 스캔은 주석 처리되거나 죽은 분기 안으로 옮겨진 호출부까지 통과시키므로, 호출 위치를
 * `ElementControllerSet(` 생성 블록(닫는 괄호 들여쓰기 8칸) 안으로 좁혀 앵커한다.
 */
class ElementDeselectHookWiringSourceGateTest {

    private val sessionPartsSource: String by lazy { File(SESSION_PARTS_SOURCE_PATH).readText() }

    private val constructionBlock: String? by lazy {
        Regex("""ElementControllerSet\(([\s\S]{0,800}?)\n {8}\)""")
            .find(sessionPartsSource)
            ?.groupValues?.get(1)
    }

    /** `ElementControllerSet(` 생성 블록 자체가 편집 세션 조립 본문에 실존한다. */
    @Test
    fun elementControllerSetConstructionBlockExists() {
        assertWithMessage(
            "EditorSessionParts 소스에서 ElementControllerSet( 생성 블록을 찾지 못했다 — 결선이" +
                " 제거됐거나 형태(닫는 괄호 들여쓰기 8칸)가 이탈했다"
        ).that(constructionBlock).isNotNull()
    }

    /** `onDeselectShape` hook 이 shapeViewModel.deselectShape() 에 결선돼 있다(crop 커밋 선행 경로). */
    @Test
    fun onDeselectShapeHookIsWiredToTheShapeViewModelMethod() {
        assertWithMessage(
            "EditorSessionParts 소스의 ElementControllerSet 생성 블록에서 onDeselectShape 가" +
                " shapeViewModel.deselectShape() 에 결선돼 있지 않다 — cross-type deselect 가" +
                " 기본값(대상 controller 자기 자신 호출)으로 되돌아가면 VM 경유 정리(crop 커밋 등)가" +
                " 우회된다 — 실제 블록=$constructionBlock"
        )
            .that(constructionBlock)
            .containsMatch("""onDeselectShape\s*=\s*\{\s*shapeViewModel\.deselectShape\(\)\s*\}""")
    }

    /** `onDeselectImage` hook 이 imageViewModel.deselectImage() 에 결선돼 있다(crop 커밋 선행 경로). */
    @Test
    fun onDeselectImageHookIsWiredToTheImageViewModelMethod() {
        assertWithMessage(
            "EditorSessionParts 소스의 ElementControllerSet 생성 블록에서 onDeselectImage 가" +
                " imageViewModel.deselectImage() 에 결선돼 있지 않다 — cross-type deselect 가" +
                " 기본값(대상 controller 자기 자신 호출)으로 되돌아가면 VM 경유 정리(crop 커밋 등)가" +
                " 우회된다 — 실제 블록=$constructionBlock"
        )
            .that(constructionBlock)
            .containsMatch("""onDeselectImage\s*=\s*\{\s*imageViewModel\.deselectImage\(\)\s*\}""")
    }

    private companion object {
        private const val SESSION_PARTS_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorSessionParts.kt"
    }
}
