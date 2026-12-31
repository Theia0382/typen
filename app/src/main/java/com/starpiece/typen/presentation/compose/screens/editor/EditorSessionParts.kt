package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.application.formula.FormulaPanelViewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import androidx.compose.runtime.rememberCoroutineScope
import com.starpiece.typen.application.viewmodel.element.ElementClipMarker
import com.starpiece.typen.application.viewmodel.element.ElementClipboard
import com.starpiece.typen.application.viewmodel.element.ElementClipboardController
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.ui.notice.UserNotifier
import kotlinx.coroutines.Dispatchers
import org.koin.compose.koinInject
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * 편집 화면 한 세션의 보조 ViewModel 과 element 제어 조립.
 *
 * @property handwritingViewModel 손글씨 입력 · 지우개.
 * @property shapeViewModel 도형 그리기 · 선택 · 스타일.
 * @property imageViewModel 이미지 삽입 · 배치 · 선택 · crop.
 * @property formulaPanelViewModel 수식 편집 패널 상태 보유자(ADR-0289).
 * @property elementControllers 도형 · 이미지 조작 입력의 단일 진입점.
 * @property lassoController 올가미 묶음 선택 · 이동 · 삭제 · 메뉴 신호 · 진행 중 경로.
 * @property clipboardController element 복사 · 잘라내기 · 붙여넣기.
 */
@Immutable
internal class EditorSessionParts(
    val handwritingViewModel: HandwritingViewModel,
    val shapeViewModel: ShapeViewModel,
    val imageViewModel: ImageViewModel,
    val formulaPanelViewModel: FormulaPanelViewModel,
    val elementControllers: ElementControllerSet,
    val lassoController: LassoSelectionController,
    val clipboardController: ElementClipboardController,
)

/**
 * 편집 세션 조립 — 보조 ViewModel 4종을 손글씨 · 도형 · 이미지 · 수식 편집 패널 순으로 만들고 element 제어를 조립한다. VM 수명(EditorScope ·
 * koinViewModel)은 바꾸지 않는다.
 *
 * # ViewModel 주입
 *
 * 세 ViewModel 은 `ViewModelModule` 의 factory 가 단일 진입점이다 — `koinViewModel + parametersOf(editorViewModel)`.
 * [EditorViewModel] 은 NavBackStackEntry 의 ViewModelStore 로 산출된 같은
 * 인스턴스가 내려오므로 세 ViewModel 의 dispatch 결선(손글씨 획 확정 · 도형 · 이미지의 `EditorCommand.AddOverlay`)이 같은 편집
 * 세션에 닿는다. 편집 스코프는 편집 콘텐츠 composition 수명이다(foundation Spec §3 FND-INV3). configuration change(Activity
 * 재생성)에는 NavBackStackEntry 의 ViewModelStore 가 유지돼 같은 인스턴스를 다시 받고, process death 뒤에는 새로 만든다.
 *
 * # element 제어 조립
 *
 * 두 ViewModel 의 조작 controller + 도메인 `hitTestOverlay` 콜백 + VM 고유 select/deselect hook 을 묶어 콘텐츠 캔버스 →
 * 입력 계층의 hit-first element 조작 경로에 내린다.
 * - hit 콜백: [EditorDependencies.layoutEngine] 의 `hitTestOverlay` 를 현재 document(`editorViewModel.document.value` —
 *   콜백 안 fresh read)와 결합한다. EditorViewModel · Koin factory 를 거치지 않는다
 * - select/deselect: 도형 선택은 스타일 백업, 해제는 스타일 복원이라는 종류 고유 hook 을 [ShapeViewModel.selectShape] /
 *   [ShapeViewModel.deselectShape] 가 감싸므로 controller 의 raw select/deselect 가 아니라 VM 메서드를 콜백으로 넣는다(이미지는
 *   hook 이 없어 그대로 전달)
 * - 인스턴스 안정성: `remember` 키 = 두 ViewModel + layoutEngine + editorViewModel(모두 안정 인스턴스). document 는 콜백 안 fresh
 *   read 라 document 가 바뀌어도 다시 만들지 않는다 — 입력 계층의 `pointerInput` 키에 이 묶음이 들어가므로 gesture coroutine 의
 *   불필요한 재시작을 막는다
 *
 * # 올가미 · element 클립보드 조립
 *
 * - 올가미: 판정 콜백은 element hit 와 같이 [EditorDependencies.layoutEngine] 의 `hitTestLasso` 를 현재 document 와 결합하고, 획 판정
 *   점은 [EditorViewModel.bodies] 의 원본 상주 여부로 고른다(지우개와 같은 규칙). 벽은 그 페이지의 용지 사각형이다
 * - 클립보드: 복사한 묶음은 앱 수명 [ElementClipboard](Koin single)가 쥐고, 표지는 [elementClipMarker](시스템 클립보드 host),
 *   복사 실패 알림은 앱 [UserNotifier] 다. 원본을 꺼내는 작업은 IO 디스패처에서 돌고 수명은 이 composition 이다
 *
 * @param editorViewModel 편집 세션 ViewModel.
 * @param dependencies 편집 화면 의존 묶음(element hit · 올가미 판정의 레이아웃 엔진).
 * @param elementClipMarker element 묶음 복사의 시스템 클립보드 표지.
 */
@Composable
internal fun rememberEditorSessionParts(
    editorViewModel: EditorViewModel,
    dependencies: EditorDependencies,
    elementClipMarker: ElementClipMarker,
): EditorSessionParts {
    val handwritingViewModel: HandwritingViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel) }
    )
    val shapeViewModel: ShapeViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel) }
    )
    val imageViewModel: ImageViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel) }
    )
    val formulaPanelViewModel: FormulaPanelViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel) }
    )
    val elementControllers = remember(
        shapeViewModel,
        imageViewModel,
        dependencies.layoutEngine,
        editorViewModel
    ) {
        ElementControllerSet(
            shapeController = shapeViewModel.transformController,
            imageController = imageViewModel.transformController,
            hitTestOverlay = { pageId, point, isCandidate ->
                dependencies.layoutEngine.hitTestOverlay(
                    editorViewModel.document.value,
                    pageId,
                    point,
                    isCandidate
                )
            },
            onSelectShape = { shapeViewModel.selectShape(it) },
            onSelectImage = { imageViewModel.selectImage(it) },
            onDeselectShape = { shapeViewModel.deselectShape() },
            onDeselectImage = { imageViewModel.deselectImage() }
        )
    }
    val pageRect: (PageId) -> RectEMU? = remember(editorViewModel) {
        { pageId -> editorViewModel.document.value.findPage(pageId)?.pageSettings?.pageSize?.toRectEMU() }
    }
    val sessionScope = rememberCoroutineScope()
    val lassoController = remember(elementControllers, dependencies.layoutEngine, editorViewModel) {
        LassoSelectionController(
            editorViewModel = editorViewModel,
            elementControllers = elementControllers,
            hitTestLasso = { pageId, lasso, isCandidate ->
                dependencies.layoutEngine.hitTestLasso(
                    editorViewModel.document.value,
                    pageId,
                    lasso,
                    isCandidate,
                    { stroke -> stroke.pointSource(editorViewModel.bodies) }
                )
            },
            pageRect = pageRect,
            placement = dependencies.elementPagePlacement,
            scope = sessionScope
        )
    }
    val elementClipboard: ElementClipboard = koinInject()
    val userNotifier: UserNotifier = koinInject()
    val clipboardController = remember(editorViewModel, elementClipboard, elementClipMarker, userNotifier, dependencies.elementPagePlacement) {
        ElementClipboardController(
            editorViewModel = editorViewModel,
            clipboard = elementClipboard,
            marker = elementClipMarker,
            notifier = userNotifier,
            pageRect = pageRect,
            placement = dependencies.elementPagePlacement,
            scope = sessionScope,
            workDispatcher = Dispatchers.IO
        )
    }
    return remember(
        handwritingViewModel,
        shapeViewModel,
        imageViewModel,
        formulaPanelViewModel,
        elementControllers,
        lassoController,
        clipboardController
    ) {
        EditorSessionParts(
            handwritingViewModel,
            shapeViewModel,
            imageViewModel,
            formulaPanelViewModel,
            elementControllers,
            lassoController,
            clipboardController
        )
    }
}
