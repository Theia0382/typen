package com.starpiece.docunote.di

import com.starpiece.docunote.application.notice.UserNotifier
import com.starpiece.docunote.domain.document.body.ImageLodEncoder
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.compose.navigation.ExternalOpenRequests
import com.starpiece.docunote.presentation.compose.screens.library.ThumbnailBitmapCache
import com.starpiece.docunote.presentation.export.PdfExporterImpl
import com.starpiece.docunote.presentation.export.PdfRenderingStackFactory
import com.starpiece.docunote.presentation.image.lod.BitmapImageLodEncoder
import com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator
import com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory
import com.starpiece.docunote.presentation.notice.ToastUserNotifier
import com.starpiece.docunote.presentation.saf.AndroidSafDocumentResolver
import com.starpiece.docunote.presentation.saf.SafDocumentResolver
import com.starpiece.docunote.presentation.saf.SafDocumentTransfers
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/**
 * Presentation Layer 의존성 모듈
 *
 * Presentation Layer 의 의존성을 Koin DI 로 정의합니다. PDF Export 등 시각 출력
 * 매체 관련 의존성이 본 모듈에 등록됩니다.
 *
 * # 분리 근거
 *
 * Layer 일관성 추구 — Presentation Layer 컴포넌트의 DI 등록을 [dataModule] 에서
 * 분리하여 모듈 위치 ↔ 아키텍처 Layer 의 응집성을 향상합니다.
 *
 * PDF Export 관련 의존성과 Thumbnail Rendering (CanvasThumbnailGenerator,
 * ThumbnailRenderingStackFactory)과 썸네일 비트맵 메모리 캐시(ThumbnailBitmapCache)가 본 모듈에 등록됩니다.
 *
 * # ViewModelModule 와의 차이
 *
 * - [viewModelModule]: ViewModel + ViewModel 내부 의존성 (FontResolver, PaintPool 등)
 * - [presentationModule]: 매체별 격리 렌더링 스택 + Repository 가 의존하는 Presentation 컴포넌트
 *
 * 향후 본 모듈이 비대화하면 ExportModule / ThumbnailModule 등으로 분리 검토 가능 (KISS / YAGNI).
 *
 * # 의존성 그래프
 *
 * ```
 * PdfExporter (Domain interface, single)
 * ↑ bind
 * PdfExporterImpl (Presentation, single)
 * └── PdfRenderingStackFactory (Presentation, single)
 * └── FontResolver (ViewModelModule, single)
 * ```
 *
 * Koin 은 모든 모듈을 동시 등록 후 lazy 해결하므로 모듈 등록 순서는 무관합니다.
 * `LocalLibraryRepository` 의 `pdfExporter = get()` 가 본 모듈의
 * `single<PdfExporter>` 를 정상 발견합니다.
 */
val presentationModule = module {

 // ============================================================
 // PDF Export
 // ============================================================

 /**
 * PdfRenderingStackFactory (Singleton).
 *
 * PDF Export 시마다 격리된 RenderingPipeline 그래프를 생성하는 팩토리.
 * Editor 의 활성 RenderingPipeline 인스턴스 재사용을 회피하여 viewport / scale
 * 상태 오염을 방지합니다
 *
 * 의존성:
 * - FontResolver: PaintPool 의존성, 앱 내장 폰트 + fallback chain
 *
 * 획 · 이미지 원본은 렌더 매체 문맥의 본문 조회가 운반하므로(PdfExporter.export 가 받은 저장소) 주입하지 않는다.
 */
 single<PdfRenderingStackFactory> {
 PdfRenderingStackFactory(
 fontResolver = get(), // PaintPool 의존성
 )
 }

 /**
 * PdfExporter (Singleton).
 *
 * Document → PDF 변환을 담당하는 Domain interface 의 구현체. Android `PdfDocument`
 * API 와 격리된 [PdfRenderingStackFactory] 를 사용하여 화면과 시각적으로 동등한
 * 벡터 PDF 를 생성합니다.
 *
 * # OutputStream 추상화
 *
 * 본 구현체는 [java.io.OutputStream] 을 직접 수신합니다. 호출자는 둘입니다 — Library 항목의 PDF
 * 내보내기는 LocalLibraryRepository.exportToPdfStream 이 받은 stream 을 그대로 넘기고, Editor 의 PDF
 * 내보내기는 SafDocumentTransfers.exportDocumentPdf 가 직접 부릅니다. SAF Uri ↔ OutputStream 변환
 * (출력 열기 + use block)은 두 경로 모두 SafDocumentTransfers 가 맡습니다.
 *
 *
 * # Context 의존 제거
 *
 * 본 구현체는 ContentResolver 를 사용하지 않으므로 Context ctor 인자를 받지 않습니다.
 * KISS / SRP 정합을 위한 구성입니다.
 *
 * 의존성:
 * - PdfRenderingStackFactory: 격리된 RenderingPipeline 생성
 */
 single<PdfExporter> {
 PdfExporterImpl(
 pdfRenderingStackFactory = get(),
 )
 }

 // ============================================================
 // Thumbnail Rendering
 // ============================================================

 /**
 * ThumbnailRenderingStackFactory (Singleton).
 *
 * Editor 의 활성 RenderingPipeline 인스턴스를 재사용하지 않도록 호출 시마다 격리된
 * 렌더링 스택을 생성하는 팩토리. Koin DSL 우회하여 직접 생성합니다
 *
 * # Layer 이동 근거
 *
 * Document → Bitmap 변환은 Presentation Layer 의 시각 출력 책임 — Canvas / Paint
 * 등 Android UI primitive 의존이 본 Layer 정합. PdfRenderingStackFactory 와 동일한 패턴입니다.
 *
 * 의존성:
 * - FontResolver: PaintPool 의존성, 앱 내장 폰트 + fallback chain
 *
 * 획 · 이미지 원본은 렌더 매체 문맥의 본문 조회가 운반하므로(ThumbnailGenerator.generate 가 받은 저장소) 주입하지 않는다.
 */
 single<ThumbnailRenderingStackFactory> {
 ThumbnailRenderingStackFactory(
 fontResolver = get(), // PaintPool 의존성
 )
 }

 /**
 * ThumbnailGenerator (Singleton).
 *
 * Document 의 첫 페이지를 WEBP_LOSSY q=85, 400×560 px 로 렌더링합니다
 * `withContext(Dispatchers.Default)` 로 컨텍스트 전환되므로 호출자 디스패처와 무관합니다.
 *
 * # Layer 이동 근거
 *
 * Bitmap 렌더링 책임은 Presentation Layer 정합. LocalLibraryRepository 는 Domain interface (ThumbnailGenerator) 에 의존하므로
 * Layer 이동에도 호출자 변경 0 (DIP 보존).
 */
 single<ThumbnailGenerator> {
 CanvasThumbnailGenerator(
 stackFactory = get(),
 )
 }

 /**
 * ImageLodEncoder (Domain port, single) — Bitmap 코덱으로 이미지 LOD 를 만드는 Presentation 구현.
 *
 * 소비자는 `.dnote` 읽기(Data 의 직렬화기 — 파일을 읽을 때 이미지 LOD 생성)와 이미지 배치 준비(ImageViewModel —
 * 고르는 순간 LOD 생성)다. 상태가 없어 앱 하나로 충분하다.
 */
 single<ImageLodEncoder> { BitmapImageLodEncoder() }

 /**
 * UserNotifier (Singleton)
 *
 * 연산 결과 알림 포트의 Toast 구현 — 애플리케이션 문맥이라 지금 보이는 화면 위에 뜬다. 알림 문면의 단일 위치다.
 */
 single<UserNotifier> { ToastUserNotifier(androidContext()) }

 /**
 * SafDocumentResolver · SafDocumentTransfers (Singleton)
 *
 * 문서 선택기 · 외부 열기 문서의 제공자 호출 경계와, 그 위의 가져오기 · 내보내기 결선. 진입점(Library 가져오기 · 두 내보내기 ·
 * 외부 열기 · Editor PDF)이 모두 결선 컴포넌트를 부르고, 연산은 앱 수명 실행기에서 끝까지 돈다.
 */
 single<SafDocumentResolver> { AndroidSafDocumentResolver(androidContext().contentResolver) }
 single { SafDocumentTransfers(get(), get(), get(), get(), get()) }

 /**
 * ExternalOpenRequests (Singleton)
 *
 * 외부 열기로 등재된 항목 id 의 앱 수명 대기열 — MainActivity 가 넣고 내비게이션 호스트가 연다.
 */
 single { ExternalOpenRequests() }

 /**
 * ThumbnailBitmapCache (Singleton)
 *
 * Library 카드 썸네일 비트맵의 메모리 LRU — 키에 썸네일 완료 시각을 넣어, 썸네일이 다시 만들어지면 옛 비트맵을 돌려주지
 * 않는다(저장소의 무효화 호출 없음).
 */
 single { ThumbnailBitmapCache() }
}
