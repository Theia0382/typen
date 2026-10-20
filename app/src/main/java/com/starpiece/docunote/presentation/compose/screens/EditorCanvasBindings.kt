package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.runtime.Immutable
import com.starpiece.docunote.application.formula.FormulaPanelCloseReason
import com.starpiece.docunote.application.formula.FormulaPanelState
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.RevealRequest
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.ViewportHoldRequest
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.FormulaTarget
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.image.cache.ScreenOriginalBitmaps
import com.starpiece.docunote.presentation.rendering.FormulaRenderer
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.application.viewmodel.element.LassoSelectionController
import com.starpiece.docunote.application.viewmodel.element.LassoKind
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import com.starpiece.docunote.presentation.compose.screens.model.BundleMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.domain.layout.model.PointEMU

// 편집 캔버스([EditorCanvas])의 인자 묶음. 묶음은 equals 를 정의하지 않는다(참조 동일성) — 호출자(편집 화면 본문)가
//   `remember` 로 만들고, 키는 묶음이 담는 composition 값 전부다. 키가 빠지면 묶음 안 람다가 옛 값에 고착된다.
//   묶음은 편집 화면 패키지의 타입(세션 조립 · 의존 묶음)을 필드로 갖지 않는다 — 캔버스 → 화면 의존이 생기면 화면 → 캔버스
//   호출과 패키지 순환이 된다. 화면이 두 묶음에서 캔버스가 쓰는 것만 골라 여기 묶음을 만든다.

/**
 * 콘텐츠 캔버스가 쓰는 렌더 · 산출 협력자 — 편집 의존 묶음에서 캔버스가 쓰는 것만 고른다.
 *
 * @property renderingPipeline 콘텐츠 Canvas 의 문서 렌더.
 * @property layoutEngine 텍스트 기하 질의 역할 — caret · 선택 · 조합 구간 기하, 되돌림 기하 · 텍스트 앵커 해상, 이미지 배치의 페이지
 *   텍스트 배치 질의. 합성 엔진의 이 역할만 받는다(element hit 판정은 element 조작 묶음이 맡는다).
 * @property strokeRenderer 올가미 묶음 이동 미리보기의 획.
 * @property shapeRenderer 도형 미리보기 · 핸들 · 되돌림 강조 형상.
 * @property imageRenderer 이미지 핸들 · crop 미리보기 · 배치 고스트.
 * @property screenOriginalBitmaps 화면 원본 이미지 비트맵 — 보존 범위 갱신과 준비 신호.
 * @property viewportCalculatorFor 적용 축의 뷰포트 산출점.
 * @property inputCoordinateResolverFor 적용 축의 입력 좌표 해상자.
 */
@Immutable
internal class EditorCanvasCollaborators(
    val renderingPipeline: RenderingPipeline,
    val layoutEngine: TextGeometryQuery,
    val strokeRenderer: StrokeRenderer,
    val shapeRenderer: ShapeRenderer,
    val imageRenderer: ImageRenderer,
    val screenOriginalBitmaps: ScreenOriginalBitmaps,
    val viewportCalculatorFor: (PageFlowAxis) -> ViewportCalculator,
    val inputCoordinateResolverFor: (PageFlowAxis) -> InputCoordinateResolver,
)

/**
 * 편집 세션 협력자 — 입력 · 레이어 마운트의 필수 묶음. 하나라도 없으면 컴파일되지 않는다(필드가 세션 동안 바뀌지 않는다).
 *
 * @property editorViewModel 문서 값 · 명령 dispatch · 원본 조회.
 * @property handwritingViewModel 손글씨 입력 · 잉크 미리보기.
 * @property shapeViewModel 도형 그리기 · 선택 · 조작.
 * @property imageViewModel 이미지 선택 · 조작 · 배치.
 * @property elementControllers 도형 · 이미지 조작 입력의 단일 진입점.
 * @property lassoController 올가미 묶음 선택 · 이동 · 진행 중 경로.
 * @property collaborators 렌더 · 산출 협력자.
 */
@Immutable
internal class EditorCanvasSession(
    val editorViewModel: EditorViewModel,
    val handwritingViewModel: HandwritingViewModel,
    val shapeViewModel: ShapeViewModel,
    val imageViewModel: ImageViewModel,
    val elementControllers: ElementControllerSet,
    val lassoController: LassoSelectionController,
    val collaborators: EditorCanvasCollaborators,
)

/**
 * 펜 입력 설정.
 *
 * @property fingerAsPenEnabled 손가락 펜 켬.
 * @property penConfig 지금 고른 펜 설정 — 획 입력 · 잉크 미리보기.
 * @property eraserTipConfig 지우개 입력(스타일러스 지우개 끝 · 측면 버튼)의 설정.
 * @property lassoKinds 올가미 종류 필터 — 올가미를 다 그린 순간 읽는다.
 */
@Immutable
internal class CanvasPenState(
    val fingerAsPenEnabled: Boolean,
    val penConfig: PenConfig,
    val eraserTipConfig: PenConfig,
    val lassoKinds: Set<LassoKind>,
)

/**
 * 선택 element 컨텍스트 메뉴 결선 — 신호와 항목은 화면이 정하고(단일 수집), 캔버스는 기하 대조 · anchor · 표출만 맡는다.
 *
 * @property request 도형 · 이미지 메뉴 신호의 병합값(없으면 메뉴 없음).
 * @property actions 항목 목록.
 * @property isActionEnabled 항목 활성 판정.
 * @property onDelete 삭제.
 * @property onCrop 이미지 자르기 진입.
 * @property onReorder 겹침 순서 조정.
 * @property onDismiss 비-삭제 닫기.
 * @property onCut 잘라내기(element 클립보드).
 * @property onCopy 복사(element 클립보드).
 */
@Immutable
internal class ElementMenuBinding(
    val request: ContextMenuRequest?,
    val actions: List<SelectedElementMenuAction>,
    val isActionEnabled: (SelectedElementMenuAction) -> Boolean,
    val onDelete: () -> Unit,
    val onCrop: () -> Unit,
    val onReorder: (OverlayReorder) -> Unit,
    val onDismiss: () -> Unit,
    val onCut: () -> Unit,
    val onCopy: () -> Unit,
)

/**
 * 올가미 메뉴 결선 — 묶음 메뉴의 표시 신호 · 경계는 캔버스가 올가미 controller 에서 읽고, 실행과 붙여넣기 메뉴 상태는 화면이 정한다.
 *
 * @property onBundleAction 묶음 메뉴 항목 실행.
 * @property onBundleDismiss 묶음 메뉴 닫기(선택은 유지).
 * @property pasteMenuAt 올가미 붙여넣기 메뉴 위치(없으면 메뉴 없음).
 * @property onPaste 붙여넣기 메뉴의 "붙여넣기".
 * @property onPasteDismiss 붙여넣기 메뉴 닫기.
 * @property onLongPress 올가미 모드 손가락 길게 누르기 — 소유 페이지와 누른 점.
 */
@Immutable
internal class LassoMenuBinding(
    val onBundleAction: (BundleMenuAction) -> Unit,
    val onBundleDismiss: () -> Unit,
    val pasteMenuAt: PageAnchoredPoint?,
    val onPaste: () -> Unit,
    val onPasteDismiss: () -> Unit,
    val onLongPress: (PageId, PointEMU) -> Unit,
)

/**
 * 텍스트 컨텍스트 메뉴 결선.
 *
 * @property request 렌더 게이트를 지난 메뉴 신호(없으면 메뉴 없음).
 * @property actions 항목 목록.
 * @property isActionEnabled 항목 활성 판정.
 * @property onAction 항목 실행.
 * @property onDismiss 닫기.
 */
@Immutable
internal class TextMenuBinding(
    val request: TextContextMenuRequest?,
    val actions: List<TextContextMenuAction>,
    val isActionEnabled: (TextContextMenuAction) -> Boolean,
    val onAction: (TextContextMenuAction) -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * 수식 편집 패널 결선 — 상태와 카드 입력 · 닫기 콜백(ADR-0289).
 *
 * @property state 열린 패널의 표시 상태 — null 이면 패널 없음.
 * @property formulaRenderer 미리보기를 그리는 수식 렌더러(문서와 같은 렌더러).
 * @property onSourceChanged 소스 칸이 바뀌었다.
 * @property onDisplayChanged 인라인 / 블록 선택이 바뀌었다.
 * @property onClose 닫기 — 닫힌 까닭(앱 안 닫기 / 일시정지)을 싣는다.
 * @property onFocusClaimChanged 패널 창이 컴포지션에 있는 동안의 양보(claim) 신호.
 */
@Immutable
internal class FormulaPanelBinding(
    val state: FormulaPanelState?,
    val formulaRenderer: FormulaRenderer,
    val onSourceChanged: (String) -> Unit,
    val onDisplayChanged: (FormulaDisplay) -> Unit,
    val onClose: (FormulaPanelCloseReason) -> Unit,
    val onFocusClaimChanged: (Boolean) -> Unit,
)

/**
 * 입력 계층 상향 콜백 — 탭 · 페이지 밖 탭 · long-press 선택 dispatch 의 직전 · 직후 IME 동기 훅과 커서 · 선택이 바뀌기 직전 훅.
 *
 * @property onTapDispatched 탭이 커서를 옮긴 직후.
 * @property onTapOutsidePage 페이지 밖 탭.
 * @property onSelectionChanging 문서 조작(탭 · long-press · 다중 탭 · element 잡기 · tap · 컨텍스트 메뉴 · 획 시작)이 커서 · 텍스트
 *   선택을 바꾸기 직전.
 * @property onTextSelectionDispatching long-press 선택 dispatch 직전.
 * @property onTextSelectionDispatched long-press 선택 dispatch 직후.
 * @property onFormulaTapped 탭 지점 아래 글자가 수식 — 커서 배치 대신 그 수식의 자리를 싣는다(수식 편집 패널 재편집 — ADR-0290).
 */
@Immutable
internal class CanvasInputCallbacks(
    val onTapDispatched: () -> Unit,
    val onTapOutsidePage: () -> Unit,
    val onSelectionChanging: () -> Unit,
    val onTextSelectionDispatching: () -> Unit,
    val onTextSelectionDispatched: () -> Unit,
    val onFormulaTapped: (FormulaTarget) -> Unit,
)

/**
 * 뷰포트 요청 — 화면이 하향하는 단발 요청과 재열기 복원 앵커.
 *
 * @property pageJump 사이드바 · 키보드 페이지 이동 요청.
 * @property reveal Undo/Redo 되돌림 지점 노출 요청.
 * @property hold 페이지 명령 뒤 화면 유지 요청.
 * @property restoreAnchor 재열기 복원 앵커(없으면 첫 페이지 맞춤).
 */
@Immutable
internal class ViewportRequests(
    val pageJump: PageId?,
    val reveal: RevealRequest?,
    val hold: ViewportHoldRequest?,
    val restoreAnchor: ViewportAnchor?,
)

/**
 * 뷰포트 상향 콜백.
 *
 * @property onPageJumpHandled 점프 요청 소진.
 * @property onRevealHandled 되돌림 요청 소진.
 * @property onViewportHoldHandled 화면 유지 요청 소진.
 * @property onViewportAnchorProviderChanged 화면 유지 앵커 provider 등록 · 해제.
 * @property onCurrentPageChanged 화면 중앙 페이지가 바뀜.
 * @property onViewportAnchorCaptured 뷰포트 이탈 캡처 결과(null = 저장된 앵커 지움).
 * @property onDocumentColorSnapshotProviderChanged 스포이드 그림 provider 등록 · 해제.
 * @property imeShrinkPx 호스트가 소프트 키보드 표출로 추가 소비한 bottom px(측정 콜백 안에서만 읽는다).
 */
@Immutable
internal class ViewportCallbacks(
    val onPageJumpHandled: () -> Unit,
    val onRevealHandled: () -> Unit,
    val onViewportHoldHandled: () -> Unit,
    val onViewportAnchorProviderChanged: ((() -> ViewportHoldAnchor?)?) -> Unit,
    val onCurrentPageChanged: (PageId) -> Unit,
    val onViewportAnchorCaptured: (ViewportAnchor?) -> Unit,
    val onDocumentColorSnapshotProviderChanged: ((suspend () -> DocumentColorSnapshot?)?) -> Unit,
    val imeShrinkPx: () -> Int,
)
