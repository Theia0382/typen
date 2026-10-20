package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * 뷰포트 중앙이 가리키던 문서 지점 — 화면 정중앙에 다시 둘 목표점이다. 소비자는 셋이다: 재열기 ·
 * 재생성 시 초기 배치의 복원, 페이지 배열 축 전환, 페이지 명령(삭제 · LAYOUT 적용) 뒤 화면 유지.
 *
 * 배율은 포함하지 않는다 — 배율은 소비자가 정한다(복원 진입은 언제나 fit-whole — 첫 페이지 전체가
 * viewport 에 맞는 배율, 축 전환 · 화면 유지는 직전 배율 유지). 본 값 타입이 나르는 것은 그 배율에서
 * 화면 정중앙에 두어야 할 지점뿐이다.
 *
 * [pageId] 는 우선 해상 키이고, [pageIndex] 는 [pageId] 가 대상 문서에서 발견되지 않을 때의
 * 평탄 순번 폴백이다(문서 재배치로 옛 id 가 소멸한 경우 등) — 두 키 모두 대상 문서에 없거나
 * 범위를 벗어나면 소비자가 안전하게 강등한다(예: 순번을 문서 페이지 수 안으로 clamp).
 * [point] 는 그 페이지의 page-local EMU 좌표이며 페이지 폭·높이 밖일 수 있다(소비자가
 * clamp 한다).
 *
 * [TransformState] 와 같은 패키지에 둔다 — 뷰포트 배치 개념이며 저장소·영속 계층을 이
 * 값 타입이 알지 않는다(Android 비의존, 저장 형식 무지).
 *
 * @property pageId 뷰포트 중앙이 가리키던 페이지의 식별자(1차 해상 키).
 * @property pageIndex [pageId] 미발견 시 폴백으로 쓰는 평탄 순번(0 이상).
 * @property point [pageId] 페이지의 page-local EMU 좌표.
 * @throws IllegalArgumentException [pageIndex] 가 음수이면.
 */
data class ViewportAnchor(
    val pageId: PageId,
    val pageIndex: Int,
    val point: PointEMU
) {
    init {
        require(pageIndex >= 0) { "pageIndex must be non-negative, but was: $pageIndex" }
    }
}
