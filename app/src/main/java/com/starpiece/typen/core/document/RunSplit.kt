package com.starpiece.typen.core.document


/**
 * Run 을 가로질러 가를 때 분할 위치를 정하는 규칙 — [Paragraph.splitRunsAtCharOffset] 의 호출자가 고른다.
 *
 * 두 엔진이 같은 Run 분할 산식을 쓰되 분할 위치 규칙만 다르다. 편집 엔진의 문자 단위 연산(커서
 * 좌우 이동 · 한 글자 삭제 · 문단 분할)은 UTF-16 코드 유닛 한 칸 단위라 분할도 받은 offset
 * 그대로 가르고, 격상의 문단 범위 추출은 깨진 문자를 만들지 않도록 서로게이트 쌍을 보존한다.
 */
enum class RunSplitBoundary {
    /** 받은 코드 유닛 offset 그대로 가른다 — 편집 엔진의 문단 분할. */
    CodeUnit,

    /** offset 이 서로게이트 쌍 한가운데면 쌍 앞으로 한 칸 당긴다([com.starpiece.typen.core.document.model.Paragraph.Companion.adjustForSurrogatePair]) — 격상의 문단 범위 추출. */
    SurrogatePairSafe
}
