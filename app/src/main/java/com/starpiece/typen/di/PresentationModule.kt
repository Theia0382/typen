package com.starpiece.typen.di

import com.starpiece.typen.document.ImageLodEncoder
import com.starpiece.typen.formula.adapter.typst.FormulaFontAssets
import com.starpiece.typen.formula.adapter.typst.FormulaFontSource
import com.starpiece.typen.formula.adapter.typst.TypstFormulaTypesetter
import com.starpiece.typen.formula.adapter.canvas.FormulaGlyphFonts
import com.starpiece.typen.formula.adapter.canvas.FormulaRendererImpl
import com.starpiece.typen.core.rendering.FormulaRenderer
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.image.ImageIntake
import com.starpiece.typen.core.rendering.image.intake.BitmapImageIntake
import com.starpiece.typen.core.rendering.image.lod.BitmapImageLodEncoder
import com.starpiece.typen.core.ui.notice.ToastUserNotifier
import com.starpiece.typen.core.ui.notice.UserNotifier
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.document.FormulaFontIdentity
import com.starpiece.typen.document.FormulaTypesetter
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.typen.presentation.compose.navigation.ExternalOpenRequests
import com.starpiece.typen.presentation.compose.screens.library.ThumbnailBitmapCache
import com.starpiece.typen.presentation.export.PdfExporterImpl
import com.starpiece.typen.presentation.library.thumbnail.CanvasThumbnailGenerator
import com.starpiece.typen.presentation.saf.AndroidSafDocumentResolver
import com.starpiece.typen.presentation.saf.SafDocumentResolver
import com.starpiece.typen.presentation.saf.SafDocumentTransfers
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.binds
import org.koin.dsl.module
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.ElementPagePlacement
import com.starpiece.typen.document.layout.ElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.ImageCropGeometry
import com.starpiece.typen.formula.adapter.typst.engine.TypstNativeBinding
import com.starpiece.typen.formula.adapter.typst.engine.FormulaRecordDecoder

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
 * 렌더 스택 조립 함수(RenderStackAssembler)와 PDF Export · Thumbnail Rendering(CanvasThumbnailGenerator), 썸네일 비트맵
 * 메모리 캐시(ThumbnailBitmapCache)가 본 모듈에 등록됩니다.
 *
 * # ViewModelModule 와의 차이
 *
 * - [viewModelModule]: ViewModel + ViewModel 내부 의존성 (FontResolver, 도형 · 이미지 엔진, 편집 비트맵 캐시, 편집 스코프 등)
 * - [presentationModule]: 렌더 스택 조립 함수 + 매체 출력 + Repository 가 의존하는 Presentation 컴포넌트
 *
 * 향후 본 모듈이 비대화하면 ExportModule / ThumbnailModule 등으로 분리 검토 가능 (KISS / YAGNI).
 *
 * # 의존성 그래프
 *
 * ```
 * PdfExporter (Domain interface, single)
 * ↑ bind
 * PdfExporterImpl (Presentation, single)
 * └── RenderStackAssembler (Presentation, single)
 *     ├── FontResolver (ViewModelModule, single)
 *     └── Logger (DomainModule, single)
 * ```
 *
 * Koin 은 모든 모듈을 동시 등록 후 lazy 해결하므로 모듈 등록 순서는 무관합니다.
 * `LocalLibraryRepository` 의 `pdfExporter = get()` 가 본 모듈의
 * `single<PdfExporter>` 를 정상 발견합니다.
 */
val presentationModule = module {

 // ============================================================
 // Render Stack Assembly
 // ============================================================

 /**
 * RenderStackAssembler (Singleton).
 *
 * 렌더 스택 조립의 유일한 자리 — 편집 스코프 · PDF 내보내기 · 썸네일 생성이 모두 이 인스턴스로 스택을 만든다.
 * 상태가 없고(폰트 해석기 · 로거만 쥔다) 호출마다 새 인스턴스 그래프를 만든다.
 *
 * 의존성:
 * - FontResolver: 측정 · 래스터 Paint 풀의 앱 내장 폰트 해석 (ViewModelModule single)
 * - Logger: 레이아웃 엔진 진단 로그 (DomainModule single)
 * - FormulaFontIdentity: 수식 저장 결과의 유효 판정 기준 폰트 digest (아래 수식 폰트 원천 single)
 * - FormulaRenderer: 텍스트 렌더러가 수식 결과를 그리는 sub-renderer (아래 single)
 * - ImageCropGeometry: 이미지 렌더러의 자르기 산식 (아래 single)
 */
 single {
 RenderStackAssembler(
 fontResolver = get(),
 logger = get(),
 formulaFonts = get(),
 formulaRenderer = get(),
 cropGeometry = get(),
 )
 }

 // ============================================================
 // Element Geometry
 // ============================================================

 /**
 * 도형 · 이미지 산식 (Singleton) — 상태가 없어 앱 수명 인스턴스 하나를 모두가 쓴다.
 *
 * - ElementPagePlacement: 페이지 안 배치 · 벽 규칙 · 끌기 한도 (요소 변형 제어 · 올가미 · 클립보드 · 이미지 배치)
 * - ImageCropGeometry: 이미지 자르기 (요소 변형 제어 · 렌더 조립의 이미지 렌더러)
 * - ElementPageTranslation: element 를 페이지 안으로 들이기 (편집 엔진의 용지 변경 · 도형 그리기 확정)
 */
 single<ElementPagePlacement> { DefaultElementPagePlacement() }
 single<ImageCropGeometry> { DefaultImageCropGeometry() }
 single<ElementPageTranslation> { DefaultElementPageTranslation() }

 // ============================================================
 // Formula
 // ============================================================

 /**
 * 수식 엔진 World 폰트 원천 (Singleton) — 앱 자산의 수식 폰트 · 본문 폰트 바이트와 그 digest.
 *
 * 한 인스턴스가 [FormulaFontSource](조판 어댑터가 결과 키에 싣는 digest)와 [FormulaFontIdentity](레이아웃이 저장 결과의
 * 유효를 가르는 digest)로 함께 쓰인다 — 두 값이 같은 lazy 값이어야 저장 결과가 유효로 읽힌다.
 */
 single { FormulaFontAssets(androidContext().assets) } binds arrayOf(FormulaFontSource::class, FormulaFontIdentity::class)

 /** 수식 글리프 폰트 (Singleton) — 수식 엔진에 등록한 폰트와 같은 자산의 [android.graphics.fonts.Font], 처음 쓸 때 만든다. */
 single { FormulaGlyphFonts(androidContext().assets) }

 /** 수식 렌더러 (Singleton) — 상태가 없어 화면 · PDF · 썸네일이 함께 쓴다. */
 single<FormulaRenderer> { FormulaRendererImpl(get()) }

 /**
 * 수식 조판 포트 (Singleton) — typst 엔진 어댑터. 엔진 작업자 · World 를 앱 수명 동안 한 곳이 소유한다(첫 요청에 적재).
 * 소비자: 편집 엔진(글자 크기 서식의 명령 안 재조판) · 편집 화면 열기의 결과 채움 · 수식 편집 패널(미리보기 단계 조판) ·
 * 붙여넣기 준비의 조각 결과 채움.
 */
 single<FormulaTypesetter> {
 TypstFormulaTypesetter(
 fonts = get(),
 logger = get(),
 timeoutMillis = TypstFormulaTypesetter.DEFAULT_TIMEOUT_MILLIS,
 engine = TypstNativeBinding(),
 decoder = FormulaRecordDecoder(),
 )
 }

 // ============================================================
 // PDF Export
 // ============================================================

 /**
 * PdfExporter (Singleton).
 *
 * Document → PDF 변환을 담당하는 Domain interface 의 구현체. Android `PdfDocument`
 * API 와 [RenderStackAssembler] 의 격리 조립 스택을 사용하여 화면과 시각적으로 동등한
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
 * - RenderStackAssembler: 내보내기마다 격리 조립한 렌더 스택 (획 · 이미지 원본은 export 가 받은 저장소가 매체 문맥으로 운반)
 */
 single<PdfExporter> {
 PdfExporterImpl(
 renderStackAssembler = get(),
 )
 }

 // ============================================================
 // Thumbnail Rendering
 // ============================================================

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
 *
 * 의존성:
 * - RenderStackAssembler: 생성마다 격리 조립한 렌더 스택 (획 · 이미지 원본은 generate 가 받은 저장소가 매체 문맥으로 운반)
 */
 single<ThumbnailGenerator> {
 CanvasThumbnailGenerator(
 renderStackAssembler = get(),
 )
 }

 /**
 * ImageLodEncoder (Domain port, single) — Bitmap 코덱으로 이미지 LOD 를 만드는 Presentation 구현.
 *
 * 소비자는 `.typen` 읽기(Data 의 직렬화기 — 파일을 읽을 때 이미지 LOD 생성)와 이미지 배치 준비(ImageViewModel —
 * 고르는 순간 LOD 생성)다. 상태가 없어 앱 하나로 충분하다.
 */
 single<ImageLodEncoder> { BitmapImageLodEncoder() }

 /**
 * ImageIntake (Domain port, single) — 고른 이미지 바이트의 형식을 판별하고 PNG · JPEG · WebP 밖의 형식을 다시 부호화하는
 * Presentation 구현. 소비자는 이미지 배치 준비(ImageViewModel)다. 상태가 없어 앱 하나로 충분하다.
 */
 single<ImageIntake> { BitmapImageIntake() }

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
