package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * DOCUNOTE-248 Stage 2 — [AnchorPositionProvider.calculatePosition] 배치 사다리 순수 단위 가드
 * (층2, Planning §4.7.1 — 입력·기대값 사전 확정 리터럴, Planning-02 §2.7 로 무변경 확인됨).
 *
 * `calculatePosition` 을 직접 호출해 사다리 3분기(위쪽 1순위 / 세로 flip / fallback) · 가로 중앙
 * 정렬 · 양변 clamp · y 정규화 · 원점 재기준을 전 입력 리터럴 주입으로 검증한다. 기대값은 Planning
 * Worklog 가 사전 손계산으로 확정한 상수다 — `calculatePosition` 내부 산식을 다시 세워 기대값을
 * 만드는 것을 금지한다(replica 차단).
 *
 * 공통 입력은 `R = IntRect(130, 104, 1250, 1240)`(`O = R.topLeft = (130, 104)`),
 * `popupContentSize = IntSize(200, 120)` — 케이스별 예외는 각 테스트가 명시한다. `windowSize`·
 * `layoutDirection` 은 provider 가 소비하지 않으므로(의도적 미사용 — [AnchorPositionProvider]
 * KDoc 참조) 임의값을 넘긴다.
 *
 * # pre-fix RED — prior-HEAD 재현 절차와 관측값 (자기완결 채록)
 *
 * 이 가드가 실제로 결함을 본다는 사실은 두 단계로 관측됐다.
 *
 * 1. **prior-HEAD 관측 (Stage 1.3-b)** — 원점 재기준 도입 전 코드에서 `AnchorPositionProvider` 의
 *    가시성을 `private` → `internal` 로 **1행만** 임시 완화해 `calculatePosition` 을 직접 호출하고,
 *    아래 케이스 6a/6b(anchor 는 동일, `anchorBounds.topLeft` 만 `(130, 104)` vs `(160, 84)` 로
 *    상이)를 실행했다. 반환은 두 케이스 모두 `IntOffset(370, 500)`(= 주입한 `anchorScreenPx` 를
 *    그대로 echo) 으로 **불변**이었다 — 기대값 `(400, 484)` / `(430, 464)` 양쪽에 대해 FAIL. 관측
 *    직후 1행을 원복해 production 을 prior-HEAD 와 동일 상태로 되돌렸다.
 * 2. **스켈레톤 대비 RED (Stage 2.1b — 위 관측의 보강)** — 현행 산식(anchor echo) + `internal`
 *    완화 + `anchorBottomScreenPx` 파라미터 추가만 적용한 스켈레톤에 아래 케이스 1~10(6a·6b 분리로
 *    `@Test` 11 건)을 실행해 전건 assertion 실패를 관측했다(actual = 주입 `anchorScreenPx` 를
 *    그대로 반올림한 값). 이후 배치 정책 구현으로 11/11 GREEN 전환.
 *
 * 이 가드를 다시 RED 로 되돌려 보려면 `AnchorPositionProvider.calculatePosition` 의
 * `val origin = anchorBounds.topLeft` 를 `IntOffset.Zero` 로 1행 되돌리면 된다 — 되돌림 상태에서
 * **11/11 전건 FAIL** 을 실측했다(clamp 로 한 축이 우연히 일치하는 케이스도 다른 축에서 어긋난다).
 *
 * 케이스 8·9 는 현행 anchor 정책(UDQ-1=B — 회전 AABB 상단/하단 중앙 ∓ 오프셋)에서는 프로덕션
 * 헬퍼가 만들어 내지 않는 입력이다(그 정책에서는 상·하 anchor 의 x 가 항상 같고 y 는 항상
 * 정렬돼 있다). 이 두 케이스는 헬퍼 정책이 아니라 **provider 자체가 선언한 계약**(분기별 x 짝
 * 분리 · y 정규화에 의한 인자 순서 불변)을 리터럴 입력으로 직접 재는 것이 목적이며, 그 계약이
 * 깨지면 RED 가 된다.
 *
 * @see AnchorPositionProvider
 */
class AnchorPositionProviderPlacementGuardTest {

    private val defaultBounds = IntRect(130, 104, 1250, 1240)
    private val defaultContentSize = IntSize(200, 120)
    private val anyWindowSize = IntSize(1280, 1280)
    private val anyLayoutDirection = LayoutDirection.Ltr

    private fun calculate(
        anchorScreenPx: Offset,
        anchorBottomScreenPx: Offset?,
        anchorBounds: IntRect = defaultBounds,
        popupContentSize: IntSize = defaultContentSize
    ): IntOffset =
        AnchorPositionProvider(anchorScreenPx, anchorBottomScreenPx).calculatePosition(
            anchorBounds = anchorBounds,
            windowSize = anyWindowSize,
            layoutDirection = anyLayoutDirection,
            popupContentSize = popupContentSize
        )

    /** 케이스 1 — V1(위쪽 1순위) 적합 + 가로 중앙 정렬. */
    @Test
    fun `case1 V1 위쪽 1순위 적합 + 가로 중앙`() {
        val result = calculate(Offset(370f, 500f), Offset(370f, 700f))
        assertThat(result).isEqualTo(IntOffset(400, 484))
    }

    /** 케이스 2 — V1 불성립(캔버스 상단 이탈) → V2(세로 flip), x 짝 = aDown. */
    @Test
    fun `case2 V2 세로 flip`() {
        val result = calculate(Offset(370f, 6f), Offset(410f, 96f))
        assertThat(result).isEqualTo(IntOffset(440, 200))
    }

    /** 케이스 3 — V1·V2 모두 불성립(양쪽 부족) → V3 fallback, R.top clamp. */
    @Test
    fun `case3 V3 fallback 양쪽 부족`() {
        val result = calculate(
            anchorScreenPx = Offset(370f, 30f),
            anchorBottomScreenPx = Offset(410f, 120f),
            anchorBounds = IntRect(130, 104, 1250, 300),
            popupContentSize = IntSize(200, 250)
        )
        assertThat(result).isEqualTo(IntOffset(400, 104))
    }

    /** 케이스 4 — 가로 좌측 clamp (= R.left). */
    @Test
    fun `case4 가로 좌측 clamp`() {
        val result = calculate(Offset(20f, 500f), Offset(20f, 700f))
        assertThat(result).isEqualTo(IntOffset(130, 484))
    }

    /** 케이스 5 — 가로 우측 clamp (= R.right - W). */
    @Test
    fun `case5 가로 우측 clamp`() {
        val result = calculate(Offset(1100f, 500f), Offset(1100f, 700f))
        assertThat(result).isEqualTo(IntOffset(1050, 484))
    }

    /** 케이스 6a — 원점 항 기준 (case1 과 동일 anchorBounds). */
    @Test
    fun `case6a 원점 항 기준`() {
        val result = calculate(
            anchorScreenPx = Offset(370f, 500f),
            anchorBottomScreenPx = Offset(370f, 700f),
            anchorBounds = IntRect(130, 104, 1250, 1240)
        )
        assertThat(result).isEqualTo(IntOffset(400, 484))
    }

    /**
     * 케이스 6b — 동일 anchor, `anchorBounds.topLeft` 만 (+30, -20) 이동(size 는 6a 와 동일
     * 1120×1136) → 반환이 topLeft 변화량만큼 정확히 추종한다. pre-fix 결함(원점 무소비)의 직접
     * 대응 단언 — case6a 와의 차 = (30, -20) 이어야 한다.
     */
    @Test
    fun `case6b 원점 항 1대1 추종`() {
        val result = calculate(
            anchorScreenPx = Offset(370f, 500f),
            anchorBottomScreenPx = Offset(370f, 700f),
            anchorBounds = IntRect(160, 84, 1280, 1220)
        )
        assertThat(result).isEqualTo(IntOffset(430, 464))
    }

    /** 케이스 7 — 하단 anchor 없음(`null`) → V2 스킵 → V3. 기존 8곳 named-arg 호출부의 거동 봉인. */
    @Test
    fun `case7 하단 anchor null이면 V2 스킵`() {
        val result = calculate(Offset(370f, 6f), null)
        assertThat(result).isEqualTo(IntOffset(400, 104))
    }

    /**
     * 케이스 8 — 회전 짝짓기: 채택된 분기(V2)의 x 짝은 `aDown.x` 다. `aUp.x` 를 쓰면 400 이 나와
     * RED 가 된다.
     */
    @Test
    fun `case8 분기별 x 짝 분리`() {
        val result = calculate(Offset(370f, 6f), Offset(670f, 96f))
        assertThat(result).isEqualTo(IntOffset(700, 200))
    }

    /**
     * 케이스 9 — y 역전 입력(180° 회전 상당): 정규화 없이는 `(400, 784)` 가 나와 RED 가 된다.
     */
    @Test
    fun `case9 y 정규화`() {
        val result = calculate(Offset(370f, 800f), Offset(410f, 300f))
        assertThat(result).isEqualTo(IntOffset(440, 284))
    }

    /** 케이스 10 — `popupContentSize = IntSize.Zero` 에서도 예외 없이 R 안 좌표를 반환한다. */
    @Test
    fun `case10 popupContentSize Zero 에서도 예외 없음`() {
        val result = calculate(
            anchorScreenPx = Offset(370f, 500f),
            anchorBottomScreenPx = Offset(370f, 700f),
            popupContentSize = IntSize.Zero
        )
        assertThat(result).isEqualTo(IntOffset(500, 604))
    }
}
