package com.starpiece.docunote.application.viewmodel.element

/**
 * 시스템 클립보드 표지 포트 — element 복사가 시스템 클립보드에 "마지막 복사는 앱의 element 묶음" 이라는 표지를 남기고,
 * 붙여넣기가 그 표지가 최신 클립인지 본다(텍스트와 묶음 사이에 마지막에 복사한 것이 붙는다 — editor Spec §38).
 *
 * application 이 쓰고 presentation 의 시스템 클립보드 결선이 구현한다. 표지 클립의 평문은 빈 문자열이라 다른 앱에 붙여도
 * 아무것도 들어가지 않는다.
 */
interface ElementClipMarker {

    /** 표지 [token] 을 시스템 클립보드의 최신 클립으로 쓴다. */
    fun write(token: String)

    /** 시스템 클립보드 최신 클립의 표지 — 표지 클립이 아니면 null. 클립 설명만 읽는다(내용 read 없음). */
    fun latestToken(): String?
}
