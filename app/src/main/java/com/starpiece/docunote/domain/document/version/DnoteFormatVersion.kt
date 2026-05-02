package com.starpiece.docunote.domain.document.version

import com.starpiece.docunote.data.serializer.dnote.DnoteFormatVersionSerializer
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
 * 직렬화는 [DnoteFormatVersionSerializer] (Data Layer) 가 String "Major.Minor"
 * 형식으로 처리합니다. `@Serializable(with = ...)` 어노테이션의 Custom Serializer
 * 참조는 kotlinx.serialization 표준 패턴 (어노테이션 메타데이터) 입니다.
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
         */
        val CURRENT: DnoteFormatVersion = DnoteFormatVersion(1, 1)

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
