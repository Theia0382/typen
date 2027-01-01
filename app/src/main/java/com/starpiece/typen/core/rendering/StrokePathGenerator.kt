package com.starpiece.typen.core.rendering

import android.graphics.Path
import android.graphics.PointF
import com.starpiece.typen.document.StrokePointSource
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.model.domain.stroke.StrokeCurveGeometry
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
 *    - 위치: [Emu.toPx] (SSoT)
 *    - 굵기: [com.starpiece.typen.document.BrushProfile.calculateWidth] (SSoT) -> [Pt.toPx] -> /2
 *
 * 2. **중복 필터링**: 연속 근접 포인트 제거 (영벡터 방지)
 *    - 기준: 인접 포인트 간 유클리드 거리 < [MIN_SEGMENT_DISTANCE] (0.5px)
 *
 * 3. **법선(Normal) 벡터 계산**:
 *    - 접선(Tangent): 중앙 차분 (내부 포인트), 단방향 차분 (끝점)
 *    - 법선: 접선의 왼쪽 수직 방향 `N = (-Ty, Tx)`
 *
 * 4. **외곽선 포인트 생성**:
 *    - 좌측: `P[i] + N[i] * halfWidth[i]`
 *    - 우측: `P[i] - N[i] * halfWidth[i]`
 *
 * 5. **Catmull-Rom -> cubicTo 변환**:
 *    - `tau = 0.5`, `t = tau / 3.0`
 *    - 4개 연속 포인트 P0, P1, P2, P3에서:
 *      - `CP1 = P1 + (P2 - P0) * t`
 *      - `CP2 = P2 - (P3 - P1) * t`
 *      - `cubicTo(CP1, CP2, P2)`
 *
 * 6. **Path 조립**:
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
 * # 도메인 모델
 *
 * 본 generator 의 입력은 점 열 [StrokePointSource](page-local 절대 EMU) 와 펜 속성(`penType` / `baseWidth`) 입니다 —
 * 획 원본 · 획 LOD · 진행 중 획이 같은 경로 생성기로 그려집니다. 결정론적 브러시 알고리즘
 * (Catmull-Rom 보간 / variable-width outline / tangent-continuous caps k=0.75 / 4 brush
 * 종류) 으로 처리합니다.
 *
 * @see StrokePointSource
 * @see com.starpiece.typen.document.BrushProfile 굵기 계산 SSoT
 * @see Emu.toPx 좌표 환산 SSoT
 * @see com.starpiece.typen.core.rendering.handwriting.rendering.BrushPathBuilder PenType 별 Path 산출 분기 (PEN/HIGHLIGHTER → generateCenterPath, PRESSURE_PEN → generateOutlinePath)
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
         * Catmull-Rom -> Bezier 변환 시 실제 계수: `tau / 3.0`. 값은 [StrokeCurveGeometry.TENSION] — 잉크 경계 산출과 같다.
         */
        const val DEFAULT_TENSION: Float = StrokeCurveGeometry.TENSION

        /**
         * 최소 세그먼트 거리 (Pixel)
         *
         * 이 거리 미만의 연속 포인트는 중복으로 간주하여 필터링합니다.
         * 법선 벡터 계산 시 영벡터를 방지합니다. 값은 [StrokeCurveGeometry.MIN_SEGMENT_DISTANCE_PX] — 잉크 경계 산출과 같다.
         */
        val MIN_SEGMENT_DISTANCE: Px = StrokeCurveGeometry.MIN_SEGMENT_DISTANCE_PX

        /**
         * halfWidth 대비 최소 세그먼트 거리 비율
         *
         * 큰 halfWidth를 가진 포인트 근처에서는 외곽선 오프셋이 크므로,
         * 인접 포인트 간 공간 거리도 비례하여 커야 외곽선이 안정적입니다.
         * 동적 최소 거리 = max(MIN_SEGMENT_DISTANCE, maxHalfWidth * 이 비율). 값은
         * [StrokeCurveGeometry.HALF_WIDTH_DISTANCE_RATIO] — 잉크 경계 산출과 같다.
         */
        const val HALF_WIDTH_DISTANCE_RATIO: Float = StrokeCurveGeometry.HALF_WIDTH_DISTANCE_RATIO

        /**
         * 영벡터 판정 임계값
         *
         * 접선 벡터의 길이가 이 값 미만이면 영벡터로 간주하고
         * 이전 법선 벡터를 재사용합니다.
         */
        private const val ZERO_VECTOR_THRESHOLD: Float = 1e-6f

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
        val x: Px,
        val y: Px,
        val halfWidth: Px
    )

    /**
     * 획의 전체 Outline Path 생성
     *
     * 점 열을 가변 굵기 외곽선 Path로 변환합니다. 각 포인트의 필압(pressure)에 따라 굵기가 달라지며,
     * Catmull-Rom 스플라인으로 부드러운 곡선을 생성합니다. 외부에서 제공한 Path 객체를 재사용하여 GC 압력을
     * 최소화합니다 — 실시간 렌더링(120Hz)에서 매 프레임 Path 객체를 새로 생성하는 대신 `reusePath.reset()` 후
     * 재빌드합니다.
     *
     * 반환되는 Path는 닫힌 외곽선이므로
     * `Paint.style = Paint.Style.FILL`로 렌더링해야 합니다.
     *
     * @param points 점 열 (page-local 절대 EMU, 필압 포함)
     * @param penType 펜 타입 — 굵기 프로필
     * @param baseWidth 펜 기본 굵기 (Points)
     * @param reusePath 재사용할 Path 객체 (내부에서 reset() 호출)
     * @return 전달받은 reusePath (Outline Path로 채워짐, FILL용). 빈 점 열은 빈 Path.
     */
    fun generateOutlinePath(points: StrokePointSource, penType: PenType, baseWidth: Pt, reusePath: Path): Path {
        reusePath.reset()
        buildOutlineInto(points, penType, baseWidth, reusePath)
        return reusePath
    }

    /**
     * Stroke의 중심선 Path 생성 (균일 굵기용)
     *
     * PEN, HIGHLIGHTER 등 가변 굵기가 불필요한 PenType용.
     * `Paint.style = Paint.Style.STROKE` + `Paint.strokeWidth`로 렌더링합니다.
     * Catmull-Rom 스플라인으로 부드러운 곡선을 생성하여,
     * Catmull-Rom 보간으로 단순 lineTo 방식 대비 곡선 품질이 향상됩니다.
     *
     * 굵기를 그리지는 않지만 [penType] · [baseWidth] 가 필요하다 — 근접 점 필터의 최소 거리가 점 반폭에 기댄다.
     *
     * @param points 점 열 (page-local 절대 EMU)
     * @param penType 펜 타입 — 굵기 프로필
     * @param baseWidth 펜 기본 굵기 (Points)
     * @param reusePath 재사용할 Path 객체 (null이면 새로 생성)
     * @return 중심선 Path (Pixel 좌표)
     */
    fun generateCenterPath(points: StrokePointSource, penType: PenType, baseWidth: Pt, reusePath: Path? = null): Path {
        val path = reusePath?.also { it.reset() } ?: Path()
        buildCenterInto(points, penType, baseWidth, path)
        return path
    }

    /**
     * Outline Path 빌드 핵심 로직 (내부 공유)
     *
     * [generateOutlinePath] 의 핵심 구현입니다.
     * 전달된 path에 직접 외곽선을 빌드합니다.
     * path는 빈 상태로 전달되어야 합니다 (reset은 호출자 책임).
     *
     * @param points 점 열 (EMU 좌표, 필압 포함)
     * @param penType 펜 타입
     * @param baseWidth 펜 기본 굵기 (Points)
     * @param path 외곽선을 빌드할 대상 Path
     */
    private fun buildOutlineInto(points: StrokePointSource, penType: PenType, baseWidth: Pt, path: Path) {
        if (points.size == 0) return

        // Step 1: EMU -> Pixel 변환 + 포인트별 halfWidth 계산
        val pixelPoints = convertToPixelPoints(points, penType, baseWidth)

        // Step 2: 중복 포인트 필터링 (영벡터 방지)
        val filteredPoints = filterDuplicatePoints(pixelPoints)

        // Step 3: 경계 케이스 처리
        if (filteredPoints.isEmpty()) return

        var maxHalfWidth = filteredPoints[0].halfWidth
        for (i in 1 until filteredPoints.size) maxHalfWidth = Px.max(maxHalfWidth, filteredPoints[i].halfWidth)

        if (filteredPoints.size == 1 || isSpatiallyTrivial(filteredPoints, maxHalfWidth)) {
            // 단일 포인트이거나 이동 거리가 무의미한 "정지 스트로크" → 원으로 렌더링
            val centerX = filteredPoints.map { it.x.value }.average().toFloat()
            val centerY = filteredPoints.map { it.y.value }.average().toFloat()
            path.addCircle(centerX, centerY, maxHalfWidth.value, Path.Direction.CW)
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
     * @param points 점 열 (EMU 좌표)
     * @param penType 펜 타입
     * @param baseWidth 펜 기본 굵기 (Points)
     * @param path 중심선을 빌드할 대상 Path
     */
    private fun buildCenterInto(points: StrokePointSource, penType: PenType, baseWidth: Pt, path: Path) {
        if (points.size == 0) return

        // 0포인트: 빈 Path (위에서 처리됨)
        // Step 1: EMU -> Pixel 변환 (halfWidth는 그리지 않지만 근접 점 필터가 쓴다)
        val pixelPoints = convertToPixelPoints(points, penType, baseWidth)

        // Step 2: 중복 포인트 필터링
        val filteredPoints = filterDuplicatePoints(pixelPoints)
        if (filteredPoints.isEmpty()) return

        // 1포인트: 점 (moveTo만)
        if (filteredPoints.size == 1) {
            path.moveTo(filteredPoints[0].x.value, filteredPoints[0].y.value)
            return
        }

        // 2포인트: 직선
        if (filteredPoints.size == 2) {
            path.moveTo(filteredPoints[0].x.value, filteredPoints[0].y.value)
            path.lineTo(filteredPoints[1].x.value, filteredPoints[1].y.value)
            return
        }

        // 3+ 포인트: Catmull-Rom 스플라인
        val centerPoints = ArrayList<PointF>(filteredPoints.size)
        for (fp in filteredPoints) {
            centerPoints.add(PointF(fp.x.value, fp.y.value))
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
     * @param points 점 열 (EMU 좌표, 필압 포함)
     * @param penType 펜 타입
     * @param baseWidth 펜 기본 굵기 (Points)
     * @return Pair(leftOutline, rightOutline) 각각 PointF 리스트.
     *         빈 스트로크는 빈 리스트 쌍을 반환합니다.
     */
    internal fun generateOutlinePoints(points: StrokePointSource, penType: PenType, baseWidth: Pt): Pair<List<PointF>, List<PointF>> {
        if (points.size == 0) return Pair(emptyList(), emptyList())

        val pixelPoints = convertToPixelPoints(points, penType, baseWidth)
        val filteredPoints = filterDuplicatePoints(pixelPoints)

        if (filteredPoints.size < 2) return Pair(emptyList(), emptyList())

        val normals = calculateNormals(filteredPoints)
        return buildOutlinePoints(filteredPoints, normals)
    }

    // ===== Step 1: EMU -> Pixel 변환 + halfWidth 계산 =====

    /**
     * 점 열을 Pixel 좌표 + halfWidth로 변환
     *
     * 변환 체인:
     * - 위치: [StrokePointSource.xEmu] / [StrokePointSource.yEmu] (page-local 절대 EMU — 원점 덧셈은 점 열 안에서 정수 EMU 로
     *   끝난다) -> [Emu.toPx] -> [Px]
     * - 굵기: [com.starpiece.typen.document.BrushProfile.calculateWidth]`(baseWidth, pressure)` -> [Pt]
     *         -> [Pt.toPx]`(dpi)` -> [Px] -> `/2` -> halfWidth ([Px])
     *
     * [com.starpiece.typen.document.PenType.profile] 은 캐시된 인스턴스를 반환하므로,
     * 루프 밖에서 1회만 호출하여 불필요한 Map 조회를 회피합니다.
     *
     * @param points 점 열
     * @param penType 펜 타입
     * @param baseWidth 펜 기본 굵기 (Points)
     * @return Pixel 좌표 + 반폭 리스트
     */
    private fun convertToPixelPoints(points: StrokePointSource, penType: PenType, baseWidth: Pt): List<PixelPointWithWidth> {
        val profile = penType.profile
        val result = ArrayList<PixelPointWithWidth>(points.size)

        for (i in 0 until points.size) {
            // 절대 EMU → [Emu.toPx] 직접 호출.
            val px = points.xEmu(i).toPx(dpi)
            val py = points.yEmu(i).toPx(dpi)
            val widthPt = profile.calculateWidth(baseWidth, points.pressure(i))
            val widthPx = widthPt.toPx(dpi)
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
            val dx = curr.x.value - prev.x.value
            val dy = curr.y.value - prev.y.value
            val distSq = dx * dx + dy * dy

            // 동적 최소 거리: halfWidth에 비례
            val maxHw = Px.max(prev.halfWidth, curr.halfWidth)
            val dynamicMin = Px.max(MIN_SEGMENT_DISTANCE, maxHw * HALF_WIDTH_DISTANCE_RATIO).value

            if (distSq >= dynamicMin * dynamicMin) {
                result.add(curr)
            }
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
        maxHalfWidth: Px
    ): Boolean {
        if (points.size <= 1) return true

        // 최댓값 초기값은 -Float.MAX_VALUE 다 — Float.MIN_VALUE 는 가장 작은 양수라, 그 값으로 두면 점이 모두 음수 좌표인
        // 획(페이지 왼쪽 · 위 밖)에서 최댓값이 갱신되지 않아 대각선을 크게 재고, 같은 획이 위치에 따라 점 · 외곽선으로 갈린다.
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        for (p in points) {
            if (p.x.value < minX) minX = p.x.value
            if (p.y.value < minY) minY = p.y.value
            if (p.x.value > maxX) maxX = p.x.value
            if (p.y.value > maxY) maxY = p.y.value
        }

        val dx = maxX - minX
        val dy = maxY - minY
        val diagonalSq = dx * dx + dy * dy
        val maxHalf = maxHalfWidth.value
        return diagonalSq < maxHalf * maxHalf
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
                    tx = points[1].x.value - points[0].x.value
                    ty = points[1].y.value - points[0].y.value
                }
                i == n - 1 -> {
                    // 끝점: 후방 차분
                    tx = points[n - 1].x.value - points[n - 2].x.value
                    ty = points[n - 1].y.value - points[n - 2].y.value
                }
                else -> {
                    // 내부 포인트: 중앙 차분
                    tx = points[i + 1].x.value - points[i - 1].x.value
                    ty = points[i + 1].y.value - points[i - 1].y.value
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
            val hw = p.halfWidth.value

            left.add(PointF(
                p.x.value + normal.x * hw,
                p.y.value + normal.y * hw
            ))
            right.add(PointF(
                p.x.value - normal.x * hw,
                p.y.value - normal.y * hw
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
     * - k = distance(from, to) * [StrokeCurveGeometry.CAP_CONTROL_RATIO](0.75 — 둥근 정도, 반원에 가까운 값)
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

        // 제어점 오프셋 크기 (둥근 정도) — 잉크 경계 산출과 같은 비율
        val k = dist * StrokeCurveGeometry.CAP_CONTROL_RATIO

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

}
