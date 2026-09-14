package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * 페이지 설정 (PageSettings) — Page-First Domain Model.
 *
 * [Page] (PermanentPage / EphemeralPage) 의 페이지 레이아웃 속성을 정의합니다.
 * Domain Model spec §3.10 의 최소 시그니처를 따릅니다. 페이지 helper API
 * (`withPreset` / `withMarginPreset` / `withMargins` / `withCustomSize` 등) 는
 * 본 모델에 없으며 UI / Editor / Layout helper 가 담당한다 — 예외는 [withPageSize] 로,
 * `pageSize` 를 바꾸는 유일 관문이라 모델 자신이 소유한다.
 *
 * # 구조
 *
 * - 필드: `pageSize / margins` (2 종 sub-data class).
 * - EMU 타입: `Long` (spec §3.10) — 매우 큰 페이지 (Custom A0+ 포함) 표현 여유.
 * - preset 필드: 본 모델 시그니처에 없음. UI label 용
 *   [com.starpiece.docunote.domain.layout.model.PageSizePreset] /
 *   [com.starpiece.docunote.domain.layout.model.MarginPreset] 는 별도 위치에 존재한다.
 *
 * # 설계
 *
 * - PageSettings 는 단일 data class 다 (sealed 분기 없음).
 * - default 값 (A4 = 7,560,000 × 10,692,000 EMU / margin = 1,440,000 EMU 사방)
 *   은 본 클래스 / [PageSize] / [PageMargins] 의 companion object 에 컴파일 타임 const +
 *   인스턴스 default 로 명시한다.
 * - 본 PageSettings 는 두 preset enum 을 import 하지 않는다. 두 enum 의
 *   `widthEMU / heightEMU / topEMU / ...` 와 본 default 값은 *같은 수치* 를 가지지만
 *   **서로 독립** 이다 (본 모델 시그니처에 preset 필드 미포함). 두 위치 sync 보장은 단위 테스트 책임.
 * - 페이지 방향은 별도 필드가 아니라 [PageSize.isWide] 파생이다 — `pageSize` 자체가 실효
 *   치수(가로 페이지는 `widthEmu > heightEmu`)로 저장되므로, 모델은 Portrait 정준을
 *   가정하지 않고 임의 형상(정사각 포함)을 그대로 허용한다.
 *
 * # invariant
 *
 * - **I-P2** (`margins` 가 `pageSize` 안 fit): primary constructor 의 `init` 블록에서
 *   검증, 위반 시 [DomainInvariantViolation] (`invariantId = "I-P2"`) throw.
 *   - 조건: `margins.top + margins.bottom < pageSize.heightEmu &&
 *           margins.left + margins.right < pageSize.widthEmu`
 *   - 등호 (`<=`) 가 아닌 strict less (`<`) 인 이유: 콘텐츠 영역이 0 인 페이지는 무의미.
 *   - `pageSize` 를 바꾸는 모든 경로는 [withPageSize] 를 경유한다 — `margins` 를 새 치수
 *     대비 clamp 해 (치수, 여백) 을 단일 생성하므로, 어느 경로에서도 I-P2 위반 인스턴스가
 *     만들어지지 않는다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] 으로 수행됩니다.
 * wire 형상은 [PageSettingsSerializer] 가 소유하며, 구세대(wire 2.6 이하) `orientation` 키를
 * 만나면 값이 `"Landscape"` 이고 아직 `pageSize` 가 wide 가 아닐 때만 전치 + margins clamp 로
 * 정규화한다(§[fromWire]).
 *
 * @property pageSize 페이지 크기 (EMU 단위, 기본값 [PageSize.A4]) — 실효 치수.
 * @property margins 페이지 여백 (EMU 단위, 기본값 [PageMargins.DEFAULT_40MM])
 *
 * @see PageSize
 * @see PageMargins
 * @see withPageSize
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.10</a>
 */
@Serializable(with = PageSettingsSerializer::class)
data class PageSettings(
    val pageSize: PageSize = PageSize.A4,
    val margins: PageMargins = PageMargins.DEFAULT_40MM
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

    /**
     * `pageSize` 를 바꾸는 유일 관문 — `margins` 를 새 치수 대비 [PageMargins.clampedTo] 로
     * clamp 해 (치수, 여백) 을 단일 생성한다.
     *
     * 토글(방향 전치) · 프리셋 적용 · 마이그레이션([fromWire]) 이 전부 본 함수를 경유하므로,
     * 어느 경로에서도 I-P2 위반 상태의 [PageSettings] 가 만들어지지 않는다.
     */
    fun withPageSize(newPageSize: PageSize): PageSettings =
        PageSettings(pageSize = newPageSize, margins = margins.clampedTo(newPageSize))

    companion object {
        /**
         * 기본 PageSettings — A4 + 40mm margin.
         *
         * - pageSize = A4 (7,560,000 × 10,692,000 EMU)
         * - margins = 40mm 사방 (1,440,000 EMU)
         */
        val DEFAULT: PageSettings = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins.DEFAULT_40MM
        )

        /** 구세대 wire 의 `orientation` 값 리터럴 — 이 값일 때만 전치 정규화 대상이다. */
        private const val LEGACY_WIRE_LANDSCAPE = "Landscape"

        /**
         * 구세대(wire 2.6 이하) `pageSize`/`margins`/`orientation` 3필드를 실효 치수 모델로
         * 정규화한다 — [PageSettingsSerializer.deserialize] 의 유일 호출부.
         *
         * [legacyOrientation] 이 `"Landscape"` 이고 [pageSize] 가 아직 wide 가 아닐 때만
         * [PageSize.transposed] 로 얻은 목표 치수와 [PageMargins.clampedTo] 로 그 치수에
         * clamp 한 margins 를 묶어 단일 생성한다(전치 전 인스턴스를 거치지 않는다 — 구세대
         * 세로 치수 기준 margins 는 I-P2 를 만족하지 못할 수 있어 경유 시 하드 실패한다).
         * 그 밖의 값(`"Portrait"`·미지 문자열·이미 wide)은 항등 — 매 로드 재정규화(clean
         * 마킹)에서도 이중 전치가 일어나지 않는다(멱등).
         */
        internal fun fromWire(
            pageSize: PageSize,
            margins: PageMargins,
            legacyOrientation: String?
        ): PageSettings {
            val target = if (legacyOrientation == LEGACY_WIRE_LANDSCAPE && !pageSize.isWide) {
                pageSize.transposed()
            } else {
                pageSize
            }
            return if (target == pageSize) {
                PageSettings(pageSize = pageSize, margins = margins)
            } else {
                PageSettings(pageSize = target, margins = margins.clampedTo(target))
            }
        }
    }
}

/**
 * 페이지 크기 (EMU 단위) — 실효 치수.
 *
 * Domain Model spec §3.10 의 sub-data class. EMU 는 ISO/IEC 29500 표준
 * (1 inch = 914,400 EMU, 1 mm = 36,000 EMU) 이며, 본 클래스는 [Long] 으로 표현하여
 * 매우 큰 페이지 (Custom A0+ 등) 표현 여유를 확보합니다.
 *
 * [widthEmu]/[heightEmu] 는 방향이 반영된 실효 치수다 — 별도 방향 필드가 없으며, 가로
 * 페이지는 `widthEmu > heightEmu` 로 저장된다. 방향의 유일 파생 술어는 [isWide] 다.
 *
 * [com.starpiece.docunote.domain.layout.model.PageSizePreset] enum 은 보존되며,
 * UI label / preset 자동 감지 (`fromDimensions`) 에서 사용됩니다. 본 클래스
 * 의 [A4] / [A5] companion 상수는 PageSizePreset 의 동명 enum entry 와 *같은 EMU 수치* 를
 * 갖지만 **서로 독립적인 SSoT 위치** 입니다. 두 위치 sync 보장은 단위 테스트 책임.
 *
 * @property widthEmu 실효 너비 (EMU, > 0)
 * @property heightEmu 실효 높이 (EMU, > 0)
 *
 * @see com.starpiece.docunote.domain.layout.model.PageSizePreset
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.10</a>
 */
@Serializable
data class PageSize(
    val widthEmu: Long,
    val heightEmu: Long
) {
    /**
     * 실효 방향의 유일 파생 술어 — `widthEmu > heightEmu` 면 가로(wide).
     *
     * 정사각(`widthEmu == heightEmu`) 은 wide 가 아니다(세로 취급).
     */
    val isWide: Boolean get() = widthEmu > heightEmu

    /** 폭·높이를 교환한 새 [PageSize] — 정사각에서는 항등. */
    fun transposed(): PageSize = PageSize(widthEmu = heightEmu, heightEmu = widthEmu)

    /**
     * 페이지 전체 extent 를 page-local [RectEMU] 로 반환한다 — `(0, 0, widthEmu, heightEmu)`.
     *
     * 실효 치수 그대로다 — 별도 방향 개념이 없다. 배경 · element clip · PDF 페이지 박스가
     * 같은 extent 를 소비한다.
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
 * Domain Model spec §3.10 의 sub-data class. 4 면 여백을 EMU [Long] 으로 표현합니다.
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
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.10</a>
 */
@Serializable
data class PageMargins(
    val left: Long,
    val top: Long,
    val right: Long,
    val bottom: Long
) {

    /**
     * 4면 일괄 clamp — [pageSize] 대비 본문(콘텐츠 영역)이 [minContentEmu] 이상 남도록
     * 축별로 절사한다.
     *
     * 기본값([I_P2_MIN_CONTENT_EMU], `1`)은 I-P2(strict less)가 요구하는 최소치이며, 이
     * 기본값에서는 아래 산식이 "합이 치수 이상이면 `(치수-1)/2`" 산식과 정수 동치다 —
     * [PageSettings.fromWire](로드)·[PageSettings.withPageSize](전치·프리셋 적용) 두
     * 경로는 이 기본값만 쓴다. 본문을 더 크게 요구하는 제품 정책값은 UI 발행 경계
     * (Presentation)의 것이며 이 함수는 그 값을 모른다 — 파라미터로만 받는다.
     *
     * 축별로 합이 `pageSize` 치수에서 [minContentEmu] 를 뺀 값을 넘을 때만 그 축 양면을
     * `(치수 - minContentEmu) / 2` 로 cap 한다(음수면 0 으로 수렴 — 총함수 유지). 비위반
     * 축은 항등(min-intervention) — 위반이 없는 조합에 대해 기존 유효 값을 절사하지 않는다.
     * cap 후 합은 `2 * floor((치수 - minContentEmu) / 2) <= 치수 - minContentEmu` 이므로
     * 본문이 [minContentEmu] 이상 남는다는 것이 산식만으로 증명된다. 이미 clamp 된 값에
     * 대해서는 항등이므로, 상류에 다른 방어가 있어도 무해하다.
     *
     * clamp 기준은 인자로 받은 실효 치수다 — [PageSettings.withPageSize] · 프리셋 적용 ·
     * [PageSettings.fromWire] 마이그레이션이 전부 본 함수를 경유한다.
     *
     * @param minContentEmu 본문 하한(EMU). [I_P2_MIN_CONTENT_EMU] 미만이면
     *   [IllegalArgumentException] — I-P2 자체가 깨지는 값은 받지 않는다.
     */
    fun clampedTo(pageSize: PageSize, minContentEmu: Long = I_P2_MIN_CONTENT_EMU): PageMargins {
        require(minContentEmu >= I_P2_MIN_CONTENT_EMU) {
            "minContentEmu must be at least $I_P2_MIN_CONTENT_EMU (I-P2 strict less)"
        }
        val (clampedLeft, clampedRight) = if (left + right > pageSize.widthEmu - minContentEmu) {
            val cap = ((pageSize.widthEmu - minContentEmu) / 2).coerceAtLeast(0L)
            cap to cap
        } else {
            left to right
        }
        val (clampedTop, clampedBottom) = if (top + bottom > pageSize.heightEmu - minContentEmu) {
            val cap = ((pageSize.heightEmu - minContentEmu) / 2).coerceAtLeast(0L)
            cap to cap
        } else {
            top to bottom
        }
        return PageMargins(left = clampedLeft, top = clampedTop, right = clampedRight, bottom = clampedBottom)
    }

    companion object {
        /**
         * I-P2(strict less)가 요구하는 최소 본문 여유 — [clampedTo] 의 minContentEmu 기본값.
         * 로드([PageSettings.fromWire])·전치([PageSettings.withPageSize]) 두 경로가 이
         * 기본값만 쓴다 — 제품 정책값(본문 20mm 보장 등)은 Presentation UI 발행 경계가 이
         * 파라미터로 주입한다.
         */
        const val I_P2_MIN_CONTENT_EMU: Long = 1L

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
 * [PageSettings] wire 형상 — 구세대(wire 2.6 이하) `orientation` 키를 읽기 전용으로 보유한다.
 *
 * 이 클래스가 wire 스키마의 유일 정의다 — [PageSettings] 데이터 클래스는 도메인 형상이고
 * wire 필드 목록은 이 서로게이트 한 곳에만 있다. [orientation] 은 writer 가 기록하지 않는다
 * (`@EncodeDefault(NEVER)`) — 2.7 wire 에는 이 키가 없다.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
private class PageSettingsWire(
    val pageSize: PageSize,
    val margins: PageMargins,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val orientation: String? = null
)

/**
 * [PageSettings] 의 커스텀 [KSerializer] — 구세대 wire 의 `orientation` 키를 흡수해 실효
 * 치수 모델로 정규화하는 유일 지점이다.
 *
 * `ignoreUnknownKeys = true` 는 decode 시점에 미지 키를 버리므로, decode 후 traversal 로는
 * 구세대 `orientation` 값을 읽을 수 없다 — 타입 단위 serializer 만이 그 값을 볼 수 있다.
 * [Page.pageSettings] 를 갖는 모든 컨테이너(PermanentPage / EphemeralPage)가 같은
 * decoder 경로를 지나므로, 페이지 단위가 아니라 타입 단위로 마이그레이션이 적용된다
 * (I-EP2 자동 보존).
 *
 * @see PageSettings.fromWire
 */
internal object PageSettingsSerializer : KSerializer<PageSettings> {
    override val descriptor: SerialDescriptor = PageSettingsWire.serializer().descriptor

    override fun serialize(encoder: Encoder, value: PageSettings) {
        encoder.encodeSerializableValue(
            PageSettingsWire.serializer(),
            PageSettingsWire(pageSize = value.pageSize, margins = value.margins)
        )
    }

    override fun deserialize(decoder: Decoder): PageSettings {
        val wire = decoder.decodeSerializableValue(PageSettingsWire.serializer())
        return PageSettings.fromWire(
            pageSize = wire.pageSize,
            margins = wire.margins,
            legacyOrientation = wire.orientation
        )
    }
}
