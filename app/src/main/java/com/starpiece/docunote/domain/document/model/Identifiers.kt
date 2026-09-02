package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * domain model 식별자 (5종 통합).
 *
 * Page-First Domain Model 의 5 종 식별자를 단일 파일에 통합 정의합니다.
 * 각 식별자는 [@JvmInline] [value class] 로 컴파일 타임 typing 강화 + 런타임 box 비용 0.
 *
 * 신규 식별자 발급은 각 companion object 의 `generate()` factory method 로 표준화됩니다
 * (UUID v4, [java.util.UUID.randomUUID]).
 *
 * 외부 입력 (`.dnote` / Import) 으로 들어오는 raw 값은 형식 검증 없이 primary constructor
 * 로 그대로 wrap 됩니다. 충돌 검출은 Document level invariant (I-D6 등) 에서 보장됩니다.
 *
 * 순서는 Domain Model spec §3.12 의 정의 순서를 따릅니다:
 * Document → Page → Element → Paragraph → Run.
 *
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.12</a>
 */

/**
 * 문서 (Document) 식별자.
 *
 * 유일 범위: 앱 전역 (라이브러리 항목 식별).
 */
@JvmInline
@Serializable
value class DocumentId(val raw: String) {
    companion object {
        /** UUID v4 기반 신규 [DocumentId] 발급. */
        fun generate(): DocumentId = DocumentId(UUID.randomUUID().toString())
    }
}

/**
 * 페이지 (Page) 식별자. PermanentPage / EphemeralPage 공통.
 *
 * 유일 범위: Document 안 (I-D6).
 */
@JvmInline
@Serializable
value class PageId(val raw: String) {
    companion object {
        /** UUID v4 기반 신규 [PageId] 발급. */
        fun generate(): PageId = PageId(UUID.randomUUID().toString())
    }
}

/**
 * Page overlay element (PageElement) 식별자.
 * StrokeElement / ShapeElement / ImageElement 공통.
 *
 * 유일 범위: Document 안 (I-D6).
 */
@JvmInline
@Serializable
value class ElementId(val raw: String) {
    companion object {
        /** UUID v4 기반 신규 [ElementId] 발급. */
        fun generate(): ElementId = ElementId(UUID.randomUUID().toString())
    }
}

/**
 * 단락 (Paragraph) 식별자.
 *
 * 유일 범위: Document 안 (I-D7). 좁은 범위 TextFlow 안 (I-TF3) 은 `TextFlow.init` 이 별도로 강제한다.
 */
@JvmInline
@Serializable
value class ParagraphId(val raw: String) {
    companion object {
        /** UUID v4 기반 신규 [ParagraphId] 발급. */
        fun generate(): ParagraphId = ParagraphId(UUID.randomUUID().toString())
    }
}

/**
 * Run 식별자.
 *
 * 유일 범위: Document 안 (I-D8). 좁은 범위 Paragraph 안 (I-PA2) 은 `Paragraph.init` 이 별도로 강제한다.
 */
@JvmInline
@Serializable
value class RunId(val raw: String) {
    companion object {
        /** UUID v4 기반 신규 [RunId] 발급. */
        fun generate(): RunId = RunId(UUID.randomUUID().toString())
    }
}
