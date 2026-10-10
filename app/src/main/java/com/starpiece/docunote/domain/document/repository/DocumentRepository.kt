package com.starpiece.docunote.domain.document.repository

import com.starpiece.docunote.domain.document.body.BodyOrigins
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
 * 제공 연산:
 * - 새 문서 생성
 * - `.dnote` 컨테이너에서 문서 로드
 * - 문서를 `.dnote` 컨테이너로 저장
 * - `.dnote` 파일 삭제
 *
 * 단일 문서 I/O 만 다룬다 — 여러 문서 목록 관리·인덱스·썸네일은
 * [com.starpiece.docunote.domain.library.repository.LibraryRepository] 가 이 위에서 제공한다.
 *
 * 취소: 모든 연산은 코루틴 취소를 문서 예외로 바꾸지 않고 `CancellationException` 으로
 * 호출자에게 넘긴다. 쓰기 · 교체가 이미 끝난 뒤 관측된 취소도 취소로 나가므로, 저장을 부른 쪽은
 * 취소를 "저장하지 않았다" 로 다룬다(ADR-0052) — 실패로 기록하지 않는다.
 *
 * 구현체:
 * - LocalDocumentRepository: 로컬 파일 시스템 기반 구현
 *
 * @see Document
 * @see com.starpiece.docunote.data.repository.LocalDocumentRepository
 */
interface DocumentRepository {

    /**
     * 새 문서 생성
     *
     * 기본 구조(Document → Page → Paragraph → Run)를 가진
     * 빈 문서를 생성합니다.
     *
     * 생성된 문서 구조:
     * ```
     * Document (id: auto-generated)
     * └── Page (id: auto-generated, pageSettings: A4 기본값)
     *     └── Paragraph (id: auto-generated, format: 기본값)
     *         └── Run (id: auto-generated, text: "", format: 기본값)
     * ```
     *
     * @return 기본 구조를 가진 새 Document 객체
     *
     * 예시:
     * ```kotlin
     * val document = repository.createDocument()
     * // 즉시 유효한 문서 구조를 가짐 (외부 검증기 사용)
     * com.starpiece.docunote.domain.document.validation.DocumentValidator.validate(document)
     * ```
     */
    suspend fun createDocument(): Document

    /**
     * 파일에서 문서 열기
     *
     * 지정된 경로의 `.dnote` 컨테이너(ZIP: mimetype / media / document.json / manifest.json)를
     * 읽어 문서 값과 그 원본 본문 저장소를 한 쌍으로 돌려줍니다. 문서 값의 획 · 이미지 element 는
     * 원본 키만 가지며, 원본은 돌려받은 [OpenedDocument.bodies] 에서만 찾을 수 있습니다.
     * 닫는 책임은 받은 쪽에 있습니다.
     *
     * @param path `.dnote` 파일 절대 경로 (예: "filesDir/library/{id}.dnote")
     * @return 열린 문서 — 문서 값과 그 본문 저장소
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws InvalidDocumentException 파일 형식이 올바르지 않거나 검증 실패
     * @throws DeserializationException 역직렬화 중 오류 발생
     * @throws IOException 파일 읽기 실패
     *
     * 예시:
     * ```kotlin
     * try {
     *     repository.openDocument("/path/to/item.dnote").use { opened ->
     *         // opened.document · opened.bodies
     *     }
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
    suspend fun openDocument(path: String): OpenedDocument

    /**
     * Library 단발 연산(PDF · 썸네일 · 이름 변경 · Import 검증)용 열기 — [openDocument] 와 같되, 돌려받은 저장소는 읽은 원본을
     * 남기지 않는다(필요한 원본을 그때그때 읽어 돌려준다). 닫는 책임은 받은 쪽에 있습니다.
     *
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws InvalidDocumentException 검증 실패
     * @throws DeserializationException 역직렬화 중 오류 발생
     * @throws IOException 파일 읽기 실패
     */
    @Throws(
        FileNotFoundException::class,
        InvalidDocumentException::class,
        DeserializationException::class,
        IOException::class
    )
    suspend fun openForOperation(path: String): OpenedDocument

    /**
     * 문서를 파일로 저장
     *
     * Document 객체를 지정된 경로에 `.dnote` 컨테이너(ZIP)로 직렬화하여 저장합니다.
     *
     * 저장 전 문서 검증:
     * - 최소 1개 이상의 섹션 필요
     * - 각 섹션에 최소 1개 이상의 단락 필요
     * - 모든 요소가 유효해야 함
     *
     * @param document 저장할 Document 객체
     * @param origins [document] 의 획 · 이미지 원본 출처 — [document] 와 한 쌍인 저장소. 메모리에 있는 원본은 부호화해 쓰고, 옛
     *   컨테이너에만 있는 원본은 그 바이트를 옮겨 쓴다. 이 연산은 저장소를 새 파일에 다시 묶지 않는다(호출자 몫)
     * @param path 저장 경로 (절대 경로, 예: "/path/to/item.dnote")
     * @throws InvalidDocumentException 문서 검증 실패 (유효하지 않은 구조)
     * @throws SerializationException 직렬화 중 오류 발생 (입출력 실패는 포함하지 않는다)
     * @throws InsufficientStorageException 쓰기 · 동기화가 저장 공간 부족으로 실패 — 실제 쓰기 실패를
     *   판별한 결과이며, 공간이 충분한 저장은 이 예외로 실패하지 않는다
     * @throws IOException 그 밖의 파일 쓰기 · 동기화 · 이동 실패
     *
     * 예시:
     * ```kotlin
     * val document = Document.createEmpty()
     * // ... 문서 편집 ...
     * try {
     *     repository.saveDocument(document, origins, "/path/to/item.dnote")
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
    suspend fun saveDocument(document: Document, origins: BodyOrigins, path: String)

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
     *     repository.deleteDocument("/path/to/item.dnote")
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
