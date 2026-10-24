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
 * (`InputCoordinateResolver.pageLocalToContentGlobalEMU`)하며, 이때 pageId 의 페이지 원점(앞 page 들의
 * 주축 길이와 그 사이 간격의 누적 · 교차축 중심축 정렬)을 가산한다. [PointEMU] 만으로는 어느 page 의 원점을 가산할지 결정할
 * 수 없어 승격이 성립하지 않는다.
 *
 * **선택 element 재-grab의 owner 쌍**: 선택 element 재-grab 경로(핸들 `resolveSelfHandle`, 본체
 * `resolveSelfBody`)는 둘 다 `GrabBase(pageId = element owner page, point = owner-local point)`
 * 로 baking 한다 — `screenPixelToOwnerPageLocalEMU` 가 산출하는 clean owner 쌍이다. **첫 선택**
 * (미선택 element 의 최초 tap)만 `GrabBase(pageId = down 이 hit 한 band, point = band-local point)`
 * (= `firstHit.toGrabBase()`) 로 baking 한다. 어느 경로든 pageId 와 point 는 **같은 좌표계** 라 grab
 * POINT 승격(`pageLocalToContentGlobalEMU`)이 grab pointer 의 참 content-global 과 정합(오차 0)한다.
 * pageId 와 point 를 서로 다른 좌표계에서 섞은 불일치 쌍은 seed 를 두 page 의 페이지 원점 차만큼
 * 어긋나게 해 첫 drag 프레임 점프를 유발한다. 어댑터는 grab 앵커(grab point / previous hit)를 grab
 * 시점에 content-global 로 seed 한 뒤 drag frame 마다 content-global 로 산출한 좌표와 차분하므로,
 * page 경계를 넘는 owner≠band 이동에서도 frame-증분 move · 절대 total-delta resize · 각도 rotate 가
 * 원점·clamp 왜곡 없이 정합한다. rotation center 도 `grabBase.pageId` 로 승격한다 — 선택 element
 * 재-grab 경로에서는 이 pageId 가 이미 owner 이므로 grab POINT 와 분기 없이 동일 좌표계를 쓴다.
 *
 * @property pageId 좌표가 속한 페이지 식별자
 * @property point 페이지 내부 좌표 (EMU)
 */
data class GrabBase(
    val pageId: PageId,
    val point: PointEMU
)
