package com.starpiece.docunote.data.library.index

import com.starpiece.docunote.domain.library.model.LibraryItem
import kotlinx.serialization.Serializable

/**
 * `library_index.json` 직렬화 DTO (DOCUNOTE-134).
 *
 * 라이브러리 항목 메타데이터의 디스크 표현. [LibraryIndexStore] 가 직렬화/역직렬화하며,
 * 외부 노출이 필요 없으므로 `internal` 가시성으로 제한합니다.
 *
 * # 스키마 (v1)
 *
 * ```json
 * {
 *   "schemaVersion": 1,
 *   "items": [
 *     {
 *       "id": "550e8400-e29b-41d4-a716-446655440000",
 *       "displayName": "회의록 2026-04-28",
 *       "sourceUri": "/.../{uuid}.dnote",
 *       "createdAt": 1735380000000,
 *       "modifiedAt": 1735386000000,
 *       "thumbnailUri": null,
 *       "previewText": null
 *     }
 *   ],
 *   "modifiedAt": "2026-04-28T12:00:00Z"
 * }
 * ```
 *
 * # 필드 결정 (Planning §2.5)
 *
 * - **schemaVersion**: 향후 마이그레이션 시그널. mismatch 시 손상 처리와 동일 정책 (P4).
 * - **items**: [LibraryItem] 도메인 모델 직접 재사용 (DRY).
 * - **modifiedAt**: 인덱스 자체의 마지막 갱신 시각 (top-level, 디버깅 용 ISO-8601 UTC String).
 *   항목별 modifiedAt 과 별개.
 *
 * # 호환성 정책
 *
 * - `ignoreUnknownKeys = true` (Json 설정) → 향후 필드 추가 시 forward compat
 * - `encodeDefaults = true` (Json 설정) → default 명시적 인코딩으로 wire format 안정성
 *
 * @property schemaVersion 인덱스 스키마 버전 (v1 기준 = [CURRENT_SCHEMA_VERSION])
 * @property items 라이브러리 항목 목록
 * @property modifiedAt 인덱스 자체의 마지막 갱신 시각 (ISO-8601 UTC, 디버깅 용)
 *
 * @see LibraryIndexStore
 * @see LibraryItem
 */
@Serializable
data class LibraryIndexFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val items: List<LibraryItem> = emptyList(),
    val modifiedAt: String = ""
) {
    companion object {
        /**
         * 현재 스키마 버전 (v1).
         *
         * 마이그레이션이 필요한 변경 (필드 제거 / 의미 변경 등) 시 증가시킵니다.
         * mismatch 시 [LibraryIndexStore.load] 는 손상으로 간주하여 null 을 반환하며,
         * 호출자 ([com.starpiece.docunote.data.library.LocalLibraryRepository]) 가
         * .dnote 스캔 자가 복구를 수행합니다.
         */
        const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}
