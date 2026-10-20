package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * 편집 캔버스의 가시 페이지 목록 정체성 유지 — 새로 산출한 목록이 직전 목록과 같으면 직전 인스턴스를 돌려준다.
 *
 * # 왜 인스턴스를 유지하는가
 *
 * 콘텐츠 Canvas 의 그리기 람다는 Compose 컴파일러가 캡처 값을 키로 기억하며, 가시 페이지 목록은 그 키 가운데
 * 하나로 **인스턴스 동일성**으로 비교된다. 키가 바뀌면 새 람다가 만들어지고 콘텐츠 Canvas 노드의 그리기가
 * 무효화되어 가시 페이지 본문 전체가 다시 기록된다. 가시 페이지 산출은 viewport 변환(pan · 확대)이 바뀔 때마다
 * 새 목록을 만들므로, 같은 페이지들이 계속 보이는 pan 프레임에서도 매번 다시 기록된다. 내용이 같은 목록이면
 * 직전 인스턴스를 넘겨 그 재기록을 없앤다 — 목록을 받는 오버레이 레이어(선택 · caret · 조합 밑줄 · 되돌림 강조)도
 * 같은 인스턴스를 받으므로 목록이 바뀌었다는 이유로 재구성되지 않는다.
 *
 * # 같음의 기준
 *
 * `List<PageViewport>` 의 equals 다 — 같은 순서로 원소마다 같은 `Page` 인스턴스(`Page` 는 equals 를 재정의하지 않아
 * 참조 동일성)와 같은 원점 값. 문서가 바뀌어 페이지 인스턴스가 바뀌면 새 목록을 돌려준다. 원점은 문서 · dpi · 페이지
 * 배열 축만으로 정해지므로 pan · 확대는 원점을 바꾸지 않는다.
 *
 * composition 안에서 상태를 쓴다. 버려진 composition 이 상태를 바꿔도 다음 산출이 그 목록과 비교할 뿐이라, 생길 수
 * 있는 일은 재기록 한 번이 더 일어나는 것뿐이다.
 */
internal class ViewportPagesReuse {
    private var last: List<PageViewport>? = null

    /**
     * [fresh] 가 직전에 돌려준 목록과 같으면 그 직전 인스턴스를, 다르면 [fresh] 를 돌려주고 기억한다.
     *
     * @param fresh 이번에 산출한 가시 페이지 목록.
     * @return 직전 목록(같을 때) 또는 [fresh].
     */
    fun reuseIfSame(fresh: List<PageViewport>): List<PageViewport> {
        val previous = last
        if (previous != null && previous == fresh) return previous
        last = fresh
        return fresh
    }
}
