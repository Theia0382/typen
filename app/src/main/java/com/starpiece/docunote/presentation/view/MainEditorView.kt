package com.starpiece.docunote.presentation.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.text.InputType
import android.util.AttributeSet
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.OverScroller
import android.widget.PopupWindow
import androidx.core.content.ContextCompat
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel

/**
 * 메인 편집 캔버스 View (MVP Phase 1)
 *
 * 책임:
 * - 문서 렌더링 (RenderingPipeline 사용)
 * - 터치 이벤트 처리 (탭 → 커서 이동, 스크롤)
 * - 뷰포트 관리 (스크롤 위치)
 *
 * MVP Phase 1 간소화:
 * - 기본 터치 이벤트만 (탭, 세로 스크롤)
 * - 줌 기능 없음
 * - 제스처 감지 없음 (Phase 2: GestureDetector 사용)
 *
 * Phase 2 확장:
 * - 손글씨 입력 모드
 * - Pinch-to-zoom 제스처
 * - 드래그 선택
 * - GestureDetector 사용
 *
 * Phase 3 최적화:
 * - 더블 버퍼링
 * - Hardware acceleration
 * - 120Hz 최적화
 *
 * Phase 3 EditorViewModel 분해 (DOCUNOTE-64 Stage 5):
 * - EditorViewModel 대신 specialized ViewModels 직접 주입
 * - setup() 메서드로 ViewModel 초기화
 * - CursorViewModel: 커서 이동 및 터치 처리
 * - RenderingViewModel: 렌더링 요청
 * - ParagraphViewModel: 선택 영역 관리
 *
 * 사용 예시:
 * ```xml
 * <com.starpiece.docunote.presentation.viewmodel.view.MainEditorView
 *     android:id="@+id/main_editor_view"
 *     android:layout_width="match_parent"
 *     android:layout_height="match_parent" />
 * ```
 *
 * Activity에서 setup():
 * ```kotlin
 * mainEditorView.setup(
 *     cursor = cursorViewModel,
 *     rendering = renderingViewModel,
 *     paragraph = paragraphViewModel
 * )
 * ```
 *
 * @property cursorViewModel 커서 관리 ViewModel
 * @property renderingViewModel 렌더링 관리 ViewModel
 * @property paragraphViewModel 단락 관리 ViewModel (선택 영역 포함)
 * @property viewModel 편집 ViewModel (Deprecated - Phase 3 호환성 유지용)
 */
class MainEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val TAG = "MainEditorView"
    }

    // ===== Phase 3 Specialized ViewModels (DOCUNOTE-64 Stage 5) =====
    /**
     * 커서 관리 ViewModel
     */
    private var cursorViewModel: CursorViewModel? = null

    /**
     * 렌더링 관리 ViewModel
     */
    private var renderingViewModel: RenderingViewModel? = null

    /**
     * 단락 관리 ViewModel
     */
    private var paragraphViewModel: ParagraphViewModel? = null

    /**
     * ViewModel (Activity에서 설정)
     *
     * Deprecated: Phase 3에서 specialized ViewModels로 대체됨
     * 호환성 유지를 위해 남겨둠 (Phase 3 전환 기간 동안)
     */
    @Deprecated("Use setup(cursor, rendering, paragraph) instead", ReplaceWith("setup(cursor, rendering, paragraph)"))
    var viewModel: EditorViewModel? = null
        set(value) {
            field = value
            // ViewModel 변경 시 초기화
            // DOCUNOTE-58 Phase 3.3: State Machine 상태 관찰은 Activity에서 처리
            invalidate()
        }

    /**
     * Specialized ViewModels 설정 (DOCUNOTE-64 Stage 5)
     *
     * Phase 3 EditorViewModel 분해:
     * - EditorViewModel 대신 specialized ViewModels 직접 주입
     * - Activity에서 onCreate() 시점에 호출
     *
     * @param cursor 커서 관리 ViewModel
     * @param rendering 렌더링 관리 ViewModel
     * @param paragraph 단락 관리 ViewModel
     */
    fun setup(
        cursor: CursorViewModel,
        rendering: RenderingViewModel,
        paragraph: ParagraphViewModel
    ) {
        this.cursorViewModel = cursor
        this.renderingViewModel = rendering
        this.paragraphViewModel = paragraph
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "setup() - Specialized ViewModels configured")
        }
        invalidate()
    }

    /**
     * 렌더링 파이프라인 (Activity에서 설정)
     */
    var renderingPipeline: RenderingPipeline? = null
        set(value) {
            field = value
            invalidate()
        }

    /**
     * 더블탭 콜백 (Activity에서 설정)
     *
     * 더블탭 시 키보드를 표시하기 위한 콜백입니다.
     */
    var onDoubleTapListener: (() -> Unit)? = null

    /**
     * InputHandlerManager 참조 (Phase 2 손글씨 모듈)
     */
    private var inputHandlerManager: com.starpiece.docunote.presentation.input.InputHandlerManager? = null

    // ===== DOCUNOTE-61: PopupWindow 참조 추가 =====
    /**
     * Context Menu PopupWindow 참조
     *
     * PopupMenu 대신 PopupWindow를 사용하여 ANR 문제 해결 (DOCUNOTE-61)
     * - PopupMenu: Anchor 기반 위치 지정만 가능 → ANR 발생
     * - PopupWindow: 절대 좌표 지정 가능 → 정상 동작
     */
    private var currentPopupWindow: PopupWindow? = null

    // 스크롤 관리
    private val scroller = OverScroller(context)
    private var scrollY: Float = 0f
    private var lastTouchY: Float = 0f

    // 뷰포트 (화면 영역)
    private val viewport: Rect = Rect(0, 0, 0, 0)

    // 더블탭 감지
    private var lastTapTime: Long = 0L

    // ===== DOCUNOTE-33: 선택 영역 기능 추가 =====

    /**
     * 선택 모드 플래그
     *
     * true: 사용자가 Long Press로 선택 모드 진입 → Drag로 선택 영역 확장
     * false: 일반 편집 모드 → 터치로 커서 이동, 스크롤
     */
    private var isSelecting = false

    /**
     * GestureDetector (선택 영역 제스처 감지)
     *
     * Long Press, Single Tap 감지에 사용됩니다.
     */
    private val gestureDetector = GestureDetector(context, SelectionGestureListener())

    /**
     * 헤더 높이 (픽셀)
     *
     * toolbar_editor_top 레이아웃의 높이를 고려한 값입니다.
     * dimens.xml의 header_height 리소스에서 동적으로 로드합니다.
     *
     * 이전 방식: 하드코딩된 96f (density 1.0 기준, 다른 DPI에서 부정확)
     * 현재 방식: resources.getDimension(R.dimen.header_height)으로 DPI 독립적
     */
    private val headerHeightPx: Float by lazy {
        resources.getDimension(R.dimen.header_height)
    }

    /**
     * 더블탭 감지 임계값 (밀리초)
     *
     * integers.xml의 double_tap_threshold_ms 리소스에서 동적으로 로드합니다.
     *
     * 이전 방식: 하드코딩된 300L (변경 시 코드 수정 필요)
     * 현재 방식: resources.getInteger(R.integer.double_tap_threshold_ms)로 리소스 관리
     *
     * lazy 델리게이트 사용 이유:
     * - Context(resources)가 초기화되기 전에 접근하는 것을 방지
     * - Thread-safe 보장
     * - 첫 사용 시점에만 리소스 로드
     */
    private val doubleTapThresholdMs: Long by lazy {
        context.resources.getInteger(R.integer.double_tap_threshold_ms).toLong()
    }

    // DOCUNOTE-58 Step 4: State Machine 상태 (캐시)
    private var currentSelectionState: com.starpiece.docunote.ui.selection.SelectionState =
        com.starpiece.docunote.ui.selection.SelectionState.None

    // DOCUNOTE-58 Phase 3.3: Handler 폴링 제거 - Activity lifecycleScope로 대체
    // Handler 참조 삭제됨 (더 이상 필요 없음)

    init {
        // View 설정
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true  // 터치 이벤트를 받기 위해 필수
    }

    /**
     * Context Menu 표시 (DOCUNOTE-58 Phase 3.3 - Public API)
     *
     * Activity에서 SelectionState.Range 상태 변경 시 호출됩니다.
     * State Machine이 계산한 정확한 위치에 Context Menu를 표시합니다.
     *
     * Phase 3.3 개선:
     * - Handler 폴링 제거
     * - Activity lifecycleScope에서 StateFlow collect
     * - MainEditorView는 렌더링만 담당 (책임 분리)
     *
     * @param state Range 상태 (bounds 정보 포함)
     */
    fun showContextMenu(state: com.starpiece.docunote.ui.selection.SelectionState.Range) {
        val vm = viewModel ?: run {
            Log.w(TAG, "showContextMenu: ViewModel not available")
            return
        }

        // 상태 캐시 업데이트
        currentSelectionState = state

        // Context Menu 높이 (임시 값, 실제 Menu 높이로 대체 필요)
        val menuHeight = 48f * resources.displayMetrics.density

        // State Machine이 계산한 Menu 위치
        val menuPosition = state.calculateMenuPosition(menuHeight)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "showContextMenu: position=(${menuPosition.x}, ${menuPosition.y}), bounds=${state.bounds}")
        }

        // Context Menu 표시
        showSelectionContextMenu(menuPosition.x, menuPosition.y)

        // 화면 갱신 (Selection Highlight, Handles 반영)
        invalidate()
    }

    /**
     * Context Menu 숨김 (DOCUNOTE-58 Phase 3.3 - Public API)
     *
     * Activity에서 None, Collapsed, Hidden 상태 변경 시 호출됩니다.
     * PopupWindow를 dismiss하고 화면을 갱신합니다.
     *
     * Phase 3.3 개선:
     * - Handler 폴링 제거
     * - Activity lifecycleScope에서 StateFlow collect
     *
     * DOCUNOTE-61:
     * - PopupMenu 대신 PopupWindow dismiss
     *
     * @param state 현재 SelectionState (None, Collapsed, Hidden)
     */
    fun hideContextMenu(state: com.starpiece.docunote.ui.selection.SelectionState? = null) {
        // PopupWindow dismiss
        currentPopupWindow?.dismiss()
        currentPopupWindow = null

        // 상태 캐시 업데이트 (선택 사항)
        if (state != null) {
            currentSelectionState = state
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "hideContextMenu: PopupWindow dismissed")
        }

        // 화면 갱신
        invalidate()
    }


    /**
     * InputHandlerManager 설정 (Phase 2 손글씨 모듈)
     *
     * EditorActivity에서 호출하여 InputHandlerManager를 연결합니다.
     *
     * @param manager InputHandlerManager 인스턴스
     */
    fun setInputHandlerManager(manager: com.starpiece.docunote.presentation.input.InputHandlerManager) {
        this.inputHandlerManager = manager
    }

    /**
     * onDraw - 문서 렌더링 (하이브리드 패턴 Phase 1.5)
     *
     * RenderingPipeline을 사용하여 문서를 렌더링합니다.
     *
     * 하이브리드 패턴 (Phase 1.5):
     * - Document 렌더링: RenderingPipeline에 위임 (renderDocumentOnly)
     * - IME 상태 렌더링: MainEditorView에서 직접 제어 (renderIMEState)
     * - 렌더링 순서: Document → Composing 텍스트 → 커서 (일관된 UX)
     *
     * MVP Phase 1:
     * - 배경 흰색
     * - 스크롤 적용 (translate)
     *
     * Phase 2 개선:
     * - PositionCalculator에 Viewport 정보 제공
     *
     * Phase 2+:
     * - 더블 버퍼링
     * - Dirty region 추적
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // ViewModel 또는 RenderingPipeline이 없으면 빈 화면
        val vm = viewModel ?: return
        val pipeline = renderingPipeline ?: return

        // 배경 그리기
        canvas.drawColor(ContextCompat.getColor(context, R.color.background_editor))

        // 스크롤 적용 + 헤더 오프셋
        // 헤더 높이만큼 아래로 이동하여 텍스트가 헤더에 가려지지 않도록 함
        canvas.save()
        val translateY = headerHeightPx - scrollY
        if (BuildConfig.DEBUG) {
            Log.d("MainEditorView", "Applying canvas.translate(0f, $translateY) - HEADER=$headerHeightPx, scrollY=$scrollY")
        }
        canvas.translate(0f, translateY)

        // 문서 렌더링 (Facade 메서드 사용 - DOCUNOTE-70 Phase 1-2)
        val document = vm.getDocument()

        // 디버깅: 렌더링할 텍스트 확인
        val totalText = document.sections.flatMap { it.paragraphs }
            .flatMap { it.runs }
            .joinToString("") { it.text }
        val paragraphCount = document.sections.sumOf { it.paragraphs.size }
        if (BuildConfig.DEBUG) {
            Log.d("MainEditorView", "onDraw() - Paragraphs=$paragraphCount, Text='$totalText'")
        }

        // === 렌더링 순서 (Z-Order: 낮음 → 높음) ===

        // 1. Document 렌더링 (Pipeline에 위임)
        //    Phase 3: LayerManager + CompositeRenderer 사용 (있는 경우)
        //    - 용지 배경 (흰색 A4)
        //    - 텍스트 레이어 (Run)
        //    - 완성된 손글씨 레이어 (DrawingElement)
        //    - 실시간 스트로크 (HandwritingLayer에서 처리)
        //    DOCUNOTE-33: 선택 영역 렌더링 추가
        //    Phase 6: State Machine API 사용 (Facade 메서드 - DOCUNOTE-70 Phase 1-2)
        val selection = vm.getCurrentSelection()

        pipeline.renderDocumentOnly(
            canvas = canvas,
            document = document,
            getParagraphBounds = { paragraph ->
                vm.getParagraphBounds(paragraph)
            },
            selection = selection  // Phase 6: State Machine SSoT
        )

        // 2. IME 상태 렌더링 (View가 직접 제어)
        //    - Composing 텍스트 (한글 조합 중)
        //    - 커서 (항상 최상단)
        renderIMEState(canvas, vm)

        // 3. 커서 렌더링 (DOCUNOTE-63 Stage 4: SSoT 재설계)
        //    - TextEditorEngine 기반 커서 위치 조회
        //    - SelectionState 기반 표시 여부 결정
        val selectionState = vm.selectionStateFlow.value
        pipeline.cursorRenderer.render(
            canvas = canvas,
            selectionState = selectionState,
            viewModel = vm
        )

        canvas.restore()
    }

    /**
     * IME 관련 상태 렌더링 (Composing 텍스트만)
     *
     * DOCUNOTE-63 Stage 4 변경:
     * - 커서 렌더링은 CursorRenderer로 이동 (SSoT 재설계)
     * - 이 메서드는 Composing 텍스트만 렌더링
     *
     * 하이브리드 패턴 (Phase 1.5):
     * - 일시적인 사용자 입력 상태를 화면에 표시
     * - Document 렌더링과 분리하여 책임 명확화
     *
     * 책임:
     * - IME composing 텍스트 렌더링 (한글 조합 중)
     *
     * @param canvas 렌더링 대상 Canvas
     * @param vm EditorViewModel
     */
    private fun renderIMEState(canvas: Canvas, vm: EditorViewModel) {
        // Composing 텍스트 렌더링 (있는 경우)
        renderComposingText(canvas, vm)
    }

    /**
     * Composing 텍스트 렌더링 (한글 조합 중인 텍스트)
     *
     * IME에서 한글 조합 중일 때 커서 위치에 실시간으로 표시합니다.
     * Phase 1.5: TextRenderer에 위임하여 관심사 분리
     *
     * DOCUNOTE-63 Stage 4:
     * - 커서 위치 계산은 CursorRenderer가 담당
     * - Composing 텍스트 width 반환 제거 (사용처 없음)
     *
     * @param canvas 렌더링 대상 Canvas
     * @param vm EditorViewModel
     */
    private fun renderComposingText(canvas: Canvas, vm: EditorViewModel) {
        val composingText = vm.viewState.value.composingText
        if (composingText.isEmpty()) {
            return
        }

        val cursorPos = vm.viewState.value.cursorPosition ?: return

        // 커서 위치의 화면 좌표 계산 (MainEditorView의 책임)
        val cursorScreenPos = getCursorScreenPosition(cursorPos, vm) ?: return

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Composing text BEFORE render: '$composingText', cursorPos=(run='${cursorPos.run?.text}', offset=${cursorPos.offset})")
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Composing text screen position: x=${cursorScreenPos.x}, y=${cursorScreenPos.y}")
        }

        // ✅ TextRenderer에 위임 (올바른 책임 분리)
        val textRenderer = renderingPipeline?.textRenderer ?: return
        val currentFormat = vm.viewState.value.currentFormat

        textRenderer.renderComposingText(
            canvas = canvas,
            text = composingText,
            format = currentFormat,
            x = cursorScreenPos.x,
            y = cursorScreenPos.y,
            showUnderline = true  // MS Word 스타일 밑줄
        )

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Composing text rendered")
        }
    }

    /**
     * DOCUNOTE-63 Stage 4: renderCursor() 및 measureComposingTextWidth() 제거
     *
     * 커서 렌더링은 CursorRenderer가 직접 담당합니다 (SSoT 재설계).
     * Composing 텍스트 너비 측정은 더 이상 필요하지 않습니다.
     */

    /**
     * 커서의 화면 좌표 계산
     *
     * DocumentPosition으로부터 화면 픽셀 좌표를 계산합니다.
     *
     * Phase 2 개선 (방안 C - Clean Architecture 완성):
     * - TextRenderer.measureWidthPixel() 사용으로 Paint 생성 제거
     * - Clean Architecture 100% 준수
     * - MainEditorView는 좌표 조합만 담당
     *
     * @param cursorPos 커서의 DocumentPosition
     * @param vm EditorViewModel
     * @return 화면 좌표 (ScreenCoordinate) 또는 null
     */
    private fun getCursorScreenPosition(
        cursorPos: com.starpiece.docunote.domain.layout.model.DocumentPosition,
        vm: EditorViewModel
    ): com.starpiece.docunote.domain.layout.model.ScreenCoordinate? {
        // TextRenderer 참조 확인
        val textRenderer = renderingPipeline?.textRenderer ?: run {
            Log.w(TAG, "getCursorScreenPosition: textRenderer not available")
            return null
        }

        // Paragraph bounds 조회 (EMU 좌표)
        val paragraphBounds = vm.getParagraphBounds(cursorPos.paragraph)
        if (paragraphBounds.isEmpty()) {
            Log.w(TAG, "getCursorScreenPosition: paragraph bounds is empty")
            return null
        }

        // Paragraph 시작 위치 (EMU → 픽셀)
        val dpi = resources.displayMetrics.densityDpi.toFloat()
        val paragraphStartX = com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(
            paragraphBounds.left, dpi
        )

        // ✅ 방안 C: RenderingPipeline의 baseline 계산 메서드 사용
        val finalBaselineY = vm.getBaselineY(cursorPos.paragraph) ?: run {
            Log.w(TAG, "getCursorScreenPosition: baseline not found in cache, calculating")
            vm.calculateBaselineY(cursorPos.paragraph)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "getCursorScreenPosition: paragraphStartX=$paragraphStartX, baselineY=$finalBaselineY (from cache=${vm.getBaselineY(cursorPos.paragraph) != null})")
        }

        // 🔧 수정: Paragraph의 모든 Run 폭을 누적 계산
        // 이전 문제: targetRun만 계산 → 커서 이전 Run들의 폭이 누락됨
        // 예: "한"글|  → "한"(44.0px) + "글"(44.0px) = 88.0px 위치에 커서
        var accumulatedWidth = 0f
        val targetRun = cursorPos.run

        // Paragraph의 모든 Run을 순회하며 폭 계산
        // ✅ Phase 2 개선: TextRenderer.measureWidthPixel() 사용
        for (run in cursorPos.paragraph.runs) {
            if (run === targetRun) {
                // 커서가 이 Run 내부에 있음 → offset까지만 계산
                if (cursorPos.offset > 0 && cursorPos.offset <= run.text.length) {
                    val textBeforeCursor = run.text.substring(0, cursorPos.offset)
                    val textWidth = textRenderer.measureWidthPixel(run, textBeforeCursor)
                    accumulatedWidth += textWidth
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "getCursorScreenPosition: targetRun='${run.text}', offset=${cursorPos.offset}, textBeforeCursor='$textBeforeCursor', width=$textWidth")
                    }
                } else {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "getCursorScreenPosition: targetRun='${run.text}', offset=${cursorPos.offset}, no text before cursor")
                    }
                }
                break  // 여기서 종료 (커서 이후 Run은 계산 안 함)
            } else {
                // 커서 이전 Run → 전체 폭 누적
                val runWidth = textRenderer.measureWidthPixel(run, run.text)
                accumulatedWidth += runWidth
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "getCursorScreenPosition: processing previous Run='${run.text}', width=$runWidth, accumulated=$accumulatedWidth")
                }
            }
        }

        val finalX = paragraphStartX + accumulatedWidth

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "getCursorScreenPosition: FINAL position - x=$finalX (paragraphStart=$paragraphStartX + accumulated=$accumulatedWidth), y=$finalBaselineY")
        }

        return com.starpiece.docunote.domain.layout.model.ScreenCoordinate(
            x = finalX,
            y = finalBaselineY  // 이전: paragraphStartY → 현재: baselineY from cache
        )
    }

    /**
     * onTouchEvent - 터치 이벤트 처리
     *
     * MVP Phase 1:
     * - ACTION_DOWN: 스크롤 중단, 터치 위치 저장
     * - ACTION_UP: 탭 이벤트 처리 (커서 이동)
     * - ACTION_MOVE: 세로 스크롤
     *
     * Phase 2:
     * - InputHandlerManager 우선 호출 (손글씨 입력 지원)
     * - 손글씨 모드에서는 InputHandler가 처리
     * - 텍스트 모드에서는 기존 커서 이동 로직 실행
     *
     * DOCUNOTE-33 (Phase 2):
     * - GestureDetector로 Long Press, Single Tap 감지
     * - Long Press → 선택 모드 시작
     * - Drag → 선택 영역 업데이트
     * - Single Tap (선택 모드일 때) → 선택 해제
     *
     * Phase 2+:
     * - Pinch-to-zoom 제스처
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "onTouchEvent() - action=${event.action}, x=${event.x}, y=${event.y}, scrollY=$scrollY, isSelecting=$isSelecting")
        }

        // DOCUNOTE-33: GestureDetector에 이벤트 전달 (Long Press, Single Tap 감지)
        gestureDetector.onTouchEvent(event)

        // Phase 2: ViewModel을 통한 간접 접근 (MVVM 패턴 완성)
        viewModel?.let { vm ->
            if (vm.handleTouchEvent(event)) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Touch event handled by ViewModel")
                }
                return true
            }
        }

        // DOCUNOTE-33: 선택 모드 터치 이벤트 처리
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "ACTION_DOWN detected - x=${event.x}, y=${event.y}")
                }
                // 스크롤 중단
                scroller.forceFinished(true)

                // 터치 위치 저장
                lastTouchY = event.y
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (isSelecting) {
                    // 선택 모드: 선택 영역 업데이트 (DOCUNOTE-58 Step 4)
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "ACTION_MOVE in selection mode - updating selection via State Machine")
                    }
                    val vm = viewModel ?: return true

                    // DOCUNOTE-58 Step 4: State Machine 기반 Drag Update
                    // TODO: 실제 newStart, newEnd 계산 (PositionCalculator 사용)
                    // 현재는 임시 구현 (Phase 3에서 정확한 계산 추가)
                    val currentPos = android.graphics.PointF(event.x, event.y)
                    vm.handleStateMachineDragUpdate(0, 10) // 임시 offset

                    invalidate()  // 화면 갱신
                    return true
                } else {
                    // 편집 모드: 세로 스크롤 (단일 터치만)
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "ACTION_MOVE in edit mode - scrolling")
                    }
                    if (event.pointerCount == 1) {
                        val deltaY = event.y - lastTouchY
                        handleScroll(deltaY)
                        lastTouchY = event.y
                        return true
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isSelecting) {
                    // 선택 모드 종료 (DOCUNOTE-58 Step 4)
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "ACTION_UP/CANCEL in selection mode - ending drag via State Machine")
                    }
                    isSelecting = false

                    // DOCUNOTE-58 Step 4: State Machine 기반 Drag End
                    if (event.action == MotionEvent.ACTION_UP) {
                        val vm = viewModel
                        if (vm != null) {
                            // TODO: 실제 finalStart, finalEnd 계산 (Phase 3)
                            // 현재는 임시 구현
                            vm.handleDragEnd(0, 10) // 임시 offset

                            // Context Menu는 observeSelectionState()에서 자동 표시됨
                            if (BuildConfig.DEBUG) {
                                Log.d(TAG, "Drag End completed → Context Menu will be shown (SSoT)")
                            }
                        }
                    }

                    invalidate()
                    return true
                } else {
                    // 편집 모드: 기존 탭 처리 로직 유지 (더블탭 감지)
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "ACTION_UP detected - x=${event.x}, y=${event.y}")
                    }

                    // 더블탭 감지
                    val currentTime = System.currentTimeMillis()
                    val isDoubleTap = (currentTime - lastTapTime) < doubleTapThresholdMs
                    lastTapTime = currentTime

                    if (isDoubleTap) {
                        // 더블탭: 키보드 표시 콜백 호출
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Double-tap detected: invoking callback")
                        }
                        onDoubleTapListener?.invoke()
                    } else {
                        // 싱글탭: 커서 이동 (GestureDetector.onSingleTapConfirmed에서도 처리됨)
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Single-tap detected: moving cursor")
                        }
                        handleTap(event.x, event.y)
                    }

                    performClick() // 접근성 지원
                    return true
                }
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "onTouchEvent() returning super")
        }
        return super.onTouchEvent(event)
    }

    /**
     * performClick - 접근성 지원
     */
    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    /**
     * 탭 이벤트 처리 (DOCUNOTE-58 Step 4 개선)
     *
     * 터치한 위치로 커서를 이동합니다.
     * Phase 2: State Machine 통합으로 상태 전이 기반 처리
     *
     * @param screenX 화면 X 좌표 (픽셀)
     * @param screenY 화면 Y 좌표 (픽셀, 스크롤 오프셋 적용됨)
     */
    private fun handleTap(screenX: Float, screenY: Float) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "handleTap() called at ($screenX, $screenY)")
        }

        // DOCUNOTE-63 Stage 3: SSoT 기반 Tap 처리
        viewModel?.let { vm ->
            val tapOffset = android.graphics.PointF(screenX, screenY)
            vm.handleTap(tapOffset)
        }

        // 명시적 UI 업데이트 (State Machine 전이 후 즉시 반영)
        invalidate()
    }

    /**
     * 현재 ViewportState 생성 (Phase 2)
     *
     * 호출 시점의 정확한 viewport 상태를 캡처하여 반환합니다.
     * PositionCalculator의 Stateless hitTest 호출에 사용됩니다.
     *
     * @return 현재 Viewport 상태 스냅샷
     */
    private fun createCurrentViewportState(): com.starpiece.docunote.domain.layout.ViewportState {
        val dpi = (viewModel?.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI()
            ?: (resources.displayMetrics.density * 160f)

        val viewport = android.graphics.Rect(
            0,
            scrollY.toInt(),
            width,
            scrollY.toInt() + height - headerHeightPx.toInt()
        )

        return com.starpiece.docunote.domain.layout.ViewportState(
            viewport = com.starpiece.docunote.domain.layout.model.Rectangle2D.from(viewport),
            dpi = dpi
        )
    }

    /**
     * 스크롤 처리
     *
     * 스크롤 위치를 업데이트하고 화면을 다시 그립니다.
     *
     * @param deltaY Y 방향 이동량 (픽셀)
     */
    private fun handleScroll(deltaY: Float) {
        // 스크롤 위치 업데이트
        scrollY -= deltaY
        scrollY = scrollY.coerceIn(0f, getMaxScrollY())

        // 뷰포트 업데이트
        updateViewport()

        // 재렌더링
        invalidate()
    }

    /**
     * 최대 스크롤 Y 계산
     *
     * LayoutEngine에서 문서 전체 높이를 조회하여 동적으로 계산합니다.
     * 스크롤 가능한 최대값은 (문서 높이 - 화면 높이 + 헤더 높이)입니다.
     *
     * 계산 로직:
     * 1. LayoutEngine.getDocumentHeight()로 문서 높이(EMU) 조회
     * 2. CoordinateSystem.emuToPixel()로 픽셀 단위로 변환
     * 3. 화면 높이를 초과하는 부분만 스크롤 가능
     * 4. 헤더 높이를 더해 헤더 영역도 고려
     *
     * 이전 문제점 (보고서 line 75-78):
     * - 10000f 매직 넘버 하드코딩
     * - 실제 문서 높이와 무관한 임의값
     * - 짧은 문서에서도 과도한 스크롤 허용
     *
     * 개선 효과:
     * - 문서 길이에 맞는 정확한 스크롤 범위
     * - Paragraph 추가/삭제 시 자동 업데이트
     * - 사용자 경험 향상
     *
     * @return 최대 스크롤 Y 좌표 (픽셀), 음수가 아님
     */
    private fun getMaxScrollY(): Float {
        val vm = viewModel ?: return 0f
        val layoutEngine = vm.layoutEngine

        // LayoutEngine이 초기화되지 않은 경우 fallback
        if (layoutEngine == null || !layoutEngine.isLayoutValid()) {
            return 10000f // 임시 fallback 값
        }

        // 문서 전체 높이 (EMU → 픽셀)
        val documentHeightEmu = layoutEngine.getDocumentHeight()
        val dpi = resources.displayMetrics.densityDpi.toFloat()
        val documentHeightPx = com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(documentHeightEmu, dpi)

        // 스크롤 가능한 최대값 계산
        // (문서 높이 - 화면 높이 + 헤더 높이)
        // 헤더 높이를 더하는 이유: onDraw()에서 canvas.translate(headerHeightPx, ...)로
        // 헤더만큼 아래로 이동하므로, 스크롤 범위도 그만큼 증가
        val maxScroll = documentHeightPx - height + headerHeightPx

        // 음수 방지 (문서가 화면보다 짧은 경우)
        return maxScroll.coerceAtLeast(0f)
    }

    /**
     * 뷰포트 업데이트
     *
     * 현재 화면 영역을 RenderingPipeline에 알립니다.
     * RenderingPipeline은 이를 사용하여 가시 영역만 렌더링합니다.
     */
    private fun updateViewport() {
        viewport.set(
            0,
            scrollY.toInt(),
            width,
            scrollY.toInt() + height
        )
        renderingPipeline?.updateViewport(viewport)
    }

    /**
     * onSizeChanged - 화면 크기 변경
     *
     * 화면 크기가 변경될 때 (회전, 멀티윈도우 등) 뷰포트를 업데이트합니다.
     *
     * Phase 2: PositionCalculator에도 viewport 상태 업데이트
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateViewport()

        // Phase 3: Viewport 상태는 hitTest() 호출 시점에 전달됨 (Stateless)
    }

    /**
     * onAttachedToWindow - View가 Window에 attach될 때
     *
     * 초기 뷰포트를 설정합니다.
     */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateViewport()
    }

    /**
     * onDetachedFromWindow - View가 Window에서 detach될 때
     *
     * 리소스 정리가 필요한 경우 여기서 수행합니다.
     *
     * DOCUNOTE-58 Phase 3.3: Handler 폴링 제거됨
     * - lifecycleScope가 자동으로 정리 처리
     * - 수동 cleanup 불필요
     */
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // Phase 3.3: Handler 폴링 제거로 수동 cleanup 불필요
        // lifecycleScope가 Activity 종료 시 자동 취소
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "onDetachedFromWindow: No manual cleanup needed (lifecycleScope handles it)")
        }
        // Phase 2+: 애니메이션, 타이머 등 정리
    }

    /**
     * 현재 스크롤 Y 좌표 조회
     *
     * Configuration change 시 상태 복원을 위해 사용됩니다.
     *
     * @return 현재 스크롤 Y 좌표 (픽셀)
     */
    fun getCurrentScrollY(): Float = scrollY

    /**
     * 특정 위치로 스크롤 (프로그래밍 방식)
     *
     * @param y 스크롤할 Y 좌표 (픽셀)
     */
    fun scrollToY(y: Float) {
        scrollY = y.coerceIn(0f, getMaxScrollY())
        updateViewport()
        invalidate()
    }

    /**
     * 부드러운 스크롤 (Phase 2)
     *
     * @param y 스크롤할 Y 좌표 (픽셀)
     * @param duration 애니메이션 시간 (밀리초)
     */
    fun smoothScrollToY(y: Float, duration: Int = 250) {
        // Phase 2: OverScroller 사용한 부드러운 스크롤
        // MVP: 즉시 스크롤
        scrollToY(y)
    }

    // ===== DOCUNOTE-33: InputConnection 구현 (Phase 2) =====

    /**
     * onCheckIsTextEditor - IME에게 이 View가 텍스트 편집기임을 알림
     *
     * InputConnection을 지원하기 위해 반드시 true를 반환해야 합니다.
     * 이 메서드가 false를 반환하면 IME가 onCreateInputConnection()을 호출하지 않습니다.
     *
     * Phase 2 구현:
     * - MainEditorView는 텍스트 편집을 지원하므로 항상 true 반환
     * - Espresso의 typeText()가 작동하기 위한 필수 조건
     *
     * @return true (이 View는 텍스트 편집기)
     */
    override fun onCheckIsTextEditor(): Boolean = true

    /**
     * onCreateInputConnection - IME와의 통신을 위한 InputConnection 생성
     *
     * IME(Input Method Editor, 키보드)와 View 사이의 통신 채널을 생성합니다.
     * 이 메서드를 구현함으로써 Espresso의 typeText()가 작동할 수 있습니다.
     *
     * Phase 2 구현:
     * - BaseInputConnection 사용 (기본 텍스트 입력 지원)
     * - 멀티라인 텍스트 입력 허용
     * - IME Action은 None (Enter 키로 줄바꿈)
     *
     * 동작 원리:
     * 1. IME가 사용자의 키 입력을 받음
     * 2. InputConnection을 통해 텍스트를 View에 전달
     * 3. BaseInputConnection이 자동으로 적절한 이벤트 생성
     * 4. 기존 키보드 입력 핸들러가 처리 (EditorViewModel.insertText())
     *
     * BaseInputConnection vs Custom InputConnection:
     * - BaseInputConnection: 기본 텍스트 입력 처리 (Phase 2)
     * - Custom InputConnection: 고급 IME 기능 (Phase 3+)
     *   - Composing text 처리 (한글 조합)
     *   - Selection 변경 감지
     *   - 더 정밀한 커서 제어
     *
     * @param outAttrs IME에게 전달할 편집기 설정
     * @return InputConnection 인스턴스
     */
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "onCreateInputConnection() called - creating BaseInputConnection")
        }

        // IME에게 이 View의 입력 특성 알림
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE

        // BaseInputConnection 생성 (fullEditor=false: 기본 입력 모드)
        // fullEditor=true: 모든 텍스트 편집 기능 지원 (Phase 3+)
        // fullEditor=false: 기본 입력만 지원 (Phase 2)
        return BaseInputConnection(this, false)
    }

    // ===== DOCUNOTE-33: GestureListener 내부 클래스 =====

    /**
     * 선택 영역 제스처 리스너 (DOCUNOTE-33)
     *
     * GestureDetector.SimpleOnGestureListener를 상속하여
     * Long Press와 Single Tap을 감지합니다.
     *
     * 책임:
     * - Long Press 감지 → 선택 모드 진입 + 햅틱 피드백
     * - Single Tap Confirmed 감지 → 선택 해제 (선택 모드일 때만)
     *
     * Phase 2 제약:
     * - 단일 Paragraph 내에서만 선택 허용
     * - Multi-paragraph 선택은 Phase 3+
     */
    inner class SelectionGestureListener : GestureDetector.SimpleOnGestureListener() {

        /**
         * Long Press 감지 → 선택 모드 진입 (DOCUNOTE-58 Step 4 개선)
         *
         * 사용자가 텍스트 위에서 길게 누르면:
         * 1. 선택 모드 플래그 설정
         * 2. ViewModel의 State Machine Long Press 핸들러 호출
         * 3. 햅틱 피드백 (진동)
         * 4. 화면 갱신 (State Machine이 Range 상태로 전이하면 Context Menu 자동 표시)
         *
         * Phase 2 개선:
         * - State Machine 통합으로 상태 전이 명시화
         * - Context Menu 표시는 observeSelectionState()에서 자동 처리
         *
         * @param e MotionEvent (Long Press 발생 위치)
         */
        override fun onLongPress(e: MotionEvent) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "onLongPress detected at (${e.x}, ${e.y})")
            }

            val vm = viewModel ?: run {
                Log.w(TAG, "onLongPress: ViewModel not available")
                return
            }

            // 선택 모드 시작
            isSelecting = true

            // DOCUNOTE-58 Step 4: State Machine 기반 Long Press 처리
            val pressOffset = android.graphics.PointF(e.x, e.y)
            vm.handleStateMachineLongPress(pressOffset)

            // 햅틱 피드백 (진동)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

            // 화면 갱신 (State Machine 전이 → Context Menu 자동 표시)
            invalidate()

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Selection mode started at (${e.x}, ${e.y})")
            }
        }

        /**
         * Single Tap Confirmed 감지 → 선택 해제
         *
         * 선택 모드일 때 화면을 탭하면 선택 영역을 해제하고
         * 일반 편집 모드로 돌아갑니다.
         *
         * 선택 모드가 아닐 때는 기존 동작(커서 이동)이 유지됩니다.
         *
         * @param e MotionEvent (Tap 발생 위치)
         * @return true if handled, false otherwise
         */
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (isSelecting) {
                // 선택 모드: 선택 해제
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Single tap in selection mode - clearing selection")
                }

                isSelecting = false
                viewModel?.clearSelection()
                invalidate()

                return true
            }

            // 편집 모드: 기존 동작 유지 (커서 이동은 onTouchEvent에서 처리)
            return false
        }
    }

    // ===== DOCUNOTE-33 Phase 2: Testing Support =====

    /**
     * 현재 Document 조회 (테스트용)
     *
     * Instrumented Test에서 Document 상태를 검증하기 위해 사용합니다.
     * Custom Matchers가 Document 구조를 검사할 수 있도록 공개 메서드로 제공합니다.
     *
     * DOCUNOTE-70 Phase 1-2: Facade 메서드 사용
     * - textEditorEngine에 직접 접근하지 않고 ViewModel의 Facade 메서드 사용
     *
     * 사용 예시:
     * ```
     * val document = mainEditorView.getDocument()
     * val paragraphCount = document.sections.sumOf { it.paragraphs.size }
     * ```
     *
     * @return 현재 Document 인스턴스
     */
    fun getDocument(): com.starpiece.docunote.domain.document.model.Document {
        return viewModel?.getDocument()
            ?: throw IllegalStateException("ViewModel not initialized")
    }

    /**
     * Context Menu 표시 (DOCUNOTE-61: PopupWindow 사용)
     *
     * Long Press 후 선택 영역에 대한 Context Menu를 표시합니다.
     *
     * Phase 2 개선 (DOCUNOTE-61):
     * - PopupMenu 제거 (ANR 원인)
     * - PopupWindow로 전환 (절대 좌표 지정 가능)
     *
     * 책임:
     * - PopupWindow 생성 및 표시
     * - 메뉴 항목 활성화/비활성화 (선택 여부에 따라)
     * - 메뉴 선택 시 ViewModel 메서드 호출
     * - 화면 경계 처리 (메뉴가 화면 밖으로 나가지 않도록)
     *
     * @param x Context Menu X 좌표 (절대 좌표)
     * @param y Context Menu Y 좌표 (절대 좌표)
     */
    private fun showSelectionContextMenu(x: Float, y: Float) {
        val vm = viewModel ?: run {
            Log.w(TAG, "showSelectionContextMenu: ViewModel not available")
            return
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "showSelectionContextMenu at ($x, $y)")
        }

        // 기존 PopupWindow dismiss (있다면)
        currentPopupWindow?.dismiss()
        currentPopupWindow = null

        // 레이아웃 inflate
        val inflater = LayoutInflater.from(context)
        val contentView = inflater.inflate(R.layout.menu_popup_context, null)

        // 버튼 참조
        val btnCopy = contentView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_copy)
        val btnPaste = contentView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_paste)
        val btnDelete = contentView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_delete)

        // 활성화/비활성화
        val hasSelection = vm.hasSelection()
        btnCopy.isEnabled = hasSelection
        btnDelete.isEnabled = hasSelection
        // Paste는 항상 활성화 (Clipboard 상태는 Activity에서 확인)

        // 클릭 리스너
        btnCopy.setOnClickListener {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu: Copy selected")
            }
            vm.requestCopy()
            currentPopupWindow?.dismiss()
            currentPopupWindow = null
        }
        btnPaste.setOnClickListener {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu: Paste selected")
            }
            vm.requestPaste()
            currentPopupWindow?.dismiss()
            currentPopupWindow = null
        }
        btnDelete.setOnClickListener {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu: Delete selected")
            }
            vm.requestDelete()
            currentPopupWindow?.dismiss()
            currentPopupWindow = null
        }

        // View 크기 측정
        contentView.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popupWidth = contentView.measuredWidth
        val popupHeight = contentView.measuredHeight

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "PopupWindow measured size: ${popupWidth}x${popupHeight}")
        }

        // 화면 경계 처리 (메뉴가 화면 밖으로 나가지 않도록)
        val adjustedX = adjustXForScreenBounds(x, popupWidth)
        val adjustedY = adjustYForScreenBounds(y, popupHeight)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "PopupWindow adjusted position: ($adjustedX, $adjustedY)")
        }

        // PopupWindow 생성
        val popupWindow = PopupWindow(
            contentView,
            popupWidth,
            popupHeight,
            true  // focusable
        )

        // 배경 및 스타일 설정
        popupWindow.setBackgroundDrawable(
            ContextCompat.getDrawable(context, R.drawable.popup_background)
        )
        popupWindow.elevation = 8f * resources.displayMetrics.density

        // OnDismissListener 설정 (메모리 안전성 강화)
        popupWindow.setOnDismissListener {
            currentPopupWindow = null
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "PopupWindow dismissed via listener, reference cleared")
            }
        }

        // ✅ 절대 좌표로 표시!
        popupWindow.showAtLocation(
            this,  // parent View
            Gravity.NO_GRAVITY,  // 절대 좌표 모드
            adjustedX.toInt(),
            adjustedY.toInt()
        )

        // 참조 저장 (나중에 dismiss용)
        currentPopupWindow = popupWindow

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "PopupWindow displayed at ($adjustedX, $adjustedY)")
        }
    }

    /**
     * X 좌표를 화면 경계에 맞게 조정
     *
     * 메뉴가 화면 우측을 벗어나지 않도록 조정합니다.
     *
     * @param x 원래 X 좌표
     * @param popupWidth PopupWindow 너비
     * @return 조정된 X 좌표
     */
    private fun adjustXForScreenBounds(x: Float, popupWidth: Int): Float {
        val screenWidth = width
        val maxX = screenWidth - popupWidth

        return when {
            x < 0 -> 0f
            x > maxX -> maxX.toFloat()
            else -> x
        }
    }

    /**
     * Y 좌표를 화면 경계에 맞게 조정
     *
     * 메뉴가 화면 상단을 벗어나지 않도록 조정합니다.
     *
     * @param y 원래 Y 좌표
     * @param popupHeight PopupWindow 높이
     * @return 조정된 Y 좌표
     */
    private fun adjustYForScreenBounds(y: Float, popupHeight: Int): Float {
        // 상단 경계: 헤더 아래로 제한
        val minY = headerHeightPx

        return when {
            y < minY -> minY
            else -> y
        }
    }
}
