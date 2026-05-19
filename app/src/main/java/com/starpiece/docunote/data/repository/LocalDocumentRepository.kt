package com.starpiece.docunote.data.repository

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.InvalidDocumentException
import com.starpiece.docunote.domain.exception.IOException
import com.starpiece.docunote.domain.exception.SerializationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * DocumentRepository 로컬 구현
 *
 * Android 로컬 파일 시스템을 사용한 문서 저장소 구현입니다.
 * FileManager의 Stream API를 직접 사용하여 ByteArray 중간 적재 없이 atomic write/read를 수행합니다.
 *
 * # MVP Phase 1 기능
 * - JSON 기반 단순 구현
 * - 메모리 내 단일 문서 관리
 * - 기본 CRUD 연산
 *
 * # DOCUNOTE-125: Stream API 직접 사용 + Atomic Write
 *
 * - DOCUNOTE-122에서 도입한 ByteArrayInputStream/OutputStream 임시 어댑터 4곳을 모두 제거
 * - FileManager.writeAtomic / readStream 콜백 API 직접 호출
 * - 효과:
 *   - Atomic write 자동 적용 (사용자 데이터 보호)
 *   - ByteArray 중간 단계 제거 → 메모리 효과 회복 (큰 .dnote 파일 안전)
 *
 * # Phase 2 추가
 * - .docx 형식 지원
 * - 문서 캐싱 (메모리 최적화)
 * - 자동 저장 (Auto-save)
 * - 문서 목록 관리
 *
 * # Phase 3 추가
 * - 여러 문서 동시 관리
 * - 버전 히스토리
 * - 클라우드 동기화
 *
 * @param fileManager 파일 시스템 관리자 (Stream API)
 * @param serializer 문서 직렬화기
 */
class LocalDocumentRepository(
    private val fileManager: FileManager,
    private val serializer: DocumentSerializer
) : DocumentRepository {

    /**
     * 새 문서 생성.
     *
     * 기본 구조를 가진 빈 문서를 생성합니다.
     * Document.createEmpty()를 사용하여 최소 유효 구조를 보장합니다.
     *
     * 생성된 구조:
     * - Document (id: auto-generated)
     *   └── Section (id: auto-generated, pageSettings: A4 기본값)
     *       └── Paragraph (id: auto-generated, format: 기본값)
     *           └── Run (id: auto-generated, text: "", format: 기본값)
     *
     * @return 기본 구조를 가진 새 Document 객체
     */
    override suspend fun createDocument(): Document {
        return withContext(Dispatchers.Default) {
            Document.createEmpty()
        }
    }

    /**
     * 파일에서 문서 로드.
     *
     * 지정된 경로의 파일을 읽어 Document 객체로 역직렬화합니다.
     * 역직렬화 후 문서 검증을 수행하여 무결성을 보장합니다.
     *
     * 로드 과정:
     * 1. 파일 존재 확인
     * 2. FileManager.readStream으로 Stream 직접 역직렬화 (ByteArray 적재 없음)
     * 3. 문서 검증 ([DocumentValidator.validate], DOCUNOTE-151 Stage 4 — R-NEW1 회복)
     * 4. Document 객체 반환
     *
     * # DOCUNOTE-151 Stage 4 (R-NEW1 회복)
     *
     * v1 의 [Document]`.validate()` API 가 Domain Model v2 (DOCUNOTE-150) 에서 폐기되어
     * 외부 검증기 ([DocumentValidator.validate]) 로 교체되었습니다. 본 메서드의 검증
     * 호출 경로도 외부 검증기로 동기화 (Stage 7 의 호출 site 강제 정책 일치).
     *
     * - [DocumentValidator.validate] 는 first-fail 정책 — 첫 invariant 위반 시
     *   [DomainInvariantViolation] throw.
     * - 본 메서드는 [DomainInvariantViolation] 을 [InvalidDocumentException] 으로 wrap 하여
     *   기존 호출 site 의 catch 패턴을 보존 (계약 안정성).
     *
     * @param path 문서 파일 절대 경로
     * @return 로드된 Document 객체
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws InvalidDocumentException 문서 검증 실패 (관계 invariant 위반)
     * @throws DeserializationException 역직렬화 실패
     * @throws IOException 파일 읽기 실패
     */
    override suspend fun loadDocument(path: String): Document {
        return withContext(Dispatchers.IO) {
            try {
                // 1. 파일 존재 확인
                if (!fileManager.fileExists(path)) {
                    throw FileNotFoundException("Document not found: $path")
                }

                // 2. Stream 직접 역직렬화 (DOCUNOTE-125: ByteArray 어댑터 제거)
                val document = try {
                    fileManager.readStream(path) { input ->
                        serializer.deserialize(input)
                    }
                } catch (e: DeserializationException) {
                    throw e
                } catch (e: FileNotFoundException) {
                    throw e
                } catch (e: IOException) {
                    throw e
                } catch (e: Exception) {
                    throw DeserializationException("Failed to deserialize document: $path", e)
                }

                // 3. 검증 (DOCUNOTE-151 Stage 4 R-NEW1 회복: DocumentValidator 외부 검증기)
                try {
                    DocumentValidator.validate(document)
                } catch (e: DomainInvariantViolation) {
                    throw InvalidDocumentException(
                        "Document validation failed: $path (${e.invariantId}: ${e.message})",
                        e
                    )
                }

                // 4. 반환
                document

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
    }

    /**
     * 문서를 파일로 저장.
     *
     * Document 객체를 검증한 후 직렬화하여 파일에 저장합니다.
     *
     * 저장 과정:
     * 1. 문서 검증 ([DocumentValidator.validate], DOCUNOTE-151 Stage 4 — R-NEW1 회복)
     * 2. FileManager.writeAtomic으로 Stream 직접 직렬화 + Atomic Write (ByteArray 적재 없음)
     *
     * Atomic Write 정책 (DOCUNOTE-125):
     * - cache tmp 파일에 직렬화 후 사용자 path로 복사
     * - 직렬화 도중 실패 시 사용자 파일 미변경 (사용자 데이터 보호)
     *
     * # DOCUNOTE-151 Stage 4 (R-NEW1 회복)
     *
     * v1 의 [Document]`.validate()` API 가 Domain Model v2 (DOCUNOTE-150) 에서 폐기되어
     * 외부 검증기 ([DocumentValidator.validate]) 로 교체되었습니다. 본 메서드의 검증
     * 호출 경로도 외부 검증기로 동기화.
     *
     * @param document 저장할 Document 객체
     * @param path 저장 경로 (절대 경로)
     * @throws InvalidDocumentException 문서 검증 실패 (관계 invariant 위반)
     * @throws SerializationException 직렬화 실패
     * @throws InsufficientStorageException 저장 공간 부족
     * @throws IOException 파일 쓰기 실패
     */
    override suspend fun saveDocument(document: Document, path: String) {
        return withContext(Dispatchers.IO) {
            try {
                // 1. 문서 검증 (DOCUNOTE-151 Stage 4 R-NEW1 회복: DocumentValidator 외부 검증기)
                try {
                    DocumentValidator.validate(document)
                } catch (e: DomainInvariantViolation) {
                    throw InvalidDocumentException(
                        "Cannot save invalid document. " +
                                "Document ID: ${document.id} " +
                                "(${e.invariantId}: ${e.message})",
                        e
                    )
                }

                // 2. Stream 직접 직렬화 + Atomic Write (DOCUNOTE-125: ByteArray 어댑터 제거)
                try {
                    fileManager.writeAtomic(path) { output ->
                        serializer.serialize(document, output)
                    }
                } catch (e: SerializationException) {
                    throw e
                } catch (e: InsufficientStorageException) {
                    throw e
                } catch (e: IOException) {
                    throw e
                } catch (e: Exception) {
                    throw SerializationException("Failed to serialize document: ${document.id}", e)
                }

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
                fileManager.deleteFile(path)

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

    /**
     * 문서 존재 여부 확인 (추가 유틸리티).
     *
     * 지정된 경로에 문서 파일이 존재하는지 확인합니다.
     *
     * @param path 확인할 파일 경로
     * @return 파일이 존재하면 true
     */
    suspend fun documentExists(path: String): Boolean {
        return fileManager.fileExists(path)
    }
}
