package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.LayoutBasis
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult

/**
 * 좌표 해석에 쓴 문서의 갈래 — 디버그 관측용.
 *
 * - [NONE] 기준 없음 — 지금 문서로 해석
 * - [SAME] 기준이 지금 문서와 같은 참조 — 지금 문서로 해석
 * - [DISTINCT] 기준 문서로 해석 — 결과 문단의 글자가 지금 문서와 같다
 * - [FALLBACK] 기준 문서의 결과 문단이 지금 문서에 없거나 글자가 달라 지금 문서로 다시 해석
 */
internal enum class TextHitBasisKind { NONE, SAME, DISTINCT, FALLBACK }

/**
 * 좌표 해석 결과 — 해석에 쓴 문서와 그 문서의 hit.
 *
 * @property document 해석에 쓴 문서(글자 box · 경계 판정도 이 문서로 한다)
 * @property hit 그 문서의 hit 결과 — 문단 · offset 은 지금 문서에서도 같은 글자를 가리킨다
 * @property kind 해석 문서의 갈래
 */
internal data class TextHitResolution(
    val document: Document,
    val hit: TextHitResult?,
    val kind: TextHitBasisKind
)

/**
 * page-local 좌표가 가리키는 글자를 해석한다 — 좌표 기반 명령(커서 이동 · 지점 선택)의 해석 규칙 단일 정의.
 *
 * 1. [basis] 가 없거나 [current] 와 같은 참조면 [current] 로 해석한다.
 * 2. 아니면 [basis] 문서로 hit 한다. hit 가 없으면(여백 · 게이트 밖) 기준 문서의 판정 그대로 미해상이다.
 * 3. 결과 문단이 [current] 에 있고 그 글자가 기준 문서와 같으면 기준 해석을 쓴다 — 칸 확정은 문단 서식 · 페이지
 *    설정만 바꾸므로 그 경로는 늘 여기다.
 * 4. 아니면(문단이 없거나 글자가 다름 — 같은 프레임에 엔진 문서가 앞선 경우) [current] 로 다시 해석한다.
 *
 * @param query 레이아웃 질의(hit test)
 * @param current 지금 엔진 문서
 * @param basis 화면에 그려져 있던 문서 — `null` 이면 지금 문서
 * @param pageId 좌표의 페이지
 * @param pointPageLocal page-local EMU 좌표
 * @return 해석 문서 · hit · 갈래
 */
internal fun resolveTextHit(
    query: TextGeometryQuery,
    current: Document,
    basis: LayoutBasis?,
    pageId: PageId,
    pointPageLocal: PointEMU
): TextHitResolution {
    val basisDocument = basis?.document
    if (basisDocument == null || basisDocument === current) {
        val kind = if (basisDocument == null) TextHitBasisKind.NONE else TextHitBasisKind.SAME
        return TextHitResolution(current, query.hitTestText(current, pageId, pointPageLocal), kind)
    }
    val basisHit = query.hitTestText(basisDocument, pageId, pointPageLocal)
        ?: return TextHitResolution(basisDocument, null, TextHitBasisKind.DISTINCT)
    val basisText = basisDocument.findParagraph(basisHit.paragraphId)?.plainText()
    val currentText = current.findParagraph(basisHit.paragraphId)?.plainText()
    if (basisText != null && basisText == currentText) {
        return TextHitResolution(basisDocument, basisHit, TextHitBasisKind.DISTINCT)
    }
    return TextHitResolution(current, query.hitTestText(current, pageId, pointPageLocal), TextHitBasisKind.FALLBACK)
}
