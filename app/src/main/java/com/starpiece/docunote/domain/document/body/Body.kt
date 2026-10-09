package com.starpiece.docunote.domain.document.body

import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.model.MediaBytes

/**
 * 원본 본문 — 문서 값 밖, 본문 저장소([BodyStore])가 키([BodyKey])로 쥔다.
 *
 * 본문은 자기 키를 참조하지 않는다 — 저장소가 키를 약하게 쥐므로, 본문이 키를 쥐면 키가 영원히 도달 가능해져
 * 원본이 풀리지 않는다.
 */
sealed interface Body

/**
 * 획 원본 — 점 좌표는 **element-local 상대 EMU** 다: 그 획 element 의 원점(bounds 좌상단)을 뺀 값. 절대 위치는
 * 원점과 상대 좌표를 `Long` 으로 더한 page-local EMU 다([StrokePoints.of]).
 *
 * @property points 상대 EMU 점 + 필압 + 시각. 비어 있지 않다.
 */
class StrokeBody(val points: List<StrokePoint>) : Body {
    init {
        require(points.isNotEmpty()) { "StrokeBody.points must not be empty" }
    }
}

/**
 * 이미지 원본 — 인코딩 바이트(PNG / JPEG / WebP).
 *
 * @property bytes 원본 바이트 — 배열을 내보내지 않고 복사하지 않는다([MediaBytes]).
 */
class MediaBody(val bytes: MediaBytes) : Body
