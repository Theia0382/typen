package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 페이지 설정 (PageSettings) — Page-First Domain Model.
 *
 * [Page] (PermanentPage / EphemeralPage) 의 페이지 레이아웃 속성을 정의합니다.
 * Domain Model spec v0.2 §3.10 의 최소 시그니처를 따릅니다. 페이지 helper API
 * (`withPreset` / `withOrientation` / `withMarginPreset` / `withMargins` / `withCustomSize`
 * 등) 는 본 모델에 없으며 UI / Editor / Layout helper 가 담당합니다.
 *
 * # 구조
 *
 * - 필드: `pageSize / margins / orientation` (3 종 sub-data class 통합).
 * - EMU 타입: `Long` (spec v0.2 §3.10) — 매우 큰 페이지 (Custom A0+ 포함) 표현 여유.
 * - preset 필드: 본 모델 시그니처에 없음. UI label 용
 *   [com.starpiece.docunote.domain.layout.model.PageSizePreset] /
 *   [com.starpiece.docunote.domain.layout.model.MarginPreset] 는 별도 위치에 존재한다.
 *
 * # 설계
 *
 * - PageSettings 는 단일 data class 다 (sealed 분기 없음).
 * - default 값 (A4 = 7,560,000 × 10,692,000 EMU / margin = 1,440,000 EMU 사방 / Portrait)
 *   은 본 클래스 / [PageSize] / [PageMargins] 의 companion object 에 컴파일 타임 const +
 *   인스턴스 default 로 명시한다.
 * - 본 PageSettings 는 두 preset enum 을 import 하지 않는다. 두 enum 의
 *   `widthEMU / heightEMU / topEMU / ...` 와 본 default 값은 *같은 수치* 를 가지지만
 *   **서로 독립** 이다 (본 모델 시그니처에 preset 필드 미포함). 두 위치 sync 보장은 단위 테스트 책임.
 *
 * # invariant
 *
 * - **I-P2** (`margins` 가 `pageSize` 안 fit): primary constructor 의 `init` 블록에서
 *   검증, 위반 시 [DomainInvariantViolation] (`invariantId = "I-P2"`) throw.
 *   - 조건: `margins.top + margins.bottom < pageSize.heightEmu &&
 *           margins.left + margins.right < pageSize.widthEmu`
 *   - 등호 (`<=`) 가 아닌 strict less (`<`) 인 이유: 콘텐츠 영역이 0 인 페이지는 무의미.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] 으로 수행됩니다.
 *
 * @property pageSize 페이지 크기 (EMU 단위, 기본값 [PageSize.A4])
 * @property margins 페이지 여백 (EMU 단위, 기본값 [PageMargins.DEFAULT_40MM])
 * @property orientation 페이지 방향 (기본값 [Orientation.Portrait])
 *
 * @see PageSize
 * @see PageMargins
 * @see Orientation
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.10 / §5.10</a>
 */
@Serializable
data class PageSettings(
    val pageSize: PageSize = PageSize.A4,
    val margins: PageMargins = PageMargins.DEFAULT_40MM,
    val orientation: Orientation = Orientation.Portrait
) {

    init {
        // I-P2: margins 가 pageSize 안 fit (strict less)
        val verticalSum = margins.top + margins.bottom
        val horizontalSum = margins.left + margins.right
        if (verticalSum >= pageSize.heightEmu || horizontalSum >= pageSize.widthEmu) {
            throw DomainInvariantViolation(
                message = "PageSettings margins must fit within pageSize " +
                        "(pageSize=${pageSize.widthEmu}x${pageSize.heightEmu}, " +
                        "margins.top+bottom=$verticalSum, margins.left+right=$horizontalSum)",
                invariantId = "I-P2"
            )
        }
    }

    companion object {
        /**
         * 기본 PageSettings — A4 + 40mm margin + Portrait.
         *
         * - pageSize = A4 (7,560,000 × 10,692,000 EMU)
         * - margins = 40mm 사방 (1,440,000 EMU)
         * - orientation = Portrait
         */
        val DEFAULT: PageSettings = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins.DEFAULT_40MM,
            orientation = Orientation.Portrait
        )
    }
}

/**
 * 페이지 크기 (EMU 단위).
 *
 * Domain Model spec v0.2 §3.10 의 sub-data class. EMU 는 ISO/IEC 29500 표준
 * (1 inch = 914,400 EMU, 1 mm = 36,000 EMU) 이며, 본 현재는 [Long] 으로 표현하여
 * 매우 큰 페이지 (Custom A0+ 등) 표현 여유를 확보합니다.
 *
 * [com.starpiece.docunote.domain.layout.model.PageSizePreset] enum 은 보존되며,
 * UI label / preset 자동 감지 (`fromDimensions`) 에서 사용됩니다. 본 클래스
 * 의 [A4] / [A5] companion 상수는 PageSizePreset 의 동명 enum entry 와 *같은 EMU 수치* 를
 * 갖지만 **서로 독립적인 SSoT 위치** 입니다. 두 위치 sync 보장은 단위 테스트 책임.
 *
 * @property widthEmu Portrait 기준 너비 (EMU, > 0)
 * @property heightEmu Portrait 기준 높이 (EMU, > 0)
 *
 * @see com.starpiece.docunote.domain.layout.model.PageSizePreset
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.10</a>
 */
@Serializable
data class PageSize(
    val widthEmu: Long,
    val heightEmu: Long
) {
    /**
     * 페이지 전체 extent 를 page-local [RectEMU] 로 반환한다 — `(0, 0, widthEmu, heightEmu)`.
     *
     * Portrait-기준 원본(non-swap) 이다. [PageSize] 는 orientation 을 알지 못하므로 방향
     * 반영 extent 는 본 메서드의 관할이 아니다 — orientation-aware extent 는
     * [com.starpiece.docunote.domain.layout.PageSurfaceGeometry] 가 소유한다.
     */
    fun toRectEMU(): RectEMU = RectEMU(left = 0L, top = 0L, right = widthEmu, bottom = heightEmu)

    companion object {
        /**
         * A4 (210 × 297 mm) — ISO 216 국제 표준, 기본값.
         *
         * - 산출: 210 mm × 36,000 EMU/mm = 7,560,000 EMU /
         *         297 mm × 36,000 EMU/mm = 10,692,000 EMU
         * - SSoT 미러: [com.starpiece.docunote.domain.layout.model.PageSizePreset.A4]
         *   (Int → Long widening, 동일 수치)
         */
        val A4: PageSize = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L)

        /**
         * A5 (148 × 210 mm) — ISO 216, A4 의 절반.
         *
         * - 산출: 148 mm × 36,000 EMU/mm = 5,328,000 EMU /
         *         210 mm × 36,000 EMU/mm = 7,560,000 EMU
         * - SSoT 미러: [com.starpiece.docunote.domain.layout.model.PageSizePreset.A5]
         */
        val A5: PageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L)
    }
}

/**
 * 페이지 여백 (EMU 단위).
 *
 * Domain Model spec v0.2 §3.10 의 sub-data class. 4 면 여백을 EMU [Long] 으로 표현합니다.
 *
 * [com.starpiece.docunote.domain.layout.model.MarginPreset] enum 은 보존되며,
 * UI label / preset 자동 감지 (`fromMargins`) 에서 사용됩니다. 본 클래스
 * 의 [DEFAULT_40MM] companion 상수는 MarginPreset.NORMAL 의 EMU 값과 *동일 수치* 를
 * 갖지만 **서로 독립적인 SSoT 위치** 입니다. 두 위치 sync 보장은 단위 테스트 책임.
 *
 * **4면 필드 순서 SSoT**: `left, top, right, bottom` 으로 통일됩니다. 이는 Android Framework
 * (`Rect` / `RectF`) 와 본 모듈의 [com.starpiece.docunote.domain.layout.model.RectEMU] /
 * [com.starpiece.docunote.domain.layout.model.RectPx] 의 필드 순서와 일관됩니다.
 * 모든 호출 site 는 named argument 사용을 강제합니다.
 *
 * @property left 좌측 여백 (EMU, >= 0)
 * @property top 상단 여백 (EMU, >= 0)
 * @property right 우측 여백 (EMU, >= 0)
 * @property bottom 하단 여백 (EMU, >= 0)
 *
 * @see com.starpiece.docunote.domain.layout.model.MarginPreset
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.10</a>
 */
@Serializable
data class PageMargins(
    val left: Long,
    val top: Long,
    val right: Long,
    val bottom: Long
) {
    companion object {
        /**
         * 기본 여백 — 40mm 사방 (1,440,000 EMU).
         *
         * - SSoT 미러: [com.starpiece.docunote.domain.layout.model.MarginPreset.NORMAL]
         *   (Int → Long widening, 동일 수치)
         */
        val DEFAULT_40MM: PageMargins = PageMargins(
            left = 1_440_000L,
            top = 1_440_000L,
            right = 1_440_000L,
            bottom = 1_440_000L
        )
    }
}

/**
 * 페이지 방향.
 *
 * Domain Model spec v0.2 §3.10 의 enum.
 *
 * 본 [Orientation] 은
 * spec v0.2 §3.10 명명 (`Portrait` / `Landscape`) 을 따르며, SerialName 도 동일합니다.
 */
@Serializable
enum class Orientation {
    /** 세로 방향 (Portrait) — 기본값. */
    @SerialName("Portrait")
    Portrait,

    /** 가로 방향 (Landscape). */
    @SerialName("Landscape")
    Landscape
}
