package com.starpiece.typen.core.document.version

import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * .typen 형식 버전 (Semver Major.Minor).
 *
 * Patch 버전은 사용하지 않습니다. 버전 비교 정책:
 * - **Major**: breaking change. 다른 Major 버전은 호환되지 않습니다.
 * - **Minor**: backward-compatible 추가/변경. 같은 Major 내에서는 forward 호환됩니다
 *   (`ignoreUnknownKeys=true` 와 결합하여 reader가 newer minor도 로드 가능).
 *
 * 호환성 정책 (Loose): 앱은 파일의 Major 로 reader 를 고른다 — 2 는 2.x reader(전체 읽기), 3 · 4 는 3.x 판 reader(지연 읽기 — 컨테이너 구조가 같다), 그 밖은 거부.
 * 같은 Major 안에서는 Minor 차이와 무관하게 읽는다(판정의 자리는 `.typen` 직렬화기의 판 분기).
 *
 * 순서 비교 (Comparable):
 * - Major 우선, Minor 보조
 * - 예: (2, 0) > (1, 99), (1, 5) > (1, 3)
 *
 * # Layer
 *
 * 본 클래스는 Domain Layer 에 위치합니다. .typen 형식 버전은 .typen 파일 포맷의
 * 비즈니스 규칙 (호환성 정책 / 순서 비교 / 파싱) 을 표현하는 도메인 모델이며,
 * Android Framework / Data Layer 의존이 없습니다 (`kotlinx.serialization` 만 의존).
 *
 * 직렬화는 [Serializer] 가 String "Major.Minor" 형식으로 처리합니다.
 *
 * @property major Major 버전 (>= 0)
 * @property minor Minor 버전 (>= 0)
 * @throws IllegalArgumentException major 또는 minor가 음수일 때
 */
@Serializable(with = TypenFormatVersion.Serializer::class)
data class TypenFormatVersion(
    val major: Int,
    val minor: Int
) : Comparable<TypenFormatVersion> {

    init {
        require(major >= 0) { "major must be non-negative: $major" }
        require(minor >= 0) { "minor must be non-negative: $minor" }
    }

    /**
     * 순서 비교 (Major 우선, Minor 보조).
     *
     * Comparable 구현으로 `<`, `>`, `<=`, `>=` 연산자가 자동 지원됩니다.
     *
     * @return `this < other` → 음수, `this == other` → 0, `this > other` → 양수
     */
    override fun compareTo(other: TypenFormatVersion): Int {
        val majorCompare = this.major.compareTo(other.major)
        return if (majorCompare != 0) majorCompare else this.minor.compareTo(other.minor)
    }

    /**
     * "Major.Minor" 형식으로 직렬화.
     *
     * 예: TypenFormatVersion(1, 0).toString() → "1.0"
     */
    override fun toString(): String = "$major.$minor"

    companion object {

        /**
         * 현재 .typen 형식 버전.
         *
         * 형식 변경 시 본 상수만 업데이트합니다 (SSoT).
         *
         * # 버전별 형식 및 호환성
         * - **v1.0**: 최초 형식 정의
         * - **v1.1**: manifest.displayName 필드 추가.
         *   Loose 호환성 (Major 일치) 정책으로 1.0 파일도 정상 로드되며,
         *   1.1 파일도 1.0 reader 가 `ignoreUnknownKeys=true` 로 안전하게 로드 가능.
         * - **v2.0**: Page-First Domain Model.
         *   Document 의 자식 컬렉션이 legacy `Section` (Section → Paragraph → Run) 4 단 트리에서
         *   현재 `Page` sealed (PermanentPage / EphemeralPage) + 자기 흐름 owner [PermanentPage]
         *   에 종속된 `TextFlow` (TextFlow → Paragraph → Run) 로 재구성됩니다.
         *   `ImageElement` / `ShapeElement` / `StrokeElement` 가 `ParagraphElement` 자식에서
         *   `PageElement` (Page-local overlay) 자식으로 격상되었습니다. 양방향 부모 참조
         *   (`@Transient parentXxx`) 가 전부 폐기되어 reflection 기반 부모 참조 복원기가
         *   더 이상 필요하지 않습니다. legacy ↔ Major 차이로 호환되지 않습니다 (Loose
         *   정책 — Major 일치 검증).
         * - **v2.1**: `DocumentMetadata` (`displayName` / `createdAt` /
         *   `modifiedAt`, ISO-8601 UTC `Instant` 직렬화) 도입 + `manifest.displayName` SSoT
         *   동기화 (`Document.metadata.displayName` ↔ `manifest.displayName`).
         *   `Identifiers` 5 종 (`DocumentId` / `PageId` / `ElementId` / `ParagraphId` / `RunId`)
         *   `value class` inline 직렬화 — JSON wire format 은 raw String 으로 legacy 와 동일.
         *   sealed `Page` (`@SerialName("permanent" / "ephemeral")`) / sealed `PageElement`
         *   (`@SerialName("stroke" / "shape" / "image")`) polymorphic discriminator 명시화.
         *   2.0 ↔ 2.1 은 같은 Major 이므로 Loose 호환 (forward / backward).
         * - **v2.3**: `FlowRange` char-level 4 필드 wire format 도입 —
         *   `(startParaIndex, startCharInPara, endParaIndex, endCharInPara)` 사전적 비교
         *   기준의 char range 표현. `startCharInPara` / `endCharInPara` 가 신규 필드이며
         *   기본값 `0` 으로 v2.x reader 의 `ignoreUnknownKeys = true` 정책에 의해 forward
         *   compat 자연 흡수. 2.0 / 2.1 / 2.3 은 같은 Major 이므로 Loose 호환.
         *   - 2.2 는 spec lineage 의 중간 단계로 spec 만 존재했고 코드 `CURRENT` 는
         *     2.1 → 2.3 직접 bump 입니다. 2.2 는 spec 차원 history 보존용입니다.
         * - **v2.4**: `RectEMU.left/top/right/bottom` 및
         *   `PointEMU.x/y` wire format 좌표 타입 **Int → Long** 격상 (spec 차원).
         *   `ParagraphFormat.leftIndent/rightIndent/firstLineIndent` 좌표 타입 spec 표기
         *   명시 (코드는 이미 Long, spec 표기 정합 minor bump). kotlinx-serialization 의
         *   JSON number Int ↔ Long 자연 호환에 의해 v2.3 reader 도 v2.4 .typen 의 Long
         *   좌표를 정상 디코딩. v2.4 reader 는 v2.3 .typen 의 Int 좌표를 자연 widening.
         *   2.0 / 2.1 / 2.3 / 2.4 는 같은 Major 이므로 Loose 호환 (forward / backward).
         * - **v2.5**: `StrokePoint.x/y` 및 `StrokePoint.timestamp` wire format 좌표/시간
         *   타입 **Int → Long** 격상. `StrokeElement.baseWidth` Float 직렬화 정합 명시.
         *   kotlinx-serialization JSON number Int ↔ Long 자연 호환으로 v2.4 reader 도
         *   v2.5 .typen 의 Long 좌표를 정상 디코딩. v2.5 reader 는 v2.4 .typen 의 Int
         *   좌표를 자연 widening. 2.0 / 2.1 / 2.3 / 2.4 / 2.5 는 같은 Major 이므로
         *   Loose 호환 (forward / backward).
         * - **v2.6**: `ImageElement` 에 `style: ImageStyle` 필드 추가 —
         *   `border: LineStyle?` (영구 테두리 선 스타일, null = 테두리 없음) +
         *   `crop: ImageCrop?` (소스 이미지 crop 영역, 정규화 분율, null = crop 없음).
         *   필드 기본값 `ImageStyle.DEFAULT` 보유로 v2.5 이하 파일 (style 키 부재) 도
         *   정상 로드되며 (backward), v2.5 reader 는 `ignoreUnknownKeys=true` 로
         *   미지 키 style 을 안전하게 흡수 (forward). 2.0 / 2.1 / 2.3 / 2.4 / 2.5 / 2.6
         *   은 같은 Major 이므로 Loose 호환 (forward / backward).
         * - **v2.7**: `PageSettings.orientation` 필드·`Orientation` enum 제거 —
         *   `pageSize` 가 실효 치수(wide 페이지는 width > height 로 저장). reader 는 구
         *   `orientation` 키를 읽어 `"Landscape"` 이고 아직 wide 가 아닌 pageSize 를
         *   transposed + margins clamp 로 정규화(매 로드, 멱등). v2.6 이하 reader 는
         *   키 부재를 기본값으로 읽어 같은 실효 치수를 그대로 그린다(forward).
         *   2.0 / 2.1 / 2.3 / 2.4 / 2.5 / 2.6 / 2.7 은 같은 Major 이므로 Loose 호환
         *   (forward / backward).
         * - **v3.0**: 페이지 단위 컨테이너. 획 점은 `document.json` 밖 페이지별 `pages/{pageId}/strokes` 항목(이진 레코드),
         *   획 LOD 는 `pages/{pageId}/lod`, 이미지 LOD 는 `lod/…webp` 항목에 두고, `document.json` 에는 element 머리와 원본
         *   키 이름만 남는다. 본문 · LOD 항목은 STORED 라 저장이 바뀌지 않은 원본을 바이트 그대로 옮겨 쓴다. 2.x reader 는
         *   Major 불일치로 3.0 을 거부하고, 3.0 앱은 2.x 를 전체 읽기로 열어 다음 저장에 3.0 으로 쓴다.
         * - **v4.0**: `ImageCrop` 이 crop rect 를 source 분율 공간의 평행사변형으로 담는다 — 오프셋 `topRightDy` ·
         *   `bottomLeftDx` 추가와 함께 `right` · `bottom` 의 뜻이 "오른 변 · 아래 변" 에서 "TR 꼭짓점 x · BL 꼭짓점 y" 로
         *   바뀌고 `left < right` · `top < bottom` 계약이 풀린다(source 가 180° 돌면 `left = 1 · right = 0`). 기존 필드의
         *   뜻이 바뀌므로 major 다. 컨테이너 구조는 3.0 과 같아 같은 reader 가 Major 3 · 4 를 읽고, 3.0 문서는 오프셋 키가
         *   없어 0 으로 읽힌 뒤 다음 저장에 4.0 으로 쓴다. 3.x 앱은 Major 불일치로 4.0 을 거부한다(기운 crop 을 지금
         *   산식으로 잘못 그리거나 편집 때 값을 바꾸어 저장하지 않도록).
         * - **v4.1**: Run 의 선택 키 `formula` — 수식 조각(typst 소스 · 표시 형식 · 저장된 조판 결과 — 블록 표시 형식은 블록 수식 문단에만). 텍스트 Run 은
         *   키를 쓰지 않아 4.0 과 같은 바이트이고, 4.0 문서는 키가 없어 텍스트 Run 으로 읽힌다. 기본값 있는 필드 추가라
         *   minor 다 — 같은 Major 의 4.0 reader 는 키를 버리고 수식 자리를 U+FFFC 글자로 그리며, 그 문서를 다시 저장하면
         *   수식 조각이 사라진다(ADR-0286).
         */
        val CURRENT: TypenFormatVersion = TypenFormatVersion(4, 1)

        /**
         * "Major.Minor" 형식 정규식.
         *
         * - 허용: "1.0", "10.42", "0.0"
         * - 불허: "1.0.0" (Patch), "v1.0" (prefix), "01.0" (leading zero), "" (empty), "-1.0" (음수)
         */
        private val VERSION_PATTERN = Regex("^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$")

        /**
         * String을 [TypenFormatVersion] 으로 파싱.
         *
         * @param version "Major.Minor" 형식 문자열
         * @return 파싱된 [TypenFormatVersion]
         * @throws IllegalArgumentException 형식이 잘못되었을 때
         */
        fun parse(version: String): TypenFormatVersion {
            val match = VERSION_PATTERN.matchEntire(version)
                ?: throw IllegalArgumentException(
                    "Invalid format version: \"$version\" (expected \"Major.Minor\")"
                )
            val major = match.groupValues[1].toInt()
            val minor = match.groupValues[2].toInt()
            return TypenFormatVersion(major, minor)
        }

        /**
         * String을 [TypenFormatVersion] 으로 파싱 (실패 시 null).
         *
         * @param version "Major.Minor" 형식 문자열
         * @return 파싱된 [TypenFormatVersion] 또는 형식 오류 시 `null`
         */
        fun parseOrNull(version: String): TypenFormatVersion? = try {
            parse(version)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /**
     * [TypenFormatVersion] Custom Serializer.
     *
     * JSON 내에서 String "Major.Minor" 형식으로 표현됩니다.
     *
     * 직렬화:
     * - TypenFormatVersion(1, 0) → "1.0"
     * - TypenFormatVersion(2, 5) → "2.5"
     *
     * 역직렬화:
     * - "1.0" → TypenFormatVersion(1, 0)
     * - 잘못된 형식("1.0.0", "v1.0", "" 등) → IllegalArgumentException
     *   (kotlinx.serialization이 SerializationException으로 wrap)
     *
     * 패턴: [com.starpiece.typen.core.document.model.FontFamily.Serializer] 와 동일.
     */
    object Serializer : KSerializer<TypenFormatVersion> {

        override val descriptor: SerialDescriptor =
            PrimitiveSerialDescriptor(
                "com.starpiece.typen.TypenFormatVersion",
                PrimitiveKind.STRING
            )

        /**
         * [TypenFormatVersion]을 String "Major.Minor" 형식으로 직렬화.
         *
         * @param encoder 인코더
         * @param value 직렬화할 [TypenFormatVersion]
         */
        override fun serialize(encoder: Encoder, value: TypenFormatVersion) {
            encoder.encodeString(value.toString())
        }

        /**
         * String "Major.Minor"를 [TypenFormatVersion]으로 역직렬화.
         *
         * 형식 오류 시 [TypenFormatVersion.parse]가 [IllegalArgumentException]을 throw하며,
         * kotlinx.serialization 내부에서 [kotlinx.serialization.SerializationException]으로 wrap됩니다.
         *
         * @param decoder 디코더
         * @return 역직렬화된 [TypenFormatVersion]
         */
        override fun deserialize(decoder: Decoder): TypenFormatVersion {
            val raw = decoder.decodeString()
            return TypenFormatVersion.parse(raw)
        }
    }
}
