package com.starpiece.docunote.domain.library.model

import kotlinx.serialization.Serializable

/**
 * 라이브러리 항목 — 단일 문서 메타데이터 (DOCUNOTE-133)
 *
 * 다중 문서 패러다임에서 각 .dnote 문서의 정체성과 메타데이터를 표현한다.
 * 본 이슈에서는 인메모리에서만 보유하며, DOCUNOTE-134에서 `library_index.json`으로 영속화된다.
 *
 * # 설계 결정 (Planning §1.1, §2.1)
 *
 * - **P1 (위치)**: `domain/library/model/` — 도메인 데이터로 분류, HLD §부록 A 코드 위치 준수
 * - **P5 (createDocument)**: 즉시 빈 .dnote 파일 생성 — LibraryItem과 파일 1:1 일관성 보장
 * - **P7 (id 형식)**: UUID — 사용자 이름 변경/SAF URI 변경 시에도 NavGraph route 안정성 유지
 *
 * # `@Serializable`
 *
 * DOCUNOTE-134에서 `library_index.json` 직렬화에 즉시 사용 가능하도록 선제적으로 추가했다.
 * 본 이슈에서는 직접 사용되지 않는다.
 *
 * @property id UUID 영속 식별자 (NavGraph route 키, 사용자 이름 변경/SAF URI 변경에 영향 없음)
 * @property displayName 사용자 표시 이름
 * @property sourceUri .dnote 파일 절대 경로 (Phase 2.5 기준 내부 baseDir, Phase 3+에서 SAF URI 수용 가능)
 * @property createdAt 생성 시각 (epochMillis, [System.currentTimeMillis] 기반)
 * @property modifiedAt 마지막 수정 시각 (epochMillis, createDocument/rename 시 갱신)
 * @property thumbnailUri 썸네일 **상대 경로** (예: `thumbnails/{id}.webp`). `cacheDir/library/` 기준 (DOCUNOTE-135).
 *   `null` 은 "썸네일 미생성/실패" 의미 — Library UI 는 placeholder 표시 + lazy 재시도 (DOCUNOTE-136).
 *   상대 경로 정책으로 cacheDir 시스템 정리 후에도 안정적 (Planning §2.2).
 * @property previewText 미리보기 텍스트 (본 이슈 미사용, 향후 채워질 예정)
 * @property fileSize `.dnote` 파일의 바이트 단위 크기 (DOCUNOTE-137, D9).
 *   `null` = 미측정 (구 인덱스 schemaVersion 1 호환 — `default = null` 로 forward-compat 보장).
 *   Library UI 카드의 메타 영역 표시용. 음수일 수 없습니다 (`require(fileSize >= 0L)`).
 *   갱신 시점: createDocument / saveToLibrary / rename / importFromStream / 자가 복구 (orphan 흡수).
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
    val thumbnailUri: String? = null,
    val previewText: String? = null,
    val fileSize: Long? = null,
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
    }
}
