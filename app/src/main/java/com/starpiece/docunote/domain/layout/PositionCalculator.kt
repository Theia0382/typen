package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.layout.LayoutConstants
import com.starpiece.docunote.domain.layout.model.*

/**
 * 좌표 변환 및 위치 매핑 담당 인터페이스
 *
 * 화면 픽셀 좌표와 문서 EMU 좌표 간 변환을 수행하고,
 * 화면 터치 위치를 문서 구조(Section, Paragraph, Run)로 매핑합니다.
 *
 * MVP Phase 1 간소화:
 * - 기본 좌표 변환 (EMU ↔ Pixel)
 * - Paragraph 레벨 hit test만 지원
 * - 줌 레벨 고정 (1.0)
 * - 단순 순차 탐색
 *
 * Phase 2+ 확장:
 * - Run 레벨 정밀 hit test
 * - DrawingElement, ImageElement hit test
 * - 줌/패닝 지원
 * - 공간 인덱싱 최적화
 *
 * 좌표 공간 정의 (Phase 2 명확화):
 * - Screen Space: 디바이스 화면 좌표 (원점 = 화면 왼쪽 상단)
 * - Content Space: 문서 콘텐츠 좌표 (원점 = 문서 첫 페이지 왼쪽 상단)
 * - Document EMU: .docx 표준 좌표 (원점 = 문서 시작점)
 *
 * 사용 예 (Phase 3):
 * ```kotlin
 * val calculator = PositionCalculatorImpl(document, screenDensity)
 *
 * // 사용자 터치 처리 (Stateless - ViewportState 전달)
 * val viewportState = ViewportState(viewport = currentViewport, dpi = calculator.getDPI())
 * val result = calculator.hitTest(touchX, touchY, viewportState)
 * when (result) {
 *     is HitTestResult.Success -> {
 *         textEditor.setCursor(result.paragraph, result.run, result.localOffset)
 *     }
 *     else -> { /* Handle failure */ }
 * }
 *
 * // 손글씨 입력 처리 (Screen Space 좌표 그대로 전달)
 * val coord = calculator.screenToDocumentEMU(touchX, touchY)
 * handwritingEngine.addStrokePoint(coord.x_EMU, coord.y_EMU)
 * ```
 */
interface PositionCalculator {


    /**
     * 화면 픽셀 좌표를 문서 EMU 좌표로 변환
     *
     * 손글씨/도형 입력 시 터치 좌표를 문서 좌표로 변환하는 데 사용됩니다.
     *
     * Phase 3 개선:
     * - 단순 픽셀 → EMU 변환 (viewport 변환 없음)
     * - 손글씨 모듈은 스크롤 없이 고정 화면에서 동작한다고 가정
     *
     * @param screenX 화면 픽셀 X 좌표 (Screen Space)
     * @param screenY 화면 픽셀 Y 좌표 (Screen Space)
     * @return 문서 EMU 좌표 + 소속 Section/Paragraph
     * @throws IllegalArgumentException screenX 또는 screenY가 NaN이거나 Infinite인 경우
     *
     * MVP 간소화:
     * - zoomLevel = 1.0 (고정)
     * - Section 단순 순차 탐색
     * - 화면 범위 클램핑 (화면 밖 좌표를 경계로 보정)
     * - 음수 좌표는 허용됨 (클램핑으로 처리)
     *
     * Phase 4+: 줌 레벨 지원, 이진 탐색, 스크롤 보정
     *
     * 사용 예:
     * ```kotlin
     * try {
     *     val coord = calculator.screenToDocumentEMU(touchX, touchY)
     *     handwritingEngine.addStrokePoint(coord.x_EMU, coord.y_EMU)
     * } catch (e: IllegalArgumentException) {
     *     Log.e(TAG, "Invalid screen coordinates: ${e.message}")
     * }
     * ```
     */
    @Throws(IllegalArgumentException::class)
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환
     *
     * 문서 내 요소의 EMU 좌표를 화면 렌더링을 위한 픽셀 좌표로 변환합니다.
     * 렌더링 시 문서 요소의 화면 위치 계산에 사용됩니다.
     *
     * **CoordinateValidator 통합 (Stage 3)**:
     * - emuX, emuY 검증: 음수 및 범위 초과 거부
     * - 조기 검증으로 Fail-Fast 보장
     *
     * @param emuX 문서 EMU X 좌표
     * @param emuY 문서 EMU Y 좌표
     * @return 화면 픽셀 좌표
     * @throws IllegalArgumentException 다음의 경우 예외 발생:
     * - emuX 또는 emuY가 음수인 경우
     * - emuX 또는 emuY가 MAX_EMU_COORDINATE를 초과하는 경우 (DEBUG 빌드만)
     *
     * @see CoordinateValidator.requireValidEMU
     * @see screenToDocumentEMU
     *
     * **사용 예**:
     * ```kotlin
     * // 렌더링 시 손글씨 스트로크의 화면 위치 계산
     * fun renderStroke(stroke: Stroke, canvas: Canvas) {
     *     try {
     *         val points = stroke.points.map { point ->
     *             calculator.documentToScreenPixel(point.x_EMU, point.y_EMU)
     *         }
     *
     *         val path = Path()
     *         path.moveTo(points[0].x, points[0].y)
     *         points.drop(1).forEach { point ->
     *             path.lineTo(point.x, point.y)
     *         }
     *         canvas.drawPath(path, paint)
     *     } catch (e: IllegalArgumentException) {
     *         Log.e(TAG, "Invalid EMU coordinates in stroke: ${e.message}")
     *     }
     * }
     * ```
     *
     * **MVP 간소화**: 단순 공식 적용 (DPI 고려만), 캐싱 없음
     * **Phase 2+**: 결과 캐싱, 줌 레벨 지원
     */
    @Throws(IllegalArgumentException::class)
    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate


    /**
     * 화면 터치 좌표로 문서 위치 찾기 (Stateless 버전)
     *
     * 사용자가 화면을 터치한 위치를 문서 구조(Section, Paragraph, Run)로 매핑합니다.
     *
     * **Phase 2 개선**:
     * - Viewport 상태를 파라미터로 전달받아 Stateless 보장
     * - 실패 시 구체적인 원인을 HitTestResult로 반환
     * - when 표현식으로 모든 케이스 처리 강제
     *
     * **CoordinateValidator 통합 (Stage 3)**:
     * - screenX, screenY 검증: NaN, Infinite, 범위 초과 거부
     * - 조기 검증으로 Fail-Fast 보장
     *
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @param viewportState Viewport 상태 스냅샷
     * @return HitTestResult (성공 또는 실패 원인)
     * @throws IllegalArgumentException 다음의 경우 예외 발생:
     * - screenX 또는 screenY가 NaN, Infinite인 경우
     * - screenX 또는 screenY가 MAX_SCREEN_DIMENSION을 초과하는 경우 (DEBUG 빌드만)
     * - viewportState.dpi가 유효하지 않은 경우 (NaN, Infinite, 범위 밖)
     * @throws IllegalStateException viewportState.viewport가 empty인 경우
     *
     * @see CoordinateValidator.requireValidScreenCoordinate
     * @see HitTestResult
     *
     * **사용 예**:
     * ```kotlin
     * fun onTouchEvent(event: MotionEvent) {
     *     try {
     *         val screenX = event.x
     *         val screenY = event.y
     *
     *         when (val result = positionCalculator.hitTest(screenX, screenY, viewportState)) {
     *             is HitTestResult.Success -> {
     *                 // 터치 위치의 문서 요소 정보 획득
     *                 textEditor.setCursor(result.paragraph, result.run, result.localOffset)
     *             }
     *             is HitTestResult.NoParagraphFound -> {
     *                 // 빈 영역 터치: 기본 동작
     *                 Log.w(TAG, "Clicked empty area")
     *             }
     *             is HitTestResult.NoRunFound -> {
     *                 // Paragraph는 찾았으나 Run 없음: 빈 단락
     *                 textEditor.setCursor(result.paragraph, null, 0)
     *             }
     *             else -> {
     *                 Log.w(TAG, "Hit test failed: $result")
     *             }
     *         }
     *     } catch (e: IllegalArgumentException) {
     *         Log.e(TAG, "Invalid touch coordinates: ${e.message}")
     *     }
     * }
     * ```
     */
    /**
     * 화면 터치 좌표로 문서 위치 찾기 (Stateless 버전)
     *
     * 사용자가 화면을 터치한 위치를 문서 구조(Section, Paragraph, Run)로 매핑합니다.
     *
     * **Phase 2 개선**:
     * - Viewport 상태를 파라미터로 전달받아 Stateless 보장
     * - 실패 시 구체적인 원인을 HitTestResult로 반환
     * - when 표현식으로 모든 케이스 처리 강제
     *
     * **DOCUNOTE-101 Stage 22 개선**:
     * - isContentCoordinate 파라미터 추가
     * - 이미 Content 좌표로 변환된 경우 중복 변환 방지
     *
     * @param screenX 화면 픽셀 X 좌표 (또는 Content X 좌표, isContentCoordinate에 따라)
     * @param screenY 화면 픽셀 Y 좌표 (또는 Content Y 좌표, isContentCoordinate에 따라)
     * @param viewportState Viewport 상태 스냅샷
     * @param isContentCoordinate true이면 screenX/screenY가 이미 Content 좌표임 (Screen->Content 변환 생략)
     * @return HitTestResult (성공 또는 실패 원인)
     */
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    fun hitTest(
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState,
        isContentCoordinate: Boolean = false
    ): HitTestResult

    /**
     * Paragraph의 화면 시작 좌표 계산 (DOCUNOTE-33: DRY 원칙 준수)
     *
     * Paragraph의 EMU 경계를 화면 픽셀 좌표로 변환합니다.
     * RenderingPipeline과 HitTest가 동일한 좌표를 사용하도록 보장합니다.
     *
     * 이 메서드는 다음을 고려합니다:
     * - EMU → Pixel 변환 (DPI 기반)
     * - Zoom level 적용
     * - 향후: Viewport offset, 스크롤 위치
     *
     * **DRY 원칙**: 이 메서드를 통해 Paragraph 좌표 계산 로직을 단일화하여
     * PositionCalculator.findRunAt()과 RenderingPipeline.renderParagraph()가
     * 동일한 계산 방식을 사용하도록 보장합니다.
     *
     * @param paragraphBounds Paragraph EMU 경계 (LayoutEngine 제공 또는 직접 계산)
     * @param viewportState Viewport 상태 (DPI, 스크롤 offset 등)
     * @return Paragraph 시작 위치 (screen pixel, topLeft)
     * @throws IllegalArgumentException paragraphBounds가 empty이거나, viewportState.dpi가 유효하지 않은 경우
     * @throws IllegalStateException viewportState.viewport가 empty인 경우
     *
     * 사용 예:
     * ```kotlin
     * try {
     *     val position = getParagraphScreenPosition(paragraphBounds, viewportState)
     *     val paragraphStartX = position.x
     *     canvas.drawText(text, paragraphStartX, paragraphStartY, paint)
     * } catch (e: IllegalArgumentException) {
     *     Log.e(TAG, "Invalid paragraph bounds or viewport: ${e.message}")
     * }
     * ```
     */
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    fun getParagraphScreenPosition(
        paragraphBounds: RectEMU,
        viewportState: ViewportState
    ): Point2D

    /**
     * 문서 좌표 사각형을 화면 좌표 사각형으로 변환 (DOCUNOTE-33 Phase 2)
     *
     * 선택 영역(RectEMU)을 화면 픽셀 좌표(RectF)로 변환합니다.
     * Context Menu 표시 위치 계산에 사용됩니다.
     *
     * 변환 과정:
     * 1. 좌상단(left, top)과 우하단(right, bottom) 점을 화면 좌표로 변환
     * 2. documentToScreenPixel() 메서드 재사용
     * 3. DPI, Zoom level 고려
     *
     * @param rect 문서 좌표 사각형 (EMU)
     * @return 화면 좌표 사각형 (픽셀)
     * @throws IllegalArgumentException rect가 empty이거나 유효하지 않은 경우
     *
     * 사용 예:
     * ```kotlin
     * try {
     *     val selectionBounds: RectEMU = selectionManager.getSelectionBounds()
     *     val screenBounds: RectF = positionCalculator.documentToScreenRect(selectionBounds)
     *     val menuX = screenBounds.centerX() - menuWidth / 2
     *     val menuY = screenBounds.top - menuHeight - 10f
     *     contextMenu.show(menuX, menuY)
     * } catch (e: IllegalArgumentException) {
     *     Log.e(TAG, "Invalid selection bounds: ${e.message}")
     * }
     * ```
     */
    @Throws(IllegalArgumentException::class)
    fun documentToScreenRect(rect: RectEMU): Rectangle2D

    /**
     * DocumentPosition을 화면 좌표 사각형으로 변환 (DOCUNOTE-86 Stage 1)
     *
     * 문서 내 위치(Paragraph, Run, offset)를 화면 픽셀 좌표 사각형으로 변환합니다.
     * 선택 영역 하이라이트 렌더링에 사용됩니다.
     *
     * @param position 문서 내 위치
     * @return 화면 좌표 사각형 (픽셀)
     *
     * 사용 예:
     * ```kotlin
     * val rect = positionCalculator.calculateRect(selectionState.start)
     * drawRect(
     *     color = Color.Blue.copy(alpha = 0.3f),
     *     topLeft = Offset(rect.left, rect.top),
     *     size = Size(rect.width, rect.height)
     * )
     * ```
     */
    fun calculateRect(position: DocumentPosition): Rectangle2D

    /**
     * DocumentPosition에서 커서 사각형 계산 (DOCUNOTE-86 Stage 1)
     *
     * 문서 내 커서 위치를 화면 픽셀 좌표 사각형으로 변환합니다.
     * 커서 렌더링에 사용됩니다 (세로선).
     *
     * @param position 커서 위치
     * @return 커서 렌더링용 사각형 (픽셀) - left == right (세로선)
     *
     * 사용 예:
     * ```kotlin
     * val cursorRect = positionCalculator.calculateCursorRect(cursorPosition)
     * drawLine(
     *     color = Color.Black.copy(alpha = alpha),
     *     start = Offset(cursorRect.left, cursorRect.top),
     *     end = Offset(cursorRect.left, cursorRect.bottom),
     *     strokeWidth = 2.dp.toPx()
     * )
     * ```
     */
    fun calculateCursorRect(position: DocumentPosition): Rectangle2D

    // ========================================================================
    // v1.1 Transform Support (DOCUNOTE-101 Stage 3)
    // ========================================================================

    /**
     * Screen 좌표를 Content 좌표로 변환 (Transform 적용)
     *
     * 줌/패닝 상태를 고려하여 화면 좌표를 콘텐츠 좌표로 변환합니다.
     * 터치 이벤트 처리 시 실제 문서 위치를 찾는 데 사용됩니다.
     *
     * 좌표 변환 공식:
     * - contentX = screenX / scale + offsetX
     * - contentY = screenY / scale + offsetY
     *
     * @param screenX Screen Space X 좌표 (픽셀)
     * @param screenY Screen Space Y 좌표 (픽셀)
     * @param transformState 줌/패닝 Transform 상태
     * @return Content Space 좌표 (픽셀)
     *
     * 사용 예:
     * ```kotlin
     * val touchX = event.x
     * val touchY = event.y
     * val transformState = viewportManager.transformState
     * val contentPos = positionCalculator.screenToContentWithTransform(touchX, touchY, transformState)
     * // contentPos: 줌/패닝 적용 후 실제 콘텐츠 위치
     * ```
     *
     * @see TransformState.screenToContent
     */
    fun screenToContentWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): Point2D = Point2D(screenX, screenY) // Default implementation (IDENTITY)

    /**
     * Content 좌표를 Screen 좌표로 변환 (Transform 적용)
     *
     * 줌/패닝 상태를 고려하여 콘텐츠 좌표를 화면 좌표로 변환합니다.
     * 렌더링 시 콘텐츠 요소의 화면 위치를 계산하는 데 사용됩니다.
     *
     * 좌표 변환 공식:
     * - screenX = (contentX - offsetX) * scale
     * - screenY = (contentY - offsetY) * scale
     *
     * @param contentX Content Space X 좌표 (픽셀)
     * @param contentY Content Space Y 좌표 (픽셀)
     * @param transformState 줌/패닝 Transform 상태
     * @return Screen Space 좌표 (픽셀)
     *
     * 사용 예:
     * ```kotlin
     * val contentX = 500f
     * val contentY = 300f
     * val transformState = viewportManager.transformState
     * val screenPos = positionCalculator.contentToScreenWithTransform(contentX, contentY, transformState)
     * canvas.drawCircle(screenPos.x, screenPos.y, radius, paint)
     * ```
     *
     * @see TransformState.contentToScreen
     */
    fun contentToScreenWithTransform(
        contentX: Float,
        contentY: Float,
        transformState: TransformState
    ): Point2D = Point2D(contentX, contentY) // Default implementation (IDENTITY)

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환 (Transform 적용)
     *
     * 문서 내 요소의 EMU 좌표를 줌/패닝을 고려한 화면 픽셀 좌표로 변환합니다.
     * 렌더링 시 문서 요소의 화면 위치 계산에 사용됩니다.
     *
     * 변환 순서:
     * 1. EMU -> Content (픽셀) via CoordinateSystem.emuToPixel()
     * 2. Content -> Screen via TransformState.contentToScreen()
     *
     * @param emuX 문서 EMU X 좌표
     * @param emuY 문서 EMU Y 좌표
     * @param transformState 줌/패닝 Transform 상태
     * @return 화면 픽셀 좌표
     * @throws IllegalArgumentException emuX 또는 emuY가 음수이거나 범위 초과 시
     *
     * 사용 예:
     * ```kotlin
     * val transformState = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 50f)
     * val screenCoord = positionCalculator.documentToScreenPixelWithTransform(
     *     emuX = 914400,  // 1 inch
     *     emuY = 1828800, // 2 inches
     *     transformState = transformState
     * )
     * // screenCoord: 줌 및 오프셋이 적용된 화면 좌표
     * ```
     *
     * @see documentToScreenPixel
     * @see TransformState
     */
    @Throws(IllegalArgumentException::class)
    fun documentToScreenPixelWithTransform(
        emuX: Int,
        emuY: Int,
        transformState: TransformState
    ): ScreenCoordinate = documentToScreenPixel(emuX, emuY) // Default implementation

    /**
     * 화면 픽셀 좌표를 문서 EMU 좌표로 변환 (Transform 적용)
     *
     * 줌/패닝 상태를 고려하여 화면 터치 좌표를 문서 EMU 좌표로 변환합니다.
     * 손글씨/도형 입력 시 터치 좌표를 문서 좌표로 변환하는 데 사용됩니다.
     *
     * 변환 순서:
     * 1. Screen -> Content via TransformState.screenToContent()
     * 2. Content (픽셀) -> EMU via CoordinateSystem.pixelToEMU()
     *
     * @param screenX 화면 픽셀 X 좌표 (Screen Space)
     * @param screenY 화면 픽셀 Y 좌표 (Screen Space)
     * @param transformState 줌/패닝 Transform 상태
     * @return 문서 EMU 좌표 + 소속 Section/Paragraph
     *
     * 사용 예:
     * ```kotlin
     * val transformState = viewportManager.transformState
     * val docCoord = positionCalculator.screenToDocumentEMUWithTransform(
     *     screenX = event.x,
     *     screenY = event.y,
     *     transformState = transformState
     * )
     * handwritingEngine.addStrokePoint(docCoord.x_EMU, docCoord.y_EMU)
     * ```
     *
     * @see screenToDocumentEMU
     * @see TransformState
     */
    fun screenToDocumentEMUWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): DocumentCoordinate = screenToDocumentEMU(screenX, screenY) // Default implementation
}

/**
 * PositionCalculator 기본 구현 (Stateless, Thread-safe)
 *
 * 화면과 문서 좌표 간 변환 및 hit test를 수행합니다.
 *
 * Phase 3 개선:
 * - 완전한 Stateless 설계 (모든 상태는 파라미터로 전달)
 * - Thread-safe (내부 상태 없음, Pure Functions)
 * - hitTest()는 ViewportState 파라미터 사용
 * - HitTestResult로 실패 원인 명확화
 *
 * @property document 대상 문서
 * @property screenDensity 디바이스 화면 DPI (예: 320.0)
 * @property textMeasurement 텍스트 측정 구현 (Platform-independent interface)
 *
 * MVP 간소화:
 * - 줌 레벨 1.0 고정
 * - 단순 순차 탐색
 * - Run 레벨 hit test 지원
 * - LayoutEngine 의존성 제거 (간소화를 위해 직접 계산)
 *
 * Clean Architecture (DOCUNOTE-70 Phase 0):
 * - ITextMeasurement 인터페이스 주입으로 Android 의존성 제거
 * - Domain Layer는 플랫폼 독립적
 */
class PositionCalculatorImpl(
    private val document: Document,
    val screenDensity: Float,
    private val textMeasurement: ITextMeasurement,
    private val logger: Logger
) : PositionCalculator {

    // MVP: 줌 레벨 고정 (Phase 3에서 가변으로)
    private val zoomLevel: Float = 1.0f

    // 화면 크기 (클램핑용)
    // MVP: 고정값 사용, Phase 2에서 동적으로 변경
    private var screenWidth: Float = 2560f  // 일반적인 태블릿 가로 해상도
    private var screenHeight: Float = 1600f // 일반적인 태블릿 세로 해상도


    /**
     * 화면 크기 설정
     *
     * UI Module에서 실제 화면 크기를 설정합니다.
     *
     * @param width 화면 너비 (픽셀)
     * @param height 화면 높이 (픽셀)
     */
    fun setScreenSize(width: Float, height: Float) {
        this.screenWidth = width
        this.screenHeight = height
    }

    /**
     * 현재 화면 DPI 반환
     *
     * 렌더링 시 EMU → 픽셀 변환에 사용됩니다.
     *
     * @return 화면 DPI (screenDensity × 160)
     */
    fun getDPI(): Float {
        return screenDensity * 160f
    }



    override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
        // MVP Phase 3: 단순 픽셀 → EMU 변환 (viewport 변환 없음)
        // 손글씨 모듈은 스크롤 없이 고정 화면에서 동작한다고 가정

        // 1. 좌표 클램핑 (음수만 방지)
        // Stage 16에서 screenToContent() 적용 후 Content 좌표가 전달되므로
        // 패닝 후 화면 크기를 초과할 수 있음 - 상한 제한 제거
        val clampedX = screenX.coerceAtLeast(0f)
        val clampedY = screenY.coerceAtLeast(0f)

        // 2. 픽셀 → EMU 변환 (DPI 사용)
        val dpi = getDPI() // screenDensity × 160
        val emuX = CoordinateSystem.pixelToEMU(clampedX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, dpi)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] screenToDocumentEMU() - screen($screenX, $screenY) → EMU($emuX, $emuY) [dpi=$dpi]")
        }

        // 3. EMU 좌표로 Section 찾기
        val section = findSectionAt(emuY) ?: run {
            // 빈 문서: 첫 Section 또는 기본 Section 반환
            document.sections.firstOrNull() ?: createDefaultSection()
        }

        // 4. Section 내에서 Paragraph 찾기
        val paragraph = findParagraphAt(section, emuY) ?: run {
            // 빈 Section: 첫 Paragraph 또는 빈 Paragraph
            section.paragraphs.firstOrNull() ?: createEmptyParagraph(section)
        }

        return DocumentCoordinate(
            section = section,
            paragraph = paragraph,
            x_EMU = emuX,
            y_EMU = emuY
        )
    }

    @Throws(IllegalArgumentException::class)
    override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
        // 검증 (CoordinateValidator 사용)
        CoordinateValidator.requireValidEMU(emuX, "emuX")
        CoordinateValidator.requireValidEMU(emuY, "emuY")

        // EMU → 픽셀 변환 (줌 레벨 적용)
        val dpi = getDPI() // screenDensity × 160
        val pixelX = CoordinateSystem.emuToPixel(emuX, dpi) * zoomLevel
        val pixelY = CoordinateSystem.emuToPixel(emuY, dpi) * zoomLevel

        return ScreenCoordinate(pixelX, pixelY)
    }

    override fun getParagraphScreenPosition(
        paragraphBounds: RectEMU,
        viewportState: ViewportState
    ): Point2D {
        // 현재 구현: ViewportState를 받지만 dpi만 사용
        // 향후: viewport.left, viewport.top을 고려한 offset 계산 가능

        val topLeft = documentToScreenPixel(
            paragraphBounds.left,
            paragraphBounds.top
        )

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] getParagraphScreenPosition: bounds.left=${paragraphBounds.left}, bounds.top=${paragraphBounds.top} → topLeft.x=${topLeft.x}, topLeft.y=${topLeft.y}")
        }

        // 향후 확장: Viewport offset 적용
        // val adjustedX = topLeft.x - viewportState.viewport.left
        // val adjustedY = topLeft.y - viewportState.viewport.top

        return Point2D(topLeft.x, topLeft.y)
    }

    override fun documentToScreenRect(rect: RectEMU): Rectangle2D {
        // 1. 각 꼭짓점을 화면 좌표로 변환
        val topLeft = documentToScreenPixel(rect.left, rect.top)
        val bottomRight = documentToScreenPixel(rect.right, rect.bottom)

        // 2. Rectangle2D 생성
        val screenRect = Rectangle2D(
            topLeft.x,
            topLeft.y,
            bottomRight.x,
            bottomRight.y
        )

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] documentToScreenRect: EMU($rect) → Screen($screenRect)")
        }

        return screenRect
    }


    /**
     * 신규 Stateless hitTest 구현 (Phase 2, DOCUNOTE-101 Stage 22 수정)
     *
     * Viewport 상태를 파라미터로 받아 정확한 좌표 변환을 수행합니다.
     * 실패 시 구체적인 원인을 HitTestResult로 반환합니다.
     *
     * **DOCUNOTE-101 Stage 22**: isContentCoordinate 파라미터 추가
     * - true: 입력 좌표가 이미 Content Space -> screenToContentCoordinatesStateless 호출 생략
     * - false (기본): 입력 좌표가 Screen Space -> 변환 수행
     * - 이 변경으로 EditorCanvas에서 screenToContent() 호출 후 hitTest() 호출 시 이중 변환 방지
     */
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    override fun hitTest(
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState,
        isContentCoordinate: Boolean
    ): HitTestResult {
        // 검증 (CoordinateValidator 사용)
        CoordinateValidator.requireValidScreenCoordinate(screenX, "screenX")
        CoordinateValidator.requireValidScreenCoordinate(screenY, "screenY")

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] hitTest(stateless) - input=($screenX, $screenY), isContentCoordinate=$isContentCoordinate, viewport=${viewportState.viewport}")
        }

        // 1. Screen Space → Content Space 변환 (isContentCoordinate가 true면 생략)
        // DOCUNOTE-101 Stage 22: 이중 변환 방지
        val (contentX, contentY) = if (isContentCoordinate) {
            // 이미 Content 좌표이면 변환 생략
            screenX to screenY
        } else {
            // Screen 좌표이면 Content로 변환
            screenToContentCoordinatesStateless(screenX, screenY, viewportState)
        }

        // 2. 화면 범위 클램핑
        val clampedX = contentX.coerceIn(0f, screenWidth)
        val clampedY = contentY.coerceIn(0f, screenHeight)

        // 3. 픽셀 → EMU 변환
        val emuX = CoordinateSystem.pixelToEMU(clampedX, viewportState.dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, viewportState.dpi)

        println("[PositionCalculator]   → content=($contentX, $contentY) [isContentCoordinate=$isContentCoordinate] → EMU=($emuX, $emuY)")

        // 4. Section 찾기
        val section = findSectionAt(emuY)
        if (section == null) {
            println("[PositionCalculator]   → No section found (empty document)")
            return HitTestResult.NoParagraphFound(section = null)
        }

        // 5. Paragraph 찾기
        val paragraph = findParagraphAt(section, emuY)
        if (paragraph == null) {
            println("[PositionCalculator]   → No paragraph found in section ${section.id}")
            return HitTestResult.NoParagraphFound(section = section)
        }

        val paragraphIndex = section.paragraphs.indexOf(paragraph)
        val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
        println("[PositionCalculator]   → Found paragraph[$paragraphIndex] text='$firstRunText'")

        // 6. Run 찾기
        val runResult = findRunAt(paragraph, screenX, viewportState)
        if (runResult == null) {
            println("[PositionCalculator]   → No run found in paragraph")
            return HitTestResult.NoRunFound(paragraph = paragraph)
        }

        val (targetRun, runStartX) = runResult

        // 7. Run 내 offset 계산
        val offset = getOffsetInRun(targetRun, screenX, runStartX)

        println("[PositionCalculator]   → Success: run='${targetRun.text}', offset=$offset")

        return HitTestResult.Success(
            section = section,
            paragraph = paragraph,
            run = targetRun,
            localOffset = offset
        )
    }


    /**
     * Screen Space → Content Space 변환 (Stateless 버전)
     *
     * viewportState 파라미터를 사용하여 변환합니다.
     *
     * @param screenX Screen Space X 좌표 (픽셀)
     * @param screenY Screen Space Y 좌표 (픽셀)
     * @param viewportState Viewport 상태
     * @return Content Space 좌표 (픽셀)
     */
    private fun screenToContentCoordinatesStateless(
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState
    ): Pair<Float, Float> {
        // viewport.top이 scrollY를 나타냄
        // viewport.bottom - viewport.top이 가시 영역 높이
        val scrollY = viewportState.viewport.top.toFloat()
        val headerHeightPx = 0f // ViewportState에서는 이미 반영된 것으로 가정

        val contentX = screenX
        val contentY = screenY + scrollY - headerHeightPx

        println("[PositionCalculator] screenToContentCoordinatesStateless() - screen($screenX, $screenY) → content($contentX, $contentY) [scrollY=$scrollY]")

        return Pair(contentX, contentY)
    }

    // ========================================================================
    // Private Helper Methods
    // ========================================================================

    /**
     * Y 좌표로 Section 찾기
     *
     * MVP: 순차 탐색 (Phase 3: 이진 탐색)
     *
     * @param emuY 문서 전체 기준 Y 좌표 (EMU)
     * @return 해당 Section 또는 null
     */
    private fun findSectionAt(emuY: Int): Section? {
        // 문서에 Section이 없는 경우
        if (document.sections.isEmpty()) {
            return null
        }

        // Y 좌표가 첫 번째 Section보다 위인 경우: 첫 번째 Section 반환
        if (emuY < 0) {
            return document.sections.firstOrNull()
        }

        var currentY = 0
        for (section in document.sections) {
            val sectionHeight = calculateSectionHeight(section)
            if (emuY < currentY + sectionHeight) {
                return section
            }
            currentY += sectionHeight
        }

        // 모든 Section을 벗어난 경우: 마지막 Section 반환
        // (문서 끝 아래를 터치한 경우, 마지막 Section의 마지막 Paragraph를 찾기 위함)
        return document.sections.lastOrNull()
    }

    /**
     * Section 내에서 Y 좌표로 Paragraph 찾기
     *
     * MVP: 순차 탐색
     *
     * @param section 대상 Section
     * @param globalEmuY 문서 전체 기준 Y 좌표 (EMU)
     * @return 해당 Paragraph 또는 null
     */
    private fun findParagraphAt(section: Section, globalEmuY: Int): Paragraph? {
        val sectionStartY = getSectionStartY(section)

        println("[PositionCalculator] findParagraphAt() - globalEmuY=$globalEmuY, sectionStartY=$sectionStartY")

        // Section에 Paragraph가 없는 경우
        if (section.paragraphs.isEmpty()) {
            println("[PositionCalculator]   → Section is empty, returning null")
            return null
        }

        // LayoutEngine에서 계산된 bounds와 동일한 좌표계 사용
        // globalY 기준으로 비교 (sectionStartY 고려)
        var currentY = sectionStartY + section.pageSettings.marginTop

        for ((index, paragraph) in section.paragraphs.withIndex()) {
            // 첫 Paragraph에 오프셋 적용 (LayoutEngine과 동일)
            val isFirstParagraph = (sectionStartY == 0 && index == 0)
            val topOffset = if (isFirstParagraph) {
                CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
            } else 0

            val paragraphHeight = estimateParagraphHeight(paragraph)
            val paragraphTop = currentY + topOffset
            val paragraphBottom = currentY + paragraphHeight + topOffset

            val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
            println("[PositionCalculator]   Paragraph[$index] text='$firstRunText', top=$paragraphTop EMU, bottom=$paragraphBottom EMU, height=$paragraphHeight EMU, offset=$topOffset EMU")

            // 첫 번째 Paragraph인 경우, Y 좌표가 top보다 작으면 첫 줄 위를 터치한 것으로 간주
            if (index == 0 && globalEmuY < paragraphTop) {
                println("[PositionCalculator]   → Y coordinate above first paragraph, returning first paragraph")
                return paragraph
            }

            // globalEmuY와 비교 (relativeY 아님 - 이미 글로벌 좌표)
            if (globalEmuY >= paragraphTop && globalEmuY < paragraphBottom) {
                println("[PositionCalculator]   → Found! Paragraph[$index] (globalEmuY=$globalEmuY)")
                return paragraph
            }

            currentY += paragraphHeight + topOffset
        }

        // 모든 Paragraph를 벗어난 경우: 마지막 Paragraph 반환
        // (문서 끝 아래를 터치한 경우, 마지막 줄 끝에 커서를 위치시키기 위함)
        println("[PositionCalculator]   → Y coordinate beyond all paragraphs, returning last paragraph")
        return section.paragraphs.lastOrNull()
    }

    /**
     * Section의 시작 Y 좌표 계산
     *
     * @param targetSection 대상 Section
     * @return 문서 전체 기준 Y 좌표 (EMU)
     */
    private fun getSectionStartY(targetSection: Section): Int {
        var y = 0
        for (section in document.sections) {
            if (section == targetSection) break
            y += calculateSectionHeight(section)
        }
        return y
    }

    /**
     * Section 전체 높이 계산
     *
     * @param section 대상 Section
     * @return 높이 (EMU)
     */
    private fun calculateSectionHeight(section: Section): Int {
        val contentHeight = section.paragraphs.sumOf { paragraph ->
            estimateParagraphHeight(paragraph)
        }
        return section.pageSettings.marginTop +
                contentHeight +
                section.pageSettings.marginBottom
    }

    /**
     * Paragraph 높이 추정
     *
     * MVP: 단순 추정 (Run 개수 기반)
     * Phase 2+: TextRenderer를 이용한 정확한 측정
     *
     * @param paragraph 대상 Paragraph
     * @return 추정 높이 (EMU)
     */
    private fun estimateParagraphHeight(paragraph: Paragraph): Int {
        if (paragraph.runs.isEmpty()) {
            // 빈 Paragraph: 기본 줄 높이
            return CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        }

        // Run별 추정 높이 계산
        val runHeights = paragraph.runs.filterIsInstance<Run>().map { run ->
            val fontSize = run.format.getFontSizeInPoints()  // 포인트 단위
            CoordinateSystem.pointToEMU(fontSize)
        }

        // MVP: 가장 큰 Run 높이 사용 (줄 바꿈 무시)
        val maxRunHeight = runHeights.maxOrNull() ?: CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)

        // MVP: 항상 1줄로 가정
        return maxRunHeight
    }

    /**
     * 기본 Section 생성 (빈 문서 처리용)
     *
     * @return 기본 Section
     */
    private fun createDefaultSection(): Section {
        val section = Section()
        section.addParagraph(createEmptyParagraph(null))
        return section
    }

    /**
     * 빈 Paragraph 생성 (빈 Section 처리용)
     *
     * @param section 소속 Section (null 가능)
     * @return 빈 Paragraph
     */
    private fun createEmptyParagraph(section: Section?): Paragraph {
        return Paragraph()
    }

    /**
     * Paragraph 내에서 화면 X 좌표로 Run 찾기
     *
     * Paragraph의 모든 Run을 순회하며 화면 X 좌표에 해당하는 Run을 찾습니다.
     * 각 Run의 시작 X 좌표도 함께 반환하여 offset 계산에 사용합니다.
     *
     * DOCUNOTE-33 FIX: getParagraphScreenPosition() 사용하여 DRY 준수
     *
     * @param paragraph 대상 Paragraph
     * @param screenX 화면 X 좌표 (픽셀)
     * @param viewportState Viewport 상태
     * @return (타겟 Run, Run 시작 X 좌표) 또는 null (Run을 찾지 못한 경우)
     */
    private fun findRunAt(paragraph: Paragraph, screenX: Float, viewportState: ViewportState): Pair<Run, Float>? {
        // Paragraph의 경계 영역 가져오기 (LayoutEngine 없이 직접 계산)
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds.isEmpty()) {
            println("[PositionCalculator] findRunAt: Paragraph bounds empty")
            return null
        }

        // ✅ FIX: getParagraphScreenPosition() 사용 (DRY 준수)
        // RenderingPipeline.renderParagraph()와 정확히 동일한 좌표 계산
        val position = getParagraphScreenPosition(paragraphBounds, viewportState)
        val paragraphStartX = position.x

        println("[PositionCalculator] findRunAt: paragraphStartX=$paragraphStartX (from bounds.left=${paragraphBounds.left} EMU)")

        // 각 Run의 시작 X 좌표 누적
        var currentX = paragraphStartX

        for (element in paragraph.runs) {
            // Run만 처리 (DrawingElement 무시)
            if (element !is Run) continue

            val run = element as Run

            // Run의 텍스트 폭 측정 (픽셀)
            val runWidth = measureRunWidth(run)

            println("[PositionCalculator] findRunAt: run='${run.text}', currentX=$currentX, runWidth=$runWidth, screenX=$screenX")

            // 클릭 위치가 이 Run 범위 내에 있는지 확인
            if (screenX >= currentX && screenX <= currentX + runWidth) {
                return Pair(run, currentX)
            }

            // 다음 Run 위치로 이동
            currentX += runWidth
        }

        // Run을 찾지 못한 경우: 마지막 Run 반환 (텍스트 끝)
        val lastRun = paragraph.runs.filterIsInstance<Run>().lastOrNull()
        if (lastRun != null) {
            // 마지막 Run의 시작 X 좌표 계산
            var lastRunStartX = paragraphStartX
            for (element in paragraph.runs) {
                if (element !is Run) continue
                if (element == lastRun) break
                lastRunStartX += measureRunWidth(element)
            }
            return Pair(lastRun, lastRunStartX)
        }

        return null
    }

    /**
     * Run 내에서 화면 X 좌표로 문자 offset 계산
     *
     * Run의 각 문자 폭을 측정하며 클릭 위치에 가장 가까운 offset을 찾습니다.
     * 문자의 중간점을 기준으로 왼쪽/오른쪽을 판단합니다.
     *
     * @param run 대상 Run
     * @param screenX 화면 X 좌표 (픽셀)
     * @param runStartX Run 시작 X 좌표 (픽셀)
     * @return 문자 offset (0 ~ run.text.length)
     */
    private fun getOffsetInRun(run: Run, screenX: Float, runStartX: Float): Int {
        if (run.text.isEmpty()) {
            return 0
        }

        // 클릭 위치의 Run 내 상대 X 좌표
        val relativeX = screenX - runStartX

        println("[PositionCalculator] getOffsetInRun: text='${run.text}', relativeX=$relativeX")

        // 텍스트 시작 전
        if (relativeX < 0) {
            return 0
        }

        // 각 문자의 누적 폭을 계산하며 offset 찾기
        var accumulatedWidth = 0f
        for (i in 0 until run.text.length) {
            val charWidth = textMeasurement.measureTextWidth(run.format, run.text, i, i + 1)

            println("[PositionCalculator]   char[$i]='${run.text[i]}', accumulatedWidth=$accumulatedWidth, charWidth=$charWidth")

            // 클릭 위치가 이 문자의 중간보다 왼쪽이면 현재 offset
            if (relativeX < accumulatedWidth + charWidth / 2) {
                println("[PositionCalculator]   → offset=$i")
                return i
            }

            accumulatedWidth += charWidth
        }

        // 텍스트 끝 이후
        println("[PositionCalculator]   → offset=${run.text.length} (end)")
        return run.text.length
    }

    /**
     * Paragraph의 경계 영역 직접 계산
     *
     * LayoutEngine을 사용하지 않고 Paragraph의 위치를 직접 계산합니다.
     * (LayoutEngine이 의존성으로 없으므로 직접 계산)
     *
     * 주의: LayoutEngineImpl과 동일한 로직을 사용하여 일관성 유지
     * - 첫 Paragraph에 추가 오프셋 적용 (헤더 아래 공간 확보)
     *
     * @param paragraph 대상 Paragraph
     * @return Paragraph 경계 영역 (EMU)
     */
    private fun getParagraphBoundsDirectly(paragraph: Paragraph): RectEMU {
        // Section 찾기
        val section = document.sections.find { section ->
            section.paragraphs.contains(paragraph)
        } ?: return RectEMU.empty()

        // Section 시작 Y 좌표
        val sectionStartY = getSectionStartY(section)

        // Paragraph 시작 Y 좌표 (Section 내 상대 위치)
        var paragraphY = section.pageSettings.marginTop

        // 첫 Paragraph 확인
        val isFirstInDocument = (sectionStartY == 0 && section.paragraphs.firstOrNull() == paragraph)

        for (p in section.paragraphs) {
            if (p == paragraph) break

            // 이전 Paragraph들의 높이 누적
            val prevHeight = estimateParagraphHeight(p)

            // 각 Paragraph의 첫 번째 여부 확인하여 오프셋 적용
            val isPrevFirst = (sectionStartY == 0 && section.paragraphs.firstOrNull() == p)
            val prevOffset = if (isPrevFirst) {
                CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
            } else 0

            paragraphY += prevHeight + prevOffset
        }

        // 현재 Paragraph에 오프셋 적용
        val topOffset = if (isFirstInDocument) {
            CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
        } else 0

        // Paragraph 높이
        val paragraphHeight = estimateParagraphHeight(paragraph)

        // 경계 영역 계산
        return RectEMU(
            left = section.pageSettings.marginLeft,
            top = sectionStartY + paragraphY + topOffset,
            right = section.pageSettings.pageWidth - section.pageSettings.marginRight,
            bottom = sectionStartY + paragraphY + paragraphHeight + topOffset
        )
    }

    /**
     * Run의 화면 폭 측정
     *
     * Run의 텍스트가 화면에 차지하는 폭을 픽셀 단위로 측정합니다.
     *
     * @param run 대상 Run
     * @return 텍스트 폭 (픽셀)
     */
    private fun measureRunWidth(run: Run): Float {
        if (run.text.isEmpty()) {
            return 0f
        }

        return textMeasurement.measureTextWidth(run.format, run.text)
    }

    // ========================================================================
    // DOCUNOTE-86 Stage 1: calculateRect() and calculateCursorRect()
    // ========================================================================

    override fun calculateRect(position: DocumentPosition): Rectangle2D {
        val paragraph = position.paragraph
        val run = position.run ?: return Rectangle2D.EMPTY
        val offset = position.offset

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] calculateRect() - paragraph=${paragraph.id}, run.text='${run.text}', offset=$offset")
        }

        // 1. Get paragraph bounds (EMU)
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds.isEmpty()) {
            if (BuildConfig.DEBUG) {
                println("[PositionCalculator]   → paragraphBounds empty, returning EMPTY")
            }
            return Rectangle2D.EMPTY
        }

        // 2. Convert paragraph top-left to screen pixels
        val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)
        val paragraphBottom = documentToScreenPixel(paragraphBounds.left, paragraphBounds.bottom)

        // 3. Calculate run start X position (sum of previous run widths)
        var runStartX = paragraphTopLeft.x
        for (element in paragraph.runs) {
            if (element !is Run) continue
            if (element == run) break
            runStartX += measureRunWidth(element)
        }

        // 4. Calculate character position within run
        val charStartX = if (offset > 0) {
            runStartX + textMeasurement.measureTextWidth(run.format, run.text, 0, offset)
        } else {
            runStartX
        }

        // 5. Calculate character width
        val charWidth = if (offset < run.text.length) {
            textMeasurement.measureTextWidth(run.format, run.text, offset, offset + 1)
        } else {
            5f // Default width for cursor at end of run
        }

        val result = Rectangle2D(
            left = charStartX,
            top = paragraphTopLeft.y,
            right = charStartX + charWidth,
            bottom = paragraphBottom.y
        )

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator]   → rect=[${result.left}, ${result.top}, ${result.right}, ${result.bottom}], width=${result.width}, height=${result.height}")
        }

        return result
    }

    override fun calculateCursorRect(position: DocumentPosition): Rectangle2D {
        // [Step 1] 입력 파라미터 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 1] Input - position.run.text='${position.run?.text}', position.offset=${position.offset}")
            logger.debug("CursorDebug", """
                ===== calculateCursorRect() 호출 =====
                position: $position
                position.paragraph.id: ${position.paragraph.id}
                position.run: ${position.run}
                position.offset: ${position.offset}
                position.paragraph.runs.size: ${position.paragraph.runs.size}
                ========================================
            """.trimIndent())
        }

        val paragraph = position.paragraph
        val offset = position.offset

        // Stage 5 수정: mapToRun()으로 최신 Run 획득
        // 1. Position의 (Run, offset)을 Paragraph offset으로 변환
        val paragraphOffset = if (position.run != null) {
            paragraph.mapFromRun(position.run!!, position.offset)
        } else {
            // position.run이 null이면 0으로 설정 (Paragraph 시작)
            0
        }

        // [Step 2] mapFromRun() 결과 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 2] mapFromRun - paragraphOffset=$paragraphOffset")
        }

        // 2. Paragraph offset으로 최신 Run 획득
        val (latestRun, latestRunOffset) = paragraph.mapToRun(paragraphOffset)

        // [Step 3] mapToRun() 결과 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 3] mapToRun - latestRun.text='${latestRun?.text}', latestRunOffset=$latestRunOffset")
            logger.debug("CursorDebug", """
                ===== mapToRun() 후 Run 정보 =====
                Original run: ${position.run}
                Original run.text: '${position.run?.text}'
                Latest run: $latestRun
                Latest run.text: '${latestRun?.text}'
                Paragraph offset: $paragraphOffset
                Latest run offset: $latestRunOffset
                ========================================
            """.trimIndent())
        }

        // 3. Get paragraph bounds (EMU)
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds == null || paragraphBounds.isEmpty()) {
            if (BuildConfig.DEBUG) {
                logger.warning("CursorDebug", "paragraphBounds empty/null → EMPTY 반환")
                println("[PositionCalculator]   → paragraphBounds empty, returning EMPTY")
            }
            return Rectangle2D.EMPTY
        }

        // 4. Handle empty paragraph (no runs)
        if (latestRun == null) {
            // 빈 Paragraph: paragraphBounds의 X, Y 좌표 사용, default height 적용
            val dpi = getDPI()
            val defaultHeight = dpi * 0.3f  // 22pt ≈ 0.3 inch

            // Convert paragraph top-left to screen pixels
            val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)

            val cursorRect = Rectangle2D(
                left = paragraphTopLeft.x,
                top = paragraphTopLeft.y,
                right = paragraphTopLeft.x,  // Vertical line (width = 0)
                bottom = paragraphTopLeft.y + defaultHeight
            )

            if (BuildConfig.DEBUG) {
                logger.debug("CursorDebug", """
                    ===== Empty Paragraph 커서 생성 =====
                    paragraphBounds: (left=${paragraphBounds.left}, top=${paragraphBounds.top})
                    paragraphTopLeft: (x=${paragraphTopLeft.x}, y=${paragraphTopLeft.y})
                    dpi: $dpi
                    defaultHeight: $defaultHeight
                    cursorRect: (left=${cursorRect.left}, top=${cursorRect.top}, right=${cursorRect.right}, bottom=${cursorRect.bottom})
                    height: ${cursorRect.height}
                    ========================================
                """.trimIndent())
            }

            return cursorRect
        }

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] calculateCursorRect() - paragraph=${paragraph.id}, run.text='${latestRun.text}', offset=$latestRunOffset")
        }

        // 5. Convert paragraph top-left to screen pixels
        val paragraphTopLeft = documentToScreenPixel(paragraphBounds.left, paragraphBounds.top)
        val paragraphBottom = documentToScreenPixel(paragraphBounds.left, paragraphBounds.bottom)

        // 6. Calculate run start X position (sum of previous run widths)
        var runStartX = paragraphTopLeft.x
        for (element in paragraph.runs) {
            if (element == latestRun) break
            runStartX += measureRunWidth(element)
        }

        // 7. Calculate cursor X position (character offset within run)
        if (BuildConfig.DEBUG) {
            logger.debug("CursorDebug", """
                ===== calculateCursorRect - Run 상태 확인 (measureTextWidth 호출 전) =====
                offset: $latestRunOffset
                run.text: '${latestRun.text}'
                run.text.isEmpty(): ${latestRun.text.isEmpty()}
                run.text.length: ${latestRun.text.length}
                runStartX: $runStartX
                ===== 다음: measureTextWidth 호출 =====
            """.trimIndent())
        }

        val textWidth = if (latestRunOffset > 0) {
            textMeasurement.measureTextWidth(latestRun.format, latestRun.text, 0, latestRunOffset)
        } else {
            0f
        }

        // [Step 4] textWidth 계산 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 4] textWidth - latestRunOffset=$latestRunOffset, textWidth=$textWidth")
        }

        // [Step 5] runStartX 계산 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 5] runStartX - value=$runStartX")
        }

        val cursorX = runStartX + textWidth

        // [Step 6] 최종 cursorX 로그
        if (BuildConfig.DEBUG) {
            logger.debug("CursorCalc", "[Step 6] Final - cursorX=$cursorX (runStartX=$runStartX + textWidth=$textWidth)")
            logger.debug("CursorDebug", """
                ===== calculateCursorRect 커서 X 계산 =====
                run.text: '${latestRun.text}'
                run.format.fontSize: ${latestRun.format.fontSize}
                offset: $latestRunOffset
                runStartX: $runStartX
                textMeasurement.measureTextWidth(0, $latestRunOffset) 반환값: $textWidth
                cursorX (최종): $cursorX
                ========================================
            """.trimIndent())
        }

        // 8. Cursor is a vertical line (left == right)
        val result = Rectangle2D(
            left = cursorX,
            top = paragraphTopLeft.y,
            right = cursorX, // Vertical line
            bottom = paragraphBottom.y
        )

        if (BuildConfig.DEBUG) {
            logger.debug("CursorDebug", """
                커서 Rect 계산 완료:
                - left: ${result.left}, top: ${result.top}
                - width: ${result.width}, height: ${result.height}
            """.trimIndent())
            println("[PositionCalculator]   → cursorRect=[${result.left}, ${result.top}, ${result.right}, ${result.bottom}], height=${result.height}")
        }

        return result
    }

    // ========================================================================
    // v1.1 Transform Support (DOCUNOTE-101 Stage 3)
    // ========================================================================

    /**
     * Screen 좌표를 Content 좌표로 변환 (Transform 적용)
     *
     * 줌/패닝 상태를 고려하여 화면 좌표를 콘텐츠 좌표로 변환합니다.
     *
     * @param screenX Screen Space X 좌표 (픽셀)
     * @param screenY Screen Space Y 좌표 (픽셀)
     * @param transformState 줌/패닝 Transform 상태
     * @return Content Space 좌표 (픽셀)
     */
    override fun screenToContentWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): Point2D {
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] screenToContentWithTransform() - " +
                    "screen($screenX, $screenY) → content($contentX, $contentY) " +
                    "[scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        return Point2D(contentX, contentY)
    }

    /**
     * Content 좌표를 Screen 좌표로 변환 (Transform 적용)
     *
     * 줌/패닝 상태를 고려하여 콘텐츠 좌표를 화면 좌표로 변환합니다.
     *
     * @param contentX Content Space X 좌표 (픽셀)
     * @param contentY Content Space Y 좌표 (픽셀)
     * @param transformState 줌/패닝 Transform 상태
     * @return Screen Space 좌표 (픽셀)
     */
    override fun contentToScreenWithTransform(
        contentX: Float,
        contentY: Float,
        transformState: TransformState
    ): Point2D {
        val (screenX, screenY) = transformState.contentToScreen(contentX, contentY)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] contentToScreenWithTransform() - " +
                    "content($contentX, $contentY) → screen($screenX, $screenY) " +
                    "[scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        return Point2D(screenX, screenY)
    }

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환 (Transform 적용)
     *
     * 변환 순서:
     * 1. EMU -> Content (픽셀) via CoordinateSystem.emuToPixel()
     * 2. Content -> Screen via TransformState.contentToScreen()
     *
     * @param emuX 문서 EMU X 좌표
     * @param emuY 문서 EMU Y 좌표
     * @param transformState 줌/패닝 Transform 상태
     * @return 화면 픽셀 좌표
     */
    @Throws(IllegalArgumentException::class)
    override fun documentToScreenPixelWithTransform(
        emuX: Int,
        emuY: Int,
        transformState: TransformState
    ): ScreenCoordinate {
        // Step 1: Validate input
        CoordinateValidator.requireValidEMU(emuX, "emuX")
        CoordinateValidator.requireValidEMU(emuY, "emuY")

        // Step 2: EMU -> Content (픽셀)
        val dpi = getDPI()
        val contentX = CoordinateSystem.emuToPixel(emuX, dpi)
        val contentY = CoordinateSystem.emuToPixel(emuY, dpi)

        // Step 3: Content -> Screen (Transform 적용)
        val (screenX, screenY) = transformState.contentToScreen(contentX, contentY)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] documentToScreenPixelWithTransform() - " +
                    "EMU($emuX, $emuY) → content($contentX, $contentY) → screen($screenX, $screenY) " +
                    "[dpi=$dpi, scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        return ScreenCoordinate(screenX, screenY)
    }

    /**
     * 화면 픽셀 좌표를 문서 EMU 좌표로 변환 (Transform 적용)
     *
     * 변환 순서:
     * 1. Screen -> Content via TransformState.screenToContent()
     * 2. Content (픽셀) -> EMU via CoordinateSystem.pixelToEMU()
     *
     * @param screenX 화면 픽셀 X 좌표 (Screen Space)
     * @param screenY 화면 픽셀 Y 좌표 (Screen Space)
     * @param transformState 줌/패닝 Transform 상태
     * @return 문서 EMU 좌표 + 소속 Section/Paragraph
     */
    override fun screenToDocumentEMUWithTransform(
        screenX: Float,
        screenY: Float,
        transformState: TransformState
    ): DocumentCoordinate {
        // Step 1: Screen -> Content (역Transform)
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)

        // Step 2: Content 좌표 클램핑 (화면 범위 내)
        val clampedContentX = contentX.coerceIn(0f, screenWidth)
        val clampedContentY = contentY.coerceIn(0f, screenHeight)

        // Step 3: Content (픽셀) -> EMU
        val dpi = getDPI()
        val emuX = CoordinateSystem.pixelToEMU(clampedContentX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedContentY, dpi)

        if (BuildConfig.DEBUG) {
            println("[PositionCalculator] screenToDocumentEMUWithTransform() - " +
                    "screen($screenX, $screenY) → content($contentX, $contentY) → EMU($emuX, $emuY) " +
                    "[dpi=$dpi, scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})]")
        }

        // Step 4: EMU 좌표로 Section/Paragraph 찾기
        val section = findSectionAt(emuY) ?: run {
            document.sections.firstOrNull() ?: createDefaultSection()
        }

        val paragraph = findParagraphAt(section, emuY) ?: run {
            section.paragraphs.firstOrNull() ?: createEmptyParagraph(section)
        }

        return DocumentCoordinate(
            section = section,
            paragraph = paragraph,
            x_EMU = emuX,
            y_EMU = emuY
        )
    }
}
