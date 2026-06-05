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
 * **pageId 가 필수인 이유**: element body resolve, page 경계 frame skip 비교, resize total-delta
 * 산식이 모두 동일 page 를 전제하는 page-local EMU 연산이다. [PointEMU] 만으로는 좌표공간 정체성이
 * 결손되어 multi-page 환경에서 cross-page 오작동이 발생한다.
 *
 * **self-hit re-grab 의 owner-baking caveat**: 선택 element 본체 재-grab 경로
 * (`EditorInputLayer.resolveSelfBody`)는 `GrabBase(pageId = findOwnerPageId(selectedId) 의 owner
 * page, point = firstHit.point(down-band local))` 로 baking 한다. owner=band 최빈 케이스에서는
 * band-local point 가 곧 owner-local 이라 `(pageId, point)` 좌표공간 정체성이 비트 단위로 보존된다.
 * owner≠band 분기에서는 owner pageId 와 band-local point 의 동거가 위 page-local 정체성 불변을
 * 어댑터-local 으로 완화한 것이며, 절대 grab-base EMU 를 소비하지 않는 increment-only(frame-증분)
 * move 에서만 정합한다(resize total-delta 등 절대 좌표 소비 산식에서는 성립하지 않는다).
 *
 * @property pageId 좌표가 속한 페이지 식별자
 * @property point 페이지 내부 좌표 (EMU)
 */
data class GrabBase(
    val pageId: PageId,
    val point: PointEMU
)
