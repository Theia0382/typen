package com.starpiece.docunote.data.repository

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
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
 * FileManager와 DocumentSerializer를 조합하여 문서 CRUD를 제공합니다.
 *
 * MVP Phase 1 기능:
 * - JSON 기반 단순 구현
 * - 메모리 내 단일 문서 관리
 * - 기본 CRUD 연산
 *
 * Phase 2 추가:
 * - .docx 형식 지원
 * - 문서 캐싱 (메모리 최적화)
 * - 자동 저장 (Auto-save)
 * - 문서 목록 관리
 *
 * Phase 3 추가:
 * - 여러 문서 동시 관리
 * - 버전 히스토리
 * - 클라우드 동기화
 *
 * 의존성 주입:
 * ```kotlin
 * val fileManager = LocalFileManager(context)
 * val serializer = JsonDocumentSerializer()
 * val repository = LocalDocumentRepository(fileManager, serializer)
 * ```
 *
 * @param fileManager 파일 시스템 관리자
 * @param serializer 문서 직렬화기
 */
class LocalDocumentRepository(
    private val fileManager: FileManager,
    private val serializer: DocumentSerializer
) : DocumentRepository {

    /**
     * 새 문서 생성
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
     * 파일에서 문서 로드
     *
     * 지정된 경로의 파일을 읽어 Document 객체로 역직렬화합니다.
     * 역직렬화 후 문서 검증을 수행하여 무결성을 보장합니다.
     *
     * 로드 과정:
     * 1. 파일 존재 확인
     * 2. 파일 읽기 (바이트 배열)
     * 3. 역직렬화 (ByteArrayInputStream으로 어댑팅하여 Stream API 호출)
     * 4. 문서 검증 (validate())
     * 5. Document 객체 반환
     *
     * 본 시점에서는 FileManager가 ByteArray API만 지원하므로 ByteArrayInputStream으로
     * 임시 어댑팅합니다 (DOCUNOTE-125 FileManager Stream API 완료 시 제거).
     *
     * @param path 문서 파일 절대 경로
     * @return 로드된 Document 객체
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws InvalidDocumentException 문서 검증 실패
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

                // 2. 파일 읽기
                val data = fileManager.readFile(path)

                // 3. 역직렬화 (임시 어댑터: ByteArray → InputStream)
                // DOCUNOTE-125 완료 시 제거 예정 (FileManager Stream 지원 시 직접 Stream 전달)
                val document = try {
                    java.io.ByteArrayInputStream(data).use { input ->
                        serializer.deserialize(input)
                    }
                } catch (e: DeserializationException) {
                    throw e
                } catch (e: Exception) {
                    throw DeserializationException("Failed to deserialize document: $path", e)
                }

                // 4. 검증
                if (!document.validate()) {
                    throw InvalidDocumentException("Document validation failed: $path")
                }

                // 5. 반환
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
     * 문서를 파일로 저장
     *
     * Document 객체를 검증한 후 직렬화하여 파일에 저장합니다.
     *
     * 저장 과정:
     * 1. 문서 검증 (validate())
     * 2. 직렬화 (ByteArrayOutputStream으로 어댑팅하여 Stream API 호출)
     * 3. 파일 쓰기
     *
     * 본 시점에서는 FileManager가 ByteArray API만 지원하므로 ByteArrayOutputStream으로
     * 임시 어댑팅합니다 (DOCUNOTE-125 FileManager Stream API 완료 시 제거).
     *
     * @param document 저장할 Document 객체
     * @param path 저장 경로 (절대 경로)
     * @throws InvalidDocumentException 문서 검증 실패
     * @throws SerializationException 직렬화 실패
     * @throws InsufficientStorageException 저장 공간 부족
     * @throws IOException 파일 쓰기 실패
     */
    override suspend fun saveDocument(document: Document, path: String) {
        return withContext(Dispatchers.IO) {
            try {
                // 1. 문서 검증
                if (!document.validate()) {
                    throw InvalidDocumentException(
                        "Cannot save invalid document. " +
                                "Document must have at least one section with one paragraph. " +
                                "Document ID: ${document.id}"
                    )
                }

                // 2. 직렬화 (임시 어댑터: OutputStream → ByteArray)
                // DOCUNOTE-125 완료 시 제거 예정 (FileManager Stream 지원 시 직접 Stream 전달)
                val data = try {
                    java.io.ByteArrayOutputStream().use { output ->
                        serializer.serialize(document, output)
                        output.toByteArray()
                    }
                } catch (e: SerializationException) {
                    throw e
                } catch (e: Exception) {
                    throw SerializationException("Failed to serialize document: ${document.id}", e)
                }

                // 3. 파일 쓰기
                fileManager.writeFile(path, data)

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
     * 문서 파일 삭제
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
     * 문서 존재 여부 확인 (추가 유틸리티)
     *
     * 지정된 경로에 문서 파일이 존재하는지 확인합니다.
     * MVP Phase 1에는 포함되지 않지만 유용한 헬퍼 메서드입니다.
     *
     * @param path 확인할 파일 경로
     * @return 파일이 존재하면 true
     */
    suspend fun documentExists(path: String): Boolean {
        return fileManager.fileExists(path)
    }
}
