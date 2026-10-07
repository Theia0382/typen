package com.starpiece.docunote.data.serializer

import com.starpiece.docunote.domain.layout.PageFlowAxis

/**
 * [PageFlowAxis] 의 저장 표현(문자열) 사상 — 앱 기본값(사용자 설정 레코드)과 문서별 값(라이브러리 사이드카)이
 * 함께 쓰는 단일 정의처다.
 *
 * 저장 형식이 enum 이 아니라 문자열인 이유: 더 새 앱이 축 값을 하나 더 만들어 써도 옛 앱이 그 파일을 열 수
 * 있어야 한다. 모르는 문자열은 [decode] 가 null 로 돌려주고, 호출자가 그것을 "값 없음"(문서별 값 → 앱 기본값,
 * 앱 기본값 → [com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisPolicy.INITIAL])으로 읽는다.
 * enum 직렬화로 두면 모르는 값이 역직렬화 예외가 되고, 사용자 설정 파일은 그 예외를 손상으로 처리(파일 교체)해
 * 같은 파일의 다른 설정(최근 사용 색)까지 잃는다.
 */
object PageFlowAxisWire {

    /** 상하 배치의 저장 문자열. */
    const val VERTICAL: String = "vertical"

    /** 좌우 배치의 저장 문자열. */
    const val HORIZONTAL: String = "horizontal"

    /** [axis] 의 저장 문자열. */
    fun encode(axis: PageFlowAxis): String = when (axis) {
        PageFlowAxis.VERTICAL -> VERTICAL
        PageFlowAxis.HORIZONTAL -> HORIZONTAL
    }

    /** 저장 문자열 [wire] 의 축 — 모르는 값이면 null. */
    fun decode(wire: String): PageFlowAxis? = when (wire) {
        VERTICAL -> PageFlowAxis.VERTICAL
        HORIZONTAL -> PageFlowAxis.HORIZONTAL
        else -> null
    }
}
