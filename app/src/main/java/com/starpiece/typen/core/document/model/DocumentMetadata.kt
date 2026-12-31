package com.starpiece.typen.core.document.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * 문서 메타데이터 (DocumentMetadata) — Page-First Domain Model.
 *
 * [Document] 의 선택적 메타데이터를 표현합니다. 현재 Domain Model Spec §3.11 의 최소
 * 시그니처 (3 필드, 모두 nullable) 만 정의합니다. 작성자 / 태그 등은 본 모델 범위 밖입니다.
 *
 * # 설계
 *
 * - DocumentMetadata 는 invariant 가 약한 value 로
 *   `data class` 정의 — 자동 `equals` / `hashCode` / `copy` 의 가치가 큼 (메타데이터
 *   변경 patch / 비교 등). data class 의 `copy()` init 우회 위험은 invariant 가 없는
 *   본 클래스 영역에서는 무관.
 * - **모든 필드 nullable**: Domain Model Spec §3.11 명시 — "현재 위 3 개 필드만 정의
 *   합니다. 모든 필드 nullable." 메타데이터 미설정 시 [Document.metadata] 자체가 `null`
 *   이거나, 메타데이터 객체는 존재하되 개별 필드만 `null` 인 두 표현을 모두 허용.
 *
 * 본 모델은 [java.time.Instant] 를 사용합니다 (kotlinx.datetime 미사용):
 *
 * | 항목 | 결정 |
 * |------|------|
 * | 의존성 | `libs.versions.toml` 에 `kotlinx-datetime` 미정의 → 추가 의존성 도입 회피 (YAGNI) |
 * | 일관성 | 기존 코드베이스 (`LibraryIndexStore`, `TypenManifest`) 가 ISO-8601 ↔ `java.time.Instant` 변환을 이미 사용 |
 * | Domain Layer 순수성 | `java.time.*` 은 JVM 표준 라이브러리로 Domain Layer 사용 OK (Android Framework 의존 0) |
 * | 직렬화 | kotlinx.serialization 의 built-in [java.time.Instant] serializer 부재 → 본 파일 내부 [InstantIso8601Serializer] 정의로 ISO-8601 UTC String round-trip |
 *
 * # 직렬화 형식
 *
 * - `displayName`: JSON String (kotlinx.serialization 기본 처리, nullable)
 * - `createdAt` / `modifiedAt`: ISO-8601 UTC String (예: `"2026-05-02T23:05:59Z"`),
 *   nullable — null 일 때 JSON `null` 로 직렬화
 *
 * # 도메인 책임
 *
 * 본 모델은 시각의 **저장 표현** 만 담당하며, 다음은 본 클래스의 책임이 아닙니다:
 * - 시각 검증 (`createdAt <= modifiedAt` 등) — Document 또는 application 영역
 * - 시각 자동 갱신 (`modifiedAt = Instant.now()`) — DocumentRepository 또는 ViewModel 영역
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. `java.time.Instant` 는 JVM 표준 라이브러리 (API 26+
 * 부터 Android 에서 자연 지원, 본 프로젝트 minSdk 31 이므로 desugaring 불필요).
 *
 * @property displayName 표시 이름 (라이브러리 카드 등에서 사용). null 허용.
 * @property createdAt 생성 시각 (UTC). null 허용 — 미설정 / 외부 import 시 미상.
 * @property modifiedAt 마지막 수정 시각 (UTC). null 허용 — 미설정 / 외부 import 시 미상.
 *
 * @see Document
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model spec §3.11</a>
 */
@Serializable
data class DocumentMetadata(
    val displayName: String? = null,
    @Serializable(with = DocumentMetadata.InstantIso8601Serializer::class)
    val createdAt: Instant? = null,
    @Serializable(with = DocumentMetadata.InstantIso8601Serializer::class)
    val modifiedAt: Instant? = null
) {
    /**
     * [java.time.Instant] ↔ ISO-8601 UTC String custom KSerializer.
     *
     * kotlinx.serialization 은 `java.time.Instant` 에 built-in serializer 를 제공하지 않으므로,
     * [DocumentMetadata.createdAt] / [DocumentMetadata.modifiedAt] 의 ISO-8601 UTC String
     * round-trip 을 위해 본 object 를 정의합니다. [java.time.Instant.toString] 은 ISO-8601
     * UTC 형식 (`"2026-05-02T23:05:59Z"`) 을 자연 출력하며, [java.time.Instant.parse] 가 역변환을
     * 담당합니다.
     *
     * # 형식 호환성
     *
     * - 기존 .typen manifest (`TypenManifest`) 가 사용하는 ISO-8601
     *   UTC String 형식과 동일 — 향후 [DocumentMetadata] 와 manifest 를 직접 교차 참조하는
     *   영역에서 변환 비용 0.
     * - parse 실패 시 [DateTimeParseException] 을 wrap 한 [kotlinx.serialization.SerializationException]
     *   throw — 기본 kotlinx.serialization 정책과 일관.
     *
     * # 사용 위치
     *
     * 본 serializer 는 [DocumentMetadata] 전용으로 정의됩니다.
     * 향후 다른 위치에서 [java.time.Instant] 직렬화가 필요할 경우 저장 모듈(`core/storage`)로
     * 이전 / 일반화 검토 가능.
     */
    internal object InstantIso8601Serializer : KSerializer<Instant> {
        override val descriptor: SerialDescriptor =
            PrimitiveSerialDescriptor("InstantIso8601", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: Instant) {
            // Instant.toString() 은 ISO-8601 UTC String 출력 — 별도 포매터 불필요.
            encoder.encodeString(value.toString())
        }

        override fun deserialize(decoder: Decoder): Instant {
            val raw = decoder.decodeString()
            return try {
                Instant.parse(raw)
            } catch (cause: DateTimeParseException) {
                throw kotlinx.serialization.SerializationException(
                    "Invalid ISO-8601 instant: \"$raw\"",
                    cause
                )
            }
        }
    }
}

