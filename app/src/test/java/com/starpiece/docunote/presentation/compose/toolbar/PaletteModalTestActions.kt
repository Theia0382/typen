package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertWithMessage

/** 카드 밖 터치 점 — scrim 노드 좌상단에서 안쪽으로 들어간 거리(px). */
private val OutsideCardTouchInScrim = Offset(5f, 5f)

/**
 * 색상 팔레트 모달 창에서 카드 밖 한 점을 실 터치로 한 번 누른다(포인터 하나 · 제자리 down → up).
 *
 * scrim 은 창 전체 크기라 노드 중심이 카드 위에 떨어질 수 있어 `performClick()`(노드 중심 터치)을
 * 쓰지 않고, scrim 좌상단 근처의 고정 점을 누른다. 누르기 전에 그 점이 카드 경계 밖임을
 * 사전조건으로 단언한다 — 카드 배치가 바뀌어 점이 카드 위에 떨어지면 바깥 탭 대신 카드 안 탭이
 * 되어 호출부 leg 가 조용히 다른 것을 재게 된다. scrim 의 의미 동작(`OnClick`)은 창 루트의 바깥
 * 탭 판정(포인터 수 · 시작 위치 · 이동 거리)을 거치지 않으므로 이 경로를 대신하지 못한다.
 *
 * 호출부는 이 함수 뒤에 유휴 동기화(`waitForIdle`)를 직접 부른다.
 */
internal fun SemanticsNodeInteractionsProvider.tapPaletteScrimOutsideCard() {
    val scrim = onNodeWithTag("paletteModal-scrim")
    val scrimBounds = scrim.fetchSemanticsNode().boundsInRoot
    val cardBounds = onNodeWithTag("paletteModal-card").fetchSemanticsNode().boundsInRoot
    val pointInRoot = scrimBounds.topLeft + OutsideCardTouchInScrim
    assertWithMessage("사전조건 — scrim 터치 점 $pointInRoot 이 카드 경계 $cardBounds 안에 있다")
        .that(cardBounds.contains(pointInRoot))
        .isFalse()
    scrim.performTouchInput { click(OutsideCardTouchInScrim) }
}
