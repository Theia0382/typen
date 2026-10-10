package com.starpiece.docunote.application.residency

import com.starpiece.docunote.domain.document.body.BodyResidency
import com.starpiece.docunote.domain.document.body.bodyKeys
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.OpenedDocument

/**
 * 편집 화면의 원본 상주 규칙 — 문서를 설치하기 전에 문서의 모든 획 · 이미지 원본을 메모리에 올린다.
 *
 * 편집 화면은 그리기 · 지우개 · 저장이 원본을 메모리에서 바로 찾는다고 기대하므로, 형식 3.0 의 지연 열기(본문 항목을 읽지
 * 않는 열기) 뒤에 이 규칙이 전 원본을 읽는다. 원본 하나라도 읽을 수 없으면(본문 항목 손상 · 누락) 문서는 열리지 않는다 —
 * 지금 열기 실패와 같은 화면이다. 상주 범위를 줄이는 규칙(보이는 페이지 위주)이 들어오면 이 객체가 그 규칙으로 바뀐다.
 */
object EditorBodyPreload {

    /** [document] 의 모든 원본을 [residency] 에 올린다 — 읽을 수 없는 원본이 있으면 던진다. */
    suspend fun loadAll(document: Document, residency: BodyResidency) {
        residency.load(document.bodyKeys())
    }

    /**
     * [opened] 의 모든 원본을 올려 그대로 돌려준다. 올리기가 실패하거나 취소되면 [opened] 를 닫고 그 예외를 던진다 — 열린
     * 컨테이너 핸들을 남기지 않는다.
     */
    suspend fun preloaded(opened: OpenedDocument): OpenedDocument {
        try {
            loadAll(opened.document, opened.bodies)
        } catch (e: Throwable) {
            opened.close()
            throw e
        }
        return opened
    }
}
