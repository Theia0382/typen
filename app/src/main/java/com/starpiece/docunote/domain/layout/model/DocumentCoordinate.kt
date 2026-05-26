package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * 문서 EMU 좌표 + 소속 위치 — `PositionCalculator.screenToDocumentEMU` 의 반환 타입.
 *
 * 화면 픽셀 좌표를 문서 EMU 좌표 + 소속 paragraph 식별자로 변환한 결과를 담습니다. 손글씨 /
 * 도형 입력 시 터치 좌표를 문서 좌표로 매핑할 때 사용됩니다. 본 타입은 v1 (DOCUNOTE 초기) 의
 * 동명 타입을 DOCUNOTE-153 Stage 5 에서 Page-First Domain Model (v2) 식별자 기반으로 재정의한
 * 것입니다 (Investigation D5 / Planning §3.5.1 정합).
 *
 * # v1 → v2 변경
 *
 * | 항목 | v1 | v2 (본 정의) |
 * |------|----|----|
 * | section 보유 | `section: Section` 인스턴스 노출 | **폐기** (v2 Section 모델 폐기, [PageId] 가 대체) |
 * | paragraph 보유 | `paragraph: Paragraph` 인스턴스 노출 | [ParagraphId]? (nullable — 좌표가 paragraph 어디에도 hit 안 함 case) |
 * | EMU 좌표 | `x_EMU: Int` / `y_EMU: Int` | [emuX] / [emuY] (Long — DOCUNOTE-163 Phase 1 Stage 4 격상) |
 *
 * # EMU 좌표계 의미
 *
 * [emuX] / [emuY] 는 Document 전체 좌표계의 EMU 단위 좌표입니다 (0 = Document 좌상단). 본 좌표는
 * 손글씨 / 도형 입력 시 [com.starpiece.docunote.domain.handwriting.model.Stroke] 의
 * `points` 의 EMU 좌표 등에 직접 사용됩니다. Page-local 좌표가 아닙니다.
 *
 * # DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A)
 *
 * emuX/emuY 타입 Int → Long 격상. PointEMU/RectEMU/CoordinateSystem/CoordinateValidator/PositionCalculator Long 정합
 * cascade — Domain 좌표 SSoT 단일화. v1 의 Int 호환은 v2 entity 전환과 동시에 폐기.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Page-First v2 entity ([PageId] / [ParagraphId]) 만 의존.
 *
 * @property pageId 좌표가 속한 Page 의 식별자 (nullable — Document 가 비어있는 경우)
 * @property paragraphId 좌표가 속한 paragraph 의 식별자 (nullable — Page 안 paragraph 어디에도 hit 안 함)
 * @property emuX Document 전체 좌표계 EMU X 좌표 (Long, 0-based)
 * @property emuY Document 전체 좌표계 EMU Y 좌표 (Long, 0-based)
 *
 * @see com.starpiece.docunote.domain.layout.PositionCalculator.screenToDocumentEMU
 */
data class DocumentCoordinate(
    val pageId: PageId?,
    val paragraphId: ParagraphId?,
    val emuX: Long,
    val emuY: Long
)
