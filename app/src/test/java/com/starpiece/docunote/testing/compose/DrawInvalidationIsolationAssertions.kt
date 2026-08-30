package com.starpiece.docunote.testing.compose

import androidx.compose.ui.layout.ModifierInfo
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertWithMessage

/**
 * draw 무효화 격리 원소 판별식 — modifier 원소의 클래스 단순 이름이 `GraphicsLayerElement` 로
 * 끝나는지.
 *
 * # 판별식의 단일 정의처 (SSoT)
 *
 * 이 함수는 격리 유무를 판별하는 **유일한** 정의처다. 소비 가드가 각자 파일 로컬로 같은 식을
 * 복제하면, 한쪽만 갱신되는 순간(Compose 상향으로 원소 클래스가 개명되어 정본만 고쳐지는 경우가
 * 전형) 복제본을 쓰는 **음성** 단언은 아무것도 검출하지 못한 채 조용히 항상-GREEN 이 된다. 음성
 * 단언은 판별자가 죽어도 실패하지 않으므로 복제 표류가 자기 신고되지 않는다 — 그래서 값 하나의
 * 중복이 아니라 오라클의 중복으로 취급해 정의처를 하나로 묶는다.
 *
 * # 판별 축 — 원소 타입 (값 동치가 아니라 타입)
 *
 * `ModifierInfo.extra != null` 은 채택하지 않는다 — 격리 원소가 전혀 없는 plain 노드조차
 * Robolectric 호스팅에서 `GraphicsLayerOwnerLayer` 를 extra 로 보고하므로 음성 단언이 pre-fix
 * 에도 GREEN 이 되는 vacuous 오라클이다(실측 근거).
 *
 * 값 동치(`contains(Modifier.graphicsLayer())`) 도 채택하지 않는다 — 음성 방향에서는 값 동치가
 * 헐거워진다. `graphicsLayer(alpha = 0.99f)` 같은 비-identity 부여는 값 동치가 false 인 채로
 * 원소는 실재해 판별을 통과하고, latch 가능 표면이 조용히 복원된다. 타입 축은 identity·비-identity
 * 어느 쪽 부여도 동일하게 검출한다.
 *
 * # 접미사 family — denylist 열거 금지
 *
 * 격리 부여 경로가 하나가 아니다. 파라미터 overload 는 `GraphicsLayerElement`, block overload
 * (`Modifier.graphicsLayer { }`) 는 `BlockGraphicsLayerElement`, `Modifier.shadow()` 는
 * `ShadowGraphicsLayerElement` 를 만든다(Compose UI 1.7.3 실측). 이름을 하나씩 세는 denylist 는
 * 열거에서 빠진 경로로 조용히 새므로, 구조적 접미사 family 로 판별한다.
 *
 * 판별 축 채택의 실측 경위와 음성 방향 논거 전문은
 * [com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerIsolationAbsenceGuardTest]
 * KDoc 이 소유한다.
 *
 * # Compose UI 버전 전제
 *
 * `getModifierInfo()` 도달성과 위 원소 클래스 이름은 Compose UI 1.7.3(Compose BOM 2024.09.03)
 * 기준 실측이다. 상향 시 재확인이 필요할 수 있다 — 재확인의 방아쇠는 각 소비 가드가 같은 실행
 * 안에 두는 양성 대조 레그([assertDrawInvalidationIsolationDetected])다.
 */
fun ModifierInfo.isDrawInvalidationIsolationElement(): Boolean =
    modifier.javaClass.simpleName.endsWith("GraphicsLayerElement")

/**
 * [tag] 가 가리키는 노드의 modifier chain 에 draw 무효화 격리 원소가 **없음**을 단언한다.
 *
 * 필터 이전 `getModifierInfo()` 목록의 `isNotEmpty()` 를 먼저 확인한다 — 관측 창 자체가 비어
 * 있으면 그 위에서 무엇을 필터링하든 결과는 항상 빈 리스트이므로, 필터 후 `isEmpty()` 만으로는
 * "격리 원소가 없다"와 "관측 자체가 안 됐다"를 구분하지 못한다(window-empty vacuity).
 *
 * @param subjectDescription 실패 메시지에서 대상 노드를 식별하는 서술(호출자가 관측 창의 성격을
 *   함께 적는다 — 예: "프로덕션 호출측 modifier chain").
 */
fun ComposeContentTestRule.assertNoDrawInvalidationIsolation(tag: String, subjectDescription: String) {
    val modifierInfoList = onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.getModifierInfo()
    assertWithMessage(
        "$subjectDescription 의 getModifierInfo() 관측 창이 비어 있다 — 판별 대상 자체가 없어 " +
            "격리 부재 단언이 무의미한 vacuous 관측이 된다"
    ).that(modifierInfoList).isNotEmpty()
    val detected = modifierInfoList.filter { it.isDrawInvalidationIsolationElement() }
    assertWithMessage(
        "$subjectDescription 가 draw 무효화 격리 원소를 보유한다 — 격리 재부여는 viewport 전이 후 " +
            "caret 미표시 계열 회귀를 되살린다(검출된 원소: " +
            "${detected.map { it.modifier.javaClass.simpleName }})"
    ).that(detected).isEmpty()
}

/**
 * [tag] 가 가리키는 노드(격리 원소를 **실제로 부여한** 대조 프로브)에서 [isDrawInvalidationIsolationElement]
 * 가 검출함을 단언한다 — 판별자 자가 생존의 양성 증명.
 *
 * [assertNoDrawInvalidationIsolation] 은 음성 단언이라 판별자가 죽어도(Compose 상향에 따른 원소
 * 클래스 개명 등) 항상 GREEN 을 유지하는 구조적 약점을 갖는다. 이 양성 레그를 **같은 실행 안**에
 * 두는 것이 그 약점의 해소책이므로, 음성 단언을 쓰는 가드 파일은 각자 이 레그를 하나 이상 보유한다
 * — 다른 파일의 GREEN 에 판별자 생존을 암묵 의존하지 않는다(그 파일이 실행되지 않는 부분 실행에서
 * 증명이 통째로 사라진다).
 */
fun ComposeContentTestRule.assertDrawInvalidationIsolationDetected(tag: String, subjectDescription: String) {
    val modifierInfoList = onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.getModifierInfo()
    assertWithMessage(
        "$subjectDescription 에 격리 원소를 부여했는데 판별자가 검출하지 못했다 — 판별자가 " +
            "죽었다(원소 클래스 개명 등). 이 판별자를 쓰는 음성 단언 전부가 무력화된 상태다" +
            "(관측 원소: ${modifierInfoList.map { it.modifier.javaClass.simpleName }})"
    ).that(modifierInfoList.any { it.isDrawInvalidationIsolationElement() }).isTrue()
}
