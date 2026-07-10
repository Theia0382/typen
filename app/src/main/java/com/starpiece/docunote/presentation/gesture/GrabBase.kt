package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * element grab base — down 시점에 1회 baking 된 page-local 좌표.
 *
 * 엔진은 presentation `PageLocalHit`(`presentation/rendering/InputCoordinateResolver`)을
 * 직접 참조하지 않는다. `PageLocalHit` 가 담는 실데이터 `(PageId, PointEMU)` 는 둘 다 domain
 * 타입이므로, 엔진-local record [GrabBase] 로 동등 표현한다. 어댑터(`EditorInputLayer`)가
 * `PageLocalHit` 를 [GrabBase] 로 분해 변환한 뒤 엔진에 전달한다.
 *
 * **pageId 가 필수인 이유**: 어댑터(`EditorInputLayer.executeElementGrab`)가 grab 시점에
 * `(pageId, point)` 를 단일 content-global unzoomed EMU 공간으로 승격
 * (`InputCoordinateResolver.pageLocalToContentGlobalEMU`)하며, 이때 pageId 앞 누적 높이
 * (cumulativeTop)를 가산한다. [PointEMU] 만으로는 어느 page 앞 누적을 가산할지 결정할 수 없어
 * 승격이 성립하지 않는다.
 *
 * **self-hit re-grab 의 band-baking**: 선택 element 본체 재-grab 경로
 * (`EditorInputLayer.resolveSelfBody`)는 `GrabBase(pageId = down 이 hit 한 band, point = band-local
 * point)` (= `firstHit.toGrabBase()`) 로 baking 한다. pageId 와 point 가 **같은 band** 라 handle
 * grab 과 동일한 clean 쌍이 되어, grab POINT 승격(`pageLocalToContentGlobalEMU`)이 owner=band /
 * owner≠band 무관하게 grab pointer 의 참 content-global 과 정합(오차 0)한다. owner pageId 와
 * band-local point 를 섞은 불일치 쌍은 seed 를 `cumulativeTop(band) - cumulativeTop(owner)` 만큼
 * 어긋나게 해 첫 drag 프레임 점프를 유발한다. 어댑터는 grab 앵커(grab point / previous hit)를 grab
 * 시점에 content-global 로 seed 한 뒤 drag frame 마다 content-global 로 산출한 좌표와 차분하므로,
 * page 경계를 넘는 owner≠band 이동에서도 frame-증분 move · 절대 total-delta resize · 각도 rotate 가
 * 원점·clamp 왜곡 없이 정합한다 (rotation center 는 owner pageId 기준으로 별도 승격 — grab POINT 의
 * band pageId 와 분기).
 *
 * @property pageId 좌표가 속한 페이지 식별자
 * @property point 페이지 내부 좌표 (EMU)
 */
data class GrabBase(
    val pageId: PageId,
    val point: PointEMU
)
