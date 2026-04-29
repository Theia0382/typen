package com.starpiece.docunote.domain.library.repository

import android.net.Uri
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import kotlinx.coroutines.flow.Flow

/**
 * 라이브러리 항목 컬렉션 추상화 (DOCUNOTE-133)
 *
 * 다중 문서 패러다임의 핵심 인터페이스. [LibraryItem]의 CRUD를 제공하며,
 * 단일 Document I/O는 [com.starpiece.docunote.domain.document.repository.DocumentRepository]에 위임한다.
 *
 * # 본 이슈 (DOCUNOTE-133) 범위
 *
 * 본 이슈는 5개 메서드만 도입한다.
 * - `importFromUri`: DOCUNOTE-137 (CRUD UI 트리거)에서 추가
 * - `notifyDocumentSaved`: DOCUNOTE-135 (썸네일 트리거)에서 추가
 *
 * # Threading
 *
 * 모든 변경 메서드는 `suspend`로 정의되며, 구현체는 [kotlinx.coroutines.sync.Mutex]로 직렬화한다.
 * 단일 사용자 가정 (Library Module HLD §10.2).
 *
 * # 라이프사이클
 *
 * - 본 이슈: 인메모리 [kotlinx.coroutines.flow.MutableStateFlow] 기반 (앱 재시작 시 손실)
 * - DOCUNOTE-134: `library_index.json` atomic write로 영속화
 *
 * @see LibraryItem
 * @see com.starpiece.docunote.domain.document.repository.DocumentRepository
 */
interface LibraryRepository {

    /**
     * 라이브러리 항목 목록을 [Flow]로 관찰한다.
     *
     * Compose의 `collectAsState()`로 자연스럽게 구독 가능하다.
     *
     * - 본 이슈: 인메모리 `MutableStateFlow` 기반
     * - DOCUNOTE-134: `library_index.json` 변경 감지 추가 예정
     *
     * @return 항목 목록을 emit하는 hot flow (구독 즉시 현재 값 emit)
     */
    fun observeAll(): Flow<List<LibraryItem>>

    /**
     * 단일 항목을 ID로 조회한다.
     *
     * `EditorScreenHost`가 `itemId`로 `sourceUri`를 얻기 위해 사용한다.
     *
     * @param itemId [LibraryItem.id] (UUID)
     * @return 항목이 없으면 `null`
     */
    suspend fun get(itemId: String): LibraryItem?

    /**
     * 새 문서를 생성한다.
     *
     * 빈 `.dnote` 파일을 즉시 디스크에 작성하고 [LibraryItem]을 발급한다 (P5).
     * 호출 측은 반환된 `item.id`로 즉시 `editor/{itemId}`에 navigate할 수 있다.
     *
     * @param displayName 사용자 표시 이름. `null`이면 파일명에서 파생 (예: `docunote_20260428_115602`).
     * @return 생성된 [LibraryItem] (id 발급 완료, sourceUri에 빈 파일 존재 보장)
     * @throws com.starpiece.docunote.domain.exception.DocumentException 파일 쓰기 실패 등
     */
    suspend fun createDocument(displayName: String? = null): LibraryItem

    /**
     * 항목을 삭제한다.
     *
     * - 본 이슈: `.dnote` 파일 + 인덱스 항목만 제거 (P6)
     * - DOCUNOTE-135: 썸네일 캐시/디스크 삭제 추가 예정
     *
     * 멱등성: 파일이 이미 디스크에서 사라진 경우에도 인덱스만 정리하고 `true`를 반환한다.
     * 인덱스에서도 항목을 찾지 못한 경우에만 `false`를 반환한다.
     *
     * @param itemId 삭제할 항목 ID
     * @return 삭제 성공 시 `true`, 항목이 인덱스에 없으면 `false`
     */
    suspend fun delete(itemId: String): Boolean

    /**
     * 항목 표시 이름을 변경한다.
     *
     * 파일명/`sourceUri`는 불변이며, `displayName` + `modifiedAt`만 갱신한다.
     *
     * @param itemId 변경할 항목 ID
     * @param newName 새 표시 이름 (공백 허용 X)
     * @return 변경 성공 시 `true`, 항목이 없으면 `false`
     */
    suspend fun rename(itemId: String, newName: String): Boolean

    /**
     * 문서 저장 직후 호출 — 백그라운드로 썸네일을 생성하고 인덱스를 갱신한다 (DOCUNOTE-135).
     *
     * # 동작
     *
     * 본 메서드는 즉시 반환하며, 실제 썸네일 생성은 구현체의 `applicationScope`에서 비동기로 수행된다.
     * 생성 성공 시 [LibraryItem.thumbnailUri] (상대 경로) 가 갱신되고 `library_index.json` 도 영속화된다.
     *
     * # 실패 처리 (Planning P4, P7)
     *
     * 생성 실패 시 로그만 남기고 [LibraryItem.thumbnailUri] 는 `null` 유지 (lazy fallback).
     * Library UI 는 placeholder 표시 후 사용자 액션에 따라 재시도 (DOCUNOTE-136).
     *
     * # 라이프사이클 가정
     *
     * - 호출 시 [itemId] 가 인덱스에 존재해야 한다 (없으면 no-op).
     * - 비동기 생성 도중 [delete] 가 호출되어 항목이 사라진 경우, 생성된 썸네일 파일은 즉시 정리된다.
     *
     * # 호출자
     *
     * - [createDocument] 내부 자체 호출 (신규 항목 첫 카드 인상)
     * - DocumentManager.save() 직후 (DOCUNOTE-138 wiring 예정)
     *
     * @param itemId 썸네일을 생성할 항목 ID (인덱스에 존재해야 함)
     * @param document 썸네일 소스가 될 [Document] 인스턴스 (첫 페이지만 렌더링됨, P9)
     */
    suspend fun notifyDocumentSaved(itemId: String, document: Document)

    /**
     * 외부 SAF URI 의 `.dnote` 파일을 라이브러리에 Import 합니다 (DOCUNOTE-137, D6).
     *
     * # 동작
     *
     * 1. URI 의 .dnote 무결성 검증 (manifest 부분 파싱)
     * 2. 새 UUID 발급 (D3 - 항상 새 ID, 기존 manifest id 무시)
     * 3. 내부 baseDir 의 `{newId}.dnote` 로 atomic byte stream 복사
     * 4. fileSize 측정 + 인덱스 추가
     * 5. 백그라운드 썸네일 생성 트리거
     *
     * # 외부 URI 권한
     *
     * `takePersistableUriPermission` 미사용 — 본 메서드는 콘텐츠를 내부로 복사하는 패턴이므로
     * SAF transient 권한 (Activity 결과 시점에서 단발 read) 으로 충분합니다 (HLD §6.1).
     *
     * # 예외 정책
     *
     * - 손상된 .dnote / manifest 부재 → [IllegalArgumentException]
     * - I/O 실패 → [com.starpiece.docunote.domain.exception.IOException] 또는 그 하위 타입
     *
     * @param uri SAF [androidx.activity.result.contract.ActivityResultContracts.OpenDocument] 결과 URI
     * @return Import 된 [LibraryItem] (id 발급 완료, 내부 파일 존재 보장, fileSize 채워짐)
     * @throws IllegalArgumentException 손상된 .dnote / manifest 부재
     */
    suspend fun importFromUri(uri: Uri): LibraryItem

    /**
     * 라이브러리 항목을 외부 SAF URI 로 Export 합니다 (DOCUNOTE-137, D6).
     *
     * # 동작
     *
     * 내부 .dnote 파일을 [destinationUri] 로 byte stream 복사합니다 (이미 ZIP 이므로 추가 인코딩 불필요).
     * 원본 [LibraryItem] 은 변경되지 않으며, sourceUri 는 항상 내부 baseDir 을 유지합니다 (D4 정책 준수).
     *
     * # 충돌
     *
     * 동일 파일명이 destination 에 존재해도 SAF UI 가 자체 처리합니다 ("덮어쓰시겠습니까?" 등).
     *
     * # 예외 정책
     *
     * 본 메서드는 예외를 전파하지 않습니다. 실패 시 false 를 반환하며 호출자 (UI) 가 Toast 등으로
     * 안내합니다. 상세 원인은 Logcat 의 stack trace 로 확인 가능합니다.
     *
     * @param itemId Export 대상 항목 ID
     * @param destinationUri SAF [androidx.activity.result.contract.ActivityResultContracts.CreateDocument] 결과 URI
     * @return 성공 시 `true`, 실패 (항목 부재 / I/O 실패 / ContentResolver 실패) 시 `false`
     */
    suspend fun exportToUri(itemId: String, destinationUri: Uri): Boolean

    /**
     * 라이브러리 항목을 PDF 로 외부 SAF URI 에 Export 합니다 (DOCUNOTE-99).
     *
     * # 동작
     *
     * 1. itemId 로 인덱스 조회 + .dnote → [com.starpiece.docunote.domain.document.model.Document]
     *    deserialize ([com.starpiece.docunote.domain.document.repository.DocumentRepository.loadDocument])
     * 2. [com.starpiece.docunote.domain.export.PdfExporter.export] 위임 (벡터 PDF 출력)
     * 3. 성공 시 `true`, 실패 시 `false` (예외 미전파)
     *
     * # [exportToUri] (.dnote) 와의 차이
     *
     * - [exportToUri]: .dnote 바이트 스트림 복사 (zero-cost, ZIP 이미 압축됨)
     * - 본 메서드: .dnote → Document → PDF 변환 (벡터 렌더링 비용 발생)
     *
     * # 외부 URI 권한
     *
     * `takePersistableUriPermission` 미사용 — Activity 결과 시점 단발 write SAF transient
     * 권한으로 충분합니다 (HLD §6.1).
     *
     * # 예외 정책
     *
     * 본 메서드는 예외를 전파하지 않습니다. 실패 (항목 부재 / .dnote 손상 / PDF 변환 실패 /
     * I/O 실패) 시 false 반환 — 호출자 (UI) 가 Toast 등으로 안내합니다 (Planning §3.6.2).
     *
     * @param itemId Export 대상 항목 ID
     * @param destinationUri SAF
     *   [androidx.activity.result.contract.ActivityResultContracts.CreateDocument] 결과 URI
     *   (MIME = `application/pdf`)
     * @return 성공 시 `true`, 실패 시 `false`
     */
    suspend fun exportToPdfUri(itemId: String, destinationUri: Uri): Boolean
}
