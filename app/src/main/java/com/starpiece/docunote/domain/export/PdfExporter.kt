package com.starpiece.docunote.domain.export

import android.net.Uri
import com.starpiece.docunote.domain.document.model.Document

/**
 * Document → PDF 파일 출력 인터페이스 (DOCUNOTE-99).
 *
 * # 책임
 *
 * 메모리 [Document] 도메인 모델을 PDF 파일로 변환하여 SAF [Uri] 의
 * `OutputStream` 에 작성합니다. 호출자 (Repository / Editor / Library UI) 는 본
 * 인터페이스에만 의존하며, 구체 구현 (Android `PdfDocument`, 격리된 RenderingPipeline
 * 등) 은 알지 못합니다 (DIP).
 *
 * # 시각 동등성 (D4)
 *
 * `RenderingPipeline.renderDocumentOnly` 를 격리된 `PdfRenderingStack` 에서 호출하여
 * 화면 렌더링과 동일한 결과를 보장합니다. PDF 좌표계 차이 (DPI=72f, EMU→point 변환) 만
 * 존재하며, 텍스트 / 손글씨 / 도형 / 이미지 모두 화면과 동일한 위치·서식으로 출력됩니다.
 *
 * # 폰트 임베딩 (D9 / R1 자연 해소)
 *
 * `FontResolver` (DOCUNOTE-142) 가 PaintPool 에 주입되어, 앱 내장 NotoSansKR /
 * NotoSerifKR / NotoSansMono 가 디바이스 무관 동일하게 PDF 에 임베딩됩니다.
 * `Canvas.drawText` → PDF text object 변환 시 글리프가 자동 임베딩됩니다.
 *
 * # 페이지 분리 (D3)
 *
 * `LayoutEngineImpl.getPages()` 가 Section [com.starpiece.docunote.domain.document.model.PageSettings]
 * + 줄 단위 자동 분할을 처리합니다. 본 인터페이스 구현은 페이지별 startPage/finishPage
 * 만 담당합니다.
 *
 * # 정책 미지원 요소 (D13)
 *
 * - **도형 / 이미지**: `RenderingPipeline` 자동 통합 → PDF 에 자연 출력
 * - **수식**: Phase 3+ 도입 예정 (현재 미지원, MathElement 미존재)
 * - **선택 영역 / 커서**: `selection = null` → PDF 는 영속 콘텐츠만 출력
 *
 * # 스레드 / 예외 정책
 *
 * 구현체는 `Dispatchers.IO` 에서 실행되어야 하며 (suspend), 예외를 전파하지 않고
 * [Result.failure] 로 래핑해야 합니다. 호출자는 `result.isSuccess` 로 분기하여
 * Toast 등으로 사용자에게 안내합니다 (D6).
 *
 * # 사용 예
 *
 * ```kotlin
 * val pdfExporter: PdfExporter = ... // DI 주입
 * val result = pdfExporter.export(document, outputUri)
 * if (result.isSuccess) {
 *     Toast.makeText(context, "PDF 내보내기 완료", Toast.LENGTH_SHORT).show()
 * } else {
 *     Toast.makeText(context, "PDF 내보내기 실패", Toast.LENGTH_SHORT).show()
 * }
 * ```
 *
 * @see com.starpiece.docunote.data.export.PdfExporterImpl  Android PdfDocument 기반 구현
 * @see com.starpiece.docunote.data.export.PdfRenderingStackFactory  격리 렌더링 스택 팩토리
 * @see com.starpiece.docunote.data.serializer.pdf.PdfFormat  형식 상수 / EMU↔point 변환
 */
interface PdfExporter {

    /**
     * Document 를 PDF 로 출력합니다.
     *
     * # 동작
     *
     * 1. 첫 Section 의 PageSettings 기준 페이지 크기 결정 (EMU → point 변환)
     * 2. 격리된 PdfRenderingStack 생성 (FontResolver + PaintPool 격리)
     * 3. `layoutEngine.calculateLayout(document)` → `getPages()` 페이지 분리
     * 4. 페이지마다 `startPage` → `renderDocumentOnly` → `finishPage`
     * 5. SAF [outputUri] 의 OutputStream 으로 `pdfDocument.writeTo()` 작성
     *
     * # 예외 정책
     *
     * 본 메서드는 예외를 전파하지 않고 [Result.failure] 로 래핑합니다.
     * 호출자 (Repository / Editor / Library) 가 Toast 등으로 안내합니다 (D6).
     *
     * @param document 출력 대상 (이미 로드된 Document 도메인 모델)
     * @param outputUri SAF `CreateDocument("application/pdf")` 결과 URI
     * @return Result.success(Unit) 성공, Result.failure(throwable) 실패
     */
    suspend fun export(document: Document, outputUri: Uri): Result<Unit>
}
