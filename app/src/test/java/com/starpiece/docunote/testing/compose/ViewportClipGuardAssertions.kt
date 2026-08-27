package com.starpiece.docunote.testing.compose

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.semantics.SemanticsNode
import com.google.common.truth.Truth.assertWithMessage

/**
 * viewport clip 가드 3종(가로·세로 fit-floor 결선 판별 가드, 세로 진입 상태 실 조립 정합 감시
 * 가드)이 공유하는 측정·등식·전제 오라클의 단일 정의처.
 *
 * # SSoT
 *
 * 세 가드는 각자 파일 로컬 `private companion object` 에 같은 측정 헬퍼·등식 오라클·전제 단언
 * 사본을 두고 있었다. 이 사본들이 조용히 갈라지는 것(한쪽만 갱신되고 나머지가 낡은 판별식으로
 * 남는 것)은 이 프로젝트가 반복해서 겪은 false-green 유형이므로, 정의처를 여기 하나로 묶는다 —
 * 소비 가드는 이 파일의 심볼을 참조만 하고 로컬 사본을 두지 않는다.
 *
 * # 무엇을 재는가 — 교집합 등식
 *
 * 한 노드의 **clipped** bounds(조상 clip 을 반영해 교집합된 rect)가 그 노드를 clip 없이 잰
 * **unclipped** bounds 와 viewport rect 의 교집합과 같아야 한다 — `clipped == unclipped ∩
 * viewportRect`. 두 면 모두 같은 노드의 같은 `layoutInfo.coordinates` 인스턴스에서
 * `localBoundingBoxOf(clipBounds=…)` 로 뜬다([unclippedBoundsInRoot]·[clippedBoundsInRoot]가
 * 각각 `clipBounds=false`/`true`).
 *
 * # 포함형 단언을 배격하는 이유
 *
 * 포함형(`clipped ⊂ unclipped`) 단언은 쓰지 않는다 — 대상 노드의 다른 조상 clip 이 이미
 * clipped 를 그 조상 clip 면으로 선절단할 수 있어, viewport clip 자체가 결선되지 않은 상태에서도
 * 포함 관계가 성립해 pre-fix 위양(false GREEN)을 낳는다. 교집합 등식은 그 조상 clip 면이 어디든
 * viewport 결선 유무에만 정확히 감응한다.
 *
 * # `boundsInRoot` 대신 `localBoundingBoxOf` 를 쓰는 이유
 *
 * `SemanticsNode.boundsInRoot` 는 `findCoordinatorToGetBounds()` 가 고르는 별도 coordinator 를
 * 경유하며, 이 coordinator 는 노드의 `layoutInfo.coordinates`(최내곽)와 다른 좌표계를 참조할 수
 * 있다 — 소비 가드 각각의 조립에서 실측으로 신뢰할 수 없는 값(원점 어긋남 또는 조기 `Rect.Zero`
 * 반환)을 냈다. 이 파일의 측정 헬퍼는 항상 같은 `layoutInfo.coordinates` 인스턴스에서
 * `clipBounds` 인자만 달리해 두 면을 떠, coordinator 선택 불일치를 원천 차단한다. 또한 조상에
 * 좌표 변형이 걸린 조립에서는 `positionInRoot` + 원시 local size 조합이 그 변형을 놓쳐 오차가
 * 난다 — `localBoundingBoxOf` 는 완전한 좌표 변형을 거쳐 이 오차가 없다(어떤 변형이 걸리는
 * 조립인지는 소비 가드 각자의 고유 사정이며 그 서술은 해당 가드가 소유한다).
 *
 * # Compose UI 버전 전제
 *
 * `localBoundingBoxOf(clipBounds=…)` 가 이 파일이 기대하는 값(조상 clip 교집합/미교집합 rect)을
 * 낸다는 결합은 Compose UI 1.7.3(Compose BOM 2024.09.03) 기준 실측이다. BOM 상향 시 이 결합이
 * 유지되는지 재확인한다 — 재확인의 방아쇠는 두 가지다: 소비 가드가 KDoc 에 두는 결선 제거 재현
 * 절차([com.starpiece.docunote.presentation.compose.screens.ViewportClipFitFloorHorizontalGuardTest]
 * 의 "재현 절차" 절,
 * [com.starpiece.docunote.presentation.compose.screens.ViewportClipFitFloorVerticalGuardTest] 의
 * "세로 재현 절차" 절)와, 담지 변의 실제 절단값을 요구하는 교집합 등식 단언
 * ([assertClipIntersectionEquation]) 자체다 — 이 결합이 깨지면 두 면 중 하나가 어긋나 등식이
 * 즉시 RED 가 된다. (이 파일의 심볼에는 별도의 양성 대조 레그가 없다.)
 *
 * # 별칭 상수 [CLIP_EQUATION_TOLERANCE_PX] 의 용도 반경
 *
 * clip 교집합 등식([assertClipIntersectionEquation])과 그 전제 정합 단언([rectsWithinTolerance]
 * 소비부, [assertViewportBoxMatchesRect])이 공유하는 측정 허용오차(px)다. 호출부가 값을 필수
 * 인자로 명시 전달하게 해, 가드 로컬에 동명 상수를 재도입하는 회귀를 이름만으로 막지 못하는 사각을
 * 줄인다.
 */
const val CLIP_EQUATION_TOLERANCE_PX: Double = 1.5

/** 두 [Rect] 의 4변이 모두 [tolerance] 이내로 같은지. */
fun rectsWithinTolerance(a: Rect, b: Rect, tolerance: Double): Boolean {
    return kotlin.math.abs(a.left - b.left) <= tolerance &&
        kotlin.math.abs(a.top - b.top) <= tolerance &&
        kotlin.math.abs(a.right - b.right) <= tolerance &&
        kotlin.math.abs(a.bottom - b.bottom) <= tolerance
}

/**
 * [node] 를 clip 을 걷어내고 잰 root 좌표 bounding box — 노드의 `layoutInfo.coordinates` 를
 * root 좌표계로 변형만 적용하고(`clipBounds = false`) 조상 clip 교집합은 적용하지 않는다.
 */
fun unclippedBoundsInRoot(node: SemanticsNode): Rect {
    val coordinates = node.layoutInfo.coordinates
    return coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
}

/**
 * [node] 의 조상 clip 을 반영해 교집합된 root 좌표 bounding box — [unclippedBoundsInRoot] 와
 * **같은** `layoutInfo.coordinates` 인스턴스에서 `clipBounds = true` 로 뜬다.
 */
fun clippedBoundsInRoot(node: SemanticsNode): Rect {
    val coordinates = node.layoutInfo.coordinates
    return coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = true)
}

/**
 * 교집합 등식 `clipped == unclipped ∩ viewportRect` 을 4변으로 전개해 편차를 모아 한 번에
 * 보고한다. 기대값은 호출부가 넘긴 [unclipped]·[viewportRect] 로 세우므로, 그 둘이 실측값이면
 * 이 오라클은 clip 결선 유무에만 감응하고, 손계산 리터럴이면 산술 귀결 대조로 쓰인다(호출부 선택).
 *
 * 이 한 형식이 부족 절단(clip 이 아예 걸리지 않음)·과도 절단(엉뚱한 축까지 잘림)·clip 면
 * 드리프트(자르긴 하는데 기준 rect 가 어긋남)를 모두 검출한다 — 세 이탈 모두 4변 중 어느
 * 하나에서 등식을 깨뜨리기 때문이다.
 *
 * @param label 실패 메시지 선두에 붙는 호출부 식별 서술(예: "fit-floor 진입 상태(좌우변)").
 * @param tolerancePx [CLIP_EQUATION_TOLERANCE_PX] 등 호출부가 명시 전달하는 허용오차(px).
 */
fun assertClipIntersectionEquation(
    label: String,
    clipped: Rect,
    unclipped: Rect,
    viewportRect: Rect,
    tolerancePx: Double
) {
    val expected = Rect(
        left = maxOf(unclipped.left, viewportRect.left),
        top = maxOf(unclipped.top, viewportRect.top),
        right = minOf(unclipped.right, viewportRect.right),
        bottom = minOf(unclipped.bottom, viewportRect.bottom)
    )
    val deviations = mutableListOf<String>()
    fun check(edge: String, actual: Float, expectedValue: Float) {
        if (kotlin.math.abs(actual - expectedValue) > tolerancePx) {
            deviations += "$edge: 실측 clipped=$actual / 기대(unclipped∩viewport)=$expectedValue"
        }
    }
    check("left", clipped.left, expected.left)
    check("top", clipped.top, expected.top)
    check("right", clipped.right, expected.right)
    check("bottom", clipped.bottom, expected.bottom)

    assertWithMessage(
        "$label — clipped bounds 가 unclipped ∩ viewportRect 와 다르다(viewport clip 이" +
            " 결선되지 않았거나 잘못된 rect 를 자른다). unclipped=$unclipped, " +
            "viewportRect=$viewportRect, 기대 clipped=$expected, 어긋난 변:\n" +
            deviations.joinToString("\n")
    ).that(deviations).isEmpty()
}

/**
 * 전제 — clipped 면적이 0 보다 크다. `localBoundingBoxOf` 가 노드 미부착 등으로 [Rect.Zero] 를
 * 조기 반환하면 교집합 등식도 함께 RED 로 떨어지는데(fail-safe 방향), 그 실패가 "clip 미결선"
 * 인지 "측정 경로 붕괴" 인지 구분되지 않는다. 전제를 판별 등식과 분리해 두 실패 모드를 육안으로
 * 가른다.
 */
fun assertClippedAreaIsPositive(clipped: Rect) {
    assertWithMessage(
        "전제 붕괴(측정 경로) — clipped 면적이 0 이다(localBoundingBoxOf 조기 반환 의심). " +
            "clipped=$clipped"
    ).that(clipped.width > 0f && clipped.height > 0f).isTrue()
}

/**
 * clip 면 소유 노드([viewportBoxNode])의 실측 rect 가 [expectedRect] 와 같다는 전제를 봉인한다 —
 * 다르면 소비 가드가 엉뚱한 rect 를 기준으로 clip 여부를 판별하게 된다. 노드 자신의 clip 은 자기
 * bounds 에 무영향이므로(자기 자신과의 교집합은 항등) 이 실측은 그 노드의 clip 결선 전후로
 * 불변이다.
 *
 * @param expectedRectLabel [expectedRect] 의 유도 방식을 가리키는 서술 — 실패 메시지의 대상
 *   서술과 값 라벨 두 지점에 함께 쓰인다(예: "호스트 리터럴 캔버스 rect", "형제 노드 유도
 *   viewportRect").
 */
fun assertViewportBoxMatchesRect(
    viewportBoxNode: SemanticsNode,
    expectedRect: Rect,
    expectedRectLabel: String,
    tolerancePx: Double
) {
    val viewportBoxBounds = unclippedBoundsInRoot(viewportBoxNode)
    assertWithMessage(
        "전제 — VIEWPORT_BOX 실측 rect 가 $expectedRectLabel 와 다르다. " +
            "VIEWPORT_BOX=$viewportBoxBounds, $expectedRectLabel=$expectedRect"
    ).that(rectsWithinTolerance(viewportBoxBounds, expectedRect, tolerancePx)).isTrue()
}
