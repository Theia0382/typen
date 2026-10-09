package com.starpiece.docunote.domain.library.thumbnail

import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.Document
import java.io.File

/**
 * 썸네일 생성기 도메인 인터페이스
 *
 * # 책임
 *
 * [Document] 의 첫 페이지를 비트맵으로 렌더링하여 [outputFile] 에 저장한다.
 * 출력 포맷, 압축 품질, 해상도 등은 구현체의 책임이다.
 *
 * # 격리 정책
 *
 * 구현체는 Editor 의 활성 렌더링 인스턴스를 재사용해서는 안 되며, 호출 시마다 독립된
 * 렌더링 스택을 생성해야 한다 — viewport / screenSize / scale 오염 방지.
 *
 * # 실패 처리
 *
 * 모든 예외는 구현체가 catch 하여 `false` 로 반환하고, 로그를 남긴다.
 * 호출자는 단순 boolean 만 분기하면 된다 (lazy fallback 전략).
 *
 * # Threading
 *
 * `suspend` 함수로 정의되어 코루틴 컨텍스트에서 실행된다.
 * 구현체는 `Dispatchers.Default` 등 적절한 컨텍스트로 전환해야 한다.
 *
 * @see com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator
 */
interface ThumbnailGenerator {

    /**
     * [document] 의 첫 페이지를 [outputFile] 에 저장한다.
     *
     * 출력 디렉토리가 존재하지 않으면 자동 생성된다.
     * 기존 파일이 있으면 덮어쓴다.
     *
     * @param document 썸네일 소스 문서 (첫 페이지만 렌더링됨)
     * @param bodies [document] 의 획 · 이미지 원본을 찾을 본문 저장소 — 첫 페이지 원본으로 그린다
     * @param outputFile 출력 파일 경로 (확장자 정책은 구현체 따름)
     * @return 생성 성공 시 `true`, 실패 시 `false` (예외는 throw 하지 않음)
     */
    suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean
}
