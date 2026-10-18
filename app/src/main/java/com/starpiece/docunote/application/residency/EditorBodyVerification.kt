package com.starpiece.docunote.application.residency

import com.starpiece.docunote.domain.document.body.bodyKeys
import com.starpiece.docunote.domain.document.repository.OpenedDocument

/**
 * 편집 화면 진입의 원본 검증 — 문서를 설치하기 전에 문서의 모든 획 · 이미지 원본을 읽어 검증만 하고 메모리에 남기지
 * 않는다.
 *
 * 3.0 컨테이너 판(형식 3.x · 4.x)의 열기는 본문 항목을 읽지 않으므로, 손상된 본문 항목이 있는 문서도 열린다. 그런 문서를 편집 화면에 들이면
 * 저장이 그 항목을 옮겨 쓰지 못해 매번 실패한다 — 그래서 진입 때 전 항목을 읽어 확인하고, 원본 하나라도 읽을 수
 * 없으면(본문 항목 손상 · 누락) 문서를 열지 않는다(다른 열기 실패와 같은 화면). 메모리에 둘 원본은 설치 뒤 상주
 * 관리자([ResidencyController])가 보이는 페이지부터 올린다.
 */
object EditorBodyVerification {

    /**
     * [opened] 의 모든 원본을 읽어 검증하고 그대로 돌려준다. 검증이 실패하거나 취소되면 [opened] 를 닫고 그 예외를 던진다 —
     * 열린 컨테이너 핸들을 남기지 않는다.
     *
     * @throws com.starpiece.docunote.domain.document.body.BodyUnavailableException 읽을 수 없는 원본이 있는 경우.
     */
    suspend fun verified(opened: OpenedDocument): OpenedDocument {
        try {
            opened.bodies.verify(opened.document.bodyKeys())
        } catch (e: Throwable) {
            opened.close()
            throw e
        }
        return opened
    }
}
