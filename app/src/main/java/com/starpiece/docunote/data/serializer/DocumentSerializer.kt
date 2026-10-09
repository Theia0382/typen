package com.starpiece.docunote.data.serializer

import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.SerializationException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Document 직렬화/역직렬화 인터페이스
 *
 * Document 객체와 파일 형식 간의 변환을 추상화합니다.
 * 본 인터페이스는 Stream API 로 표현되지만, 현재 유일한 구현체
 * ([com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer])는 ZIP entry 마다
 * 바이트를 메모리에 전량 읽어 처리한다 — 점진적(streaming) 처리는 아니다.
 *
 * 구현체:
 * - DnoteDocumentSerializer: .dnote 형식 (Docunote 독자 ZIP 컨테이너, 유일한 구현체)
 *
 * `.docx` 등 다른 형식은 지원하지 않는다 (ADR-0004 — 자체 `.dnote` 포맷 채택).
 *
 * 자원 관리 계약:
 * - 본 인터페이스의 어떤 메서드도 전달받은 [InputStream]/[OutputStream]을 close 하지 않습니다.
 * - 호출자가 `use {}` 블록 또는 명시적 close()로 자원을 해제해야 합니다.
 * - 이 계약은 `kotlinx.serialization.json.Json.encodeToStream`/`decodeFromStream`의
 *   기본 동작 및 표준 Java I/O 관례와 일치합니다.
 *
 * @see Document
 * @see com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
 */
interface DocumentSerializer {

    /**
     * Document를 OutputStream으로 직렬화합니다.
     *
     * Document 객체를 파일 형식에 맞춰 [output] 스트림에 기록합니다.
     * 실제 인코딩 형식은 구현체가 결정합니다(현재 유일한 구현체는 `.dnote`).
     *
     * 자원 관리:
     * - 이 메서드는 [output] 스트림을 close 하지 않습니다.
     * - 호출자는 `use {}` 패턴 등으로 명시적으로 자원을 해제해야 합니다.
     * - 직렬화 도중 발생한 IOException은 그대로 전파됩니다.
     *
     * 예시:
     * ```kotlin
     * context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
     *     serializer.serialize(document, bodies, output)
     * }
     * ```
     *
     * @param document 직렬화할 Document 객체
     * @param bodies [document] 의 획 · 이미지 원본을 찾을 본문 저장소 — [document] 와 한 쌍인 저장소
     * @param output 직렬화 결과를 기록할 OutputStream (호출자가 close 책임)
     * @throws SerializationException 도메인 직렬화 실패 시 (예: 잘못된 Document 구조)
     * @throws IOException 스트림 쓰기 실패 시 (디스크 가득 참, URI 오류 등)
     */
    @Throws(SerializationException::class, IOException::class)
    fun serialize(document: Document, bodies: BodyLookup, output: OutputStream)

    /**
     * InputStream으로부터 Document를 역직렬화합니다.
     *
     * [input] 스트림에서 데이터를 읽어 Document 객체와 그 원본 본문 저장소를 한 쌍으로 복원합니다.
     * 실제 디코딩 형식은 구현체가 결정합니다.
     *
     * 자원 관리:
     * - 이 메서드는 [input] 스트림을 close 하지 않습니다.
     * - 호출자는 `use {}` 패턴 등으로 명시적으로 자원을 해제해야 합니다.
     * - 역직렬화 도중 발생한 IOException은 그대로 전파됩니다.
     *
     * 후처리:
     * - 구현체는 역직렬화 후 양방향 부모 참조 등 도메인 무결성을 복원해야 합니다.
     *
     * 예시:
     * ```kotlin
     * val opened = context.contentResolver.openInputStream(uri)?.use { input ->
     *     serializer.deserialize(input)
     * } ?: throw IOException("Failed to open input stream")
     * ```
     *
     * @param input 직렬화된 데이터를 제공하는 InputStream (호출자가 close 책임)
     * @return 열린 문서 — 복원된 Document 와 그 원본 본문 저장소 (닫는 책임은 받은 쪽)
     * @throws DeserializationException 역직렬화 실패 시 (잘못된 형식, 무결성 손상 등)
     * @throws IOException 스트림 읽기 실패 시
     */
    @Throws(DeserializationException::class, IOException::class)
    fun deserialize(input: InputStream): OpenedDocument
}
