package com.starpiece.docunote.domain.library.model

import kotlinx.serialization.Serializable

/**
 * 라이브러리 항목 — 단일 문서 메타데이터
 *
 * 다중 문서 패러다임에서 각 .dnote 문서의 정체성과 메타데이터를 표현한다.
 * 인메모리에서 보유하며, `library_index.json`으로 영속화된다.
 *
 * # 설계 결정
 *
 * - **위치**: `domain/library/model/` — 도메인 데이터로 분류
 * - **createDocument**: 즉시 빈 .dnote 파일 생성 — LibraryItem과 파일 1:1 일관성 보장
 * - **id 형식**: UUID — 사용자 이름 변경/SAF URI 변경 시에도 NavGraph route 안정성 유지
 *
 * # `@Serializable`
 *
 * `library_index.json` 직렬화에 사용된다. 구 인덱스에 남아 있는 폐기 필드 키(썸네일 상대 경로 ·
 * 미리보기 텍스트)는 인덱스 JSON 이 미지 키를 무시하므로 그대로 읽힌다.
 *
 * @property id UUID 영속 식별자 (NavGraph route 키, 사용자 이름 변경/SAF URI 변경에 영향 없음)
 * @property displayName 사용자 표시 이름
 * @property sourceUri .dnote 파일 절대 경로 (내부 baseDir 기준, 향후 SAF URI 수용 가능)
 * @property createdAt 생성 시각 (epochMillis, [System.currentTimeMillis] 기반)
 * @property modifiedAt 항목 수정 시각 (epochMillis) — 편집 저장 성공(`SAVED`) · createDocument · importFromStream ·
 *   rename 에서 갱신하고, 썸네일 재생성 완료 · 저장 실패 · 취소 · `TARGET_ABSENT` 에서는 바꾸지 않는다
 *   (ADR-0150). 카드 수정일 표기와 "최근 수정 우선" 정렬의 키다.
 * @property fileSize `.dnote` 파일의 바이트 단위 크기.
 *   `null` = 미측정 (구 인덱스 schemaVersion 1 호환 — `default = null` 로 forward-compat 보장).
 *   Library UI 카드의 메타 영역 표시용. 음수일 수 없습니다 (`require(fileSize >= 0L)`).
 *   갱신 시점: createDocument / saveDocument / rename / importFromStream / 자가 복구 (orphan 흡수) — 본문을
 *   쓴 연산이 그 자리에서 잰다(썸네일 완료는 재지 않는다).
 * @property thumbnailUpdatedAt 썸네일 (재)생성 완료 시각 (epochMillis).
 *   `null` = 썸네일 미생성 (구 인덱스 호환 — `default = null` 로 forward-compat 보장, schemaVersion
 *   불변). [modifiedAt] 과 분리된 축이다 — 썸네일 갱신은 문서 편집이 아니므로 [modifiedAt] 정렬
 *   의미론에 영향을 주지 않으며, 카드 표시 계층이 이 필드 변화만으로 캐시 재조회를 트리거한다.
 *   썸네일 파일 경로는 필드로 두지 않는다 — 카드는 [id] 로 메모리 캐시를 조회한 뒤 없으면
 *   [com.starpiece.docunote.domain.library.repository.LibraryRepository.ensureThumbnail] 이 돌려준
 *   경로에서 디코드한다.
 *
 * @see com.starpiece.docunote.domain.library.repository.LibraryRepository
 */
@Serializable
data class LibraryItem(
    val id: String,
    val displayName: String,
    val sourceUri: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val fileSize: Long? = null,
    val thumbnailUpdatedAt: Long? = null,
) {
    init {
        require(id.isNotBlank()) { "LibraryItem.id must not be blank" }
        require(sourceUri.isNotBlank()) { "LibraryItem.sourceUri must not be blank" }
        require(createdAt >= 0L) { "LibraryItem.createdAt must be non-negative: $createdAt" }
        require(modifiedAt >= 0L) { "LibraryItem.modifiedAt must be non-negative: $modifiedAt" }
        require(modifiedAt >= createdAt) {
            "LibraryItem.modifiedAt ($modifiedAt) must be >= createdAt ($createdAt)"
        }
        if (fileSize != null) {
            require(fileSize >= 0L) { "LibraryItem.fileSize must be non-negative: $fileSize" }
        }
        if (thumbnailUpdatedAt != null) {
            require(thumbnailUpdatedAt >= 0L) {
                "LibraryItem.thumbnailUpdatedAt must be non-negative: $thumbnailUpdatedAt"
            }
        }
    }
}
