package com.starpiece.docunote.domain.layout.fixtures

import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize

/**
 * 여백 없는 큰 페이지 fixture — 문단이 모두 한 PermanentPage 의 fit 영역에 들어가 cascading
 * reflow 가 자식 EphemeralPage 를 만들지 않게 하는 입력.
 */
internal object LargePageFixtures {

    /**
     * 큰 PageSettings — single line 모든 paragraph fit. cascading reflow 가 자식 EphemeralPage
     * 자동 생성하지 않도록.
     *
     * `MockSingleLineBreaker` 의 lineHeight = 50,000 EMU. 본 settings 의 height =
     * 1,000,000 EMU 로 문단 20 개까지 단일 PermanentPage fit 영역 안.
     */
    fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 1_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )
}
