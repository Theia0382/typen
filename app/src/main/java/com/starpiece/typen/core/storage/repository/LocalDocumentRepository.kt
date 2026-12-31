package com.starpiece.typen.core.storage.repository

import com.starpiece.typen.core.document.body.BodyOrigins
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.repository.DocumentRepository
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.validation.DocumentValidator
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.DocumentException
import com.starpiece.typen.core.document.exception.FileNotFoundException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.core.document.exception.IOException
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.storage.serializer.DocumentSerializer
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.FileOperationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * DocumentRepository 로컬 구현
 *
 * Android 로컬 파일 시스템을 사용한 문서 저장소 구현입니다.
 * 쓰기는 FileManager 의 원자 쓰기 스트림에 직렬화하고, 읽기는 파일을 직렬화기에 넘겨 임의 접근으로 연다.
 * 파일 연산의 실패([FileOperationException])는 [DocumentException.fromFileFailure] 로 문서 예외로 바꿔 내보낸다 — writer ·
 * reader 콜백이 던진 문서 예외는 파일 연산을 그대로 지나와 그대로 나간다.
 *
 * # 책임
 * - `.typen` 컨테이너(ZIP) 대상 CRUD 연산 (createDocument / openDocument / openForOperation / saveDocument /
 *   deleteDocument)
 * - 상태를 보유하지 않는다 — 호출마다 독립된 파일 I/O 만 수행한다. 여러 문서 목록 관리는
 *   `LibraryRepository` 가 이 위에서 제공한다
 *
 * # 열기와 닫기
 *
 * 연 문서는 3.x 판(Major 3 · 4)이면 파일 핸들을 쥔 세션 저장소를 갖는다 — 받은 쪽이 닫는다. 이 저장소는 연 뒤 검증 · 분류가 실패하거나 호출자가
 * 취소돼 돌려줄 값이 버려지면 연 문서를 닫고 던진다(핸들을 남기지 않는다).
 *
 * @param fileManager 파일 시스템 관리자
 * @param serializer 문서 직렬화기
 */
class LocalDocumentRepository(
 private val fileManager: FileManager,
 private val serializer: DocumentSerializer,
 private val validator: DocumentValidator = DocumentValidator.create(),
) : DocumentRepository {

 /**
 * 새 문서 생성.
 *
 * 기본 구조를 가진 빈 문서를 생성합니다.
 * Document.createEmpty()를 사용하여 최소 유효 구조를 보장합니다.
 *
 * 생성된 구조:
 * - Document (id: auto-generated)
 * └── Page (id: auto-generated, pageSettings: A4 기본값)
 * └── Paragraph (id: auto-generated, format: 기본값)
 * └── Run (id: auto-generated, text: "", format: 기본값)
 *
 * @return 기본 구조를 가진 새 Document 객체
 */
 override suspend fun createDocument(): Document {
 return withContext(Dispatchers.Default) {
 Document.createEmpty()
 }
 }

 /**
 * 파일에서 문서 열기.
 *
 * 지정된 경로의 파일을 읽어 Document 객체와 그 원본 본문 저장소로 역직렬화합니다.
 * 역직렬화 후 문서 검증을 수행하여 무결성을 보장합니다.
 *
 * 로드 과정:
 * 1. 파일 존재 확인
 * 2. FileManager.readFile 로 파일을 직렬화기에 넘겨 연다(편집 세션 모드 — 본문 저장소의 `load` 가 읽은 원본을 상주로 남긴다)
 * 3. 문서 검증 ([DocumentValidator.validate]) — 실패하면 연 문서를 닫고 던진다
 * 4. 열린 문서(문서 값 + 본문 저장소) 반환
 *
 * # 검증
 *
 * Document 검증은 외부 검증기 ([DocumentValidator.validate]) 로 수행한다.
 * [DocumentValidator.validate] 는 first-fail 정책 — 첫 invariant 위반 시
 * [DomainInvariantViolation] throw.
 *
 * # 위반의 실제 귀착 타입
 *
 * `.typen` 직렬화기 경유 로드에서 검증은 **역직렬화 내부에서 선행 수행**된다
 * ([com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer.open] 은
 * 도메인 위반을 wrap 하지 않고 raw 전파한다). 그 예외는 위 2단계의 `catch (e: Exception)`
 * 이 잡아 [DeserializationException] 으로 재포장하므로, 실제 호출자가 받는 타입은
 * [DeserializationException] 이고 [DomainInvariantViolation] 은 그 cause chain 에 보존된다.
 * `EditorScreenHost` 의 `formatLoadFailureReason` 이 이 chain 에서 `invariantId` 를 복원한다.
 *
 * 아래 3단계의 [InvalidDocumentException] 분기는 **검증을 스스로 수행하지 않는 다른
 * [com.starpiece.typen.core.storage.serializer.DocumentSerializer] 구현**을 위한 방어적 중복
 * (validate 2회)이다 — 현행 직렬화기 조합에서는 도달하지 않는다.
 *
 * @param path 문서 파일 절대 경로
 * @return 열린 문서 — 닫는 책임은 받은 쪽
 * @throws FileNotFoundException 파일이 존재하지 않는 경우
 * @throws DeserializationException 역직렬화 실패, 그리고 직렬화기가 선행 검증에서 던진
 * 문서 검증 실패 (cause chain 에 [DomainInvariantViolation] 보존)
 * @throws InvalidDocumentException 검증 미수행 직렬화기 조합에서의 문서 검증 실패 (방어 경로)
 * @throws IOException 파일 읽기 실패
 */
 override suspend fun openDocument(path: String): OpenedDocument = open(path, OpenMode.EDIT)

 /**
 * Library 단발 연산용 열기 — [openDocument] 와 같되 읽은 원본을 남기지 않는 저장소를 돌려준다.
 *
 * @throws FileNotFoundException 파일이 존재하지 않는 경우
 * @throws DeserializationException 역직렬화 실패(직렬화기의 선행 검증 실패 포함)
 * @throws InvalidDocumentException 검증 미수행 직렬화기 조합에서의 문서 검증 실패 (방어 경로)
 * @throws IOException 파일 읽기 실패
 */
 override suspend fun openForOperation(path: String): OpenedDocument = open(path, OpenMode.SINGLE_OPERATION)

 private suspend fun open(path: String, mode: OpenMode): OpenedDocument {
 // 연 문서 — 열린 뒤 취소되면 withContext 가 돌려줄 값을 버리므로(즉시 취소 보장) 받을 쪽이 없다. 그때 여기서 닫는다.
 var opened: OpenedDocument? = null
 try {
 return withContext(Dispatchers.IO) {
 try {
 // 1. 파일 존재 확인
 if (!fileManager.fileExists(path)) {
 throw FileNotFoundException("Document not found: $path")
 }

 // 2. 파일을 직렬화기로 연다
 val read = try {
 fileManager.readFile(path) { file ->
 serializer.open(file, mode).also { opened = it }
 }
 } catch (e: FileOperationException) {
 throw DocumentException.fromFileFailure(e)
 } catch (e: DeserializationException) {
 throw e
 } catch (e: FileNotFoundException) {
 throw e
 } catch (e: IOException) {
 throw e
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 throw DeserializationException("Failed to deserialize document: $path", e)
 }

 // 3. 검증 — 실패하면 연 문서(세션 핸들)를 닫고 던진다
 try {
 validator.validate(read.document)
 } catch (e: Throwable) {
 opened = null
 read.close()
 if (e is DomainInvariantViolation) {
 throw InvalidDocumentException(
 "Document validation failed: $path (${e.invariantId}: ${e.message})",
 e
 )
 }
 throw e
 }

 // 4. 반환
 read

 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 예외 타입별 처리
 when (e) {
 is FileNotFoundException,
 is InvalidDocumentException,
 is DeserializationException,
 is IOException -> throw e
 else -> throw IOException("Failed to load document: $path", e)
 }
 }
 }
 } catch (e: CancellationException) {
 opened?.close()
 throw e
 }
 }

 /**
 * 문서를 파일로 저장.
 *
 * Document 객체를 검증한 후 직렬화하여 파일에 저장합니다.
 *
 * 저장 과정:
 * 1. 문서 검증 ([DocumentValidator.validate])
 * 2. FileManager.writeAtomic으로 Stream 직접 직렬화 + Atomic Write (ByteArray 적재 없음)
 *
 * Atomic Write 정책:
 * - cache tmp 파일에 직렬화한 뒤 `Files.move` 로 목적지를 원자 교체 (rename)
 * - 직렬화 도중 실패 시 사용자 파일 미변경 (사용자 데이터 보호)
 *
 * # 검증
 *
 * Document 검증은 외부 검증기 ([DocumentValidator.validate]) 로 수행한다.
 *
 * @param document 저장할 Document 객체
 * @param origins [document] 의 획 · 이미지 원본 출처(메모리 원본은 부호화, 옛 컨테이너 원본은 옮겨 쓰기) — 저장소를 새 파일에
 *   다시 묶는 일은 호출자 몫
 * @param path 저장 경로 (절대 경로)
 * @throws InvalidDocumentException 문서 검증 실패 (관계 invariant 위반)
 * @throws SerializationException 직렬화기 자신의 직렬화 실패, 그리고 그 밖의 런타임 예외
 * @throws InsufficientStorageException 쓰기 · 동기화가 공간 부족으로 실패 (원자 쓰기가 판별 — ADR-0190)
 * @throws IOException 그 밖의 파일 쓰기 · 동기화 · 이동 실패
 */
 override suspend fun saveDocument(document: Document, origins: BodyOrigins, path: String) {
 return withContext(Dispatchers.IO) {
 try {
 // 1. 문서 검증
 try {
 validator.validate(document)
 } catch (e: DomainInvariantViolation) {
 throw InvalidDocumentException(
 "Cannot save invalid document. " +
 "Document ID: ${document.id} " +
 "(${e.invariantId}: ${e.message})",
 e
 )
 }

 // 2. Stream 직접 직렬화 + Atomic Write
 try {
 fileManager.writeAtomic(path) { output ->
 serializer.serialize(document, origins, output)
 }
 } catch (e: FileOperationException) {
 // 원자 쓰기 포트는 쓰기 · 동기화 실패를 공간 부족 · 입출력 실패로 분류해 내보낸다(ADR-0190) — 문서 예외로 바꾼다
 throw DocumentException.fromFileFailure(e)
 } catch (e: SerializationException) {
 throw e
 } catch (e: InsufficientStorageException) {
 throw e
 } catch (e: IOException) {
 throw e
 } catch (e: java.io.IOException) {
 // 이 갈래는 원자 쓰기 포트의 계약 밖 구현에 대한 방어다. 입출력 실패는 직렬화 오류가 아니다.
 throw IOException("Failed to write document: $path", e)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 throw SerializationException("Failed to serialize document: ${document.id}", e)
 }

 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 예외 타입별 처리
 when (e) {
 is InvalidDocumentException,
 is SerializationException,
 is InsufficientStorageException,
 is IOException -> throw e
 else -> throw IOException("Failed to save document: $path", e)
 }
 }
 }
 }

 /**
 * 문서 파일 삭제.
 *
 * 지정된 경로의 문서 파일을 삭제합니다.
 * 파일이 존재하지 않으면 FileNotFoundException을 발생시킵니다.
 *
 * 주의: 메모리에 로드된 Document 객체는 삭제되지 않습니다.
 *
 * @param path 삭제할 파일 경로 (절대 경로)
 * @throws FileNotFoundException 파일이 존재하지 않는 경우
 * @throws IOException 파일 삭제 실패
 */
 override suspend fun deleteDocument(path: String) {
 return withContext(Dispatchers.IO) {
 try {
 // 파일 존재 확인
 if (!fileManager.fileExists(path)) {
 throw FileNotFoundException("Document not found: $path")
 }

 // 파일 삭제
 try {
 fileManager.deleteFile(path)
 } catch (e: FileOperationException) {
 throw DocumentException.fromFileFailure(e)
 }

 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 예외 타입별 처리
 when (e) {
 is FileNotFoundException,
 is IOException -> throw e
 else -> throw IOException("Failed to delete document: $path", e)
 }
 }
 }
 }
}
