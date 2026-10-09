package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.*

/**
 * 좌표 변환 담당 인터페이스
 *
 * 화면 픽셀 좌표와 문서 EMU 좌표 간 변환을 수행합니다.
 * 터치 위치를 문서 구조(Paragraph, Run)로 매핑하는 hit test 는
 * [com.starpiece.docunote.domain.layout.LayoutEngine.hitTestText] 가 담당합니다.
 *
 * 좌표 공간 정의:
 * - Screen Space: 디바이스 화면 좌표 (원점 = 화면 왼쪽 상단)
 * - Content Space: 문서 콘텐츠 좌표 (원점 = 문서 첫 페이지 왼쪽 상단)
 * - Document EMU: .docx 표준 좌표 (원점 = 문서 시작점)
 *
 * 사용 예
 * ```kotlin
 * val calculator = PositionCalculatorImpl(screenDensity)
 *
 * // Presentation: 문서 EMU 좌표를 화면 픽셀 좌표로 변환해 렌더러에 전달
 * val screenPoint = calculator.documentToScreenPixel(emuX, emuY)
 * ```
 */
interface PositionCalculator {

    /**
     * 화면 DPI 반환
     *
     * EMU → 픽셀 변환에 사용되는 DPI 값을 반환합니다.
     * 본 메서드는 인터페이스 시그니처로 노출되어
     * `(positionCalculator as? PositionCalculatorImpl)?.getDPI()` cast 패턴 없이
     * DIP (Dependency Inversion Principle) 를 충실히 준수합니다.
     *
     * # 호출 위치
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
     *   를 통해 override 없이도 컴파일 통과 (default impl 정책)
     *
     * # 캐싱 정책
     *
     * 본 값은 구현체에 따라 캐시될 수 있습니다. 일반적으로 구현체 생성 이후 자동
     * 갱신되지 않을 수 있으니, 동적 DPI 가 필요한 경우 호출자가 명시적으로 재조회해야
     * 합니다.
     *
     * 본 DPI 는 EMU ↔ 픽셀의 **래스터** 변환에만 쓰인다 — 텍스트 줄바꿈 측정은 이 값과
     * 무관하게 정준 DPI(`CanonicalLayoutDpi.DPI`, 72f 고정)를 쓰는 별도 측정 풀이 담당한다.
     *
     * @return 화면 DPI (일반적으로 72~800 범위)
     *
     * @see DpiConstants.densityToDpi
     * @see CoordinateSystem.DEFAULT_DPI
     */
    fun getDPI(): Float = CoordinateSystem.DEFAULT_DPI    // Default implementation


    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환
     *
     * 문서 내 요소의 EMU 좌표를 화면 렌더링을 위한 픽셀 좌표로 변환합니다.
     * 렌더링 시 문서 요소의 화면 위치 계산에 사용됩니다.
     *
     * **CoordinateValidator 통합**:
     * - emuX, emuY 검증: 음수 및 범위 초과 거부
     * - 조기 검증으로 Fail-Fast 보장
     *
     * emuX/emuY 인자는 Long 입니다.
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
     *
     * **사용 예**:
     * ```kotlin
     * // 렌더링 시 손글씨 스트로크의 화면 위치 계산
     * fun renderStroke(strokePoints: List<StrokePoint>, canvas: Canvas) {
     *     try {
     *         val points = strokePoints.map { point ->
     *             calculator.documentToScreenPixel(point.x, point.y)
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
     */
    @Throws(IllegalArgumentException::class)
    fun documentToScreenPixel(emuX: Long, emuY: Long): PointPx


    /**
     * 문서 좌표 사각형을 화면 좌표 사각형으로 변환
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
    fun documentToScreenRect(rect: RectEMU): RectPx

}
