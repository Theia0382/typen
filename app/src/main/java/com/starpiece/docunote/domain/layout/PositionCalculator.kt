package com.starpiece.docunote.domain.layout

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
     * 화면 DPI 반환
     *
     * EMU → 픽셀 변환에 사용되는 DPI 값을 반환합니다.
     * 본 메서드는 DOCUNOTE-146 Stage 2 에서 인터페이스 시그니처로 추가되어
     * `(positionCalculator as? PositionCalculatorImpl)?.getDPI()` cast 패턴을
     * 제거하고 DIP (Dependency Inversion Principle) 를 충실히 준수합니다.
     *
     * # 호출 위치 (DIP 충실 후)
     *
     * - `presentation/rendering/BackgroundRenderer.kt` — 배경 렌더링 DPI
     * - `presentation/rendering/RenderingPipeline.kt` — 통합 렌더링 DPI
     * - `presentation/rendering/SelectionRenderer.kt` — 선택 영역 DPI
     * - `presentation/compose/screens/EditorCanvas.kt` — Canvas DPI
     *
     * # 구현체별 의미
     *
     * - [com.starpiece.docunote.domain.layout.PositionCalculatorImpl] —
     *   `DpiConstants.densityToDpi(screenDensity)` 반환 (디바이스 실제 DPI)
     * - 테스트 mock/fake — default implementation 사용 (`CoordinateSystem.DEFAULT_DPI`, 160f)
     *   를 통해 override 없이도 컴파일 통과 (UDQ-3 default impl 정책)
     *
     * # 캐싱 정책
     *
     * 본 값은 구현체에 따라 캐시될 수 있습니다. 일반적으로 `setScreenSize` 등으로
     * viewport 가 변경되어도 자동 갱신되지 않을 수 있으니, 동적 DPI 가 필요한 경우
     * 호출자가 명시적으로 재조회해야 합니다.
     *
     * @return 화면 DPI (일반적으로 72~800 범위)
     *
     * @see DpiConstants.densityToDpi
     * @see CoordinateSystem.DEFAULT_DPI
     */
    fun getDPI(): Float = CoordinateSystem.DEFAULT_DPI    // Default implementation (UDQ-3)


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
     * **DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A)**: emuX/emuY 인자 Int → Long 격상.
     * RectEMU/PointEMU/CoordinateSystem/CoordinateValidator Long 정합 cascade — Domain 좌표 SSoT 단일화.
     *
     * @param emuX 문서 EMU X 좌표 (Long)
     * @param emuY 문서 EMU Y 좌표 (Long)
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
    fun documentToScreenPixel(emuX: Long, emuY: Long): Point2D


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
     * @see CoordinateValidator.requireValidPixelCoordinate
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
     * **DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A)**: emuX/emuY 인자 Int → Long 격상.
     *
     * @param emuX 문서 EMU X 좌표 (Long)
     * @param emuY 문서 EMU Y 좌표 (Long)
     * @param transformState 줌/패닝 Transform 상태
     * @return 화면 픽셀 좌표
     * @throws IllegalArgumentException emuX 또는 emuY가 음수이거나 범위 초과 시
     *
     * 사용 예:
     * ```kotlin
     * val transformState = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 50f)
     * val point = positionCalculator.documentToScreenPixelWithTransform(
     *     emuX = 914400L,  // 1 inch
     *     emuY = 1828800L, // 2 inches
     *     transformState = transformState
     * )
     * // point: 줌 및 오프셋이 적용된 화면 좌표 (픽셀)
     * ```
     *
     * @see documentToScreenPixel
     * @see TransformState
     */
    @Throws(IllegalArgumentException::class)
    fun documentToScreenPixelWithTransform(
        emuX: Long,
        emuY: Long,
        transformState: TransformState
    ): Point2D = documentToScreenPixel(emuX, emuY) // Default implementation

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
