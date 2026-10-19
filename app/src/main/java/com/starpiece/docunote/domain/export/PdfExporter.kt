package com.starpiece.docunote.domain.export

import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.Document
import java.io.OutputStream

/**
 * Document → PDF 파일 출력 인터페이스.
 *
 * # 책임
 *
 * 메모리 [Document] 도메인 모델을 PDF 로 변환하여 호출자가 제공한 [OutputStream] 에
 * 작성합니다. 호출자 (Library 저장소 구현 · Presentation 의 SAF 결선 컴포넌트) 는 본 인터페이스에만 의존하며,
 * 구체 구현 (Android `PdfDocument`, 격리된 RenderingPipeline 등) 은 알지 못합니다 (DIP).
 *
 * # Domain Layer 순수성
 *
 * 본 인터페이스는 `android.*` 패키지 의존이 없습니다. SAF [android.net.Uri] 해석과
 * 출력 스트림을 여는 일은 호출자 (Presentation 의 SAF 결선) 의 책임으로
 * 분리되어, Domain Layer 가 Android Framework 에 의존하지 않습니다 — KMP (Kotlin
 * Multiplatform) 전환 시 `java.io.OutputStream` 은 JVM 호환 기본 추상화입니다.
 *
 * # Stream 기반 직렬화 일관성
 *
 * `.dnote` 의 `kotlinx.serialization.encodeToStream(stream)` 패턴과 동일한 Stream 기반
 * 직렬화 추상화 — Docunote 전반의 일관 패턴입니다.
 *
 * # OutputStream 생명주기 (close 책임)
 *
 * 호출자가 [OutputStream] 을 획득하고 close 합니다 (try-with-resources / `use` 패턴
 * 권장). 본 인터페이스 구현은 `pdfDocument.writeTo(output)` 만 호출하며 stream 을
 * 직접 close 하지 않습니다 — double-close 위험을 회피합니다.
 *
 * # 시각 동등성
 *
 * 내보내기마다 격리 조립한 렌더 스택의 `RenderingPipeline.renderPage` 로 페이지마다 그려 화면
 * 렌더링과 동일한 결과를 보장합니다. PDF 좌표계 차이 (DPI=72f, EMU→point 변환) 만
 * 존재하며, 텍스트 / 손글씨 / 도형 / 이미지 모두 화면과 동일한 위치·서식으로 출력됩니다.
 *
 * # 폰트 임베딩
 *
 * `FontResolver` 가 PaintPool 에 주입되어, 앱 내장 NotoSansKR /
 * NotoSerifKR / NotoSansMono 가 디바이스 무관 동일하게 PDF 에 임베딩됩니다.
 * `Canvas.drawText` → PDF text object 변환 시 글리프가 자동 임베딩됩니다.
 *
 * # 페이지 분리
 *
 * 구현체가 획득하는 격리 렌더링 스택이 `layoutEngine.layoutDocument(document)` 로 재-layout 을
 * 수행해 그 스택의 문서(자동 생성된 [com.starpiece.docunote.domain.document.model.EphemeralPage]
 * chain 포함)를 유일한 렌더 대상으로 반환합니다 — Section
 * [com.starpiece.docunote.domain.document.model.PageSettings] + 줄 단위 자동 분할이 이렇게
 * 처리됩니다. 본 인터페이스 구현은 페이지별 startPage/finishPage 만 담당합니다.
 *
 * # 요소별 출력
 *
 * - **도형 / 이미지**: `RenderingPipeline` 자동 통합 → PDF 에 자연 출력
 * - **수식**: 수식(인라인 · 블록 수식 문단)은 텍스트 줄 안에서 저장된 조판 결과를 벡터(글리프 · 경로)로 — 결과가 없으면 자리 표지 텍스트
 * - **선택 영역 / 커서**: `selection = null` → PDF 는 영속 콘텐츠만 출력
 *
 * # 스레드 / 예외 정책
 *
 * 구현체는 `Dispatchers.IO` 에서 실행되어야 하며 (suspend), 예외를 전파하지 않고
 * [Result.failure] 로 래핑해야 합니다. 호출자는 `result.isSuccess` 로 성공을 가립니다 — 앱의 진입점(Editor PDF ·
 * Library PDF 내보내기)은 SAF 결선 컴포넌트가 출력 스트림 열기 · 결과 알림 · 실패 대상 처분을 맡습니다.
 *
 * # 사용 예
 *
 * ```kotlin
 * val pdfExporter: PdfExporter = ... // DI 주입
 * // 사용자가 기존 파일을 골라 덮어쓸 수 있으므로 잘라 내기 모드("wt")로 연다 — "w" 는 제공자에 따라
 * // 잘라 내지 않아 기존 파일의 꼬리 바이트가 남는다
 * contentResolver.openOutputStream(outputUri, "wt")?.use { stream ->
 *     val ok = pdfExporter.export(document, bodies, stream).isSuccess  // bodies = document 와 한 쌍인 원본 조회
 * }
 * ```
 *
 * @see com.starpiece.docunote.presentation.export.PdfExporterImpl  Android PdfDocument 기반 구현
 * @see com.starpiece.docunote.presentation.rendering.assembly.RenderStackAssembler  렌더 스택 조립 함수
 * @see com.starpiece.docunote.presentation.export.PdfFormat  형식 상수 / 래스터 DPI / 페이지 박스 환산
 */
interface PdfExporter {

    /**
     * Document 를 PDF 로 출력합니다 (OutputStream 추상화).
     *
     * # 동작
     *
     * 1. 격리된 렌더 스택 조립 (호출마다 새 인스턴스 그래프 · 새 이미지 비트맵 캐시) — 조립 안에서
     *    `layoutEngine.layoutDocument(document)` 로 재-layout 을 수행해, 그 스택의 문서를
     *    유일한 렌더 대상으로 반환한다 (페이지 분리 = 이 재-layout 산출의 page sequence)
     * 2. 페이지별 PageSettings 기준 페이지 크기 결정 (EMU → 정수 point 반올림)
     * 3. 페이지마다 그 페이지의 획 · 이미지 원본을 확보한 뒤 `startPage` → `renderPage` → `finishPage`
     *    (원본을 얻을 수 없으면 그 페이지를 시작하기 전에 실패해 [OutputStream] 에 아무것도 쓰지 않는다)
     * 4. `pdfDocument.writeTo(output)` 으로 호출자 제공 [OutputStream] 에 작성
     *
     * # OutputStream 생명주기
     *
     * 호출자가 [OutputStream] 을 획득하고 close 합니다 (try-with-resources / `use`
     * 패턴 권장). 본 메서드는 `pdfDocument.writeTo(output)` 만 호출하며 stream 을
     * 직접 close 하지 않습니다 — 표준 Stream API 관행 (생성자가 close 책임).
     *
     * # 예외 정책
     *
     * 본 메서드는 예외를 전파하지 않고 [Result.failure] 로 래핑합니다.
     * 호출자는 실패를 값으로 받습니다 — Library 저장소는 `false` 로 돌려주고, 사용자 알림은 SAF 결선 컴포넌트가 냅니다.
     *
     * @param document 출력 대상 (이미 로드된 Document 도메인 모델)
     * @param bodies [document] 의 획 · 이미지 원본을 찾을 본문 저장소 — [document] 와 한 쌍인 저장소. PDF 는 언제나
     *   원본으로 그린다(원본을 얻을 수 없으면 실패)
     * @param output 호출자가 미리 획득한 [OutputStream] (사용 후 호출자가 close 책임)
     * @return Result.success(Unit) 성공, Result.failure(throwable) 실패
     */
    suspend fun export(document: Document, bodies: BodyLookup, output: OutputStream): Result<Unit>
}
