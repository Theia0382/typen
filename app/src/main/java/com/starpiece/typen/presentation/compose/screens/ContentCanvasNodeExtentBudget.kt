package com.starpiece.typen.presentation.compose.screens

import com.starpiece.typen.document.Px

/**
 * 콘텐츠 캔버스 노드(치수 modifier 로 바인딩되는 노드)의 한 축 px 상한 — Compose `Constraints`
 * 축쌍 무관 균일 예산.
 *
 * ## 유도 — 왜 32,766 인가
 *
 * Compose `Constraints`(`androidx.compose.ui.unit.ConstraintsKt`)는 두 축 값을 단일 `Long` 에
 * 비트 패킹한다 — `bitsNeedForSizeUnchecked` 는 값 범위에 따라 필요 비트 수를 고르고
 * (`< 8,191 → 13`, `< 32,767 → 15`, `< 65,535 → 16`, `< 262,143 → 18`, 그 외 → 255),
 * `createConstraints` 는 `widthBits + heightBits > 31` 이면 예외를 던진다. 콘텐츠 캔버스 노드는
 * 항상 **양축을 동시에 지정**하므로(`requiredSize` / `size`), 상대축이 작을 때 한 축이 가질 수
 * 있는 최댓값은 상대축 비트 수에 따라 달라진다 — 두 축이 어떤 조합이든 항상 안전한 단일 상한은
 * 양쪽 다 15 bit 를 쓰는 지점, 즉 **32,766**(15 bit 최댓값, 15 + 15 = 30 ≤ 31)이다. 이 값은
 * Compose 자신의 `maxAllowedForSize(otherBits < 65535) = 32766` 상수와 같다 — 재유도가 아니라
 * 프레임워크 실측값 그대로다.
 *
 * 축쌍에 따라 262,142 / 65,534 / 32,766 / 8,190 을 골라 쓰는 함수 형태는 채택하지 않는다 — 두
 * 축의 산출이 서로 결합되고, 이 상한을 소비하는 지점(치수 산출점 + 노드 바인딩 지점)마다 같은
 * 함수를 다시 호출해야 해 단일 파생점이 흐려진다. 더 큰 노드를 허용해도 얻는 것이 없다 — 이
 * 값이 절사하는 것은 layout 전용 노드 치수일 뿐 그리기·입력·좌표 어디에도 쓰이지 않는다
 * ([clampNodeExtentPx] 문서 참고).
 *
 * ## 재확인 규율
 *
 * 이 상한은 공개 API 계약이 아니라 Compose 내부 비트 패킹 구현의 실측값이다 — 캔버스
 * VIEWPORT_BOX 의 clip 가드 규율과 같은 등급으로, **Compose BOM 상향 시
 * `ContentCanvasNodeExtentBudgetFrameworkOracleTest` 의 RED 를 방아쇠로 전량 재확인**한다.
 */
object ContentCanvasNodeExtentBudget {
    /**
     * 콘텐츠 캔버스 노드 한 축의 px 상한 (클래스 KDoc "유도" 참고).
     *
     * 컴파일 시간 상수(`const`)라 쓰는 자리에 수로 박혀 이 object 를 참조하지 않는다 — 값 타입([com.starpiece.typen.document.Px])
     * 속성으로 두면 읽는 자리마다 object 참조가 생긴다. 쓰는 자리에서 [com.starpiece.typen.document.Px] 로 감싼다.
     */
    const val MAX_NODE_EXTENT_PX: Float = 32_766f

    /**
     * 원값을 노드 치수 예산으로 절사한 파생값을 산출한다.
     *
     * 반환값은 **노드 크기 modifier 바인딩 전용**이다 — 좌표 변환·pan 경계·입력 역변환·viewport
     * 컬링 어느 산식에도 들어가지 않는다(그 계보는 원값을 그대로 소비한다). 소비처는 콘텐츠
     * 캔버스 노드 치수 바인딩과 [com.starpiece.typen.viewport.TransformState.graphicsLayerSpec]
     * 의 `maxNodeExtentPx` 인자뿐이다. (renderer Spec §21 ⑧)
     *
     * @param rawPx 절사 전 원값 (content pixel).
     * @return `min(rawPx, `[MAX_NODE_EXTENT_PX]`)`.
     */
    fun clampNodeExtentPx(rawPx: Px): Px = Px(rawPx.value.coerceAtMost(MAX_NODE_EXTENT_PX))
}
