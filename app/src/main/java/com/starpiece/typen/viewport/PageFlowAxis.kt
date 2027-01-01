package com.starpiece.typen.viewport

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px

/**
 * 편집 화면에서 page 가 이어지는 축(페이지 배열 축) — 사용자가 고르는 스크롤 방향이다.
 *
 * - [VERTICAL] 상하: page 가 위에서 아래로 이어진다. 주축 Y · 교차축 X.
 * - [HORIZONTAL] 좌우: page 가 왼쪽에서 오른쪽으로 이어진다. 주축 X · 교차축 Y.
 *
 * **주축**은 page 가 누적되는 축이고 **교차축**은 그에 직교하는 축이다. 교차축에서는 크기가 다른
 * page 가 문서 최대 크기의 중심축에 가운데 정렬된다. 배치 · 컬링 · 소속 판정 · pan 경계 · 페이지
 * 점프는 이 두 역할로 나뉘어 산출되며, 축 값 자체는 화면 배치에만 쓰인다 — page-local 좌표 ·
 * 문서 모델 · PDF · 썸네일은 축과 무관하다.
 *
 * 성분 선택 함수는 [Float] · [Px] · [Emu] 전용이다 — 120Hz pan 경로의 원점 순회가 부르므로 제네릭
 * 박싱을 두지 않는다. [Px] · [Emu] 판은 폭 · 높이 같은 길이 쌍에, [Float] 판은 점 · 사각형 성분 쌍에 쓴다. 축 분기는 포괄 갈래 없는 `when` 이라 축이 늘면 빠진 갈래가 컴파일 오류가 된다.
 *
 * Domain Layer pure — Android 비의존.
 */
enum class PageFlowAxis {
    /** 상하 — page 가 세로로 이어진다. */
    VERTICAL,

    /** 좌우 — page 가 가로로 이어진다. */
    HORIZONTAL;

    /** (x, y) 에서 주축 성분 — 상하는 y, 좌우는 x. */
    fun main(x: Float, y: Float): Float = when (this) {
        VERTICAL -> y
        HORIZONTAL -> x
    }

    /** (x, y) 에서 교차축 성분 — 상하는 x, 좌우는 y. */
    fun cross(x: Float, y: Float): Float = when (this) {
        VERTICAL -> x
        HORIZONTAL -> y
    }

    /** (x, y) 에서 주축 성분 (px 길이) — 상하는 y, 좌우는 x. */
    fun main(x: Px, y: Px): Px = when (this) {
        VERTICAL -> y
        HORIZONTAL -> x
    }

    /** (x, y) 에서 교차축 성분 (px 길이) — 상하는 x, 좌우는 y. */
    fun cross(x: Px, y: Px): Px = when (this) {
        VERTICAL -> x
        HORIZONTAL -> y
    }

    /** (x, y) 에서 주축 성분 (EMU) — 상하는 y, 좌우는 x. */
    fun main(x: Emu, y: Emu): Emu = when (this) {
        VERTICAL -> y
        HORIZONTAL -> x
    }

    /** (x, y) 에서 교차축 성분 (EMU) — 상하는 x, 좌우는 y. */
    fun cross(x: Emu, y: Emu): Emu = when (this) {
        VERTICAL -> x
        HORIZONTAL -> y
    }

    /** 주축 · 교차축 성분에서 x 를 조립한다 — [main] / [cross] 의 역. */
    fun xOf(main: Float, cross: Float): Float = when (this) {
        VERTICAL -> cross
        HORIZONTAL -> main
    }

    /** 주축 · 교차축 성분에서 y 를 조립한다 — [main] / [cross] 의 역. */
    fun yOf(main: Float, cross: Float): Float = when (this) {
        VERTICAL -> main
        HORIZONTAL -> cross
    }

    /** 주축 · 교차축 성분에서 x 를 조립한다 (px 길이). */
    fun xOf(main: Px, cross: Px): Px = when (this) {
        VERTICAL -> cross
        HORIZONTAL -> main
    }

    /** 주축 · 교차축 성분에서 y 를 조립한다 (px 길이). */
    fun yOf(main: Px, cross: Px): Px = when (this) {
        VERTICAL -> main
        HORIZONTAL -> cross
    }

    /** 주축 · 교차축 성분에서 x 를 조립한다 (EMU). */
    fun xOf(main: Emu, cross: Emu): Emu = when (this) {
        VERTICAL -> cross
        HORIZONTAL -> main
    }

    /** 주축 · 교차축 성분에서 y 를 조립한다 (EMU). */
    fun yOf(main: Emu, cross: Emu): Emu = when (this) {
        VERTICAL -> main
        HORIZONTAL -> cross
    }

    /**
     * [PageFlowAxis] 의 저장 표현(문자열) 사상 — 앱 기본값(사용자 설정 레코드)과 문서별 값(라이브러리 사이드카)이
     * 함께 쓰는 단일 정의처다.
     *
     * 저장 형식이 enum 이 아니라 문자열인 이유: 더 새 앱이 축 값을 하나 더 만들어 써도 옛 앱이 그 파일을 열 수
     * 있어야 한다. 모르는 문자열은 [decode] 가 null 로 돌려주고, 호출자가 그것을 "값 없음"(문서별 값 → 앱 기본값,
     * 앱 기본값 → `DefaultPageFlowAxisPolicy.INITIAL`)으로 읽는다.
     * enum 직렬화로 두면 모르는 값이 역직렬화 예외가 되고, 사용자 설정 파일은 그 예외를 손상으로 처리(파일 교체)해
     * 같은 파일의 다른 설정(최근 사용 색)까지 잃는다.
     */
    companion object {
        /** 상하 배치의 저장 문자열. */
        const val WIRE_VERTICAL: String = "vertical"

        /** 좌우 배치의 저장 문자열. */
        const val WIRE_HORIZONTAL: String = "horizontal"

        /** [axis] 의 저장 문자열. */
        fun encode(axis: PageFlowAxis): String = when (axis) {
            VERTICAL -> WIRE_VERTICAL
            HORIZONTAL -> WIRE_HORIZONTAL
        }

        /** 저장 문자열 [wire] 의 축 — 모르는 값이면 null. */
        fun decode(wire: String): PageFlowAxis? = when (wire) {
            WIRE_VERTICAL -> VERTICAL
            WIRE_HORIZONTAL -> HORIZONTAL
            else -> null
        }
    }
}
