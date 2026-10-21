package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tracing.trace
import com.starpiece.docunote.domain.common.tracing.TraceSectionNames
import com.starpiece.docunote.application.autosave.AutoSaveController
import com.starpiece.docunote.application.autosave.AutoSaveDeps
import com.starpiece.docunote.application.residency.ReleasedBodyStore
import com.starpiece.docunote.application.residency.ResidencyController
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuController
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.canDeletePage
import com.starpiece.docunote.domain.document.exception.invariantIdOrNull
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.formulaRunAt
import com.starpiece.docunote.domain.document.isPageContentEmpty
import com.starpiece.docunote.domain.document.pageNumberOf
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.BodyPinning
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.FormulaTarget
import com.starpiece.docunote.domain.editor.INSERT_TEXT_EMPTY_REASON
import com.starpiece.docunote.domain.editor.LayoutBasis
import com.starpiece.docunote.domain.editor.MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionFormat
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.UndoGroupOwner
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.isMoveCursorCoordinateUnresolvable
import com.starpiece.docunote.domain.editor.precedingTextSelection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.starpiece.docunote.application.viewmodel.text.CaretPress

/**
 * LAYOUT 탭 표시·재-seed 판정용 파생값 — 사이드바 하이라이트 페이지의 소유 PermanentPage 의
 * 정체와 설정의 원자 쌍.
 *
 * ownerPageId 와 pageSettings 를 한 값으로 묶는 이유: 별도 StateFlow 2개로 나누면 독립
 * 방출 사이에 "신 owner + 구 settings" 짝이 1회 노출될 수 있고, 그 짝으로 여백 프리셋
 * 재-seed 가 발화하면 구 페이지 여백으로 오시드된다. 원자 쌍이 이를 구조 배제한다.
 *
 * @property ownerPageId 하이라이트 페이지의 소유 PermanentPage 의 id. 해상 실패(전이 창 — 하이라이트
 *   페이지가 삭제 등으로 사라진 뒤 화면의 다음 통지 전) 시 null — 소비자는 null 을 "판정 보류" 로
 *   다룬다.
 * @property pageSettings 소유 페이지의 설정. 해상 실패 시 [PageSettings.DEFAULT] 폴백.
 */
data class CurrentPageSettings(
 val ownerPageId: PageId?,
 val pageSettings: PageSettings
)

/**
 * 페이지 삭제 대상 — 화면이 "페이지 삭제" 버튼을 누른 시점에 스냅숏하는 원자 값.
 *
 * 확인 대화상자 게이팅([contentEmpty]) · 문면 번호([pageNumber]) · 실행 인자([pageId])가 같은
 * 스냅숏에서 나오므로, 대화상자가 지목하는 페이지와 지워지는 페이지가 갈리지 않는다.
 *
 * @property pageId 지울 페이지(사이드바 하이라이트 페이지).
 * @property pageNumber [pageId] 의 1-based 평탄 번호(EphemeralPage 포함 — 페이지 패널 순번과 같다).
 * @property contentEmpty 삭제 시 파괴될 콘텐츠(표시 텍스트 또는 overlays)가 없는가 — true 면 확인 없이 지운다.
 */
data class DeletePageTarget(
 val pageId: PageId,
 val pageNumber: Int,
 val contentEmpty: Boolean
)

/**
 * Editor 의 단일 ViewModel — [EditorCommand] dispatch 의 단일 진입점.
 *
 * # 책임 ([editor Spec](/Specs/editor/docunote-editor-spec) §11.2 정합)
 *
 * 본 ViewModel 은 Presentation Layer (Compose Canvas / Toolbar / IME) 와 [EditorEngine] 사이의
 * 중개자입니다. UI 입력 이벤트를 [EditorCommand] 로 변환하여 [dispatch] 한 뒤, 결과의
 * [EditorResult] 로부터 6 개 [StateFlow] 를 갱신하고, [EditorEngine] 의 UndoStack 가용 상태를
 * [canUndo] / [canRedo] 2 개 [StateFlow] 로 재-sampling 합니다. 이 8종과 별도로 [document] ·
 * [highlightedPageId] 에서 산출되는 파생 [StateFlow] 3종과 화면이 통지하는 입력 [highlightedPageId] 가
 * 있습니다 ([canDeleteCurrentPage] 는 [document] 단독 map, 아래 "12 StateFlow" 절). Compose Canvas 는
 * 본 [StateFlow] 를 `collectAsState()` 로 구독하여 Document / Cursor / Selection 변경 시 자동 recomposition 됩니다.
 *
 * # 단일 ViewModel
 *
 * 텍스트 편집 / 커서 / 단락 / 텍스트 입력 / 레이아웃 책임을 단일 [EditorCommand] dispatch 로 통합한다.
 * [dispatch] / [installDocument] / [setDocument] / [undo] / [redo] / [StateFlow] 로
 * 일원화한다. 외부 문서 install 진입점은 [installDocument] (멱등 가드) 이며
 * [setDocument] 는 그 위임 대상이다.
 *
 * # 12 [StateFlow]
 *
 * base 8종([document]~[canRedo]) 은 [EditorResult] 반영·UndoStack sampling 대상이다. 9~11 은
 * 읽기 전용 판정·표시값이고([canDeleteCurrentPage] 는 [document] 단독 map, 나머지 2종은
 * [document] / [highlightedPageId] 의 [combine]), 12 는 화면이 통지하는 입력이다.
 *
 * 1. [document] — 현재 [Document] (immutable copy 패턴 — 매 변경마다 새 인스턴스)
 * 2. [cursor] — 현재 [Cursor] (논리 위치 paragraphId / charOffset + 시각 축 affinity)
 * 3. [selection] — 현재 [Selection] (anchor / focus 2 cursor)
 * 4. [documentVersion] — Document 인스턴스 변경 카운터
 * 5. [lastOutcome] — 직전 dispatch 의 [ExecutionOutcome] (사용자 피드백 / 토스트 / 로깅)
 * 6. [pendingFormat] — collapsed-selection 서식 토글의 transient state ([TextFormatPatch])
 * 7. [canUndo] — Undo 가능 여부 ([EditorEngine] UndoStack 가용 상태 sampling, UI 버튼 source)
 * 8. [canRedo] — Redo 가능 여부 ([EditorEngine] RedoStack 가용 상태 sampling, UI 버튼 source)
 * 9. [canDeleteCurrentPage] — [document] 파생, 페이지 삭제 버튼 enabled
 * 10. [deletePageTarget] — [document] / [highlightedPageId] 파생, 삭제 대상 페이지의 정체 · 1-based
 *    평탄 번호 · 빈 페이지 여부(삭제 확인 대화상자 게이팅 · 문면 · 실행 인자의 단일 스냅숏, nullable)
 * 11. [currentPageSettings] — [document] / [highlightedPageId] 파생, 하이라이트 페이지의 소유
 *    PermanentPage 의 [CurrentPageSettings] (LAYOUT 탭 표시 · 조립 base · 여백 프리셋 재-seed 의 SSoT)
 * 12. [highlightedPageId] — 사이드바 하이라이트 페이지(화면이 [onHighlightedPageChanged] 로 통지),
 *    페이지 단위 명령의 대상 권위
 *
 * 위 12 종과 별도로 [selectedFragment] / [canSelectPageText] 는 [StateFlow] 가 아닌 읽기 전용
 * pull 질의다 — 값이 필요한 프레임에서만 즉시 재계산하며 상태를 갱신하지 않는다.
 *
 * # documentVersion 정책 (별도 [MutableStateFlow])
 *
 * [Document] 인스턴스가 변경되었을 때만 [documentVersion] 이 증가합니다
 * (cursor / selection 만 변경된 [EditorCommand.MoveCursor] / [EditorCommand.ExtendSelection] 에서는
 * 불변). Compose 는 이 값을 구독하지 않습니다 — recomposition 은 [document] / [cursor] /
 * [selection] StateFlow 가 일으키고(editor Spec §11.3 참고), [documentVersion] 은
 * [AutoSaveController] 의 dirty 판정과 IME `observeModel` 관측(Presentation 계층 — 기대 상태
 * 확인)이 참조하는 기준값입니다.
 *
 * 판정 기준은 [EditorResult.document] 가 직전 [_document.value] 와 referential equality (`!==`)
 * 를 갖는지 입니다 — Editor 의 immutable copy-on-write 정책상 mutation 이 발생하면 항상 새
 * 인스턴스가 산출되므로 referential equality 비교만으로 정확히 판정 가능합니다.
 *
 * # AutoSave 연동
 *
 * [documentVersion] 증가는 [AutoSaveController] 의 dirty 판정(`documentVersion > savedVersion`)
 * 대상입니다. Controller 는 [autoSave] 로 노출되며 자체 debounce(2s) + 최대 대기 상한(10s)
 * 루프로 저장 시점을 결정합니다. Presentation 계층의 `AutoSaveEffect` 컴포저블이 Compose
 * 생명주기 이벤트(`ON_PAUSE` / `onDispose`)를 [autoSave] 로 전달하는 얇은 어댑터 역할을 합니다
 * (KDoc 링크가 아니라 평문으로 적습니다 — Application 계층 문서가 Presentation 심볼을 지목하지
 * 않기 위함입니다).
 *
 * # Application Layer 위치
 *
 * 본 ViewModel 은 Application Layer (`application/viewmodel/`) 에 위치합니다 — Domain Layer 는
 * Android Lifecycle [ViewModel] 의존 0 정책 (Domain Layer 순수성). [EditorEngine] / [EditorCommand]
 * / [EditorResult] / [Document] / [Cursor] / [Selection] / [ExecutionOutcome] 은 모두 Domain
 * Layer 타입입니다 — 본 ViewModel 은 그 사이의 양방향 통신 + Compose 친화적 [StateFlow]
 * adapter 역할만 수행합니다.
 *
 * # 단일 transaction 정책
 *
 * 1 [dispatch] 호출 = 1 transaction. [EditorEngine.execute] 가 4-step atomic transaction
 * (모델 변경 / [LayoutEngine] 호출 / cursor / selection 재매핑 / UndoStack snapshot 적재) 을 보장
 * 하므로, 본 ViewModel 은 단순히 [EditorResult] 를 [StateFlow] 로 broadcast 하는 역할만 수행
 * 합니다. 중간 실패 시 [EditorResult.outcome] 의 [ExecutionOutcome.PromotionFailed] /
 * [ExecutionOutcome.BackspaceNoOp] 등으로 사유가 보고됩니다.
 *
 * # 사용 예시
 *
 * ```kotlin
 * // Compose Canvas 에서 StateFlow 구독
 * @Composable
 * fun EditorCanvas(viewModel: EditorViewModel = koinViewModel()) {
 * val document by viewModel.document.collectAsState()
 * val cursor by viewModel.cursor.collectAsState()
 * val selection by viewModel.selection.collectAsState()
 *
 * // document / cursor / selection 변경 시 자동 recomposition
 * Canvas(modifier = Modifier.fillMaxSize()) {
 * // document · cursor · selection 으로 그린다
 * }
 * }
 *
 * // 사용자 입력 dispatch
 * viewModel.dispatch(EditorCommand.InsertText("Hello"))
 * viewModel.dispatch(EditorCommand.DeleteBackward)
 * viewModel.undo()
 * viewModel.redo()
 * ```
 *
 * @property editorEngine [EditorCommand] 실행 위임 대상 (Domain Layer 의 [EditorEngine] 인터페이스).
 * @param initialBodies 처음 문서([initialDocument])의 획 · 이미지 원본 본문 저장소 — 처음 문서와 같은 열기에서 온
 *   저장소다. 기본값(빈 저장소)은 원본이 없는 빈 문서 · 테스트용이다.
 * @param residencyBudgetBytes 보이는 페이지 밖에 미리 올려 두는 원본의 바이트 예산
 *   ([com.starpiece.docunote.application.residency.ResidencyBudget]). 기본값(제한 없음)은 테스트용이다.
 * @property logger ViewModel 관측성 채록 대상 — 격상 outcome(실패는 invariantId + message 로, 성공은
 *   promotedPageId + 격상 전/후 시각 슬롯(`Document.pages` 인덱스) 으로), MoveCursor 미해상, 페이지
 *   설정 적용 guard([applyPageSettingsToCurrentPage]), 페이지 구조·문단 수 전이
 *   ([logPageCountChangeIfAny]), IME 경로 no-op 진단([logImeRelevantOutcomeIfAny])을 채록한다.
 *   기본값 [NoOpLogger] — 관측성과 무관한 단위 테스트는 주입을 생략할 수 있다.
 * @param fragmentLayoutFill 붙여넣기 준비가 조각 안 수식의 결과가 없거나 무효인 것을 채우는 함수(조판 포트 호출 —
 *   [pasteDispatcher] 위에서 부른다). 기본값(항등)은 수식 없는 단위 테스트용이고, 편집 화면 DI 는 조판 포트로 채우는 함수를 넘긴다.
 * @param pasteDispatcher 붙여넣기 준비(결과 채움)를 돌리는 작업 디스패처(ADR-0295). 테스트가 시험 디스패처로 바꾼다.
 *
 * @see EditorEngine
 * @see EditorCommand
 * @see EditorResult
 * @see ExecutionOutcome
 * @see <a href="/Specs/editor/docunote-editor-spec">Editor Spec §11</a>
 */
class EditorViewModel(
 private val editorEngine: EditorEngine,
 initialDocument: Document = Document.createEmpty(),
 initialBodies: BodyStore = MemoryBodyStore(),
 autoSaveDeps: AutoSaveDeps? = null,
 private val logger: Logger = NoOpLogger,
 residencyBudgetBytes: Long = Long.MAX_VALUE,
 private val fragmentLayoutFill: (FlowFragment) -> FlowFragment = { it },
 private val pasteDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

 companion object {
 private const val TAG = "EditorViewModel"
 }

 // ========================================
 // 초기 cursor / selection 계산
 // ========================================

 private val initialCursor: Cursor = run {
 val firstPage = initialDocument.pages.first()
 // initialDocument.createEmpty() 는 PermanentPage(첫 PageElement) + 첫 Paragraph 보장.
 val firstPermanentPage = firstPage as? com.starpiece.docunote.domain.document.model.PermanentPage
 ?: error("Document.createEmpty() invariant 위반 — pages.first() 가 PermanentPage 가 아님")
 val firstParagraph = firstPermanentPage.flow.paragraphs.first()
 Cursor(
 paragraphId = firstParagraph.id,
 charOffset = 0
 )
 }

 private val initialSelection: Selection = Selection.collapsed(initialCursor)

 // ========================================
 // 6 StateFlow (private MutableStateFlow + public StateFlow)
 // ========================================

 private val _document = MutableStateFlow(initialDocument)
 /**
 * 현재 [Document] — Compose Canvas / Renderer 의 single source of truth.
 *
 * 매 [dispatch] 호출마다 [EditorEngine.execute] 가 산출하는 새 [Document] 인스턴스로 갱신됩니다
 * (immutable copy-on-write 패턴 — 변경되지 않은 paragraph / Run / overlay 인스턴스는 그대로
 * 보존되어 구조적 sharing 이 유지됨).
 */
 val document: StateFlow<Document> = _document.asStateFlow()

 /**
 * 지금 설치된 문서의 원본 본문 저장소 — [document] 와 한 쌍이다. 설치([installDocument] ·
 * [installRecoveredDocument])만 바꾸며, 설치는 Main 에서 이 값을 문서보다 먼저 바꾼다. 자동 저장 · PDF 처럼
 * IO 에서 읽는 소비자가 있어 `@Volatile` 이다.
 */
 @Volatile
 private var installedBodies: BodyStore = initialBodies

 /**
 * 원본 상주 관리자 — 보이는 페이지와 바이트 예산으로 설치된 저장소의 원본을 올리고 내린다. 설치마다 새 저장소에 묶이고,
 * 편집 세션이 끝나면 저장소를 놓는다.
 */
 private val residency = ResidencyController(viewModelScope, residencyBudgetBytes, document, logger).also { it.bind(initialBodies) }

 /**
 * 편집 세션을 놓는다 — 설치된 저장소의 이 ViewModel 보유를 닫고, 저장소 참조를 놓는다. 아직 끝나지 않은 저장(화면 이탈 때
 * 예약한 flush · 썸네일 생성)은 각자 얻은 보유로 세션을 붙잡고 있다가 끝나면 놓는다 — 마지막 보유가 닫힐 때 열린 컨테이너가
 * 닫힌다.
 *
 * 해제된 뒤에도 화면 쪽 내부 상태가 이 ViewModel 을 붙들 수 있어, 설치된 저장소 대신 원본을 쥐지 않는 [ReleasedBodyStore] 를
 * 쥐고 상주 관리자도 저장소를 놓는다 — 이 ViewModel 을 거쳐 문서 원본에 닿는 길이 남지 않는다. 대체가 닫힌 보유처럼
 * 응답하므로 늦게 도는 자동 저장은 저장을 건너뛴다(빈 저장소로 진행해 실패로 기록되지 않는다).
 */
 override fun onCleared() {
 val released = installedBodies
 installedBodies = ReleasedBodyStore
 residency.unbind()
 released.close()
 super.onCleared()
 }

 /**
 * 현재 문서의 원본 조회 — 부를 때마다 지금 설치된 저장소([installedBodies])로 위임하는 고정 인스턴스다.
 *
 * 렌더 매체 문맥 · 지우개 · Editor PDF 가 이 인스턴스 하나를 쥔다(자동 저장은 조회 대신 설치된 저장소 자체를 받아 저장
 * 시도마다 그 보유를 나눈다). 인스턴스가 이 ViewModel 수명 동안
 * 같으므로, Activity 재생성으로 화면 쪽 의존 묶음이 다시 만들어져도 이 ViewModel 이 지금 쥔 문서의 원본을 본다.
 */
 val bodies: BodyLookup = object : BodyLookup {
 override fun peek(key: StrokeBodyKey): StrokeBody? = installedBodies.peek(key)
 override fun peek(key: MediaBodyKey): MediaBody? = installedBodies.peek(key)
 override suspend fun require(key: StrokeBodyKey): StrokeBody = installedBodies.require(key)
 override suspend fun require(key: MediaBodyKey): MediaBody = installedBodies.require(key)
 }

 /**
 * 지금 설치된 본문 저장소의 보유를 하나 더 얻는다 — 받은 쪽이 닫는다.
 *
 * 편집 세션이 끝난 뒤에도 원본을 읽어야 하는 연산(앱 수명에서 끝까지 도는 Editor PDF 내보내기)이 부른다. [bodies] 는 부를 때마다
 * 지금 설치된 저장소에 위임하므로 위로 이동으로 이 ViewModel 이 정리되면([onCleared]) 원본을 잃지만, 이 보유는 받은 쪽이 닫을
 * 때까지 열린 컨테이너를 붙든다. Main 에서 부르므로 같은 Main 의 ViewModel 정리보다 앞선다 — [document] 값과 같은 Main 콜백에서
 * 함께 얻으면 한 쌍이 어긋나지 않는다.
 *
 * @return 저장소 보유. 이 ViewModel 이 이미 정리돼 보유를 얻을 수 없으면 `null`
 */
 fun shareBodies(): BodyStore? = try {
 installedBodies.share()
 } catch (e: IllegalStateException) {
 null
 }

 /**
 * 현재 문서의 원본 고정 — 부를 때마다 지금 설치된 저장소로 위임하는 고정 인스턴스다. 획 확정 · 이미지 배치
 * 준비 · element 붙여넣기가 원본을 element 를 문서에 넣기 전에 여기 고정한다.
 */
 val bodyPinning: BodyPinning = object : BodyPinning {
 override fun pin(key: StrokeBodyKey, body: StrokeBody) = installedBodies.pin(key, body)
 override fun pin(key: MediaBodyKey, body: MediaBody) = installedBodies.pin(key, body)
 override fun pinIfAbsent(key: MediaBodyKey, body: MediaBody) = installedBodies.pinIfAbsent(key, body)
 }

 /**
 * 원본 상주가 늘어날 때마다 오르는 신호 — 화면이 이 값을 그리기에서 읽어, 원본이 올라오면 LOD 로 그리던 것을 다시
 * 그린다. 문서 값 · [documentVersion] 과 무관하다.
 */
 val residencyEpoch: StateFlow<Long> = residency.epoch

 /** 화면에 보이는 페이지가 바뀌었다 — 상주 관리자가 그 페이지부터 원본을 올리고 예산 밖을 내린다. */
 fun onVisiblePagesChanged(pages: Set<PageId>) {
 residency.onVisiblePages(pages)
 }

 /**
 * [pages] 의 원본이 메모리에 오를 때까지 기다린다 — 원본으로 그린 그림이 필요한 연산(스포이드)이 그리기 전에 부른다.
 *
 * @throws com.starpiece.docunote.domain.document.body.BodyUnavailableException 원본을 읽을 수 없거나 편집 세션이 끝난 경우.
 */
 suspend fun awaitOriginals(pages: Set<PageId>) {
 residency.awaitOriginals(pages)
 }

 private val _cursor = MutableStateFlow(initialCursor)
 /**
 * 현재 [Cursor] — caret rendering / IME composing buffer 위치 결정 source.
 *
 * 논리 위치 (paragraphId / charOffset) 에 시각 축 [Cursor.affinity] 를 더한 3필드.
 * [EditorCommand.MoveCursor] /
 * [EditorCommand.InsertText] / [EditorCommand.DeleteBackward] / [EditorCommand.InsertParagraphBreak]
 * 등의 dispatch 결과로 갱신됩니다.
 */
 val cursor: StateFlow<Cursor> = _cursor.asStateFlow()

 private val _selection = MutableStateFlow(initialSelection)
 /**
 * 현재 [Selection].
 *
 * (anchor / focus) 2 [Cursor]. [Selection.isCollapsed] == true 면 단순 cursor 와 동치 (시각적
 * selection rectangle 면적 0). [EditorCommand.MoveCursor] 는 collapse, [EditorCommand.ExtendSelection]
 * 은 anchor 보존 + focus 이동. 렌더 소스는 화면이 조립한 `LayoutEngine` 으로 산출한
 * [com.starpiece.docunote.domain.layout.model.SelectionFragment] 목록이며, 본 [StateFlow] 는 그
 * 산출의 입력 식별자다 (본 ViewModel 이 보유한 `EditorEngine` 의 LayoutEngine 은 Activity 재생성
 * 세션에서 화면과 세대가 어긋날 수 있어 기하 산출 자체는 화면 쪽에 둔다). editor Spec §24.3.
 */
 val selection: StateFlow<Selection> = _selection.asStateFlow()

 private val _documentVersion = MutableStateFlow(0L)
 /**
 * [Document] 인스턴스 변경 counter.
 *
 * Compose 는 이 값을 구독하지 않습니다 — [AutoSaveController] 가 dirty 판정에, IME
 * `observeModel` 관측(Presentation 계층)이 기대 상태 확인에 쓰는 기준값입니다.
 *
 * 본 [StateFlow] 는 [EditorResult.document] 가 직전 [_document.value] 와 referential equality
 * (`!==`) 를 갖지 않을 때만 1 증가합니다. cursor / selection 만 변경된 [EditorCommand.MoveCursor]
 * / [EditorCommand.ExtendSelection] dispatch 에서는 불변 (Document 인스턴스 동일).
 */
 val documentVersion: StateFlow<Long> = _documentVersion.asStateFlow()

 // ========================================
 // 자동 저장
 // ========================================

 /**
 * 자동 저장 오케스트레이션 — [documentVersion] dirty 판정 + debounce + 직렬화 + 상태 생산의
 * 단일 소유자.
 *
 * [autoSaveDeps] 가 `null` 이면 [AutoSaveController.noOp] 로 대체되어 접근 계약이 항상
 * non-null 로 유지된다(저장 호출 0 / 상태 항상 [com.starpiece.docunote.application.autosave.SavingState.Idle]).
 * 프로덕션 배선(Koin factory)은 항상 실 [AutoSaveDeps] 를 전달하며, 자동 저장과 무관한
 * 단위 테스트는 이 인자를 생략해 무해한 no-op 을 얻는다.
 */
 val autoSave: AutoSaveController = autoSaveDeps?.let { deps ->
 AutoSaveController(
 itemId = deps.itemId,
 documentVersion = documentVersion,
 currentDocument = { _document.value },
 bodyStore = { installedBodies },
 libraryRepository = deps.libraryRepository,
 saveFailureStore = deps.saveFailureStore,
 recoverySnapshotStore = deps.recoverySnapshotStore,
 logger = deps.logger,
 )
 } ?: AutoSaveController.noOp()

 /**
 * 텍스트 컨텍스트 메뉴 신호 채널 — dispatch 결과의 selection 과 outcome 에서 신호를 파생한다
 * ([applyResult] 착지점에서 selection 대입 직후 매 dispatch 마다 정확 1회
 * [TextContextMenuController.applyOutcome] 호출, [setDocument] 착지점에서 외부 문서 설치 1회).
 * Koin 등록은 없다 — 본 ViewModel 이 인스턴스를 직접 소유·합성한다.
 *
 * editor Spec §13.5(Inbound) / §24.4(신호 파생·소거 규칙).
 */
 val textContextMenu: TextContextMenuController = TextContextMenuController()

 init {
 // 루프 수명 = viewModelScope — NavBackStackEntry 취소(onCleared) 시 함께 종료된다.
 // 잔여 dirty 는 그 시점의 flush 경로(AutoSaveEffect 의 onDispose)가 마지막 기회로 처리한다.
 autoSave.start(viewModelScope)
 }

 /**
 * 최근 [installDocument] 로 설치된 sourceKey — Activity 재생성 되감기 차단 가드.
 *
 * Activity 재생성(시스템 글꼴 크기·언어 변경 등 매니페스트 configChanges 미선언 구성 변경)은
 * NavBackStackEntry ViewModelStore 에서 생존하는 본 ViewModel 을 그대로 두고 composition 만
 * 재구성한다. 재구성된 host 가 디스크를 다시 읽어 같은 sourceKey 로 [installDocument] 를
 * 재호출하면, 세션 중 미저장 편집분이 디스크 구 상태로 덮어써지는 유실 경로가 된다 — 본
 * 필드는 그 재호출을 no-op 으로 만든다.
 *
 * 호출자는 host 의 `DisposableEffect` (Compose main thread) 뿐이므로 동기화를 두지 않는다.
 */
 private var installedSourceKey: String? = null

 private val _lastOutcome = MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success)
 /**
 * 직전 dispatch 의 [ExecutionOutcome] — 사용자 피드백 / 토스트 / 로깅.
 *
 * UI 측은 본 [StateFlow] 를 구독하여 [ExecutionOutcome.PromotionFailed] /
 * [ExecutionOutcome.BackspaceNoOp] 등 사용자 알림이 필요한 outcome 에 토스트 / Snackbar /
 * Haptic feedback 을 연동할 수 있습니다.
 */
 val lastOutcome: StateFlow<ExecutionOutcome> = _lastOutcome.asStateFlow()

 private val _pendingFormat = MutableStateFlow<TextFormatPatch?>(null)
 /**
 * Collapsed-selection 서식 토글 시 "다음 입력에 적용할 서식" — transient state.
 *
 * # 생명주기
 *
 * - **설정**: collapsed [EditorCommand.ApplyTextFormat] dispatch 시 [EditorEngine] 이
 *   [ExecutionOutcome.NoOp] 반환 → ViewModel 이 patch 를 본 state 에 저장 (또는 기존
 *   pending 에 [mergePendingFormat] 로 누적).
 * - **소비**: 삽입 계열 — [EditorCommand.InsertText] · 붙여넣기 [EditorCommand.InsertFragment] 와 IME 조합 갱신의 커서 앞 대체
 *   [EditorCommand.ReplaceTextBeforeCursor] — dispatch 시 [consumePendingFormatInto] 가 base
 *   서식 위에 patch 를 얹은 [TextFormat] 을 명령의 `overrideFormat` 으로 전달한 뒤 null 해제.
 *   base 는 `InsertText` · `InsertFragment` 면 커서 위치(선택이 있으면 선택 첫 글자) 서식, 커서 앞 대체면 대체될
 *   범위의 첫 글자 서식이다.
 * - **해제**: [EditorCommand.MoveCursor] / [EditorCommand.ExtendSelection] /
 *   사용자 삭제 [EditorCommand.DeleteBackward] / [EditorCommand.DeleteForward] /
 *   [EditorCommand.Undo] / [EditorCommand.Redo] /
 *   [EditorCommand.AddOverlay] / [EditorCommand.RemoveOverlay] /
 *   [EditorCommand.ApplyParagraphFormat] / [EditorCommand.ApplyPageSettings] /
 *   [EditorCommand.InsertNewPageAfter] dispatch 시 null 해제.
 *   [setDocument] 호출 시에도 null 해제.
 * - **보존**: [EditorCommand.InsertParagraphBreak] dispatch 시 pending 은 보존된다 — 토글
 *   의도는 Enter 를 넘어 새 문단의 첫 입력에 적용된다(carrier base + patch overlay). 다른 해제
 *   조건(MoveCursor 등)은 그대로 적용되므로 전역 sticky 는 아니다. 조합 중 서식 변경
 *   [EditorCommand.ApplyTextFormatToPrecedingText] 는 조합 중인 글자에 서식을 직접 입히는
 *   명령이라 pending 을 설정하지도 지우지도 않는다. [EditorCommand.RollbackToSnapshot] 도
 *   pending 을 보존한다 — 이 명령은 조합 취소 API([cancelComposing])의 복원 명령이며, 복원은
 *   서식 의도를 지우지 않는다(IME 조합 갱신 자체는 커서 앞 대체로 들어온다).
 *
 * # Undo 비대상
 *
 * pendingFormat 설정은 Document mutation 이 아니므로 UndoStack 에 push 되지 않습니다.
 * Undo 실행 시 pendingFormat 은 자동 해제됩니다.
 *
 * # SSoT 관계
 *
 * [com.starpiece.docunote.domain.document.model.Run.format] 은 영속 서식의 SSoT.
 * pendingFormat 은 "아직 입력되지 않은 미래 서식 의도"의 transient state 입니다
 * (cursor blink / scroll position 과 동일 성격).
 *
 * @see EditorCommand.ApplyTextFormat
 * @see consumePendingFormat
 * @see mergePendingFormat
 * @see shouldClearPendingFormat
 */
 val pendingFormat: StateFlow<TextFormatPatch?> = _pendingFormat.asStateFlow()

 private val _revealRequest = MutableStateFlow<RevealRequest?>(null)
 /**
 * Undo / Redo 복원이 낸 되돌림 지점 — 뷰포트 추종·강조 소비자에게 내리는 단발 요청.
 *
 * # 생명주기
 *
 * - **생산**: [applyResult] 말미에서 [EditorResult.revealTarget] 이 non-null 이면
 *   [revealSequence] 를 1 증가시켜 [RevealRequest] 로 감싼다. mutation 명령이나
 *   RollbackToSnapshot([EditorCommand.RollbackToSnapshot], IME composing cancel 의 단일
 *   진입점)은 [EditorResult.revealTarget] 이 언제나 `null` 이므로 본 상태를 건드리지 않는다
 *   ([EditorResult.revealTarget] KDoc 참조).
 * - **소비**: 뷰포트 추종·강조 소비자가 [onRevealHandled] 로 소진한다 — 소진 전까지는 값이
 *   남아 있으며, 그동안 커서 추종 writer 는 이 값의 비-null 을 억제 조건으로 삼는다
 *   (renderer Spec §20.4 규칙 ⑨).
 * - **리셋**: [setDocument] 호출 시(문서 전환 / 외부 install) null 로 되돌린다 — 옛 문서의
 *   요청이 새 문서로 새어 들어가지 않는다.
 *
 * # sequence 가 필요한 이유
 *
 * [RevealRequest.sequence] KDoc 참조 — 같은 대상값을 내는 연속 Undo/Redo 가 값 동치로
 * 삼켜지는 것을 막는다.
 */
 val revealRequest: StateFlow<RevealRequest?> = _revealRequest.asStateFlow()

 /** [_revealRequest] 에 부여할 다음 일련번호 — 1부터 증가. */
 private var revealSequence: Long = 0L

 /**
 * [revealRequest] 소진 — 뷰포트 추종·강조 소비자가 요청을 처리한 뒤 호출해 null 로 되돌린다.
 *
 * 이미 null 인 상태에서의 재호출은 무해한 no-op(재대입)이다.
 */
 fun onRevealHandled() {
 _revealRequest.value = null
 }

 /** 마지막 수직 이동이 산출한 goal X 와 그것이 결합된 (Document 인스턴스, Cursor 값) 쌍 — 이 쌍이 바뀌면 goal X 를 무효화한다. */
 private data class VerticalGoal(val document: Document, val cursor: Cursor, val goalXInContent: Long)

 /**
 * 수직 이동 (Up/Down) 의 목표 X — transient 세션 상태 ([pendingFormat] 과 같은 성격, UI
 * 소비자가 없어 [StateFlow] 로 노출하지 않는다 — [installedSourceKey] 와 같은 private var).
 * 호출자는 [dispatch] 의 [viewModelScope] (Main) 뿐이라 동기화 없음.
 *
 * 유효 조건은 슬롯의 [VerticalGoal.document] 가 현재 [_document] 값과 동일 인스턴스이고
 * [VerticalGoal.cursor] 가 현재 [_cursor] 값과 값 동등일 때뿐이다. 별도 리셋 표를 두지
 * 않는다 — 문서를 바꾸는 모든 조작([applyResult] 의 새 [Document] 인스턴스 대입,
 * [setDocument] 의 3 진입점 [installDocument] / [installRecoveredDocument] /
 * [adoptRelayout])과 커서를 옮기는 모든 조작이 쌍 불일치로 자동 무효화한다.
 *
 * 커서 값이 원위치로 복귀하는 왕복(Left→Right, 같은 offset 탭)과 커서 값이 아예 바뀌지
 * 않는 조작(이미 라인 시작/끝에서의 bare Home/End)에서 이전 goal X 가 유지되는 것은
 * 수용된 이탈이다([editor Spec](/Specs/editor/docunote-editor-spec) §23.2). Undo 가 직전
 * [Document] 인스턴스와 직전 [Cursor] 를 함께 복원하면 무효화됐던 쌍이 되살아나 이전 goal X 가
 * 부활하는 것도 같은 부류의 수용 이탈이다 — 상태를 완전히 되돌린다는 Undo 의 정의와 정합한다.
 */
 private var verticalGoal: VerticalGoal? = null

 // ========================================
 // Undo / Redo 가용 상태 (UI 버튼 enabled/disabled source)
 // ========================================

 private val _canUndo = MutableStateFlow(false)
 /**
 * Undo 가능 여부 — Undo UI 버튼 enabled/disabled source.
 *
 * 초기값 false (빈 UndoStack — 에디터 진입 첫 컴포지션부터 버튼 disabled). UndoStack 을
 * 변동시키는 모든 지점 ([dispatch] 결과 적용 / composing group commit / [setDocument]) 에서
 * [EditorEngine.canUndo] 로 재-sampling 됩니다.
 *
 * 본 값은 [EditorResult] 가 아닌 [EditorEngine] 의 UndoStack 상태에서 직접 sampling 됩니다 —
 * composing group commit 처럼 [dispatch] / [applyResult] 를 우회하면서 UndoStack 만 변동시키는
 * 경로가 있어 [documentVersion] 단독으로 유도할 수 없기 때문입니다 ([sampleUndoAvailability]).
 *
 * @see canRedo
 * @see sampleUndoAvailability
 */
 val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

 private val _canRedo = MutableStateFlow(false)
 /**
 * Redo 가능 여부 — Redo UI 버튼 enabled/disabled source.
 *
 * 초기값 false (빈 RedoStack). Undo 직후 true 로 전이하며, Undo 후 신규 mutation 이 발생하면
 * RedoStack 이 비워져 다시 false 로 전이합니다. [canUndo] 와 동일하게
 * [sampleUndoAvailability] 의 3 지점에서 [EditorEngine.canRedo] 로 재-sampling 됩니다.
 *
 * @see canUndo
 * @see sampleUndoAvailability
 */
 val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

 /**
 * Undo / Redo 가용 상태 재-sampling — UndoStack 을 변동시키는 지점에서 호출.
 *
 * [EditorEngine.canUndo] / [EditorEngine.canRedo] 는 UndoStack 의 non-reactive computed
 * property 이므로 [Document] 인스턴스 변경 없이도 (group commit / debounce skip / redoDeque
 * clear) 값이 변할 수 있습니다. 따라서 [documentVersion] 단독으로 유도하지 않고, 스택을
 * 건드리는 모든 경로 ([applyResult] / [notifyComposingStateChanged] / [setDocument]) 에서 직접
 * 재조회합니다.
 *
 * - [applyResult]: 일반 mutation / Undo / Redo / [cancelComposing] 의 RollbackToSnapshot
 *   dispatch 를 자동 포괄.
 * - [notifyComposingStateChanged]: composing group commit 의 `commitUndoGroup` push 가
 *   [dispatch] / [applyResult] 를 우회하므로 전용 sampling 지점.
 * - [setDocument]: 외부 문서 install (신규 engine = 빈 stack → false 초기값 확정).
 */
 private fun sampleUndoAvailability() {
 _canUndo.value = editorEngine.canUndo
 _canRedo.value = editorEngine.canRedo
 }

 // ========================================
 // 하이라이트 페이지 — 페이지 단위 명령(삭제 · LAYOUT · 새 페이지 삽입)의 대상 권위 (ADR-0233)
 // ========================================

 private val _highlightedPageId = MutableStateFlow(initialDocument.pages.first().id)

 /**
 * 사이드바가 하이라이트하는 페이지 — 페이지 삭제(게이팅 · 문면 번호 · 실행 인자), LAYOUT 탭 표시 ·
 * 적용, 새 페이지 삽입이 대상을 얻는 단일 입력이다(editor Spec §8.1 · §8.6.4 · §8.7.1).
 *
 * 화면이 [onHighlightedPageChanged] 로 통지한다 — 값의 정의(뷰포트 중앙 페이지의 1-based 표시 사상)는
 * 화면 소유다. 커서 · selection 은 이 값에 관여하지 않는다. 초기값은 문서 첫 페이지 — 사이드바가
 * 뷰포트 통지 전에 1 페이지를 하이라이트하는 것과 같다. [setDocument] 도 새 문서의 첫 페이지로
 * 되돌린다.
 *
 * 값이 가리키는 페이지가 문서에서 사라진 동안(삭제 직후 화면 통지 전 등) 파생값은 판정 보류다
 * ([deletePageTarget] null · [currentPageSettings] owner null) — 다음 통지가 정정한다.
 */
 val highlightedPageId: StateFlow<PageId> = _highlightedPageId.asStateFlow()

 /**
 * 화면의 하이라이트 통지 진입점 — 사이드바 하이라이트가 바뀔 때마다 그 페이지를 넘긴다.
 *
 * @param pageId 사이드바가 하이라이트하는 페이지.
 */
 fun onHighlightedPageChanged(pageId: PageId) {
 _highlightedPageId.value = pageId
 }

 // ========================================
 // 페이지 관리 파생 상태 (삭제 버튼 enabled + 삭제 대상)
 // ========================================

 /**
 * 페이지 삭제 버튼 enabled — [com.starpiece.docunote.domain.document.canDeletePage]
 * (도메인 단일 정의) 위임.
 *
 * 술어 리터럴(`pages.size > 1`)을 본 ViewModel 에 복제하지 않는다 — 정의는 도메인
 * `canDeletePage()` 단일 소유, 집행은 `PageStructureEditing.deletePage` 의 도메인
 * NoOp 가드, 표시는 본 [StateFlow] 의 3자 관계다 (이중 방어는 유지, 정의는 단일).
 *
 * @see deletePage
 */
 val canDeleteCurrentPage: StateFlow<Boolean> =
 document.map { it.canDeletePage() }
 .stateIn(viewModelScope, SharingStarted.Eagerly, initialDocument.canDeletePage())

 /**
 * [deletePageTarget] 계산 본체 — 초기값과 [combine] 변환이 동일 정의를 공유한다.
 *
 * 번호와 "파괴될 콘텐츠가 있는가" 는 도메인 단일 정의([com.starpiece.docunote.domain.document.pageNumberOf]
 * · [com.starpiece.docunote.domain.document.isPageContentEmpty])에 위임한다. [pageId] 가 문서에
 * 없으면 null — 화면은 삭제를 진행하지 않는다.
 */
 private fun computeDeletePageTarget(doc: Document, pageId: PageId): DeletePageTarget? {
 val pageNumber = doc.pageNumberOf(pageId) ?: return null
 return DeletePageTarget(pageId, pageNumber, doc.isPageContentEmpty(pageId))
 }

 /**
 * 페이지 삭제 대상 — [highlightedPageId] 페이지의 정체 · 1-based 평탄 번호 · 빈 페이지 여부를 한
 * 값으로 묶는다(editor Spec §8.7.7).
 *
 * 화면은 "페이지 삭제" 버튼을 누른 시점에 이 값 하나를 스냅숏해, 빈 페이지면 곧바로, 아니면 확인
 * 대화상자(문면 번호 = [DeletePageTarget.pageNumber])를 거쳐 [deletePage] 에 [DeletePageTarget.pageId]
 * 를 넘긴다 — 대화상자가 지목하는 페이지와 지워지는 페이지가 같은 스냅숏에서 나온다. 화면은
 * Document 구조에 직접 접근하지 않는다.
 *
 * @see deletePage
 */
 val deletePageTarget: StateFlow<DeletePageTarget?> =
 combine(document, highlightedPageId, ::computeDeletePageTarget)
 .stateIn(
 viewModelScope,
 SharingStarted.Eagerly,
 computeDeletePageTarget(initialDocument, initialDocument.pages.first().id)
 )

 // ========================================
 // LAYOUT 탭 페이지 설정 파생 상태 — 하이라이트 페이지의 소유 PermanentPage 대상 표시·적용
 // (ADR-0233)
 // ========================================

 /**
 * [currentPageSettings] 계산 본체 — 초기값과 [combine] 변환이 동일 정의를 공유한다
 * (중복 없는 단일 SSoT).
 *
 * 대상은 [pageId] 의 소유 PermanentPage 다 — PermanentPage 면 자기 자신, EphemeralPage 면 그
 * 부모([Document.findParentPermanentPage]). EphemeralPage 의 설정은 부모 사본(I-EP2)이라 직접
 * 바꿀 수 없으므로 owner 로 정규화한다(editor Spec §8.6.4). 해상 실패(페이지 소멸 전이 창) 시
 * `(null, PageSettings.DEFAULT)` — 다음 하이라이트 통지가 정정한다.
 */
 private fun computeCurrentPageSettings(doc: Document, pageId: PageId): CurrentPageSettings {
 val owner = doc.findParentPermanentPage(pageId)
 return CurrentPageSettings(owner?.id, owner?.pageSettings ?: PageSettings.DEFAULT)
 }

 /**
 * LAYOUT 탭 표시·조립 base·여백 프리셋 재-seed 트리거의 단일 source — 하이라이트 페이지의
 * 소유 [PermanentPage] 의 정체와 [PageSettings] 원자 쌍.
 *
 * 표시·무변동 guard·조립 base 대조·대상 dispatch 가 전부 이 값(또는
 * [applyPageSettingsToCurrentPage] 안의 동일 정의 재해상)에서 나오므로, LAYOUT 탭이 그
 * 기준과 다른 페이지를 표시·변경하는 경로가 구조적으로 없다.
 *
 * @see applyPageSettingsToCurrentPage
 */
 val currentPageSettings: StateFlow<CurrentPageSettings> =
 combine(document, highlightedPageId, ::computeCurrentPageSettings)
 .stateIn(
 viewModelScope,
 SharingStarted.Eagerly,
 computeCurrentPageSettings(initialDocument, initialDocument.pages.first().id)
 )

 /**
 * LAYOUT 탭 페이지 설정 적용 헬퍼 — 하이라이트 페이지의 소유 [PermanentPage] 대상 해상 + guard +
 * dispatch.
 *
 * # 대상 해상 (VM 소유)
 *
 * [document] / [highlightedPageId] 의 `.value` 동기 스냅숏에서 owner 를 해상한다.
 * 파생 flow 의 `.value` 를 읽지 않는다 — 해상·guard·dispatch 인자가 한 스냅숏에서 원자
 * 결정돼야 하고, [combine] 재방출 지연이 끼면 기준이 갈릴 수 있다.
 *
 * # 3중 guard (순서 고정)
 *
 * 1. owner 해상 실패 → `warning` 채록 + no-op. 무음 drop 금지.
 * 2. [basePageSettings] != owner 의 현재 [PageSettings] → `warning` 채록 + no-op. 호출자가
 *    새 설정을 조립할 때 쓴 base 가 대상 페이지의 현재 설정과 다르면 조립 전제가 stale
 *    하다 — dispatch 하면 사용자가 건드리지 않은 축이 구 값으로 덮어써진다. 직후
 *    recomposition 이 표시를 정정하므로 재조작은 곧바로 성공한다.
 * 3. [newPageSettings] == owner 의 현재 [PageSettings] → `debug` 채록 + no-op. 엔진은
 *    무변동 dispatch 도 `Success` + 독립 Undo 엔트리 + dirty 를 만들므로 dispatch 전
 *    차단이 필수다.
 *
 * # 화면 유지
 *
 * 적용이 성공하면 [viewportHold] 로 [viewportHoldRequest] 를 낸다 — 화면은 커서를 따라가지 않고
 * 적용 전 화면 중앙 자리를 다시 중앙에 둔다(ADR-0234). guard 로 dispatch 하지 않으면 요청도 없다.
 *
 * @param basePageSettings 호출자가 새 설정을 조립할 때 base 로 쓴 표시 설정 — 반드시
 *   ToolbarPanel 에 전달한 것과 같은 컴포지션의 값이어야 한다 (호출부 결선 주석 참조).
 * @param newPageSettings 적용할 새 설정.
 * @param viewportHold 적용 직전 화면 중앙 자리 — null 이면 화면 유지 요청 없이 현행 커서 추종.
 * @see currentPageSettings
 */
 fun applyPageSettingsToCurrentPage(
 basePageSettings: PageSettings,
 newPageSettings: PageSettings,
 viewportHold: ViewportHoldAnchor? = null
 ) {
 val doc = document.value
 val owner = doc.findParentPermanentPage(_highlightedPageId.value)
 if (owner == null) {
 logger.warning(TAG, "applyPageSettingsToCurrentPage skipped: owner unresolved")
 return
 }
 if (basePageSettings != owner.pageSettings) {
 logger.warning(
 TAG,
 "applyPageSettingsToCurrentPage dropped: stale base (pageId=${owner.id.raw})"
 )
 return
 }
 if (newPageSettings == owner.pageSettings) {
 logger.debug(TAG, "ApplyPageSettings skipped: unchanged (pageId=${owner.id.raw})")
 return
 }
 dispatch(EditorCommand.ApplyPageSettings(pageId = owner.id, pageSettings = newPageSettings), viewportHold)
 logger.debug(TAG, "ApplyPageSettings dispatched (pageId=${owner.id.raw})")
 }

 // ========================================
 // 명령 뒤 화면 유지 요청 (ADR-0234)
 // ========================================

 private val _viewportHoldRequest = MutableStateFlow<ViewportHoldRequest?>(null)

 /**
 * 페이지 명령(삭제 · LAYOUT 적용)이 성공한 직후의 화면 유지 단발 요청 — 화면은 그 프레임의 커서
 * 추종을 건너뛰고 [ViewportHoldRequest.anchor] 자리를 다시 화면 중앙에 둔다.
 *
 * # 생명주기
 *
 * - **생산**: [dispatch] 의 화면 유지 오버로드가 [applyResult] 직후, 결과가
 *   [ExecutionOutcome.Success] 이고 앵커가 있으면 [holdSequence] 를 1 증가시켜 세운다 — 문서 ·
 *   커서와 같은 dispatch 안이므로 커서 좌표가 바뀐 프레임에 요청이 이미 보인다. NoOp · 실패면
 *   세우지 않는다(문서가 바뀌지 않았다).
 * - **소비**: 화면이 [onViewportHoldHandled] 로 소진한다.
 * - **정리**: 다음 [dispatch] 진입 시 미소진 요청을 지운다 — 남은 요청이 다른 명령의 커서 추종을
 *   막지 않도록. [setDocument] 도 지운다 — 옛 문서의 앵커가 새 문서로 새지 않도록.
 */
 val viewportHoldRequest: StateFlow<ViewportHoldRequest?> = _viewportHoldRequest.asStateFlow()

 /** [_viewportHoldRequest] 에 부여할 다음 일련번호 — 1부터 증가. */
 private var holdSequence: Long = 0L

 /**
 * [viewportHoldRequest] 소진 — 화면이 요청을 처리한 뒤 호출해 null 로 되돌린다.
 *
 * 이미 null 인 상태에서의 재호출은 무해한 no-op(재대입)이다.
 */
 fun onViewportHoldHandled() {
 _viewportHoldRequest.value = null
 }

 // ========================================
 // Composing 감지 — IME composing group 연동
 // ========================================

 /**
 * IME composing 상태 변경 알림 — [EditorEngine] 의 undo group 을 시작/확정.
 *
 * # 책임
 *
 * `ImeInputCoordinator.updateBuffer` (Presentation Layer) 가 buffer 대입 시점에 `TextFieldValue.composition`
 * non-null/null 전이를 동기 감지하여 본 메서드를 호출합니다 — 그 대입 경로는 IME 발 `onValueChange`
 * 위임(`onImeValueChange`) 뿐 아니라 `finalizeComposingIfActive` / `resetBuffer` 발 프로그래밍적
 * 재정합(onValueChange 미경유) 도 포함합니다. 본 메서드는 composing 시작/종료에 대응하여
 * [EditorEngine.beginUndoGroup] / [EditorEngine.commitUndoGroup] 을 호출하여 IME composing 기간의
 * 모든 mutation(첫 자모의 삽입 · 커서 앞 대체 반복 · 조합 중 서식 변경) 을 단일 Undo entry 로
 * 묶습니다.
 *
 * # 호출 시점
 *
 * - [isComposing] == true: composing 진입 (TextFieldValue.composition 이 null → non-null 전이).
 *   [EditorEngine.isUndoGroupActive] 가 false 일 때만 [EditorEngine.beginUndoGroup] 호출 (중복 방지).
 * - [isComposing] == false: composing 종료 (TextFieldValue.composition 이 non-null → null 전이,
 *   즉 commit 또는 cancel). [EditorEngine.isUndoGroupActive] 가 true 일 때만
 *   [EditorEngine.commitUndoGroup] 호출 (빈 호출 방지).
 *
 * # navigation/control 키 연동
 *
 * EditorScreen 의 composing commit guard (방향키/Backspace 등 입력 시
 * `ImeInputCoordinator.finalizeComposingIfActive` 호출)는 composition 을 null 로 하는
 * 프로그래밍적 buffer 대입이며, `BasicTextField.onValueChange` 를 트리거하지 않는다.
 * `ImeInputCoordinator.updateBuffer` 가 이 대입 자체에서 composition 전이를 동기 감지해
 * 본 메서드를 **명시 호출**한다 — onValueChange 를 경유해 "자연 발생" 하는 경로는 없다.
 *
 * # 방어적 설계
 *
 * - 이미 group active 인 상태에서 `isComposing = true` 재호출 → no-op (중복 beginGroup 방지).
 * - group inactive 인 상태에서 `isComposing = false` 호출 → no-op (빈 commitGroup 방지).
 *
 * @param isComposing true = composing 진입, false = composing 종료 (commit/cancel).
 *
 * @see EditorEngine.beginUndoGroup
 * @see EditorEngine.commitUndoGroup
 * @see EditorEngine.isUndoGroupActive
 */
 fun notifyComposingStateChanged(isComposing: Boolean) {
 if (isComposing && !editorEngine.isUndoGroupActive) {
 editorEngine.beginUndoGroup()
 } else if (!isComposing && editorEngine.isUndoGroupActive) {
 editorEngine.commitUndoGroup()
 }
 // commitUndoGroup 의 undoDeque push 는 dispatch/applyResult 를 우회하므로 여기서 직접 sampling.
 // beginGroup / inactive 분기에서도 idempotent (값 불변) 이라 무해.
 sampleUndoAvailability()
 }

 /**
 * IME composing 취소 — composing 시작 직전 상태로 모델을 복원합니다.
 *
 * composing 도중 조합이 commit 없이 중단되어야 할 때 ([notifyComposingStateChanged] 의
 * commit path 가 아닌 cancel path) 호출하도록 만들어진 메서드입니다. [EditorEngine.cancelUndoGroup]
 * 이 반환하는 composing 시작 직전 snapshot 으로 [EditorCommand.RollbackToSnapshot] 을 [dispatch]
 * 하여 조합 도중 누적된 모델 변경을 되돌립니다.
 *
 * composing group 이 비활성이면 ([EditorEngine.cancelUndoGroup] 이 null 반환) dispatch 없이
 * 즉시 반환합니다 (no-op).
 *
 * # 현재 production 배선 없음
 *
 * `BasicTextField(value, onValueChange)` 는 IME 가 조합을 취소할 때도 commit 과 동일하게
 * `onValueChange(composition = null)` 만 발신하며, 이 오버로드에는 cancel 과 commit 을 구별하는
 * 신호가 없다. 실기기(HoneyBoard) 검증에서도 본 메서드 호출 지점 0·조합 취소 통보 경로 관측
 * 0이었다(관측된 IME 취소 통보 경로 부재). 따라서 본 메서드는 현재 production 코드 경로에서
 * 호출되지 않으며, [EditorEngine] undo API([cancelUndoGroup])의 짝과 그 테스트 커버리지
 * 목적으로만 유지된다.
 *
 * @see EditorEngine.cancelUndoGroup
 * @see EditorCommand.RollbackToSnapshot
 */
 fun cancelComposing() {
 val snapshot = editorEngine.cancelUndoGroup() ?: return
 dispatch(EditorCommand.RollbackToSnapshot(snapshot))
 }

 // ========================================
 // dispatch 진입점
 // ========================================

 /**
 * [EditorCommand] 를 [EditorEngine] 에 위임 + [StateFlow] 갱신 — result 파생 5 (document /
 * cursor / selection / documentVersion / lastOutcome) + pendingFormat + [verticalGoal] +
 * canUndo / canRedo 가용 상태 재-sampling.
 *
 * # 처리 흐름 (5-phase pending format + goal X 통합)
 *
 * **Phase 1**: [shouldClearPendingFormat] 으로 본 [command] 가 [pendingFormat] 해제 대상인지
 * 사전 판정. 해제 예외 목록은 [shouldClearPendingFormat] 참조 — [EditorCommand.MoveCursor] 는
 * `resumesEditing` 값에 따라 예외 여부가 갈린다(재개 배치는 보존, 통상 이동은 해제).
 *
 * **Phase 2**: 두 독립 command 재작성을 순서대로 적용.
 * - 삽입 계열([EditorCommand.InsertText] · [EditorCommand.InsertFragment] · [EditorCommand.ReplaceTextBeforeCursor])이고
 *   [pendingFormat] 이 non-null 이면 [consumePendingFormatInto] 가 base 서식 위에 patch 를 얹어
 *   명령의 `overrideFormat` 을 채운다. 변환 후 [_pendingFormat] 은 null 해제 (1회 소비 보장).
 * - [EditorCommand.MoveCursor] 또는 [EditorCommand.ExtendSelection] 의 target 이
 *   [CursorTarget.Direction] 이고 방향이 [MoveDirection.Up] / [MoveDirection.Down] 이며
 *   [verticalGoal] 이 (document 인스턴스 `===`, cursor 값 `==`) 쌍으로 현재 상태와 일치하면,
 *   [injectGoalX] 가 그 슬롯의 goal X 를 [CursorTarget.Direction.goalXInContent] 로
 *   주입하며 명령 종류를 보존한다. 쌍이 불일치하거나 슬롯이 없거나 target 이 수직 방향이
 *   아니면 command 를 재작성하지 않는다 — 엔진이 현재 caret 위치의 X 를 새로 캡처한다.
 *
 * **Phase 3**: [EditorEngine.execute] 호출 — 4-step atomic transaction.
 *
 * **Phase 4**: 결과 분기:
 * - collapsed [EditorCommand.ApplyTextFormat] + [ExecutionOutcome.NoOp] → [mergePendingFormat]
 *   으로 pending 설정/누적.
 * - Phase 1 에서 해제 대상 판정됨 → [_pendingFormat] null 해제.
 * - range [EditorCommand.ApplyTextFormat] 는 [_pendingFormat] 을 건드리지 않는다 — 누적 조건은
 *   collapsed 한정이고 [shouldClearPendingFormat] 은 [EditorCommand.ApplyTextFormat] 에 false 다.
 *   비-collapsed 선택을 만드는 명령(ExtendSelection · SelectWordAt · SelectTextUnitAt ·
 *   SelectPageText)이 이미 pending 을 해제하므로 range 적용 시점에 pending 은 비어 있다.
 *   조합 중 서식 변경 [EditorCommand.ApplyTextFormatToPrecedingText] 도 [_pendingFormat] 을
 *   건드리지 않는다(누적 조건 밖 · 해제 판정 false).
 *
 * **Phase 5**: [applyResult] 로 result 파생 5 StateFlow 갱신 (document / cursor / selection /
 * documentVersion / lastOutcome) + 말미에 canUndo / canRedo 가용 상태 재-sampling. 이어서
 * [EditorResult.goalXInContent] 가 non-null 이면 [verticalGoal] 슬롯을 그 값으로 덮어쓴다 —
 * null 인 결과(InsertText / NoOp 등)는 슬롯을 건드리지 않는다.
 *
 * # AutoSave 연동
 *
 * [_documentVersion] 증가는 [autoSave] 의 dirty 판정(`documentVersion > savedVersion`) 대상입니다
 * — 본 ViewModel 안에서 별도 저장 호출은 불필요합니다 (controller 의 상태 비교 기반 dirty
 * 모델이 구독을 대신합니다).
 *
 * # 화면 유지 요청 정리
 *
 * 진입 시 미소진 [viewportHoldRequest] 를 지운다 — 앞 페이지 명령의 화면 유지 요청이 이 명령의
 * 커서 추종을 막지 않도록. 화면 유지 요청을 새로 세우는 것은 [viewportHold] 를 받은 호출뿐이다.
 *
 * @param command 실행할 [EditorCommand].
 */
 fun dispatch(command: EditorCommand) {
 dispatch(command, viewportHold = null)
 }

 /**
 * [dispatch] 에 명령 뒤 화면 유지를 붙인 내부 진입점 — 결과가 [ExecutionOutcome.Success] 이고
 * [viewportHold] 가 있으면 [applyResult] 직후 [viewportHoldRequest] 를 세운다(ADR-0234).
 *
 * @param command 실행할 [EditorCommand].
 * @param viewportHold 명령 직전 화면 중앙 자리 — null 이면 화면 유지 요청 없음.
 */
 private fun dispatch(command: EditorCommand, viewportHold: ViewportHoldAnchor?) {
 viewModelScope.launch {
 executeAndApply(command, viewportHold)
 }
 }

 /**
 * [dispatch] 의 Phase 1 ~ 5 본문 — 지금 스레드(메인)에서 명령을 실행 · 반영하고 결과를 돌려준다.
 *
 * [dispatch] 는 이것을 `viewModelScope` 안에서 부르고, [dispatchFormulaEdit] 는 결과 커서로 수식 자리를 추적하려고, [applyPreparedPaste]
 * 는 붙여넣기 진입 시점의 커서 · 선택 위에서 실행하려고 직접 부른다. 중단 함수가 없어 한 번에 끝난다.
 *
 * @param cursor 명령을 실행할 커서 — 기본값은 지금 커서
 * @param selection 명령을 실행할 선택 — 기본값은 지금 선택
 */
 private fun executeAndApply(
 command: EditorCommand,
 viewportHold: ViewportHoldAnchor?,
 cursor: Cursor = _cursor.value,
 selection: Selection = _selection.value,
 ): EditorResult {
 _viewportHoldRequest.value = null

 // Phase 1: pending format 해제 판정 (command 별 정책).
 val shouldClearPending = shouldClearPendingFormat(command)

 // Phase 2a: 삽입 계열(InsertText · 커서 앞 대체)에서 pending format 소비.
 val pendingFormatApplied = consumePendingFormatInto(command)

 // Phase 2b: MoveCursor/ExtendSelection(Up/Down) 에 유효 goal X 주입 — (document, cursor)
 // 쌍 결합. granularity 는 여기서 게이트하지 않는다 — Line 이외 granularity 에도 주입되지만
 // EditorEngine 이 그 값을 사용하지 않으므로 무해하다.
 val validGoalX: Long? = verticalGoal
 ?.takeIf { it.document === _document.value && it.cursor == cursor }
 ?.goalXInContent
 val effectiveCommand = validGoalX?.let { injectGoalX(pendingFormatApplied, it) } ?: pendingFormatApplied

 // Phase 3: EditorEngine 실행 — 프레임 측정 구간(execute 는 suspend 가 아니라 한 스레드에서 열고 닫힌다).
 val result: EditorResult = trace(TraceSectionNames.DISPATCH) {
 editorEngine.execute(
 document = _document.value,
 cursor = cursor,
 selection = selection,
 command = effectiveCommand
 )
 }

 // Phase 4: collapsed ApplyTextFormat NoOp 감지 → pending format 설정.
 if (
 command is EditorCommand.ApplyTextFormat &&
 result.outcome is ExecutionOutcome.NoOp &&
 selection.isCollapsed
 ) {
 _pendingFormat.value = mergePendingFormat(_pendingFormat.value, command.patch)
 } else if (shouldClearPending) {
 _pendingFormat.value = null
 }

 // Phase 5: result 파생 5 StateFlow 갱신 + canUndo/canRedo 재-sampling.
 applyResult(result, command.caretPressOrNull())
 result.goalXInContent?.let { goalX ->
 verticalGoal = VerticalGoal(result.document, result.cursor, goalX)
 }
 if (viewportHold != null && result.outcome is ExecutionOutcome.Success) {
 _viewportHoldRequest.value = ViewportHoldRequest(++holdSequence, viewportHold)
 }
 return result
 }

 // ========================================
 // 붙여넣기 진입점 — 흐름 조각 (ADR-0295)
 // ========================================

 /** 준비가 끝난 붙여넣기 — [preparedPastes] 로 나간다. 진입 순서를 지키려고 준비를 하나씩 돌린다. */
 private val preparedPasteChannel = Channel<PreparedPaste>(Channel.UNLIMITED)
 private val pasteMutex = Mutex()

 /**
 * 준비가 끝난 붙여넣기 — 편집 화면이 수집해 [applyPreparedPaste] 로 적용한다(조합 확정 → 적용 → IME 버퍼 초기화로 감싸서).
 *
 * [pasteFragment] 를 부른 순서대로 나온다. ViewModel 이 정리되면 진행 중인 준비는 `viewModelScope` 와 함께 취소되고, 아직
 * 적용하지 않은 것은 편집 화면과 함께 버려진다.
 */
 val preparedPastes: ReceiveChannel<PreparedPaste> get() = preparedPasteChannel

 /**
 * 흐름 조각 붙여넣기의 준비 — 진입 시점을 기록하고, 조각 안 수식의 결과 채움을 작업 디스패처에서 돌린 뒤 [preparedPastes] 로
 * 내보낸다(editor Spec §24.4 · ADR-0295).
 *
 * 진입 기록은 지금 문서 판([documentVersion]) · 커서 · 선택, 그리고 대기 서식이 있으면 그것을 지금 선택 기준으로 소비한 텍스트
 * 서식이다 — 대기 서식은 여기서 비운다(붙여넣기가 소비하는 동작이고, 준비 중 메뉴 경로의 선택 접기가 대기 서식을 지우기 전에
 * 잡는다). 결과 채움([fragmentLayoutFill])은 유효 판정의 폰트 digest 읽기까지 메인 밖에서 한다. 이 호출은 문서를 바꾸지 않는다.
 */
 fun pasteFragment(fragment: FlowFragment) {
 val entryVersion = _documentVersion.value
 val entryCursor = _cursor.value
 val entrySelection = _selection.value
 val overrideFormat = _pendingFormat.value?.let { consumePendingFormat(entrySelection) }
 viewModelScope.launch {
 pasteMutex.withLock {
 val filled = withContext(pasteDispatcher) { fragmentLayoutFill(fragment) }
 preparedPasteChannel.send(PreparedPaste(filled, overrideFormat, entryVersion, entryCursor, entrySelection))
 }
 }
 }

 /**
 * 준비가 끝난 붙여넣기를 적용한다 — [EditorCommand.InsertFragment] 를 [dispatch] 와 같은 실행 · 반영 경로로 지금 스레드(메인)에서
 * 실행한다.
 *
 * 문서 판이 진입 때와 같으면 진입 시점의 커서 · 선택 위에서 실행한다 — 커서 · 선택만 바꾸는 명령(메뉴 경로의 직후 선택 접기 ·
 * 탭)은 문서 판을 올리지 않으므로 진입 때 고른 범위가 그대로 대체된다. 문서가 바뀌었으면 진입 시점 자리가 더는 같은 자리가 아닐
 * 수 있어 지금 커서 · 선택 위에서 실행한다.
 */
 fun applyPreparedPaste(prepared: PreparedPaste) {
 val command = EditorCommand.InsertFragment(prepared.fragment, prepared.overrideFormat)
 if (_documentVersion.value == prepared.entryVersion) {
 executeAndApply(command, viewportHold = null, cursor = prepared.entryCursor, selection = prepared.entrySelection)
 } else {
 executeAndApply(command, viewportHold = null)
 }
 }

 // ========================================
 // 수식 편집 패널 진입점 (ADR-0289)
 // ========================================

 /**
 * 수식 편집 패널의 반영 — [command] 를 지금 스레드(메인)에서 실행 · 반영하고 결과를 돌려준다.
 *
 * 패널이 반영 직후 결과 커서로 고칠 수식의 자리를 추적한다([EditorCommand.InsertFormula] · 전환 [EditorCommand.ReplaceFormula]
 * 뒤 커서는 새 수식 바로 뒤). 일반 명령은 [dispatch] 를 쓴다 — 동기 경로가 패널 밖으로 새지 않게 받는 명령을 셋으로 막는다.
 *
 * @throws IllegalArgumentException [command] 가 InsertFormula · ReplaceFormula · RemoveFormula 가 아닐 때
 */
 fun dispatchFormulaEdit(command: EditorCommand): EditorResult {
 require(
 command is EditorCommand.InsertFormula ||
 command is EditorCommand.ReplaceFormula ||
 command is EditorCommand.RemoveFormula
 ) { "dispatchFormulaEdit takes formula panel commands only: $command" }
 return executeAndApply(command, viewportHold = null)
 }

 /** 수식 편집 패널 세션의 Undo group 을 연다 — 패널을 연 동안의 반영 전체가 되돌리기 1 단위다. */
 fun beginFormulaEditGroup() {
 editorEngine.beginUndoGroup(UndoGroupOwner.FORMULA_PANEL)
 sampleUndoAvailability()
 }

 /** 수식 편집 패널 세션의 Undo group 을 확정한다 — 반영이 있었으면 되돌리기 항목 하나. */
 fun commitFormulaEditGroup() {
 editorEngine.commitUndoGroup(UndoGroupOwner.FORMULA_PANEL)
 sampleUndoAvailability()
 }

 /**
 * 수식 편집 패널 세션의 Undo group 을 취소하고 첫 반영 직전 문서 · 커서 · 선택으로 되돌린다 — 되돌리기 항목을 남기지 않는다.
 *
 * 새 수식을 넣었다가 소스를 비운 채 닫을 때 쓴다(넣지 않은 것과 같은 결과). group 이 비었으면 아무것도 하지 않는다.
 */
 fun cancelFormulaEditGroup() {
 val snapshot = editorEngine.cancelUndoGroup(UndoGroupOwner.FORMULA_PANEL)
 if (snapshot != null) executeAndApply(EditorCommand.RollbackToSnapshot(snapshot), viewportHold = null)
 sampleUndoAvailability()
 }

 // ========================================
 // 지우개 문지르기 Undo group (ADR-0297)
 // ========================================

 /**
 * 지우개 문지르기의 Undo group 을 연다 — 이미 지우개 group 이 열려 있으면 아무것도 하지 않는다.
 *
 * 한 문지르기에서 실제로 지우는 첫 순간 직전에 부른다. 다른 소유자의 group(IME 조합)이 열려 있으면 그것을 먼저
 * 확정한다(group 은 하나뿐). 문지르는 도중 Undo · Redo 가 지우개 group 을 확정했으면 다음 지움에서 새로 연다.
 */
 fun beginEraseGroup() {
 if (editorEngine.activeUndoGroupOwner == UndoGroupOwner.ERASER) return
 editorEngine.beginUndoGroup(UndoGroupOwner.ERASER)
 sampleUndoAvailability()
 }

 /**
 * 지우개 문지르기의 Undo group 을 확정한다 — 지운 획이 있었으면 되돌리기 항목 하나. 지우개 group 이 열려 있지 않으면
 * (지운 획이 없는 문지르기) 아무것도 하지 않는다.
 */
 fun commitEraseGroup() {
 editorEngine.commitUndoGroup(UndoGroupOwner.ERASER)
 sampleUndoAvailability()
 }

 /**
 * 새 수식의 서식 — 넣는 자리 base([SelectionFormat.insertionBase])에 대기 서식 patch 를 얹은 값. 대기 서식을 소비하지 않는다
 * (대기 서식 해제는 [EditorCommand.InsertFormula] dispatch 가 한다).
 */
 fun formulaInsertionFormat(): TextFormat = insertionFormat(_selection.value, _pendingFormat.value)

 /** 지점 아래 수식 — 지금 문서에서 [EditorEngine.formulaAt] 위임. */
 fun formulaAt(pageId: PageId, point: PointEMU, basis: LayoutBasis?): FormulaTarget? =
 editorEngine.formulaAt(_document.value, pageId, point, basis)

 /** [target] 자리 수식의 조각과 그 Run 서식 — 수식이 아니면 null. */
 fun formulaPieceAt(target: FormulaTarget): Pair<FormulaPiece, TextFormat>? {
 val run = _document.value.findParagraph(target.paragraphId)?.formulaRunAt(target.charOffset) ?: return null
 val piece = run.formula ?: return null
 return piece to run.format
 }

 /** 지금 선택이 수식 1 자와 정확히 같으면 그 자리 — 수식 하나를 고른 채 INSERT "수식 넣기" 가 재편집으로 연다. */
 fun selectedFormula(): FormulaTarget? {
 val selection = _selection.value
 if (selection.isCollapsed || selection.anchor.paragraphId != selection.focus.paragraphId) return null
 val start = minOf(selection.anchor.charOffset, selection.focus.charOffset)
 val end = maxOf(selection.anchor.charOffset, selection.focus.charOffset)
 if (end - start != 1) return null
 val target = FormulaTarget(selection.anchor.paragraphId, start)
 return target.takeIf { formulaPieceAt(it) != null }
 }

 /**
 * [Document] 외부 설정 — `.dnote` load / 새 문서 생성 / 다른 문서로 전환 시.
 *
 * 외부 install 은 [installDocument] 를 사용한다 (멱등 가드 우회 금지) — 본 함수는 그 위임
 * 대상이다.
 *
 * UndoStack / RedoStack 변동 0 (외부 설정은 사용자 mutation 이 아님). [_documentVersion] 은
 * 1 증가합니다 ([Document] 인스턴스가 새로움 — Compose 는 구독하지 않고, AutoSave dirty 판정과
 * IME 관측 기대 상태 기준이 갱신됩니다). [_lastOutcome] 은 [ExecutionOutcome.Success] 로 reset
 * 됩니다. [textContextMenu] 신호는 주입 [selection] 에서 재파생됩니다 — 비-collapsed 면 새
 * selection 위에 메뉴가 다시 서고(하이라이트도 selection 파생이므로 정합), collapsed 면 stale
 * Caret 1회성 신호가 소거됩니다.
 *
 * @param document 새 [Document] 인스턴스.
 * @param cursor 새 [Cursor] (보통 첫 paragraph 의 charOffset 0).
 * @param selection 새 [Selection] (보통 [Selection.collapsed]).
 */
 fun setDocument(document: Document, cursor: Cursor, selection: Selection) {
 _document.value = document
 _cursor.value = cursor
 _selection.value = selection
 _documentVersion.value += 1L
 _lastOutcome.value = ExecutionOutcome.Success
 textContextMenu.applyOutcome(ExecutionOutcome.Success, selection)
 _pendingFormat.value = null
 // 문서 전환 시 옛 문서의 되돌림 지점 · 화면 유지 요청이 새 문서로 새지 않도록 리셋.
 _revealRequest.value = null
 _viewportHoldRequest.value = null
 // 하이라이트는 새 문서의 첫 페이지 — 사이드바가 문서 전환 뒤 통지 전에 1 페이지를 하이라이트하는 것과 같다.
 _highlightedPageId.value = document.pages.first().id
 // 외부 문서 install 직후 가용 상태 확정 (신규 engine = 빈 stack → false).
 sampleUndoAvailability()
 }

 /**
 * 외부 문서 install — 같은 [sourceKey] 로의 재호출은 no-op.
 *
 * Activity 재생성으로 composition 이 재구성되어도, 이미 설치된 것과 동일한 [sourceKey] 로의
 * 재호출은 [setDocument] 를 건너뛴다 — 생존한 본 ViewModel 이 보유한 세션 중 미저장 편집분을
 * 디스크에서 다시 읽은 구 상태로 덮어쓰지 않기 위해서다 (Activity 재생성 되감기 차단).
 * 상이한 [sourceKey] (다른 문서로의 전환) 는 정상 설치된다.
 *
 * **결속 불변식**: [sourceKey] 는 본 ViewModel 이 결속된
 * [com.starpiece.docunote.application.autosave.AutoSaveDeps] 의 `itemId` 와 동일해야 한다
 * (ViewModel 은 NavBackStackEntry 당 1 문서에 결속되고, 자동 저장 대상 itemId 는 그 생성
 * 시점에 고정된다). 상이 sourceKey 설치는 그 결속이 함께 성립하는 경우에 한정된다 — 현행
 * 배선(라우트 itemId = NavBackStackEntry = ViewModel = `LibraryItem.id`)에서는 결속이 깨진
 * 상이 sourceKey 설치가 도달 불가하므로 별도 코드 가드를 두지 않는다.
 *
 * 편집 엔진이 참조하는 [com.starpiece.docunote.domain.layout.LayoutEngine] 세대는 본
 * ViewModel 생성 시점의 Koin scope 와 같다 — [document] 도 같은 scope 산출이므로 세대가
 * 갈릴 여지가 없고, 이 진입로는 재바인딩을 수행하지 않는다. 재바인딩은 [adoptRelayout] 만
 * 수행한다.
 *
 * 문서와 그 원본 본문 저장소를 한 쌍으로 설치한다 — 저장소를 먼저, 문서를 뒤에 바꾼다(같은 Main 호출 안이라
 * 렌더가 두 값 사이를 보지 않는다). no-op 이면 [bodies] 를 쓰지 않는다 — 호출자가 그 열기를 닫는다.
 *
 * @param sourceKey 설치 대상 문서의 식별자 (`LibraryItem.id`).
 * @param document 설치할 [Document] 인스턴스.
 * @param bodies [document] 의 원본 본문 저장소.
 * @param cursor 설치 직후 [Cursor].
 * @param selection 설치 직후 [Selection].
 * @return 설치를 실제로 수행했으면 `true`, 이미 같은 [sourceKey] 로 설치돼 no-op 이었으면
 *   `false` — 호출자는 반환값과 무관하게 [EditorViewModel.document] (VM 의 현재 문서
 *   [StateFlow]) 를 기준으로 후속 처리해야 한다.
 */
 fun installDocument(sourceKey: String, document: Document, bodies: BodyStore, cursor: Cursor, selection: Selection): Boolean {
 if (installedSourceKey == sourceKey) return false
 installedSourceKey = sourceKey
 installedBodies = bodies
 residency.bind(bodies)
 setDocument(document, cursor, selection)
 // 로드본 = 저장된 상태로 dirty 초기화 — 로드 직후의 불필요한 재저장을 근본에서 차단한다.
 autoSave.markInstalled()
 return true
 }

 /**
 * 복구 스냅샷 주입 — [installDocument] 와 동일한 멱등 가드([installedSourceKey])를
 * 공유하되, [com.starpiece.docunote.application.autosave.AutoSaveController.markInstalled]
 * 를 호출하지 않는다.
 *
 * 복구 스냅샷은 디스크의 본 파일에 존재하지 않는 문서이므로 "로드본 = 저장된 상태" 전제가
 * 성립하지 않는다 — [setDocument] 가 올리는 `documentVersion` 증가가 그대로 dirty 로
 * 남아, 표준 자동 저장이 이 복구본을 본 파일로 영속화한다.
 *
 * 멱등 가드를 [installDocument] 와 공유하는 이유도 동일하다 — Activity 재생성 등으로
 * 호출자가 같은 [sourceKey] 로 재호출해도, 이미 진행된 세션 중 편집분을 스냅샷 당시 구
 * 상태로 되감지 않는다. 가드가 발동(반환 `false`)하면 호출자는 [adoptRelayout] 폴백으로
 * 현재 문서를 재-layout 채택해야 한다.
 *
 * 편집 엔진이 참조하는 [com.starpiece.docunote.domain.layout.LayoutEngine] 세대는 본
 * ViewModel 생성 시점의 Koin scope 와 같다 — 이 진입로는 재바인딩을 수행하지 않는다.
 * 재바인딩은 [adoptRelayout] 만 수행한다.
 *
 * @param sourceKey 설치 대상 문서의 식별자 (`LibraryItem.id`) — [installDocument] 와
 *   동일한 `installedSourceKey` 를 공유해 판별한다.
 * @param document 복구 스냅샷에서 읽은 [Document] 인스턴스.
 * @param bodies [document] 의 원본 본문 저장소 — 복구 스냅샷을 연 저장소. [installDocument] 와 같은 순서로 문서보다
 *   먼저 바꾼다.
 * @param cursor 설치 직후 [Cursor] — 복구본과 화면 직전 상태의 문단 집합이 다를 수 있어
 *   호출자가 새로 산출한 좌표를 전달해야 한다 (기존 cursor 재사용은 성립하지 않는다).
 * @param selection 설치 직후 [Selection].
 * @return 설치를 실제로 수행했으면 `true`, 이미 같은 [sourceKey] 로 설치돼 no-op 이었으면
 *   `false` — 호출자는 반환값과 무관하게 [EditorViewModel.document] (VM 의 현재 문서
 *   [StateFlow]) 를 기준으로 후속 처리해야 한다.
 */
 fun installRecoveredDocument(sourceKey: String, document: Document, bodies: BodyStore, cursor: Cursor, selection: Selection): Boolean {
 if (installedSourceKey == sourceKey) return false
 installedSourceKey = sourceKey
 installedBodies = bodies
 residency.bind(bodies)
 setDocument(document, cursor, selection)
 // markInstalled() 미호출 — 복구본은 dirty 로 남아 표준 자동 저장이 본 파일에 영속화한다.
 return true
 }

 /**
 * 재-layout 산출 문서의 채택 — Activity 재생성 등으로 신규 조립된
 * [LayoutEngine] 이 본 ViewModel 의 현재 문서를 재-layout 한 결과를 설치하고, 편집 엔진의
 * 협력자 참조를 그 신세대 [LayoutEngine] 으로 재바인딩한다.
 *
 * [installDocument] 와 구별되는 별도 진입로다 — 디스크 재독이 아니므로 그 멱등 가드
 * (`installedSourceKey`)를 우회하지 않는다(세션 편집분을 덮지 않는다). 상태 전이는
 * [setDocument] 단일 SSoT 에 위임한다 — `document` / `cursor` / `selection` /
 * `documentVersion` / `lastOutcome` / `pendingFormat` 갱신과 undo 가용성 재-sampling 이
 * 그 안에 모여 있다.
 *
 * 이 진입로는 사용자 mutation 이 아닌 외부 문서 설치이므로 `autoSave.markInstalled()` 를
 * 호출하지 않는다 — `documentVersion` 증가가 dirty 로 반영되어 정규화(외래 flowRange 대체)가
 * 다음 자동 저장에 영속된다.
 *
 * # 재바인딩 → 설치 순서
 *
 * [EditorEngine.rebindLayoutEngine] 호출이 [setDocument] 보다 **먼저** 온다 — 순서를
 * 바꿀 수 없는 구조로 고정한다. `setDocument` 의 `_document.value` 갱신은 같은 스레드의
 * 수집자(`viewModelScope` 의 `combine` 파생, 화면 컴포지션 — `Main.immediate`)를 곧바로 재개시킬
 * 수 있어, 그 수집자가 레이아웃 질의(`resolveCaretPosition` 등)를 하면 설치 도중 실행된다.
 * 재바인딩이 먼저면 그 질의는 신세대 엔진 × 신세대 각인 문서로 자기정합이고, 뒤면 구세대 엔진이
 * 신세대 각인 문서를 한 번 보게 된다(격자가 발산한 상태라면 좌표 해상이 실패해 `EMPTY`
 * fail-loud 에 도달할 수 있다).
 *
 * # cursor 는 재정착 대상이 아니다
 *
 * [Cursor] 의 논리 위치 `(paragraphId, charOffset)` 는 페이지 정체를 보유하지 않는다
 * (ADR-0037). 재-layout 은 PermanentPage id·flow(문단·Run)를 보존하고 자식
 * [EphemeralPage] chain 형상만 바꾸므로, chain 이 어떻게 재구성되든 논리 위치는 그대로
 * 유효하다 — 페이지 정체가 필요한 소비자가 소비 시점에 `findOwningPermanentPage`(소유) /
 * `LayoutEngine.resolveCaretPosition`(표시) 으로 산출한다. [Cursor.affinity] 는 힌트일
 * 뿐이라(I-CUR3) 새 격자에서도 그대로 들고 있어도 안전하다 — 소비 질의가 그 시점의
 * 라인 격자로 유효성을 다시 판정한다. 따라서 본 진입로는 현재 cursor 를 그대로 넘긴다.
 *
 * # install 2 진입로와의 관계
 *
 * [installDocument] · [installRecoveredDocument] 는 재바인딩하지 않는다 — 두 진입로가
 * 최초 로드 시 조립하는 편집 엔진은 이미 그 문서와 같은 Koin scope 산출이라 세대가 갈릴
 * 여지가 없다. 재-layout 채택으로 새 scope 의 [LayoutEngine] 을 들여오는 이 진입로만
 * 재바인딩을 수행한다.
 *
 * @param document [LayoutEngine.layoutDocument] 로 재-layout 된 [Document] —
 *   PermanentPage id·flow(문단·Run)는 보존되고 자식 [EphemeralPage] chain 만 갱신된다.
 * @param layoutEngine `document` 를 `layoutDocument` 한 바로 그 인스턴스 — 편집 엔진이 이
 *   참조로 재바인딩된다. 호출자가 다른 엔진을 넘기면 문서 각인 격자와 이후 질의 격자가
 *   갈린다 — 소스 게이트가 `EditorScreenHost` 결선을 고정한다.
 */
 fun adoptRelayout(document: Document, layoutEngine: LayoutEngine) {
 editorEngine.rebindLayoutEngine(layoutEngine)
 val cursor = _cursor.value
 setDocument(document, cursor, Selection.collapsed(cursor))
 }

 // ========================================
 // helper — 텍스트 선택
 // ========================================

 /**
 * 현재 [selection] 이 가리키는 흐름 조각 — 복사 · 잘라내기의 원천(클립보드 평문은 [FlowFragment.plainText]).
 *
 * 읽기 전용 질의다 — Document/Cursor/Selection 어느 것도 갱신하지 않는다.
 * `selection.isCollapsed` 이거나 범위를 해상하지 못하면 null.
 *
 * editor Spec §13.5(Inbound) / §24.2(선택 조각 추출).
 */
 fun selectedFragment(): FlowFragment? = editorEngine.extractSelectedFragment(_document.value, _selection.value)

 /**
 * 현재 [document] / [cursor] / [selection] 에서 [EditorCommand.SelectPageText] 가
 * 유효한지 — 메뉴 "전체 선택" 항목 활성 여부의 SSoT.
 *
 * [selectedFragment] 와 동형인 읽기 전용 pull 질의다 ([EditorEngine.canSelectPageText] 위임,
 * StateFlow 어느 것도 갱신하지 않는다). 값이 필요한 시점은 메뉴 표출 프레임뿐이라 별도
 * eager 파생 [StateFlow] 를 두지 않는다 — 정의는 [EditorEngine.canSelectPageText] 단일
 * 진실 공급원을 그대로 재사용한다.
 *
 * editor Spec §13.5(Inbound).
 */
 fun canSelectPageText(): Boolean =
 editorEngine.canSelectPageText(_document.value, _cursor.value, _selection.value)

 /**
 * Caret 1회성 신호를 닫고, 비-collapsed 선택이면 collapse 한다.
 *
 * §24.5 표의 **명시 소거 트리거(dispatch 0 경로) 전부**의 단일 진입점 — 여백 탭 · 툴바 탭
 * 실제 전이 · element 선택 전이 · element 메뉴 신호 성립 · InputMode 전환 · back · 메뉴 항목
 * tap · 잉크 스트로크 시작 · 앱 전환(ON_PAUSE) 9종이 전부 이 메서드를 거친다("다음 dispatch"·
 * 외부 문서 설치 두 행은 파생 재계산으로 소멸하므로 이 메서드를 지나지 않는다. 텍스트 메뉴
 * Popup dismiss hub 도 같은 메서드로 결선돼 있지만, 그 신호 표출 정책상(`dismissOnClickOutside
 * = false`) 실질 도달 경로가 아니라 이 9종 열거 밖이다 — §24.4 표출 정책 소관이며, 규칙 정합을
 * 위해 결선만 맞춰 뒀다). Selection 신호는 여기서 직접 지우지 않는다 — 비-collapsed 면
 * [EditorCommand.CollapseSelection] 을 dispatch 해 그 결과가 [applyResult] 를 거쳐 신호를
 * 파생 재계산(collapsed → `null`)하게 한다. 이미 collapsed 면 dispatch 하지 않는다 — Undo 기록
 * 여부와 무관하게 무의미한 호출을 생략한다.
 *
 * editor Spec §13.5(Inbound) / §24.5(소거 트리거).
 */
 fun collapseSelectionIfActive() {
 val caretDismissed = textContextMenu.dismissCaret()
 val collapseDispatched = !_selection.value.isCollapsed
 if (collapseDispatched) {
 dispatch(EditorCommand.CollapseSelection)
 }
 logger.debug(TAG, "selLifecycle collapseIfActive caretDismissed=$caretDismissed collapseDispatched=$collapseDispatched")
 }

 // ========================================
 // helper — Undo / Redo
 // ========================================

 /**
 * Undo 헬퍼 — [EditorCommand.Undo] dispatch 와 동치.
 *
 * UndoStack 이 비어 있으면 [EditorResult] 의 [ExecutionOutcome.NoOp] 으로 보고 + Document /
 * cursor / selection 변동 0.
 */
 fun undo() {
 dispatch(EditorCommand.Undo)
 }

 /**
 * Redo 헬퍼 — [EditorCommand.Redo] dispatch 와 동치.
 *
 * RedoStack 이 비어 있으면 (Undo 후 새 mutation 이 발생하여 RedoStack 이 비워진 경우 포함)
 * [EditorResult] 의 [ExecutionOutcome.NoOp] 으로 보고 + Document / cursor / selection 변동 0.
 */
 fun redo() {
 dispatch(EditorCommand.Redo)
 }

 // ========================================
 // helper — Page Deletion / Insertion
 // ========================================

 /**
 * 페이지 삭제 진입점 — [pageId] 페이지를 지운다(editor Spec §8.7).
 *
 * 편집 화면은 "페이지 삭제" 버튼을 누른 시점의 [deletePageTarget] 스냅숏에서 [pageId] 를 얻는다 —
 * 빈 페이지면 곧바로, 아니면 확인 대화상자의 확인에서 부른다(게이팅은 화면 책임). 대상
 * 타입(PermanentPage / EphemeralPage)별 삭제 의미론과 삭제 뒤 커서는 `PageStructureEditing.deletePage`
 * 단일 소유다. 삭제가 성공하면 [viewportHold] 로 [viewportHoldRequest] 를 낸다 — 화면은 커서를
 * 따라가지 않고 삭제 자리에 남는다(ADR-0234).
 *
 * @param pageId 지울 페이지.
 * @param viewportHold 삭제 직전 화면 중앙 자리(page 앵커만) — null 이면 화면 유지 요청 없이 현행 커서 추종.
 * @see canDeleteCurrentPage
 * @see deletePageTarget
 */
 fun deletePage(pageId: PageId, viewportHold: ViewportHoldAnchor? = null) {
 dispatch(EditorCommand.DeletePage(pageId), viewportHold)
 }

 /**
 * 새 페이지 삽입 헬퍼 — 무인자. INSERT 탭 "새 페이지 삽입" 버튼의 dispatch 진입점.
 *
 * # 대상 해상
 *
 * [highlightedPageId] 의 소유 [PermanentPage] 를 [EditorCommand.InsertNewPageAfter] 의 anchor 로
 * dispatch 한다(ADR-0233) — 하이라이트가 [EphemeralPage] 면 그 부모이고, 도메인이 그 자식 chain
 * 뒤에 삽입한다. owner 를 못 찾으면(하이라이트 페이지 소멸 전이 창) `warning` 채록 후 아무 것도
 * 하지 않는다. 새 첫 문단의 문자 서식 원천은 anchor 와 별개다(선택이 있으면 선택 시작점, 없으면
 * 커서 기준 — [SelectionFormat.insertionBase] · `PageStructureEditing.insertNewPageAfter` 참조).
 */
 fun insertNewPageAfterCurrentPage() {
 val owner = document.value.findParentPermanentPage(_highlightedPageId.value)
 if (owner == null) {
 logger.warning(TAG, "insertNewPageAfterCurrentPage skipped: owner unresolved")
 return
 }
 dispatch(EditorCommand.InsertNewPageAfter(owner.id))
 }

 // ========================================
 // 내부 helper — pending format 관리
 // ========================================

 /**
 * [command] 에 따른 [pendingFormat] 해제 여부 판정.
 *
 * # 판정 정책
 *
 * - [EditorCommand.InsertText] · [EditorCommand.InsertFragment] · [EditorCommand.ReplaceTextBeforeCursor]: **소비** path (Phase 2 에서
 *   [consumePendingFormatInto] 호출) → 본 메서드에서 false 반환 (해제는 Phase 2 에서 직접 처리).
 *   IME 조합 갱신(자모 → 음절)은 커서 앞 대체 하나로 들어오므로, 갱신 도중 대기 서식이 사용자
 *   삭제 해제 규칙에 걸리지 않는다.
 * - [EditorCommand.ApplyTextFormat]: **갱신** path (Phase 4 에서 [mergePendingFormat] 호출) →
 *   본 메서드에서 false 반환 (설정/해제는 Phase 4 에서 직접 처리).
 * - [EditorCommand.ApplyTextFormatToPrecedingText]: **보존** — 조합 중 서식 변경은 조합 중인
 *   글자에 서식을 직접 입히는 명령이며 서식 의도를 지우지 않는다.
 * - [EditorCommand.RollbackToSnapshot]: **보존** — 조합 취소 API([cancelComposing])의 복원 명령이며
 *   복원은 서식 의도를 지우지 않는다.
 * - [EditorCommand.InsertParagraphBreak]: **보존** — 토글 의도는 Enter 를 넘어 새 문단의
 *   첫 [EditorCommand.InsertText] 에 적용된다 (carrier base 위에 patch overlay). MoveCursor
 *   등 다른 해제 조건은 그대로 적용되므로 전역 sticky 는 아니다.
 * - [EditorCommand.MoveCursor]`(resumesEditing = true)`: **보존** — caret 이 없는 상태에서
 *   문서를 tap 하는 것은 이동이 아니라 배치다. 배치는 편집 세션이 없는 동안(claim 필드 편집
 *   중 · Back 하강 후 · 앱 전환 후 등) 선언된 서식 의도를 지우지 않는다.
 *   `resumesEditing = false`(기본값)면 통상 이동이라 나머지 command 와 동일하게 해제된다.
 * - **나머지 모든 command**: [_pendingFormat] 이 non-null 이면 해제 대상.
 *
 * @param command dispatch 될 [EditorCommand].
 * @return true 면 Phase 4 에서 [_pendingFormat] 을 null 로 해제.
 */
 private fun shouldClearPendingFormat(command: EditorCommand): Boolean =
 when (command) {
 is EditorCommand.InsertText -> false
 is EditorCommand.InsertFragment -> false
 is EditorCommand.ReplaceTextBeforeCursor -> false
 is EditorCommand.ApplyTextFormat -> false
 is EditorCommand.ApplyTextFormatToPrecedingText -> false
 is EditorCommand.RollbackToSnapshot -> false
 EditorCommand.InsertParagraphBreak -> false
 is EditorCommand.MoveCursor -> !command.resumesEditing && _pendingFormat.value != null
 else -> _pendingFormat.value != null
 }

 /**
 * [pendingFormat] 소비 — [baseSelection] 의 삽입 base format 에 pending patch 를 적용하여 [TextFormat] 반환.
 *
 * # 알고리즘
 *
 * 1. [_pendingFormat] 에서 현재 [TextFormatPatch] 추출 (null 이면 [TextFormat.DOCUMENT_DEFAULT] 반환).
 * 2. [_pendingFormat] 을 null 해제 (1회 소비 보장).
 * 3. [SelectionFormat.insertionBase] 로 [baseSelection] 의 base format 결정 (collapsed 면 커서
 *    위치 — 직전 Run, 범위면 범위 첫 글자 — paragraph/Run 미해상이면 `null` →
 *    [TextFormat.DOCUMENT_DEFAULT] 폴백).
 * 4. [TextFormatPatch.applyTo] 로 base format 에 patch overlay → 완전한 [TextFormat] 반환.
 *
 * # DRY
 *
 * [SelectionFormat.insertionBase] (Domain Layer SSoT — 선택 대체 프롤로그의 삽입 base 산식과
 * 공유) 와 [TextFormatPatch.applyTo] (Domain Layer SSoT 메서드) 를 재사용하여 Application
 * Layer 에서 로직 중복을 제거합니다. [baseSelection] 은 `InsertText` 소비면 현재 선택(대기
 * 서식이 살아 있는 동안 선택은 collapsed — 비-collapsed 선택을 만드는 명령이 대기 서식을 해제),
 * 커서 앞 대체 소비면 대체될 범위([precedingTextSelection])다. 엔진이 커서 앞 대체의 서식으로 잇는
 * 값과 같은 범위 · 같은 질의라 base 산식이 한 곳에 남는다.
 *
 * @param baseSelection base format 을 낼 선택.
 * @return pending patch 가 적용된 완전한 [TextFormat]. pending 이 null 이면 [TextFormat.DOCUMENT_DEFAULT].
 */
 private fun consumePendingFormat(baseSelection: Selection): TextFormat {
 val patch = _pendingFormat.value ?: return TextFormat.DOCUMENT_DEFAULT
 _pendingFormat.value = null
 return insertionFormat(baseSelection, patch)
 }

 /**
 * [baseSelection] 의 넣는 자리 base([SelectionFormat.insertionBase] — 미해상이면 [TextFormat.DOCUMENT_DEFAULT])에 [patch] 를
 * 얹은 서식 — [patch] 가 null 이면 base. 대기 서식 소비([consumePendingFormat])와 새 수식의 서식([formulaInsertionFormat])이
 * 함께 쓰는 산식이다.
 */
 private fun insertionFormat(baseSelection: Selection, patch: TextFormatPatch?): TextFormat {
 val baseFormat = SelectionFormat.insertionBase(_document.value, baseSelection) ?: TextFormat.DOCUMENT_DEFAULT
 return patch?.applyTo(baseFormat) ?: baseFormat
 }

 /**
 * Phase 2a — 삽입 계열 [command] 에 [pendingFormat] 을 소비해 `overrideFormat` 을 채운 명령을 돌려준다.
 *
 * 대기 서식이 있고 명령의 `overrideFormat` 이 비어 있을 때만 바꾼다. 그 밖에는 [command] 를 그대로
 * 돌려준다.
 *
 * - [EditorCommand.InsertText]: base 범위 = 현재 선택(선택이 없으면 커서 위치 — 직전 Run 서식).
 * - [EditorCommand.InsertFragment]: [EditorCommand.InsertText] 와 같다 — 대기 서식은 조각의 텍스트에만 쓰이고, 수식은 조각에
 *   실린 자기 서식이다(ADR-0294).
 * - [EditorCommand.ReplaceTextBeforeCursor]: base 범위 = 대체될 커서 앞 `removedCount` 자
 *   ([precedingTextSelection]) — base 는 그 범위의 첫 글자 서식이다. 엔진이 `overrideFormat` 없이
 *   대체할 때 잇는 서식과 같은 범위 · 같은 질의([SelectionFormat.insertionBase])라, 대기 서식은 그
 *   서식 위에 얹힌다. 범위를 만들 수 없으면(대체 범위가 커서 문단 밖 — 엔진 사전조건 위반)
 *   명령도 대기 서식도 그대로 둔다 — 엔진이 `NoOp` 으로 처리한다.
 *
 * @param command dispatch 될 [EditorCommand].
 * @return 대기 서식을 소비해 `overrideFormat` 을 채운 명령, 또는 [command] 그대로.
 */
 private fun consumePendingFormatInto(command: EditorCommand): EditorCommand {
 if (_pendingFormat.value == null) return command
 return when (command) {
 is EditorCommand.InsertText ->
 if (command.overrideFormat != null) {
 command
 } else {
 command.copy(overrideFormat = consumePendingFormat(_selection.value))
 }
 is EditorCommand.InsertFragment ->
 if (command.overrideFormat != null) {
 command
 } else {
 command.copy(overrideFormat = consumePendingFormat(_selection.value))
 }
 is EditorCommand.ReplaceTextBeforeCursor -> {
 val span = precedingTextSelection(_cursor.value, command.removedCount)
 if (command.overrideFormat != null || span == null) {
 command
 } else {
 command.copy(overrideFormat = consumePendingFormat(span))
 }
 }
 else -> command
 }
 }

 /**
 * 기존 [existing] pending 에 새 [incoming] patch 를 누적 병합.
 *
 * # 병합 정책
 *
 * [incoming] 의 non-null field 가 [existing] 의 동일 field 를 덮어씁니다.
 * [incoming] 의 null field 는 [existing] 의 값을 보존합니다.
 * [existing] 이 null 이면 [incoming] 이 그대로 pending 이 됩니다.
 *
 * # 예시
 *
 * - `mergePendingFormat(bold=true, italic=true)` → `TextFormatPatch(bold=true, italic=true)`
 * - `mergePendingFormat(bold=true, bold=false)` → `TextFormatPatch(bold=false)` (토글 해제)
 * - `mergePendingFormat(null, bold=true)` → `TextFormatPatch(bold=true)`
 *
 * @param existing 현재 [_pendingFormat] 값. null 이면 누적 대상 없음.
 * @param incoming 새로 적용될 [TextFormatPatch].
 * @return 누적 병합된 [TextFormatPatch].
 */
 private fun mergePendingFormat(
 existing: TextFormatPatch?,
 incoming: TextFormatPatch
 ): TextFormatPatch {
 if (existing == null) return incoming
 return TextFormatPatch(
 fontFamily = incoming.fontFamily ?: existing.fontFamily,
 fontSize = incoming.fontSize ?: existing.fontSize,
 bold = incoming.bold ?: existing.bold,
 italic = incoming.italic ?: existing.italic,
 underline = incoming.underline ?: existing.underline,
 strikethrough = incoming.strikethrough ?: existing.strikethrough,
 color = incoming.color ?: existing.color
 )
 }

 // ========================================
 // 내부 helper — [EditorResult] 적용
 // ========================================

 /**
 * [EditorResult] 를 5 [StateFlow] 에 적용 — [dispatch] 의 결과 처리 본문.
 *
 * [_documentVersion] 증가 정책은 본 메서드에서만 결정됩니다.
 *
 * 말미에 [sampleUndoAvailability] 로 [canUndo] / [canRedo] 를 재-sampling 하여 mutation /
 * Undo / Redo / RollbackToSnapshot dispatch 의 UndoStack 변동을 가용 상태에 반영합니다.
 *
 * [pendingFormat] 은 본 메서드의 책임 밖입니다 — [dispatch] 의 Phase 2 / Phase 4 에서
 * 직접 관리됩니다.
 */
 private fun applyResult(result: EditorResult, press: CaretPress? = null) {
 val previousDocument = _document.value
 // Document 인스턴스 변경 시만 documentVersion ++
 if (result.document !== _document.value) {
 _document.value = result.document
 _documentVersion.value += 1L
 }
 _cursor.value = result.cursor
 _selection.value = result.selection
 _lastOutcome.value = result.outcome
 textContextMenu.applyOutcome(result.outcome, result.selection, press)
 logger.debug(
 TAG,
 "selLifecycle signal outcome=${result.outcome::class.simpleName} " +
 "collapsed=${result.selection.isCollapsed} request=${textContextMenu.request.value}"
 )
 logPromotionFailureIfAny(result.outcome)
 logPromotionSuccessIfAny(result.outcome, previousDocument, result.document)
 logStructuralFailureIfAny(result.outcome)
 logPageCountChangeIfAny(previousDocument, result.document)
 logMoveCursorCoordinateUnresolvableIfAny(result.outcome)
 logImeRelevantOutcomeIfAny(result.outcome)
 // 모든 mutation / Undo / Redo / RollbackToSnapshot dispatch 결과의 UndoStack 변동을 반영.
 sampleUndoAvailability()
 // Undo / Redo 가 낸 되돌림 지점을 단발 요청으로 하향 — RollbackToSnapshot 등 그 외
 // 명령은 revealTarget 이 언제나 null 이라 본 블록이 발화하지 않는다.
 result.revealTarget?.let { target ->
 _revealRequest.value = RevealRequest(++revealSequence, target)
 }
 }

 /**
 * [ExecutionOutcome.OverlayAdded] 안의 [OverlayAddResult.PromotionFailed] 를 관측성 채록.
 *
 * 모든 dispatch 결과가 정확 1회 통과하는 [applyResult] 착지점에서 호출되어 무손실 채록을
 * 보장한다. invariant 위반이 원인인 경우 [invariantIdOrNull] 로 invariant ID 를 함께 남겨
 * 실기기 재현 시 logcat 판별을 돕는다.
 */
 private fun logPromotionFailureIfAny(outcome: ExecutionOutcome) {
 val failed = (outcome as? ExecutionOutcome.OverlayAdded)?.result
 as? OverlayAddResult.PromotionFailed ?: return
 logger.error(
 TAG,
 "AddOverlay promotion failed: invariantId=${failed.cause.invariantIdOrNull ?: "non-invariant"}, " +
 "message=${failed.cause.message}",
 failed.cause
 )
 }

 /**
 * 격상 **성공** ([OverlayAddResult.PromotedAndAdded]) 관측성 채록.
 *
 * [logPromotionFailureIfAny] 와 대칭인 성공 축 채록으로, [applyResult] 착지점에서 모든
 * dispatch 결과가 정확 1회 통과하며 무손실 채록을 보장한다. 격상 전/후 시각 슬롯 인덱스를
 * 함께 남겨 실기기 재현 시 페이지 재배치 여부를 logcat 만으로 판별할 수 있게 한다.
 *
 * @param previousDocument 격상 직전 [Document] — [applyResult] 진입 시점 캡처 (덮어쓰기 전).
 * @param resultDocument [EditorResult.document] — 격상 직후 [Document].
 */
 private fun logPromotionSuccessIfAny(
 outcome: ExecutionOutcome,
 previousDocument: Document,
 resultDocument: Document
 ) {
 val promotedPageId = ((outcome as? ExecutionOutcome.OverlayAdded)?.result
 as? OverlayAddResult.PromotedAndAdded)?.promotedPageId ?: return
 val slotBefore = previousDocument.pages.indexOfFirst { it.id == promotedPageId }
 val slotAfter = resultDocument.pages.indexOfFirst { it.id == promotedPageId }
 logger.info(
 TAG,
 "AddOverlay promotion succeeded: promotedPageId=$promotedPageId, " +
 "slotBefore=$slotBefore, slotAfter=$slotAfter"
 )
 }

 /**
 * 페이지 구조 명령([EditorCommand.DeletePage]) 의 atomic transaction 실패를 관측성 채록.
 *
 * [logPromotionFailureIfAny] 와 같은 [applyResult] 단일 착지점에서 호출되어 무손실 채록을
 * 보장한다. [ExecutionOutcome.OverlayAdded] 안의 [OverlayAddResult.PromotionFailed] 는
 * 그쪽이 이미 전담하므로 본 함수는 다루지 않는다 — 최상위 outcome
 * [ExecutionOutcome.DeletePageFailed] 만 대상이다. invariant 위반이 원인인 경우
 * [invariantIdOrNull] 로 invariant ID 를 함께 남긴다.
 */
 private fun logStructuralFailureIfAny(outcome: ExecutionOutcome) {
 val (label, cause) = when (outcome) {
 is ExecutionOutcome.DeletePageFailed -> "DeletePage" to outcome.cause
 else -> return
 }
 logger.error(
 TAG,
 "$label failed: invariantId=${cause.invariantIdOrNull ?: "non-invariant"}, " +
 "message=${cause.message}",
 cause
 )
 }

 /**
 * 페이지 구조(PermanentPage / EphemeralPage 구성) 전이를 효과 기반으로 관측성 채록.
 *
 * 발화 조건은 명령 종류가 아니라 **`(PermanentPage 수, EphemeralPage 수, PermanentPage 문단 수
 * 합계)` 3중의 변화**다 — 총수([Document.pages] 크기) 비교로는 PermanentPage −1 ∧
 * EphemeralPage +1 처럼 두 수의 증감이 상쇄돼 총수가 불변인 경계에서 무채록이 되어 버리기
 * 때문이다. 튜플 조건은 그 경계를 포함하면서, 타이핑으로 유발되는 EphemeralPage 자동
 * 생성/소멸(DeletePage dispatch 없이 [EditorCommand.InsertText] 만으로도 발생)까지
 * 함께 잡아낸다 — 명령 기반 채록보다 관측 대상이 넓다.
 *
 * 문단 수 합계는 [PermanentPage] 만 대상으로 한다([EphemeralPage] 는 자신의 flow 를 갖지
 * 않고 owner [PermanentPage] 의 flow 구간을 참조할 뿐이라 이중 계산을 막는다) —
 * PermanentPage 수/EphemeralPage 수가 둘 다 무변화라도 문단 병합([EditorCommand.DeleteBackward]
 * 의 `BackspaceImpact.MergeWithPreviousParagraph`)은 [ExecutionOutcome.Success] 로만
 * 보고되어 outcome 갈래 신설 없이는 식별할 수 없다 — 이 파생 신호가 유일한 무표면 관측
 * 경로다.
 *
 * @param previousDocument [applyResult] 진입 시점 캡처 (result.document 로 덮어쓰기 전).
 * @param resultDocument [EditorResult.document] — dispatch 직후 [Document].
 */
 private fun logPageCountChangeIfAny(previousDocument: Document, resultDocument: Document) {
 val previousPermanent = previousDocument.pages.count { it is PermanentPage }
 val previousEphemeral = previousDocument.pages.count { it is EphemeralPage }
 val resultPermanent = resultDocument.pages.count { it is PermanentPage }
 val resultEphemeral = resultDocument.pages.count { it is EphemeralPage }
 val previousParagraphTotal = previousDocument.pages.sumOf { page ->
 if (page is PermanentPage) page.flow.paragraphs.size else 0
 }
 val resultParagraphTotal = resultDocument.pages.sumOf { page ->
 if (page is PermanentPage) page.flow.paragraphs.size else 0
 }
 if (previousPermanent == resultPermanent &&
 previousEphemeral == resultEphemeral &&
 previousParagraphTotal == resultParagraphTotal
 ) return
 logger.info(
 TAG,
 "Page structure changed: total ${previousDocument.pages.size} -> ${resultDocument.pages.size}, " +
 "permanent $previousPermanent -> $resultPermanent, ephemeral $previousEphemeral -> $resultEphemeral, " +
 "paragraphs $previousParagraphTotal -> $resultParagraphTotal"
 )
 }

 /**
 * [EditorCommand.MoveCursor]`(CursorTarget.Coordinate(..))` 의 target 이 hitTestText 로
 * 매핑되지 않아 [ExecutionOutcome.NoOp] 로 귀결된 경우만 골라 관측성 채록.
 *
 * NoOp 전반을 채록 대상으로 넓히면 고빈도(빈 InsertText / 빈 UndoStack 등)로 노이즈가
 * 커지므로, [isMoveCursorCoordinateUnresolvable] 로 판별되는 한 갈래만 채록한다 — 같은
 * [EditorCommand.MoveCursor] 라도 `CursorTarget.Direction` 의 미지원 조합(Word/Paragraph/Page
 * granularity 등) NoOp 은 방향키 조작마다 반복 발생할 수 있어 [MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON]
 * 이라는 다른 reason 문자열을 쓰고, 본 함수는 그 갈래를 채록하지 않는다. 이 NoOp 은 활성
 * selection 이 있으면 cursor 를 그 시작점으로 옮긴다(채록 라벨은 불변) — 탭은 됐는데 커서가
 * 찍은 지점에 배치되지 않는 회귀를 logcat 만으로 판별하기 위한 채록이다.
 */
 private fun logMoveCursorCoordinateUnresolvableIfAny(outcome: ExecutionOutcome) {
 if (!outcome.isMoveCursorCoordinateUnresolvable()) return
 logger.info(TAG, "MoveCursor(Coordinate) unresolvable — tap landed outside resolvable content")
 }

 /**
 * IME 조합 경로 진단을 목적으로 유의미한 no-op([ExecutionOutcome.BackspaceNoOp] /
 * [ExecutionOutcome.NoOp])을 debug 채록 — 조합 중 Backspace/Enter 가 모델에 아무 변화도
 * 못 일으켰는데 IME 는 그 사실을 모르는 경계(버퍼↔모델 스큐)를 logcat 만으로 판별하기 위한
 * 채록이다. 채록 라벨은 "Model no-op" 처럼 갈래 중립적으로 남긴다 — 실제로는 IME 조합과
 * 무관한 갈래(예: `"Element not found"` / `"Page not found"` 류의 element·page lookup 실패)
 * 도 함께 걸리기 때문에, 라벨 자체에 "IME" 를 못박으면 그 실패들까지 IME 스큐로 오진하게
 * 된다.
 *
 * 아래는 고빈도로 반복 발생해 신호 대 잡음비를 해치므로 채록에서 제외한다:
 * - [isMoveCursorCoordinateUnresolvable] 로 판별되는 갈래 — [logMoveCursorCoordinateUnresolvableIfAny]
 *   가 이미 info 로 담당한다 (갈래 분리, 이중 채록 방지).
 * - [MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON] — 방향키(`CursorTarget.Direction`)의 미지원
 *   조합 NoOp 은 방향키를 누르고 있는 동안 반복 조작마다 발생해 고빈도다.
 * - [INSERT_TEXT_EMPTY_REASON] — 빈 [EditorCommand.InsertText] 는 IME 조합 흐름에서
 *   고빈도로 발생한다.
 */
 private fun logImeRelevantOutcomeIfAny(outcome: ExecutionOutcome) {
 val reason = when (outcome) {
 is ExecutionOutcome.BackspaceNoOp -> outcome.reason
 is ExecutionOutcome.NoOp -> outcome.reason
 else -> return
 }
 if (outcome.isMoveCursorCoordinateUnresolvable()) return
 if (reason == MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON) return
 if (reason == INSERT_TEXT_EMPTY_REASON) return
 logger.debug(TAG, "Model no-op: reason=$reason")
 }
}

/** [CursorTarget.Direction] 이 수직 이동(위/아래)인지 — [EditorViewModel.dispatch] Phase 2b 판정식. */
private fun CursorTarget.Direction.isVerticalMove(): Boolean =
 direction == MoveDirection.Up || direction == MoveDirection.Down

/**
 * 순수 함수 — 수직 [CursorTarget.Direction] 을 실은 [EditorCommand.MoveCursor] /
 * [EditorCommand.ExtendSelection] 에만 [goalX] 를 주입하고 명령 종류를 보존한다. 그 외
 * command 는 항등(같은 인스턴스 그대로 반환).
 *
 * [EditorViewModel.dispatch] Phase 2b 가 `verticalGoal` 슬롯이 유효할 때만 호출한다 —
 * goal X 없음/무효 슬롯 경로는 이 함수를 거치지 않는다.
 */
internal fun injectGoalX(command: EditorCommand, goalX: Long): EditorCommand = when (command) {
 is EditorCommand.MoveCursor ->
 (command.target as? CursorTarget.Direction)?.takeIf { it.isVerticalMove() }
 ?.let { command.copy(target = it.copy(goalXInContent = goalX)) } ?: command
 is EditorCommand.ExtendSelection ->
 (command.target as? CursorTarget.Direction)?.takeIf { it.isVerticalMove() }
 ?.let { command.copy(target = it.copy(goalXInContent = goalX)) } ?: command
 else -> command
}

/** 누른 점을 싣는 명령(단어 · 단위 선택)이면 그 점 — Caret 메뉴의 element 붙여넣기 위치. */
private fun EditorCommand.caretPressOrNull(): CaretPress? = when (this) {
 is EditorCommand.SelectWordAt -> CaretPress(pageId, pointPageLocal)
 is EditorCommand.SelectTextUnitAt -> CaretPress(pageId, pointPageLocal)
 else -> null
}
