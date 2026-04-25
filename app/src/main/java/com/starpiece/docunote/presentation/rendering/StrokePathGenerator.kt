package com.starpiece.docunote.presentation.rendering

import android.graphics.Path
import android.graphics.PointF
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.CoordinateSystem
import kotlin.math.sqrt

/**
 * 가변 굵기 외곽선(Outline) Path 생성기
 *
 * StrokePoint 리스트를 포인트별 필압에 따른 가변 굵기 외곽선 Path로 변환합니다.
 * 생성된 Path는 [android.graphics.Paint.Style.FILL]로 채워서 렌더링해야 합니다.
 *
 * ## 알고리즘 개요
 *
 * 1. **전처리**: EMU -> Pixel 좌표 변환 + 포인트별 halfWidth 계산
 *    - 위치: [CoordinateSystem.emuToPixel] (SSoT)
 *    - 굵기: [DeterministicBrush.calculateWidth] (SSoT) -> [CoordinateSystem.pointToPixel] -> /2
 *
 * 2. **중복 필터링**: 연속 근접 포인트 제거 (영벡터 방지)
 *    - 기준: 인접 포인트 간 유클리드 거리 < [MIN_SEGMENT_DISTANCE] (0.5px)
 *
 * 3. **테이퍼(Taper) 적용**: 양끝 halfWidth를 거리 기반 smoothstep으로 감쇠
 *    - 테이퍼 범위: `taperDistance = endHalfWidth * TAPER_DISTANCE_RATIO`
 *    - 감쇠 곡선: smoothstep `t²(3-2t)` (ease-in-out S자 곡선)
 *    - 내부 감쇠: 기존 포인트의 halfWidth만 수정, 스트로크 길이 변화 없음
 *    - 겹침 처리: 짧은 스트로크에서 `min(startFactor, endFactor)` 적용
 *
 * 4. **법선(Normal) 벡터 계산**:
 *    - 접선(Tangent): 중앙 차분 (내부 포인트), 단방향 차분 (끝점)
 *    - 법선: 접선의 왼쪽 수직 방향 `N = (-Ty, Tx)`
 *
 * 5. **외곽선 포인트 생성**:
 *    - 좌측: `P[i] + N[i] * halfWidth[i]`
 *    - 우측: `P[i] - N[i] * halfWidth[i]`
 *
 * 6. **Catmull-Rom -> cubicTo 변환**:
 *    - `tau = 0.5`, `t = tau / 3.0`
 *    - 4개 연속 포인트 P0, P1, P2, P3에서:
 *      - `CP1 = P1 + (P2 - P0) * t`
 *      - `CP2 = P2 - (P3 - P1) * t`
 *      - `cubicTo(CP1, CP2, P2)`
 *
 * 7. **Path 조립**:
 *    ```
 *    moveTo(left[0])
 *    -> Catmull-Rom(left[0..N-1]) 정방향
 *    -> lineTo(right[N-1])  (테이퍼 수렴: left≈right)
 *    -> Catmull-Rom(right[N-1..0]) 역방향
 *    -> close()  (테이퍼 수렴: left[0]≈right[0])
 *    ```
 *
 * ## 성능 목표
 * - 1000포인트 < 5ms (예상 ~1.5ms)
 * - 객체 생성 최소화 (ArrayList 사전 할당)
 *
 * @property dpi 디스플레이 DPI (EMU -> Pixel 변환용)
 * @see DeterministicBrush 굵기 계산 SSoT
 * @see CoordinateSystem 좌표 변환 SSoT
 * @see StrokePathConverter 기존 균일 굵기 Path 변환기 (PEN, HIGHLIGHTER용)
 */
class StrokePathGenerator(
    private val dpi: Float
) {
    companion object {
        @Suppress("unused")
        private const val TAG = "StrokePathGenerator"

        /**
         * Catmull-Rom 기본 장력(tension) 매개변수
         *
         * 0.5 = Centripetal Catmull-Rom (표준값)
         * - 0.0에 가까울수록 직선에 가까움
         * - 1.0에 가까울수록 타이트한 곡선
         *
         * Catmull-Rom -> Bezier 변환 시 실제 계수: `tau / 3.0`
         */
        const val DEFAULT_TENSION: Float = 0.5f

        /**
         * 원호 근사 상수 (90도 원호를 cubicTo로 근사)
         *
         * `k = 4/3 * (sqrt(2) - 1) = 0.5522847498...`
         *
         * 90도 원호를 하나의 cubicTo로 표현할 때,
         * 제어점 오프셋으로 이 상수를 사용합니다.
         * 반원(180도)은 2개의 cubicTo (각 90도)로 분할합니다.
         */
        const val ARC_APPROXIMATION_CONSTANT: Float = 0.5522847498f

        /**
         * 최소 세그먼트 거리 (Pixel)
         *
         * 이 거리 미만의 연속 포인트는 중복으로 간주하여 필터링합니다.
         * 법선 벡터 계산 시 영벡터를 방지합니다.
         */
        const val MIN_SEGMENT_DISTANCE: Float = 0.5f

        /**
         * halfWidth 대비 최소 세그먼트 거리 비율
         *
         * 큰 halfWidth를 가진 포인트 근처에서는 외곽선 오프셋이 크므로,
         * 인접 포인트 간 공간 거리도 비례하여 커야 외곽선이 안정적입니다.
         * 동적 최소 거리 = max(MIN_SEGMENT_DISTANCE, maxHalfWidth * 이 비율)
         */
        const val HALF_WIDTH_DISTANCE_RATIO: Float = 0.5f

        /**
         * 영벡터 판정 임계값
         *
         * 접선 벡터의 길이가 이 값 미만이면 영벡터로 간주하고
         * 이전 법선 벡터를 재사용합니다.
         */
        private const val ZERO_VECTOR_THRESHOLD: Float = 1e-6f

        /**
         * 테이퍼 거리 대 반폭 비율
         *
         * 테이퍼 범위를 끝점 halfWidth에 비례하여 결정합니다.
         * `taperDistance = halfWidth * TAPER_DISTANCE_RATIO`
         *
         * 예: halfWidth=10px, ratio=2.0 -> 끝점에서 20px 이내의 포인트만 감쇠
         *
         * 업계 표준 방식(Wacom WILL SDK 등)에서 테이퍼 범위를 끝점의
         * 반폭에 비례시키면, 굵은 스트로크는 긴 테이퍼, 얇은 스트로크는
         * 짧은 테이퍼를 자연스럽게 적용합니다.
         *
         * 튜닝: 1.5~3.0 범위 권장 (작을수록 급격한 수렴, 클수록 완만한 수렴)
         */
        const val TAPER_DISTANCE_RATIO: Float = 2.0f

        /**
         * 테이퍼 적용 후 최소 halfWidth (Pixel)
         *
         * 0으로 수렴하면 외곽선 좌/우 포인트가 완전히 겹쳐
         * degenerate segment가 발생할 수 있으므로,
         * 서브픽셀 최소값을 유지합니다.
         */
        private const val TAPER_MIN_HALF_WIDTH: Float = 0.01f
    }

    /**
     * 픽셀 공간의 포인트 + 반폭(halfWidth) 정보
     *
     * 중간 계산 결과를 보관하는 내부 데이터 구조입니다.
     * 클래스 외부에 노출하지 않습니다.
     *
     * @property x 픽셀 X 좌표
     * @property y 픽셀 Y 좌표
     * @property halfWidth 해당 포인트에서의 반폭 (픽셀 단위)
     */
    private data class PixelPointWithWidth(
        val x: Float,
        val y: Float,
        val halfWidth: Float
    )

    /**
     * 완성된 Stroke의 전체 Outline Path 생성
     *
     * Stroke의 StrokePoint 리스트를 가변 굵기 외곽선 Path로 변환합니다.
     * 각 포인트의 필압(pressure)에 따라 굵기가 달라지며,
     * Catmull-Rom 스플라인으로 부드러운 곡선을 생성합니다.
     *
     * 반환되는 Path는 닫힌 외곽선이므로
     * `Paint.style = Paint.Style.FILL`로 렌더링해야 합니다.
     *
     * @param stroke Domain Stroke (EMU 좌표, 필압 포함)
     * @return Outline Path (Pixel 좌표, FILL용). 빈 스트로크는 빈 Path를 반환합니다.
     */
    fun generateOutlinePath(stroke: Stroke): Path {
        val path = Path()
        buildOutlineInto(stroke, path)
        return path
    }

    /**
     * 완성된 Stroke의 전체 Outline Path 생성 (Path 재사용 버전)
     *
     * 기존 [generateOutlinePath]와 동일한 알고리즘이나,
     * 외부에서 제공한 Path 객체를 재사용하여 GC 압력을 최소화합니다.
     *
     * 실시간 렌더링(120Hz)에서 매 프레임 Path 객체를 새로 생성하는 대신,
     * `reusePath.reset()` 후 재빌드하여 메모리 할당을 방지합니다.
     *
     * @param stroke Domain Stroke (EMU 좌표, 필압 포함)
     * @param reusePath 재사용할 Path 객체 (내부에서 reset() 호출)
     * @return 전달받은 reusePath (Outline Path로 채워짐, FILL용)
     */
    fun generateOutlinePath(stroke: Stroke, reusePath: Path): Path {
        reusePath.reset()
        buildOutlineInto(stroke, reusePath)
        return reusePath
    }

    /**
     * Stroke의 중심선 Path 생성 (균일 굵기용)
     *
     * PEN, HIGHLIGHTER 등 가변 굵기가 불필요한 PenType용.
     * `Paint.style = Paint.Style.STROKE` + `Paint.strokeWidth`로 렌더링합니다.
     * Catmull-Rom 스플라인으로 부드러운 곡선을 생성하여,
     * [StrokePathConverter.toPath]의 lineTo 방식 대비 곡선 품질이 향상됩니다.
     *
     * @param stroke 변환할 Stroke (EMU 좌표)
     * @param reusePath 재사용할 Path 객체 (null이면 새로 생성)
     * @return 중심선 Path (Pixel 좌표)
     */
    fun generateCenterPath(stroke: Stroke, reusePath: Path? = null): Path {
        val path = reusePath?.also { it.reset() } ?: Path()
        buildCenterInto(stroke, path)
        return path
    }

    /**
     * Outline Path 빌드 핵심 로직 (내부 공유)
     *
     * [generateOutlinePath] 두 오버로드가 공유하는 핵심 구현입니다.
     * 전달된 path에 직접 외곽선을 빌드합니다.
     * path는 빈 상태로 전달되어야 합니다 (reset은 호출자 책임).
     *
     * @param stroke Domain Stroke (EMU 좌표, 필압 포함)
     * @param path 외곽선을 빌드할 대상 Path
     */
    private fun buildOutlineInto(stroke: Stroke, path: Path) {
        if (stroke.points.isEmpty()) return

        // Step 1: EMU -> Pixel 변환 + 포인트별 halfWidth 계산
        val pixelPoints = convertToPixelPoints(stroke)

        // Step 2: 중복 포인트 필터링 (영벡터 방지)
        val filteredPoints = filterDuplicatePoints(pixelPoints)

        // Step 3: 경계 케이스 처리
        if (filteredPoints.isEmpty()) return

        val maxHalfWidth = filteredPoints.maxOf { it.halfWidth }

        if (filteredPoints.size == 1 || isSpatiallyTrivial(filteredPoints, maxHalfWidth)) {
            // 단일 포인트이거나 이동 거리가 무의미한 "정지 스트로크" → 원으로 렌더링
            val centerX = filteredPoints.map { it.x }.average().toFloat()
            val centerY = filteredPoints.map { it.y }.average().toFloat()
            path.addCircle(centerX, centerY, maxHalfWidth, Path.Direction.CW)
            return
        }

        // Step 4: 법선 벡터 계산
        val normals = calculateNormals(filteredPoints)

        // Step 5: 좌/우 외곽선 포인트 생성
        val (leftOutline, rightOutline) = buildOutlinePoints(filteredPoints, normals)

        // Step 6: Path 조립 (Catmull-Rom 보간 + 접선 연속 캡)
        buildOutlinePath(path, leftOutline, rightOutline)
    }

    /**
     * Center Path 빌드 핵심 로직 (내부 공유)
     *
     * [generateCenterPath]의 핵심 구현입니다.
     * EMU 좌표를 Pixel로 변환하고, 중복 포인트를 필터링한 뒤,
     * Catmull-Rom 스플라인으로 부드러운 중심선 곡선을 생성합니다.
     *
     * @param stroke Domain Stroke (EMU 좌표)
     * @param path 중심선을 빌드할 대상 Path
     */
    private fun buildCenterInto(stroke: Stroke, path: Path) {
        val points = stroke.points
        if (points.isEmpty()) return

        // 0포인트: 빈 Path (위에서 처리됨)
        // Step 1: EMU -> Pixel 변환 (halfWidth는 사용하지 않지만 convertToPixelPoints 재사용)
        val pixelPoints = convertToPixelPoints(stroke)

        // Step 2: 중복 포인트 필터링
        val filteredPoints = filterDuplicatePoints(pixelPoints)
        if (filteredPoints.isEmpty()) return

        // 1포인트: 점 (moveTo만)
        if (filteredPoints.size == 1) {
            path.moveTo(filteredPoints[0].x, filteredPoints[0].y)
            return
        }

        // 2포인트: 직선
        if (filteredPoints.size == 2) {
            path.moveTo(filteredPoints[0].x, filteredPoints[0].y)
            path.lineTo(filteredPoints[1].x, filteredPoints[1].y)
            return
        }

        // 3+ 포인트: Catmull-Rom 스플라인
        val centerPoints = ArrayList<PointF>(filteredPoints.size)
        for (fp in filteredPoints) {
            centerPoints.add(PointF(fp.x, fp.y))
        }

        path.moveTo(centerPoints[0].x, centerPoints[0].y)
        appendCatmullRomCurve(path, centerPoints)
    }

    /**
     * 외곽선 포인트 쌍 생성 (테스트/디버그용)
     *
     * 내부 알고리즘의 중간 결과를 노출하여
     * 외곽선 포인트의 정확성을 검증할 수 있습니다.
     *
     * @param stroke Domain Stroke
     * @return Pair(leftOutline, rightOutline) 각각 PointF 리스트.
     *         빈 스트로크는 빈 리스트 쌍을 반환합니다.
     */
    internal fun generateOutlinePoints(stroke: Stroke): Pair<List<PointF>, List<PointF>> {
        if (stroke.points.isEmpty()) return Pair(emptyList(), emptyList())

        val pixelPoints = convertToPixelPoints(stroke)
        val filteredPoints = filterDuplicatePoints(pixelPoints)

        if (filteredPoints.size < 2) return Pair(emptyList(), emptyList())

        val normals = calculateNormals(filteredPoints)
        return buildOutlinePoints(filteredPoints, normals)
    }

    // ===== Step 1: EMU -> Pixel 변환 + halfWidth 계산 =====

    /**
     * StrokePoint 리스트를 Pixel 좌표 + halfWidth로 변환
     *
     * 변환 체인:
     * - 위치: `StrokePoint.x/y` (EMU, Int) -> [CoordinateSystem.emuToPixel] -> Float (Pixel)
     * - 굵기: [DeterministicBrush.calculateWidth]`(profile, baseWidth, pressure)` -> Float (Points)
     *         -> [CoordinateSystem.pointToPixel]`(widthPt, dpi)` -> Float (Pixel) -> `/2` -> halfWidth
     *
     * [DeterministicBrush.getProfile]은 캐시된 인스턴스를 반환하므로,
     * 루프 밖에서 1회만 호출하여 불필요한 Map 조회를 회피합니다.
     *
     * @param stroke Domain Stroke
     * @return Pixel 좌표 + 반폭 리스트
     */
    private fun convertToPixelPoints(stroke: Stroke): List<PixelPointWithWidth> {
        val profile = DeterministicBrush.getProfile(stroke.penType)
        val points = stroke.points
        val result = ArrayList<PixelPointWithWidth>(points.size)

        for (point in points) {
            val px = CoordinateSystem.emuToPixel(point.x, dpi)
            val py = CoordinateSystem.emuToPixel(point.y, dpi)
            val widthPt = DeterministicBrush.calculateWidth(profile, stroke.baseWidth, point.pressure)
            val widthPx = CoordinateSystem.pointToPixel(widthPt, dpi)
            result.add(PixelPointWithWidth(px, py, widthPx / 2f))
        }

        return result
    }

    // ===== Step 2: 중복 포인트 필터링 =====

    /**
     * 연속 동일/근접 포인트 필터링
     *
     * 스타일러스 정지 시 동일 좌표의 포인트가 연속으로 수집될 수 있습니다.
     * 이런 포인트가 있으면 접선 벡터가 영벡터가 되어 법선 계산이 불가합니다.
     *
     * 필터링 기준: 인접 포인트 간 유클리드 거리 < 동적 최소 거리
     * 동적 최소 거리 = max([MIN_SEGMENT_DISTANCE], maxHalfWidth * [HALF_WIDTH_DISTANCE_RATIO])
     *
     * halfWidth가 클수록 외곽선 오프셋이 크므로, 인접 포인트 간
     * 공간 거리도 비례하여 커야 외곽선 self-intersection을 방지합니다.
     *
     * @param points 원본 PixelPointWithWidth 리스트
     * @return 필터링된 리스트 (원본이 비어있지 않으면 최소 1개 보장)
     */
    private fun filterDuplicatePoints(
        points: List<PixelPointWithWidth>
    ): List<PixelPointWithWidth> {
        if (points.isEmpty()) return emptyList()

        val result = ArrayList<PixelPointWithWidth>(points.size)
        result.add(points[0])

        for (i in 1 until points.size) {
            val prev = result.last()
            val curr = points[i]
            val dx = curr.x - prev.x
            val dy = curr.y - prev.y
            val distSq = dx * dx + dy * dy

            // 동적 최소 거리: halfWidth에 비례
            val maxHw = maxOf(prev.halfWidth, curr.halfWidth)
            val dynamicMin = maxOf(MIN_SEGMENT_DISTANCE, maxHw * HALF_WIDTH_DISTANCE_RATIO)

            if (distSq >= dynamicMin * dynamicMin) {
                result.add(curr)
            }
        }

        return result
    }

    // ===== Step 2.5: 테이퍼(Taper) 적용 =====

    /**
     * Hermite smoothstep 보간 함수
     *
     * `t * t * (3 - 2 * t)` — 0에서 시작하여 부드럽게 1에 도달하는 S자 곡선(ease-in-out)
     *
     * 선형 보간 대비 장점:
     * - 끝점 근처(t≈0)에서 거의 0으로 부드럽게 시작 (자연스러운 뾰족함)
     * - 테이퍼 경계(t≈1)에서 부드럽게 1에 수렴 (감쇠-비감쇠 경계 불연속 방지)
     * - 미분값: f'(0)=0, f'(1)=0 (양 끝에서 접선 기울기 0)
     *
     * @param t 보간 매개변수 [0.0, 1.0] 범위 (clamp 없음, 호출자 책임)
     * @return smoothstep 결과 [0.0, 1.0]
     */
    private fun smoothstep(t: Float): Float {
        return t * t * (3f - 2f * t)
    }

    /**
     * 스트로크 양끝에 거리 기반 smoothstep 테이퍼를 적용
     *
     * 업계 표준 테이퍼 설계 원칙:
     * 1. **내부 감쇠**: 스트로크를 늘리지 않고, 기존 포인트의 halfWidth만 수정
     * 2. **거리 기반 범위**: 포인트 수가 아닌, 끝점에서의 누적 거리로 테이퍼 범위 결정
     * 3. **halfWidth 비례 테이퍼 길이**: `taperDistance = endHalfWidth * TAPER_DISTANCE_RATIO`
     * 4. **smoothstep 감쇠**: 선형이 아닌 S자 곡선으로 자연스러운 수렴
     * 5. **최소 halfWidth 유지**: 0이 아닌 서브픽셀 최소값 ([TAPER_MIN_HALF_WIDTH])
     *
     * ### 알고리즘
     *
     * **시작 테이퍼** (P[0] 근처):
     * ```
     * taperDistance = P[0].halfWidth * TAPER_DISTANCE_RATIO
     * P[0]에서 정방향으로 누적 거리를 계산하며,
     * taperDistance 이내의 포인트만 감쇠:
     *   factor = smoothstep(accumulatedDistance / taperDistance)
     *   newHalfWidth = max(TAPER_MIN_HALF_WIDTH, originalHalfWidth * factor)
     * ```
     *
     * **끝 테이퍼** (P[N-1] 근처):
     * ```
     * taperDistance = P[N-1].halfWidth * TAPER_DISTANCE_RATIO
     * P[N-1]에서 역방향으로 누적 거리를 계산하며,
     * taperDistance 이내의 포인트만 감쇠:
     *   factor = smoothstep(accumulatedDistance / taperDistance)
     *   newHalfWidth = max(TAPER_MIN_HALF_WIDTH, originalHalfWidth * factor)
     * ```
     *
     * **겹침 처리**: 짧은 스트로크에서 시작/끝 테이퍼가 겹치면
     * 두 factor 중 작은 값을 적용: `finalFactor = min(startFactor, endFactor)`
     *
     * @param points 필터링된 포인트 리스트 (2개 이상)
     * @return 테이퍼가 적용된 새 포인트 리스트 (원본 불변)
     */
    private fun applyTaper(points: List<PixelPointWithWidth>): List<PixelPointWithWidth> {
        val n = points.size
        if (n < 2) return points

        // 시작 테이퍼 거리 (P[0]의 halfWidth 기반)
        val startTaperDist = points[0].halfWidth * TAPER_DISTANCE_RATIO
        // 끝 테이퍼 거리 (P[N-1]의 halfWidth 기반)
        val endTaperDist = points[n - 1].halfWidth * TAPER_DISTANCE_RATIO

        // 테이퍼 거리가 둘 다 무의미하면 원본 반환
        if (startTaperDist <= 0f && endTaperDist <= 0f) return points

        // Step 1: 시작점에서부터의 누적 거리 배열
        val distFromStart = FloatArray(n)
        distFromStart[0] = 0f
        for (i in 1 until n) {
            val dx = points[i].x - points[i - 1].x
            val dy = points[i].y - points[i - 1].y
            distFromStart[i] = distFromStart[i - 1] + sqrt(dx * dx + dy * dy)
        }
        val totalLength = distFromStart[n - 1]

        // Step 2: 끝점에서부터의 누적 거리 배열
        val distFromEnd = FloatArray(n)
        distFromEnd[n - 1] = 0f
        for (i in n - 2 downTo 0) {
            val dx = points[i + 1].x - points[i].x
            val dy = points[i + 1].y - points[i].y
            distFromEnd[i] = distFromEnd[i + 1] + sqrt(dx * dx + dy * dy)
        }

        // Step 3: 각 포인트에 테이퍼 factor 적용
        val result = ArrayList<PixelPointWithWidth>(n)
        for (i in 0 until n) {
            // 시작 테이퍼 factor
            val startFactor = if (startTaperDist > 0f && distFromStart[i] < startTaperDist) {
                smoothstep(distFromStart[i] / startTaperDist)
            } else {
                1f
            }

            // 끝 테이퍼 factor
            val endFactor = if (endTaperDist > 0f && distFromEnd[i] < endTaperDist) {
                smoothstep(distFromEnd[i] / endTaperDist)
            } else {
                1f
            }

            // 겹침 처리: 두 factor 중 작은 값 적용
            val factor = minOf(startFactor, endFactor)

            // 최소 halfWidth: 원래 값의 25% (뾰족하지 않고 자연스럽게 둥글어짐)
            val minHw = maxOf(TAPER_MIN_HALF_WIDTH, points[i].halfWidth * 0.25f)
            val newHalfWidth = maxOf(minHw, points[i].halfWidth * factor)
            result.add(PixelPointWithWidth(points[i].x, points[i].y, newHalfWidth))
        }

        return result
    }

    // ===== Step 3: 경계 케이스 처리 =====

    /**
     * 이동 거리가 무의미한 "정지 스트로크"인지 판단
     *
     * 바운딩 박스 대각선 길이가 최대 반폭(maxHalfWidth)보다 작으면,
     * 외곽선 알고리즘이 불안정해지므로 원으로 렌더링하는 것이 안전합니다.
     *
     * @param points 필터링된 포인트 리스트
     * @param maxHalfWidth 포인트 중 최대 반폭
     * @return true이면 정지 스트로크 (원으로 렌더링)
     */
    private fun isSpatiallyTrivial(
        points: List<PixelPointWithWidth>,
        maxHalfWidth: Float
    ): Boolean {
        if (points.size <= 1) return true

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE

        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }

        val dx = maxX - minX
        val dy = maxY - minY
        val diagonalSq = dx * dx + dy * dy
        return diagonalSq < maxHalfWidth * maxHalfWidth
    }

    // ===== Step 4: 법선(Normal) 벡터 계산 =====

    /**
     * 각 포인트의 법선(Normal) 벡터 계산
     *
     * 접선(Tangent) 벡터를 먼저 계산한 후 90도 회전하여 법선을 구합니다.
     *
     * ### 접선 계산 방법
     * - **내부 포인트** (i = 1..N-2): 중앙 차분 `T[i] = normalize(P[i+1] - P[i-1])`
     * - **시작점** (i = 0): 전방 차분 `T[0] = normalize(P[1] - P[0])`
     * - **끝점** (i = N-1): 후방 차분 `T[N-1] = normalize(P[N-1] - P[N-2])`
     *
     * 중앙 차분 선택 근거: 단방향 차분보다 양방향 평균이 더 부드러운 방향 변화를 제공합니다.
     * 급격한 방향 전환에서도 접선이 양쪽 세그먼트의 영향을 받아 자연스러운 외곽선을 생성합니다.
     *
     * ### 법선 계산
     * `N = (-Ty, Tx)` (접선의 왼쪽 수직 방향, 시계 방향 90도 회전 -- 스크린 좌표계)
     *
     * ### 영벡터 방어
     * [filterDuplicatePoints]에서 대부분 제거되지만, 부동소수점 연산으로 인해
     * 매우 근접한 포인트가 남을 수 있습니다. 길이 < [ZERO_VECTOR_THRESHOLD]인 경우
     * 이전 법선을 재사용합니다. 첫 포인트가 영벡터인 극한 경우 기본값 `(0, -1)`을 사용합니다.
     *
     * @param points 필터링된 PixelPointWithWidth 리스트 (2개 이상)
     * @return 각 포인트의 법선 벡터 리스트 (크기 N, 단위 벡터)
     */
    private fun calculateNormals(points: List<PixelPointWithWidth>): List<PointF> {
        val n = points.size
        val normals = ArrayList<PointF>(n)

        for (i in 0 until n) {
            // 접선 벡터 계산
            val tx: Float
            val ty: Float

            when {
                i == 0 -> {
                    // 시작점: 전방 차분
                    tx = points[1].x - points[0].x
                    ty = points[1].y - points[0].y
                }
                i == n - 1 -> {
                    // 끝점: 후방 차분
                    tx = points[n - 1].x - points[n - 2].x
                    ty = points[n - 1].y - points[n - 2].y
                }
                else -> {
                    // 내부 포인트: 중앙 차분
                    tx = points[i + 1].x - points[i - 1].x
                    ty = points[i + 1].y - points[i - 1].y
                }
            }

            // 정규화 (단위 벡터)
            val len = sqrt(tx * tx + ty * ty)
            if (len < ZERO_VECTOR_THRESHOLD) {
                // 영벡터 방지: 이전 법선 재사용 또는 기본값
                normals.add(if (normals.isNotEmpty()) {
                    PointF(normals.last().x, normals.last().y)
                } else {
                    PointF(0f, -1f)
                })
            } else {
                val ntx = tx / len
                val nty = ty / len
                // 법선 = 접선의 왼쪽 수직 (-Ty, Tx)
                normals.add(PointF(-nty, ntx))
            }
        }

        return normals
    }

    // ===== Step 5: 외곽선(Outline) 포인트 생성 =====

    /**
     * 좌/우 외곽선 포인트 생성
     *
     * 각 포인트에서 법선 방향으로 halfWidth만큼 오프셋하여
     * 좌측 외곽선과 우측 외곽선 포인트를 생성합니다.
     *
     * - 좌측 외곽선: `P[i] + N[i] * halfWidth[i]` (법선 방향)
     * - 우측 외곽선: `P[i] - N[i] * halfWidth[i]` (법선 반대 방향)
     *
     * @param points 필터링된 PixelPointWithWidth 리스트
     * @param normals 법선 벡터 리스트 (크기 동일, 단위 벡터)
     * @return Pair(leftOutline, rightOutline) 각각 PointF 리스트
     */
    private fun buildOutlinePoints(
        points: List<PixelPointWithWidth>,
        normals: List<PointF>
    ): Pair<List<PointF>, List<PointF>> {
        val n = points.size
        val left = ArrayList<PointF>(n)
        val right = ArrayList<PointF>(n)

        for (i in 0 until n) {
            val p = points[i]
            val normal = normals[i]
            val hw = p.halfWidth

            left.add(PointF(
                p.x + normal.x * hw,
                p.y + normal.y * hw
            ))
            right.add(PointF(
                p.x - normal.x * hw,
                p.y - normal.y * hw
            ))
        }

        return Pair(left, right)
    }

    // ===== Step 6: Path 조립 =====

    /**
     * 외곽선 포인트들을 Path로 조립 (접선 연속 캡)
     *
     * 좌/우 외곽선 끝에서의 접선 방향을 따라가는 cubicTo 캡을 사용합니다.
     * 외곽선 곡선과 G1 연속(접선 연속)이 보장되어,
     * 가변 굵기에서도 캡이 외곽선과 자연스럽게 이어집니다.
     *
     * @param path 대상 Path (비어 있는 상태)
     * @param leftOutline 좌측 외곽선 포인트 리스트 (정방향)
     * @param rightOutline 우측 외곽선 포인트 리스트 (정방향)
     */
    private fun buildOutlinePath(
        path: Path,
        leftOutline: List<PointF>,
        rightOutline: List<PointF>
    ) {
        val n = leftOutline.size

        // 1. 좌측 외곽선 시작점으로 이동
        path.moveTo(leftOutline[0].x, leftOutline[0].y)

        // 2. 좌측 외곽선 (정방향 Catmull-Rom)
        appendCatmullRomCurve(path, leftOutline)

        // 3. 끝 캡: left[N-1] → right[N-1] (접선 연속 cubicTo)
        appendTangentContinuousCap(
            path,
            from = leftOutline[n - 1],
            to = rightOutline[n - 1],
            fromPrev = leftOutline[maxOf(0, n - 2)],
            toNext = rightOutline[maxOf(0, n - 2)]
        )

        // 4. 우측 외곽선 (역방향 Catmull-Rom)
        val rightReversed = rightOutline.asReversed()
        appendCatmullRomCurve(path, rightReversed)

        // 5. 시작 캡: right[0] → left[0] (접선 연속 cubicTo)
        appendTangentContinuousCap(
            path,
            from = rightOutline[0],
            to = leftOutline[0],
            fromPrev = rightOutline[minOf(1, n - 1)],
            toNext = leftOutline[minOf(1, n - 1)]
        )

        // 6. Path 닫기
        path.close()
    }

    /**
     * 접선 연속 캡 (Tangent-Continuous Cap)
     *
     * 외곽선의 끝 접선 방향을 따라가는 cubicTo 곡선으로 캡을 생성합니다.
     * 외곽선과 G1 연속(접선 연속)이 보장됩니다.
     *
     * 알고리즘:
     * - from에서의 접선: normalize(from - fromPrev) (외곽선이 도착한 방향의 연장)
     * - to에서의 접선: normalize(toNext - to) (다음 외곽선이 출발할 방향의 역방향)
     * - CP1 = from + tangentFrom * k (접선 방향으로 진행)
     * - CP2 = to - tangentTo * k (도착 방향에서 역방향으로 진입)
     * - k = distance(from, to) * 0.45 (둥근 정도, 반원에 가까운 값)
     *
     * @param path 대상 Path
     * @param from 캡 시작점 (직전 외곽선의 마지막 점)
     * @param to 캡 끝점 (다음 외곽선의 시작점)
     * @param fromPrev from 직전 외곽선 포인트 (접선 계산용)
     * @param toNext to 다음 외곽선 포인트 (접선 계산용)
     */
    private fun appendTangentContinuousCap(
        path: Path,
        from: PointF,
        to: PointF,
        fromPrev: PointF,
        toNext: PointF
    ) {
        // from→to 거리
        val dx = to.x - from.x
        val dy = to.y - from.y
        val dist = sqrt(dx * dx + dy * dy)

        if (dist < ZERO_VECTOR_THRESHOLD) {
            // from ≈ to (폭이 0에 가까움), 직접 연결
            path.lineTo(to.x, to.y)
            return
        }

        // 제어점 오프셋 크기 (둥근 정도)
        val k = dist * 0.75f

        // from에서의 접선: 외곽선이 도착한 방향의 연장
        val ftx = from.x - fromPrev.x
        val fty = from.y - fromPrev.y
        val ftLen = sqrt(ftx * ftx + fty * fty)
        val fnx: Float
        val fny: Float
        if (ftLen > ZERO_VECTOR_THRESHOLD) {
            fnx = ftx / ftLen
            fny = fty / ftLen
        } else {
            // 폴백: from→to의 수직 방향
            fnx = -dy / dist
            fny = dx / dist
        }

        // to에서의 접선: 다음 외곽선이 출발할 방향
        val ttx = toNext.x - to.x
        val tty = toNext.y - to.y
        val ttLen = sqrt(ttx * ttx + tty * tty)
        val tnx: Float
        val tny: Float
        if (ttLen > ZERO_VECTOR_THRESHOLD) {
            tnx = ttx / ttLen
            tny = tty / ttLen
        } else {
            // 폴백: from→to의 수직 방향
            tnx = dy / dist
            tny = -dx / dist
        }

        // 제어점
        val cp1x = from.x + fnx * k
        val cp1y = from.y + fny * k
        val cp2x = to.x - tnx * k
        val cp2y = to.y - tny * k

        path.cubicTo(cp1x, cp1y, cp2x, cp2y, to.x, to.y)
    }

    // ===== Catmull-Rom -> cubicTo 변환 =====

    /**
     * Catmull-Rom 스플라인으로 포인트 리스트를 cubicTo 곡선으로 연결
     *
     * ### 수학 공식
     *
     * 4개 연속 포인트 P0, P1, P2, P3에서 P1-P2 구간의 Cubic Bezier 제어점:
     *
     * ```
     * tau = 0.5 (기본 장력)
     * t = tau / 3.0 = 1/6
     *
     * CP1 = P1 + (P2 - P0) * t
     * CP2 = P2 - (P3 - P1) * t
     * cubicTo(CP1.x, CP1.y, CP2.x, CP2.y, P2.x, P2.y)
     * ```
     *
     * ### 공식 유도
     * - Catmull-Rom 접선: `T(P1) = (P2 - P0) * tau`
     * - Cubic Bezier 접선: `T(P1) = 3 * (CP1 - P1)`
     * - 따라서: `CP1 = P1 + T(P1) / 3 = P1 + (P2 - P0) * tau / 3`
     * - 동일하게: `CP2 = P2 - (P3 - P1) * tau / 3`
     *
     * ### 경계 처리
     * - 첫 세그먼트 (i=0): P0가 없으므로 P0 = P1로 복제
     * - 마지막 세그먼트 (i=N-2): P3가 없으므로 P3 = P2로 복제
     *
     * 호출 전에 `path.moveTo(points[0])` 또는 이전 곡선으로 현재 위치가
     * `points[0]`에 있어야 합니다.
     *
     * @param path 대상 Path (현재 위치 = points[0])
     * @param points 연결할 포인트 리스트 (2개 이상)
     * @param tension 장력 매개변수 (기본 [DEFAULT_TENSION] = 0.5)
     */
    private fun appendCatmullRomCurve(
        path: Path,
        points: List<PointF>,
        tension: Float = DEFAULT_TENSION
    ) {
        val n = points.size
        if (n < 2) return

        if (n == 2) {
            // 2포인트: 직선 연결
            path.lineTo(points[1].x, points[1].y)
            return
        }

        val t = tension / 3f

        for (i in 0 until n - 1) {
            // 경계 처리: 첫/마지막 포인트 복제
            val p0 = if (i > 0) points[i - 1] else points[i]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = if (i + 2 < n) points[i + 2] else points[i + 1]

            val cp1x = p1.x + (p2.x - p0.x) * t
            val cp1y = p1.y + (p2.y - p0.y) * t
            val cp2x = p2.x - (p3.x - p1.x) * t
            val cp2y = p2.y - (p3.y - p1.y) * t

            path.cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
        }
    }

    // ===== 라운드 캡 처리 =====

    /**
     * 반원 캡 추가 (180도 = 90도 * 2 cubicTo)
     *
     * from과 to가 center 기준 정확히 180도(반대편)에 있다고 가정합니다.
     * 이는 좌측 외곽선 <-> 우측 외곽선 전환에 해당합니다.
     *
     * ### 알고리즘
     *
     * 1. from 벡터 (center -> from) 계산: `A = from - center`
     * 2. cross product로 회전 방향 결정: `sign = sign(A x B)`
     * 3. 90도 중간점 계산: `mid = center + rotate90(A) * sign`
     * 4. 첫 90도 원호: from -> mid (cubicTo, k=[ARC_APPROXIMATION_CONSTANT])
     * 5. 둘째 90도 원호: mid -> to (cubicTo)
     *
     * ### 90도 원호 근사
     *
     * `k = 4/3 * (sqrt(2) - 1) = 0.5522847498`
     *
     * 시작점 S에서 끝점 E로의 90도 원호를 cubicTo로 표현할 때:
     * - CP1 = S + tangent_at_S * k * radius
     * - CP2 = E + tangent_at_E * k * radius
     *
     * @param path 대상 Path (현재 위치 = from)
     * @param center 반원 중심점
     * @param from 시작 포인트 (현재 Path 위치)
     * @param to 끝 포인트 (반원 완료 후 위치)
     */
    private fun appendSemiCircleCap(
        path: Path,
        center: PointF,
        from: PointF,
        to: PointF
    ) {
        val k = ARC_APPROXIMATION_CONSTANT

        // from 벡터 (center -> from)
        val ax = from.x - center.x
        val ay = from.y - center.y

        // cross product z 성분으로 회전 방향 결정
        // A x B = ax * (to.y - center.y) - ay * (to.x - center.x)
        val crossZ = ax * (to.y - center.y) - ay * (to.x - center.x)
        val sign = if (crossZ >= 0f) -1f else 1f

        // 90도 회전 벡터: (-ay * sign, ax * sign)
        // mid = center + rotate90(A) * sign
        val mx = center.x + (-ay * sign)
        val my = center.y + (ax * sign)
        val mid = PointF(mx, my)

        // 첫 90도 원호: from -> mid
        // 제어점 공식 (표준 원호 근사):
        //   CP1 = from + (mid - center) * k
        //   CP2 = mid  + (from - center) * k
        val cp1x = from.x + (-ay * sign) * k
        val cp1y = from.y + (ax * sign) * k
        val cp2x = mid.x + ax * k
        val cp2y = mid.y + ay * k
        path.cubicTo(cp1x, cp1y, cp2x, cp2y, mid.x, mid.y)

        // 둘째 90도 원호: mid -> to
        // 제어점 공식 (표준 원호 근사):
        //   CP3 = mid + (to - center) * k  = mid + (-ax, -ay) * k
        //   CP4 = to  + (mid - center) * k = to + (-ay*sign, ax*sign) * k
        val cp3x = mid.x + (-ax) * k
        val cp3y = mid.y + (-ay) * k
        val cp4x = to.x + (-ay * sign) * k
        val cp4y = to.y + (ax * sign) * k
        path.cubicTo(cp3x, cp3y, cp4x, cp4y, to.x, to.y)
    }
}
