package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document

/**
 * 좌표 기반 명령의 해석 기준 — 사용자가 조작할 때 화면에 그려져 있던 문서.
 *
 * 입력 계층은 tap · long-press 가 편집형 칸의 확정을 부르기 바로 앞에 화면에 그려져 있던 문서를 이 값으로 싣고, 다중
 * tap 에는 tap 사슬 첫 tap 이 실은 문서를 싣는다. 편집형 칸의 확정이 문단 서식 · 페이지 설정을 바꿔 엔진 문서의 레이아웃이
 * 달라져도, 엔진은 좌표가 가리키는 글자를 이 문서의 레이아웃으로 해석해 사용자가 본 글자에 커서 · 선택을 둔다. 결과는 지금
 * 문서에 적용한다 — 해석 문서와 지금 문서에서 그 문단의 글자가 같을 때만 기준 해석을 쓰고, 아니면 지금 문서로 다시
 * 해석한다(엔진 `resolveTextHit`).
 *
 * 동등성은 문서 **참조** 동일성이다(문서 내용을 비교하지 않는다). [toString] 은 문서 내용을 찍지 않는다 — 명령이 로그에
 * 문자열로 찍힌다.
 *
 * @property document 화면에 그려져 있던 문서
 */
class LayoutBasis(val document: Document) {

    override fun equals(other: Any?): Boolean = other is LayoutBasis && other.document === document

    override fun hashCode(): Int = System.identityHashCode(document)

    override fun toString(): String = "LayoutBasis@" + Integer.toHexString(System.identityHashCode(document))
}
