package com.starpiece.docunote.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.fixtures.assertDisplayConservation
import com.starpiece.docunote.presentation.export.PdfRenderingStackFactory
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.fixtures.CanonicalDpiStackFixtures
import com.starpiece.docunote.presentation.layout.fixtures.LayoutChainDigest
import com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import org.koin.core.scope.Scope
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 같은 [com.starpiece.docunote.domain.document.model.Document] 를 화면·PDF·썸네일 3 조립이
 * 각자 격자로 재-layout 했을 때, 그 `layoutDocument` chain 이 서로 같은 line 경계를 내는지
 * 검사하는 교차 매체 가드 (AC1 — G1).
 *
 * # 왜 세 조립을 실제로 조립하는가 (replica 금지)
 *
 * ① 화면은 실 Koin 그래프 위에서 scoped `EditorDependencies` factory 를 그대로 해상한다
 * ([com.starpiece.docunote.di.EditorScopeRelayoutAdoptionGuardTest] 동형 조립 — `koin.getOrCreateScope`
 * 로 editor scope 를 얻어 `parametersOf(document)` 로 해상). ② [PdfRenderingStackFactory.create]
 * ③ [ThumbnailRenderingStackFactory.create] 는 공개 API 를 그대로 호출한다. 세 경로 모두
 * 프로덕션 조립 그 자체이며, 정준 DPI 도입(S2) 뒤에도 이 파일은 무수정이다 — 세 조립 모두
 * 공개 API 표면만 쓰기 때문이다.
 *
 * # pre-fix RED 의 성격
 *
 * 정준 DPI 미도입 상태에서 화면(160dpi 래스터)과 PDF/썸네일(72dpi 래스터)은 서로 다른 DPI 의
 * `PaintPool` 로 측정까지 수행한다(현재 아키텍처는 측정 풀 = 래스터 풀). Iter02 Investigation
 * §3.1 이 같은 200 자 단독 글리프 줄에서 72/160 DPI 사이 줄당 글자 수가 갈리는 실측
 * ('1' 61/62 · 'J' 66/68 · '가' 36/37) 을 냈으므로, ①↔② 의 `LayoutChainDigest` 는 pre-fix 에서
 * 불일치해야 한다. ②↔③ 은 둘 다 72dpi 이므로 pre-fix·post-fix 모두 동등해야 하며, 이 대조
 * leg 가 GREEN 이어야 digest 비교 자체가 공허하지 않다는 근거가 된다.
 *
 * # 오라클
 *
 * [LayoutChainDigest] — 리터럴 기대값이 아니라 두 조립의 지문을 그대로 비교한다. 불일치
 * 시 [LayoutChainDigest.firstDifference] 가 첫 불일치 문단·line 인덱스·값을 실패 메시지에
 * 찍는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CrossMediaLayoutChainGuardTest : BaseTest() {

    private lateinit var scope: Scope

    @Before
    fun setUp() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // 아직 시작되지 않은 경우 무시
        }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext<Context>())
            modules(dataModule, domainModule, presentationModule, viewModelModule)
        }
    }

    @After
    fun tearDown() {
        if (::scope.isInitialized) {
            scope.close()
        }
        stopKoin()
    }

    @Test
    fun screenPdfThumbnailChainsAgreeOnLineBoundaries() {
        val document = CanonicalDpiStackFixtures.canonicalDpiDocument()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fontResolver = FontResolver(context.assets)

        // ① 화면 — 실 Koin editor scope 조립 (래스터 160, mdpi qualifier).
        val koin = GlobalContext.get()
        scope = koin.getOrCreateScope("cross-media-guard-scope", EDITOR_SCOPE_QUALIFIER)
        val screenDeps: EditorDependencies = scope.get { parametersOf(document) }
        val screenEngine: LayoutEngine = screenDeps.layoutEngine
        val screenDigest = LayoutChainDigest.of(screenEngine, screenDeps.document)

        // ② PDF — 공개 API (래스터 72).
        val pdfStack = PdfRenderingStackFactory(fontResolver, ImageByteSourceResolver.EMPTY).create(document)
        val pdfDigest = LayoutChainDigest.of(pdfStack.layoutEngine, pdfStack.document)

        // ③ 썸네일 — 공개 API (래스터 72).
        val thumbnailStack =
            ThumbnailRenderingStackFactory(fontResolver, ImageByteSourceResolver.EMPTY).create(document)
        val thumbnailDigest = LayoutChainDigest.of(thumbnailStack.layoutEngine, thumbnailStack.document)

        // 세 조립 각각 — 표시 경계 보존(I-LE3) + mid-paragraph overflow 전제.
        listOf(
            Triple("screen", screenEngine, screenDeps.document),
            Triple("pdf", pdfStack.layoutEngine, pdfStack.document),
            Triple("thumbnail", thumbnailStack.layoutEngine, thumbnailStack.document)
        ).forEach { (label, engine, laidOutDocument) ->
            val parent = laidOutDocument.pages.first() as PermanentPage
            assertWithMessage(
                "$label 조립이 mid-paragraph overflow 를 만들지 못했다 (ephemeralPageIds empty)"
            ).that(parent.ephemeralPageIds).isNotEmpty()
            assertDisplayConservation(engine, laidOutDocument, parent)
        }

        // 인접 안전 대조 leg — ②↔③ 은 같은 72dpi 이므로 정준화 여부와 무관하게 항상 동등해야
        // 한다. 이 leg 가 깨지면 digest 오라클 자체가 신뢰할 수 없다는 뜻이다.
        assertWithMessage(
            "PDF(72)↔Thumbnail(72) chain 은 같은 DPI 이므로 항상 동등해야 한다 (대조 leg). " +
                "첫 불일치: ${pdfDigest.firstDifference(thumbnailDigest)}"
        ).that(pdfDigest).isEqualTo(thumbnailDigest)

        // 본 청구 — 정준 DPI 미도입 상태에서는 화면(160)↔PDF(72) 가 서로 다른 측정 격자로
        // line 경계를 내므로 불일치한다 (pre-fix RED). S2 뒤에는 측정이 72 로 통일되어 GREEN.
        assertWithMessage(
            "화면(160)↔PDF(72) chain 이 같은 line 경계를 내야 한다 (정준 DPI 도입 전에는 실패 " +
                "예상 — RED 자체가 기대 증거다). 첫 불일치: ${screenDigest.firstDifference(pdfDigest)}"
        ).that(screenDigest).isEqualTo(pdfDigest)
    }
}
