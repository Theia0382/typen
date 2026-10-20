package com.starpiece.docunote.data.serializer

import com.starpiece.docunote.domain.document.body.BodyOrigins
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.SerializationException
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Document 직렬화/역직렬화 인터페이스
 *
 * Document 객체와 파일 형식 간의 변환을 추상화합니다. 쓰기는 스트림으로, 읽기는 파일로 한다 — 읽기는 컨테이너 항목을 필요할 때
 * 골라 읽는(임의 접근) 열린 문서를 돌려주기 때문이다.
 *
 * 구현체:
 * - DnoteDocumentSerializer: .dnote 형식 (Docunote 독자 ZIP 컨테이너, 유일한 구현체)
 *
 * `.docx` 등 다른 형식은 지원하지 않는다 (ADR-0004 — 자체 `.dnote` 포맷 채택).
 *
 * 자원 관리 계약:
 * - [serialize] 는 전달받은 [OutputStream] 을 close 하지 않습니다 — 호출자가 해제합니다.
 * - [open] 이 돌려준 [OpenedDocument] 는 그 파일의 핸들을 쥘 수 있다 — 받은 쪽이 닫는다.
 *
 * @see Document
 * @see com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
 */
interface DocumentSerializer {

    /**
     * Document 를 [output] 에 직렬화합니다 — 현행 `.dnote` 형식.
     *
     * 획 · 이미지 원본은 [origins] 에서 얻는다 — 메모리에 있으면 부호화해 쓰고, 옛 컨테이너에만 있으면 그 바이트를 옮겨 쓴다.
     *
     * @param document 직렬화할 Document 객체
     * @param origins [document] 의 획 · 이미지 원본 출처 — [document] 와 한 쌍인 저장소
     * @param output 직렬화 결과를 기록할 OutputStream (호출자가 close 책임)
     * @throws SerializationException 도메인 직렬화 실패 시 (예: 잘못된 Document 구조)
     * @throws IOException 스트림 쓰기 실패 시 (디스크 가득 참, URI 오류 등)
     */
    @Throws(SerializationException::class, IOException::class)
    fun serialize(document: Document, origins: BodyOrigins, output: OutputStream)

    /**
     * [file] 을 열어 문서와 그 원본 본문 저장소의 한 쌍을 돌려줍니다 — 2.x 는 전체를 읽어 모든 원본을 메모리에 고정하고, 3.x 판(Major 3 · 4)은
     * 구조 · LOD 만 읽고 원본은 필요할 때 항목 단위로 읽는다.
     *
     * @param file 열 파일
     * @param mode 원본을 읽은 뒤 남길지 — [OpenMode]
     * @return 열린 문서 (닫는 책임은 받은 쪽)
     * @throws DeserializationException 역직렬화 실패 시 (잘못된 형식, 무결성 손상 등)
     * @throws IOException 파일 읽기 실패 시
     */
    @Throws(DeserializationException::class, IOException::class)
    fun open(file: File, mode: OpenMode): OpenedDocument
}

/** 열린 문서의 원본 저장소가 읽은 원본을 남길지. */
enum class OpenMode {

    /** 편집 세션 — 본문 저장소의 `load` 가 읽은 원본을 메모리에 상주로 남긴다(그 밖의 읽기는 남기지 않는다). */
    EDIT,

    /** Library 단발 연산(PDF · 썸네일 · 이름 변경 · Import 검증) — 읽은 원본을 돌려주기만 하고 남기지 않는다. */
    SINGLE_OPERATION,
}
