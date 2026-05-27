package com.starpiece.docunote.di

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.export.PdfExporterImpl
import com.starpiece.docunote.presentation.export.PdfRenderingStackFactory
import com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator
import com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/**
 * Presentation Layer 의존성 모듈 (DOCUNOTE-147 D3)
 *
 * Presentation Layer 의 의존성을 Koin DI 로 정의합니다. PDF Export 등 시각 출력
 * 매체 관련 의존성이 본 모듈에 등록됩니다.
 *
 * # 분리 근거 (DOCUNOTE-147 D3)
 *
 * Layer 일관성 추구 — Presentation Layer 컴포넌트의 DI 등록을 [dataModule] 에서
 * 분리하여 모듈 위치 ↔ 아키텍처 Layer 의 응집성을 향상합니다.
 *
 * 본 이슈에서는 PDF Export 관련 의존성 (DOCUNOTE-99) 이 첫 등록 대상이며,
 * DOCUNOTE-149 Stage 6 (D4) 에서 Thumbnail Rendering (CanvasThumbnailGenerator,
 * ThumbnailRenderingStackFactory) 도 본 모듈로 이동되었습니다 — Cache (ThumbnailCache)
 * 는 Data Layer 잔존 (D3, 메타데이터 양방향 캐시 책임).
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
 *   ↑ bind
 * PdfExporterImpl (Presentation, single)
 *   └── PdfRenderingStackFactory (Presentation, single)
 *         ├── Context (androidContext)
 *         ├── Logger (DomainModule)
 *         └── FontResolver (ViewModelModule, single)
 * ```
 *
 * Koin 은 모든 모듈을 동시 등록 후 lazy 해결하므로 모듈 등록 순서는 무관합니다.
 * `LocalLibraryRepository` 의 `pdfExporter = get()` 가 본 모듈의
 * `single<PdfExporter>` 를 정상 발견합니다.
 */
val presentationModule = module {

    // ============================================================
    // PDF Export (DOCUNOTE-99 → DOCUNOTE-147 D3 Layer 이동)
    // ============================================================

    /**
     * PdfRenderingStackFactory (Singleton, DOCUNOTE-99 Stage 2 → DOCUNOTE-147 Layer 이동).
     *
     * PDF Export 시마다 격리된 RenderingPipeline 그래프를 생성하는 팩토리.
     * Editor 의 활성 RenderingPipeline 인스턴스 재사용을 회피하여 viewport / scale
     * 상태 오염을 방지합니다 (DOCUNOTE-135 §1.2 패턴 준용).
     *
     * 의존성:
     * - androidContext: PositionCalculator 의존성
     * - Logger (DomainModule 등록): PositionCalculatorImpl 의존성
     * - FontResolver (DOCUNOTE-142): PaintPool 의존성, 앱 내장 폰트 + fallback chain
     * - ImageByteSourceResolver (DOCUNOTE-174 D-174-8 = A, R-174-4 해소): ImageRendererImpl
     *   안 referenceKey → raw byte → Bitmap 디코딩 path 결선 (MediaBytesStore singleton)
     */
    single<PdfRenderingStackFactory> {
        PdfRenderingStackFactory(
            context = androidContext(),
            logger = get<Logger>(),
            fontResolver = get(),  // DOCUNOTE-142 Stage 3: PaintPool 의존성
            byteSourceResolver = get<ImageByteSourceResolver>(),  // DOCUNOTE-174 D-174-8: MediaBytesStore singleton
        )
    }

    /**
     * PdfExporter (Singleton, DOCUNOTE-99 Stage 2 → DOCUNOTE-147 D7 / UDQ-2 / D3).
     *
     * Document → PDF 변환을 담당하는 Domain interface 의 구현체. Android `PdfDocument`
     * API 와 격리된 [PdfRenderingStackFactory] 를 사용하여 화면과 시각적으로 동등한
     * 벡터 PDF 를 생성합니다 (D1, D4).
     *
     * # OutputStream 추상화 (DOCUNOTE-147 D7, Stage 1 적용)
     *
     * 본 구현체는 [java.io.OutputStream] 을 직접 수신합니다. 호출자
     * (LocalLibraryRepository.exportToPdfStream) 는 본 stream 을 그대로 위임받아 PdfExporter 에
     * 전달합니다. SAF Uri ↔ OutputStream 변환 (ContentResolver.openOutputStream + use block)
     * 책임은 다시 그 호출자 (Presentation Layer SAF launcher — LibraryScreen) 가 가집니다
     * (DOCUNOTE-149 Stage 5 D1).
     *
     * # Context 의존 제거 (DOCUNOTE-147 UDQ-2 Option A, Stage 1 적용)
     *
     * D7 적용 후 ContentResolver 사용이 사라져 Context ctor 인자가 불필요해졌습니다.
     * KISS / SRP 정합 강화를 위해 ctor 에서 제거되었습니다.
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
    // Thumbnail Rendering (DOCUNOTE-135 → DOCUNOTE-149 D4 후속)
    // ============================================================

    /**
     * ThumbnailRenderingStackFactory (Singleton, DOCUNOTE-135 Stage 1 Step 2 → DOCUNOTE-149 Stage 6 D4).
     *
     * Editor 의 활성 RenderingPipeline 인스턴스를 재사용하지 않도록 호출 시마다 격리된
     * 렌더링 스택을 생성하는 팩토리. Koin DSL 우회하여 직접 생성합니다 (DOCUNOTE-135 Planning §2.4).
     *
     * # Layer 이동 근거 (DOCUNOTE-149 D4)
     *
     * Document → Bitmap 변환은 Presentation Layer 의 시각 출력 책임 — Canvas / Paint
     * 등 Android UI primitive 의존이 본 Layer 정합. PdfRenderingStackFactory 패턴 (D3)
     * 과 동일.
     *
     * 의존성:
     * - androidContext: DPI / density 조회용
     * - Logger (DomainModule 등록): PositionCalculatorImpl 의존성
     * - FontResolver (DOCUNOTE-142): PaintPool 의존성, 앱 내장 폰트 + fallback chain
     * - ImageByteSourceResolver (DOCUNOTE-174 D-174-8 = A, R-174-4 해소): ImageRendererImpl
     *   안 referenceKey → raw byte → Bitmap 디코딩 path 결선 (MediaBytesStore singleton)
     */
    single<ThumbnailRenderingStackFactory> {
        ThumbnailRenderingStackFactory(
            context = androidContext(),
            logger = get<Logger>(),
            fontResolver = get(),  // DOCUNOTE-142 Stage 3: PaintPool 의존성
            byteSourceResolver = get<ImageByteSourceResolver>(),  // DOCUNOTE-174 D-174-8: MediaBytesStore singleton
        )
    }

    /**
     * ThumbnailGenerator (Singleton, DOCUNOTE-135 Stage 1 Step 3 → DOCUNOTE-149 Stage 6 D4).
     *
     * Document 의 첫 페이지를 WEBP_LOSSY q=85, 400×560 px 로 렌더링합니다 (DOCUNOTE-135 P1, P3, P9).
     * `withContext(Dispatchers.Default)` 로 컨텍스트 전환되므로 호출자 디스패처와 무관합니다.
     *
     * # Layer 이동 근거 (DOCUNOTE-149 D4)
     *
     * Bitmap 렌더링 책임은 Presentation Layer 정합 — Cache (ThumbnailCache) 만 Data Layer
     * 잔존 (D3). LocalLibraryRepository 는 Domain interface (ThumbnailGenerator) 에 의존하므로
     * Layer 이동에도 호출자 변경 0 (DIP 보존).
     */
    single<ThumbnailGenerator> {
        CanvasThumbnailGenerator(
            stackFactory = get(),
        )
    }
}
