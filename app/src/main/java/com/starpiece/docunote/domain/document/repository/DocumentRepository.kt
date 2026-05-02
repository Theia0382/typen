package com.starpiece.docunote.domain.document.repository

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.InvalidDocumentException
import com.starpiece.docunote.domain.exception.IOException
import com.starpiece.docunote.domain.exception.SerializationException

/**
 * 문서 저장소 인터페이스
 *
 * 문서의 CRUD(Create, Read, Update, Delete) 작업을 추상화합니다.
 * Clean Architecture의 Repository 패턴을 따릅니다.
 *
 * MVP Phase 1 기능:
 * - 새 문서 생성
 * - 파일에서 문서 로드
 * - 문서를 파일로 저장
 * - 문서 파일 삭제
 *
 * Phase 2 추가:
 * - 문서 목록 조회
 * - 메타데이터 조회
 * - 자동 저장 (Auto-save)
 * - 버전 히스토리 관리
 *
 * Phase 3 추가:
 * - 클라우드 동기화
 * - 여러 문서 동시 관리
 * - 문서 검색
 *
 * 구현체:
 * - LocalDocumentRepository: 로컬 파일 시스템 기반 구현 (MVP)
 * - CloudDocumentRepository: 클라우드 스토리지 기반 구현 (Phase 3)
 *
 * @see Document
 * @see com.starpiece.docunote.data.repository.LocalDocumentRepository
 */
interface DocumentRepository {

    /**
     * 새 문서 생성
     *
     * 기본 구조(Document → Section → Paragraph → Run)를 가진
     * 빈 문서를 생성합니다.
     *
     * 생성된 문서 구조:
     * ```
     * Document (id: auto-generated)
     * └── Section (id: auto-generated, pageSettings: A4 기본값)
     *     └── Paragraph (id: auto-generated, format: 기본값)
     *         └── Run (id: auto-generated, text: "", format: 기본값)
     * ```
     *
     * @return 기본 구조를 가진 새 Document 객체
     *
     * 예시:
     * ```kotlin
     * val document = repository.createDocument()
     * // 즉시 유효한 문서 구조를 가짐 (DOCUNOTE-151 Stage 4: 외부 검증기 사용)
     * com.starpiece.docunote.domain.document.validation.DocumentValidator.validate(document)
     * ```
     */
    suspend fun createDocument(): Document

    /**
     * 파일에서 문서 로드
     *
     * 지정된 경로의 파일을 읽어 Document 객체로 역직렬화합니다.
     * MVP Phase 1에서는 JSON 형식만 지원합니다.
     *
     * @param path 문서 파일 절대 경로 (예: "/storage/emulated/0/Documents/Docunote/doc.json")
     * @return 로드된 Document 객체
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws InvalidDocumentException 파일 형식이 올바르지 않거나 검증 실패
     * @throws DeserializationException 역직렬화 중 오류 발생
     * @throws IOException 파일 읽기 실패
     *
     * 예시:
     * ```kotlin
     * try {
     *     val document = repository.loadDocument("/path/to/document.json")
     *     // 로드 성공
     * } catch (e: FileNotFoundException) {
     *     // 파일이 없음
     * } catch (e: InvalidDocumentException) {
     *     // 문서 손상
     * }
     * ```
     */
    @Throws(
        FileNotFoundException::class,
        InvalidDocumentException::class,
        DeserializationException::class,
        IOException::class
    )
    suspend fun loadDocument(path: String): Document

    /**
     * 문서를 파일로 저장
     *
     * Document 객체를 지정된 경로에 직렬화하여 저장합니다.
     * MVP Phase 1에서는 JSON 형식으로 저장합니다.
     *
     * 저장 전 문서 검증:
     * - 최소 1개 이상의 섹션 필요
     * - 각 섹션에 최소 1개 이상의 단락 필요
     * - 모든 요소가 유효해야 함
     *
     * @param document 저장할 Document 객체
     * @param path 저장 경로 (절대 경로, 예: "/path/to/document.json")
     * @throws InvalidDocumentException 문서 검증 실패 (유효하지 않은 구조)
     * @throws SerializationException 직렬화 중 오류 발생
     * @throws InsufficientStorageException 저장 공간 부족
     * @throws IOException 파일 쓰기 실패
     *
     * 예시:
     * ```kotlin
     * val document = Document.createEmpty()
     * // ... 문서 편집 ...
     * try {
     *     repository.saveDocument(document, "/path/to/document.json")
     *     // 저장 성공
     * } catch (e: InvalidDocumentException) {
     *     // 유효하지 않은 문서 구조
     * } catch (e: InsufficientStorageException) {
     *     // 저장 공간 부족
     * }
     * ```
     */
    @Throws(
        InvalidDocumentException::class,
        SerializationException::class,
        InsufficientStorageException::class,
        IOException::class
    )
    suspend fun saveDocument(document: Document, path: String)

    /**
     * 문서 파일 삭제
     *
     * 지정된 경로의 문서 파일을 삭제합니다.
     * 메모리에 로드된 Document 객체는 삭제되지 않습니다.
     *
     * @param path 삭제할 파일 경로 (절대 경로)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws IOException 파일 삭제 실패
     *
     * 예시:
     * ```kotlin
     * try {
     *     repository.deleteDocument("/path/to/document.json")
     *     // 삭제 성공
     * } catch (e: FileNotFoundException) {
     *     // 파일이 이미 없음 (무시 가능)
     * } catch (e: IOException) {
     *     // 삭제 실패 (권한 문제 등)
     * }
     * ```
     */
    @Throws(FileNotFoundException::class, IOException::class)
    suspend fun deleteDocument(path: String)
}
