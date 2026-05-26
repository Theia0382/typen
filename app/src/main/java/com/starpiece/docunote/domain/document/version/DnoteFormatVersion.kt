package com.starpiece.docunote.domain.document.version

import kotlinx.serialization.Serializable

/**
 * .dnote 형식 버전 (Semver Major.Minor).
 *
 * Patch 버전은 사용하지 않습니다. 버전 비교 정책:
 * - **Major**: breaking change. 다른 Major 버전은 호환되지 않습니다.
 * - **Minor**: backward-compatible 추가/변경. 같은 Major 내에서는 forward 호환됩니다
 *   (`ignoreUnknownKeys=true` 와 결합하여 reader가 newer minor도 로드 가능).
 *
 * 호환성 정책 (Loose):
 * - reader.isCompatibleWith(file) → reader.major == file.major
 * - 즉 같은 Major면 Minor 차이 무관하게 호환
 *
 * 순서 비교 (Comparable):
 * - Major 우선, Minor 보조
 * - 예: (2, 0) > (1, 99), (1, 5) > (1, 3)
 *
 * # Layer
 *
 * 본 클래스는 Domain Layer 에 위치합니다. .dnote 형식 버전은 .dnote 파일 포맷의
 * 비즈니스 규칙 (호환성 정책 / 순서 비교 / 파싱) 을 표현하는 도메인 모델이며,
 * Android Framework / Data Layer 의존이 없습니다 (`kotlinx.serialization` 만 의존).
 *
 * 직렬화는 [DnoteFormatVersionSerializer] 가 String "Major.Minor" 형식으로 처리합니다.
 *
 * @property major Major 버전 (>= 0)
 * @property minor Minor 버전 (>= 0)
 * @throws IllegalArgumentException major 또는 minor가 음수일 때
 */
@Serializable(with = DnoteFormatVersionSerializer::class)
data class DnoteFormatVersion(
    val major: Int,
    val minor: Int
) : Comparable<DnoteFormatVersion> {

    init {
        require(major >= 0) { "major must be non-negative: $major" }
        require(minor >= 0) { "minor must be non-negative: $minor" }
    }

    /**
     * 호환성 판정 (Loose, Major 일치).
     *
     * `this`(reader)가 `other`(file)를 로드할 수 있는지 판정합니다.
     *
     * @param other 비교 대상 (일반적으로 파일에서 읽은 formatVersion)
     * @return Major가 일치하면 true
     */
    fun isCompatibleWith(other: DnoteFormatVersion): Boolean =
        this.major == other.major

    /**
     * 순서 비교 (Major 우선, Minor 보조).
     *
     * Comparable 구현으로 `<`, `>`, `<=`, `>=` 연산자가 자동 지원됩니다.
     *
     * @return `this < other` → 음수, `this == other` → 0, `this > other` → 양수
     */
    override fun compareTo(other: DnoteFormatVersion): Int {
        val majorCompare = this.major.compareTo(other.major)
        return if (majorCompare != 0) majorCompare else this.minor.compareTo(other.minor)
    }

    /**
     * "Major.Minor" 형식으로 직렬화.
     *
     * 예: DnoteFormatVersion(1, 0).toString() → "1.0"
     */
    override fun toString(): String = "$major.$minor"

    companion object {

        /**
         * 현재 .dnote 형식 버전.
         *
         * 형식 변경 시 본 상수만 업데이트합니다 (SSoT).
         *
         * # 변경 이력
         * - **v1.0** (DOCUNOTE-120): 최초 형식 정의
         * - **v1.1** (DOCUNOTE-134): manifest.displayName 필드 추가.
         *   Loose 호환성 (Major 일치) 정책으로 1.0 파일도 정상 로드되며,
         *   1.1 파일도 1.0 reader 가 `ignoreUnknownKeys=true` 로 안전하게 로드 가능.
         * - **v2.0** (DOCUNOTE-144 / DOCUNOTE-150 / DOCUNOTE-151): Page-First Domain Model.
         *   Document 의 자식 컬렉션이 v1 의 `Section` (Section → Paragraph → Run) 4 단 트리에서
         *   v2 의 `Page` sealed (PermanentPage / EphemeralPage) + 자기 흐름 owner [PermanentPage]
         *   에 종속된 `TextFlow` (TextFlow → Paragraph → Run) 로 재구성됩니다.
         *   `ImageElement` / `ShapeElement` / `StrokeElement` 가 `ParagraphElement` 자식에서
         *   `PageElement` (Page-local overlay) 자식으로 격상되었습니다. 양방향 부모 참조
         *   (`@Transient parentXxx`) 가 전부 폐기되어 reflection 기반 부모 참조 복원기가
         *   더 이상 필요하지 않습니다. v1 ↔ v2 는 Major 차이로 호환되지 않습니다 (Loose
         *   정책 — Major 일치 검증).
         * - **v2.1** (DOCUNOTE-151): `DocumentMetadata` (`displayName` / `createdAt` /
         *   `modifiedAt`, ISO-8601 UTC `Instant` 직렬화) 도입 + `manifest.displayName` SSoT
         *   동기화 (`Document.metadata.displayName` ↔ `manifest.displayName`).
         *   `Identifiers` 5 종 (`DocumentId` / `PageId` / `ElementId` / `ParagraphId` / `RunId`)
         *   `value class` inline 직렬화 — JSON wire format 은 raw String 으로 v1 와 동일.
         *   sealed `Page` (`@SerialName("permanent" / "ephemeral")`) / sealed `PageElement`
         *   (`@SerialName("stroke" / "shape" / "image")`) polymorphic discriminator 명시화.
         *   2.0 ↔ 2.1 은 같은 Major 이므로 Loose 호환 (forward / backward).
         * - **v2.3** (DOCUNOTE-152): `FlowRange` char-level 4 필드 wire format 도입 —
         *   `(startParaIndex, startCharInPara, endParaIndex, endCharInPara)` 사전적 비교
         *   기준의 char range 표현. `startCharInPara` / `endCharInPara` 가 신규 필드이며
         *   기본값 `0` 으로 v2.x reader 의 `ignoreUnknownKeys = true` 정책에 의해 forward
         *   compat 자연 흡수 (paragraph 한 페이지 초과 케이스 시각 mismatch 가능 — dnote
         *   v2.3 §8.3 명시). 신규 invariant: I-D7 (Document 안 ParagraphId 유일) / I-D8
         *   (Document 안 RunId 유일) / I-EP4 (char-level 부모 paragraphs 안 유효) /
         *   I-PP4 (char-level 정렬 + gap / overlap 없음) / I-TF4 (Paragraph 인스턴스 단일
         *   owner). FlowRange 직렬화 코드 변경 0 — kotlinx.serialization 의 `@Serializable
         *   data class` 자동 처리로 4 필드 wire format 자동 흡수. 2.0 / 2.1 / 2.3 은 같은
         *   Major 이므로 Loose 호환 (forward / backward).
         *
         *   - 2.2 는 spec lineage (`/Docs/Specs/dnote/dnote-format-spec-v2.2.md`) 의 중간
         *     단계로 spec 만 존재했고 코드 `CURRENT` 는 2.1 → 2.3 직접 bump 입니다
         *     (DOCUNOTE-152 Iter 1 Planning D9 — minor bump). 2.2 는 spec 차원 history
         *     보존용입니다.
         * - **v2.4** (DOCUNOTE-163 Iteration 4): `RectEMU.left/top/right/bottom` 및
         *   `PointEMU.x/y` wire format 좌표 타입 **Int → Long** 격상 (spec 차원).
         *   `ParagraphFormat.leftIndent/rightIndent/firstLineIndent` 좌표 타입 spec 표기
         *   명시 (코드는 이미 Long, spec 표기 정합 minor bump). kotlinx-serialization 의
         *   JSON number Int ↔ Long 자연 호환에 의해 v2.3 reader 도 v2.4 .dnote 의 Long
         *   좌표를 정상 디코딩 (실사용 좌표는 Int 범위 안 — Phase 1 NB-1 의 (Int.MAX_VALUE)
         *   가드 보존). v2.4 reader 는 v2.3 .dnote 의 Int 좌표를 자연 widening. 2.0 / 2.1
         *   / 2.3 / 2.4 는 같은 Major 이므로 Loose 호환 (forward / backward).
         */
        val CURRENT: DnoteFormatVersion = DnoteFormatVersion(2, 4)

        /**
         * "Major.Minor" 형식 정규식.
         *
         * - 허용: "1.0", "10.42", "0.0"
         * - 불허: "1.0.0" (Patch), "v1.0" (prefix), "01.0" (leading zero), "" (empty), "-1.0" (음수)
         */
        private val VERSION_PATTERN = Regex("^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$")

        /**
         * String을 [DnoteFormatVersion] 으로 파싱.
         *
         * @param version "Major.Minor" 형식 문자열
         * @return 파싱된 [DnoteFormatVersion]
         * @throws IllegalArgumentException 형식이 잘못되었을 때
         */
        fun parse(version: String): DnoteFormatVersion {
            val match = VERSION_PATTERN.matchEntire(version)
                ?: throw IllegalArgumentException(
                    "Invalid format version: \"$version\" (expected \"Major.Minor\")"
                )
            val major = match.groupValues[1].toInt()
            val minor = match.groupValues[2].toInt()
            return DnoteFormatVersion(major, minor)
        }

        /**
         * String을 [DnoteFormatVersion] 으로 파싱 (실패 시 null).
         *
         * @param version "Major.Minor" 형식 문자열
         * @return 파싱된 [DnoteFormatVersion] 또는 형식 오류 시 `null`
         */
        fun parseOrNull(version: String): DnoteFormatVersion? = try {
            parse(version)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
