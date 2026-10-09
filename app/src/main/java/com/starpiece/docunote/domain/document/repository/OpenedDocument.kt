package com.starpiece.docunote.domain.document.repository

import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document

/**
 * 열린 문서 — 문서 값과 그 원본 본문 저장소의 쌍.
 *
 * 문서 값의 획 · 이미지 element 는 원본 키만 가지고, 키는 인스턴스 정체성이라 [bodies] 에서만 찾을 수 있다.
 * 그래서 [document] 와 [bodies] 는 한 쌍으로만 쓴다. 닫는 책임은 이 값을 받은 쪽에 있다 — 문서 값을 들고 편집하는
 * 쪽(편집 화면)은 그 수명이 끝날 때, 한 번 쓰고 마는 쪽은 그 연산이 끝날 때 닫는다.
 *
 * @property document 문서 값.
 * @property bodies [document] 의 원본 본문 저장소.
 */
class OpenedDocument(val document: Document, val bodies: BodyStore) : AutoCloseable {

    /** 본문 저장소를 닫는다. */
    override fun close() = bodies.close()
}
