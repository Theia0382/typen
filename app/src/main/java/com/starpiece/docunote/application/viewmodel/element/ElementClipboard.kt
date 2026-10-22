package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageElement

/**
 * 복사한 element 묶음 — 원본을 메모리로 꺼내 쥔다(앱 안 다른 문서에 붙일 수 있게, editor Spec §38).
 *
 * 원본 키는 그 키를 만든 저장소에서만 찾을 수 있고 편집 화면을 나가면 저장소가 닫히므로, 복사 시점에 원본 인스턴스를 쥔다.
 *
 * @property token 시스템 클립보드 표지와 맞추는 값 — 표지가 최신 클립일 때만 이 묶음을 붙인다.
 * @property elements 복사한 element (원래 id · 원래 페이지 좌표 · 합성 순서).
 * @property strokeBodies 획 원본 — element 의 원본 키로.
 * @property mediaBodies 이미지 원본 — element 의 원본 키로.
 * @property sourceDocumentId 복사한 문서 — 같은 문서면 이미지 원본 키를 공유한다.
 */
class ClippedElements(
    val token: String,
    val elements: List<PageElement>,
    val strokeBodies: Map<StrokeBodyKey, StrokeBody>,
    val mediaBodies: Map<MediaBodyKey, MediaBody>,
    val sourceDocumentId: DocumentId
)

/**
 * element 클립보드 — 마지막 복사 하나만 쥐는 앱 수명 보유자(Koin single). 편집 화면을 드나들어도 남고, 앱 프로세스가 끝나면
 * 사라진다.
 */
class ElementClipboard {

    /** 마지막으로 복사한 묶음 (없으면 null). */
    @Volatile
    var current: ClippedElements? = null
        private set

    /** [clip] 을 마지막 복사로 쥔다 — 이전 묶음과 그 원본은 놓는다. */
    fun put(clip: ClippedElements) {
        current = clip
    }
}
