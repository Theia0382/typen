package com.starpiece.docunote.presentation.compose.toolbar

import com.starpiece.docunote.domain.document.model.Orientation

/**
 * 페이지 방향 — Presentation Layer enum (DOCUNOTE-158 Stage 1, UDQ-9 = B 정합).
 *
 * # 책임 분리
 *
 * Domain Layer 의 [Orientation] (`Portrait` / `Landscape`) 은 EMU 좌표계 기반 페이지 size
 * 회전 정책을 표현합니다. Presentation Layer 의 [PageOrientation] 은 LayoutTab 의 UX 영역
 * — SegmentedButton selection state / SerialName 영역 (`PORTRAIT` / `LANDSCAPE` 대문자) 을
 * 보존하기 위한 별도 enum 입니다.
 *
 * Domain Model spec v0.2 §3.10 의 v1 [com.starpiece.docunote.domain.document.model.PageOrientation]
 * 폐기에 따라, v1 enum 사용처 (LayoutTab) 가 본 Presentation enum 으로 마이그레이션됩니다.
 *
 * # Domain Mapping
 *
 * - [PORTRAIT] ↔ [Orientation.Portrait]
 * - [LANDSCAPE] ↔ [Orientation.Landscape]
 *
 * 변환은 [toDomain] / [fromDomain] 으로 수행됩니다.
 *
 * @see Orientation Domain Layer enum (페이지 size 회전 정책 SSoT)
 */
enum class PageOrientation {
    PORTRAIT,
    LANDSCAPE;

    /** Presentation enum → Domain [Orientation] 변환. */
    fun toDomain(): Orientation = when (this) {
        PORTRAIT -> Orientation.Portrait
        LANDSCAPE -> Orientation.Landscape
    }

    companion object {
        /** Domain [Orientation] → Presentation enum 변환. */
        fun fromDomain(orientation: Orientation): PageOrientation = when (orientation) {
            Orientation.Portrait -> PORTRAIT
            Orientation.Landscape -> LANDSCAPE
        }
    }
}
