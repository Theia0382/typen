package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * 화면 중앙이 가리키던 텍스트 지점 — 페이지 명령 뒤 화면 유지의 내용 기준 앵커.
 *
 * [paragraphId] · [charOffset] · [affinity] 가 가리키는 글자의 caret 사각형 왼쪽 위에서 화면
 * 중앙까지의 차이를 [offsetFromCaret](그 caret 이 그려지는 페이지의 page-local EMU)로 보관한다.
 * 문서가 다시 나뉘어(용지 · 여백 변경) 그 글자가 다른 페이지 · 다른 위치로 옮겨져도, 새 caret
 * 사각형에 같은 차이를 더한 지점을 화면 중앙에 두면 보던 글이 다시 화면 중앙에 온다.
 *
 * Android 비의존 값 타입이다 — 산출 · 해상은 화면 계층이 [LayoutEngine] 의 caret 질의로 한다.
 *
 * @property paragraphId 앵커 글자가 속한 문단.
 * @property charOffset 문단 안 글자 위치.
 * @property affinity [charOffset] 의 시각 축(줄 · 페이지 경계에서 어느 쪽 caret 인가).
 * @property offsetFromCaret caret 사각형 왼쪽 위 → 화면 중앙의 page-local EMU 차이.
 */
data class TextViewportAnchor(
    val paragraphId: ParagraphId,
    val charOffset: Int,
    val affinity: CursorAffinity,
    val offsetFromCaret: PointEMU
)

/**
 * 페이지 명령(삭제 · LAYOUT 적용) 뒤 화면 유지의 앵커 — 명령 직전 화면 중앙이 가리키던 자리.
 *
 * [text] 가 있고 명령 뒤 문서에서 다시 해상되면 내용 기준으로, 없거나 해상되지 않으면 [page]
 * (화면 중앙의 page-local 점, 페이지가 사라지면 평탄 순번 폴백)로 배치한다. 페이지 삭제는 화면
 * 자리를 "삭제한 슬롯" 으로 두므로 [text] 없이 [page] 만 싣는다.
 *
 * @property page 화면 중앙의 page-local 앵커(하이라이트 페이지 기준).
 * @property text 화면 중앙의 텍스트 앵커 — 여백 · 경계 등으로 잡히지 않으면 null.
 */
data class ViewportHoldAnchor(
    val page: ViewportAnchor,
    val text: TextViewportAnchor?
)
