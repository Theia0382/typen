package com.starpiece.docunote.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.fixtures.assertDisplayConservation
import com.starpiece.docunote.presentation.compose.screens.editor.EDITOR_SCOPE_QUALIFIER
import com.starpiece.docunote.presentation.compose.screens.editor.EditorDependencies
import com.starpiece.docunote.presentation.layout.fixtures.CanonicalDpiStackFixtures
import com.starpiece.docunote.presentation.layout.fixtures.LayoutChainDigest
import com.starpiece.docunote.presentation.rendering.assembly.RenderStackAssembler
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
 * 같은 [com.starpiece.docunote.domain.document.model.Document] 를 화면 조립(편집 scope)과 격리 조립(PDF · 썸네일)이
 * 각자 엔진으로 재-layout 했을 때, 그 `layoutDocument` chain 이 서로 같은 line 경계를 내는지
 * 검사하는 교차 매체 가드.
 *
 * # 왜 실제 조립을 쓰는가 (replica 금지)
 *
 * ① 화면은 실 Koin 그래프 위에서 scoped `EditorDependencies` factory 를 그대로 해상한다
 * ([com.starpiece.docunote.di.EditorScopeRelayoutAdoptionGuardTest] 동형 조립 — `koin.getOrCreateScope`
 * 로 editor scope 를 얻어 `parametersOf(document)` 로 해상). ② PDF 내보내기 · 썸네일 생성이 쓰는 격리 조립은 같은 Koin
 * 그래프의 [RenderStackAssembler] 로 [RenderStackAssembler.assembleIsolated] 를 부른다. 두 경로 모두 프로덕션 조립 그
 * 자체이며 공개 표면만 쓰므로, 측정/래스터 조립 방식이 바뀌어도 이 파일은 손대지 않는다.
 *
 * # 무엇을 잡는가
 *
 * 측정 Paint 풀이 매체 래스터 DPI 를 따르던 때에는 화면(160dpi 래스터)과 격리 조립(72dpi 래스터)이 서로 다른 DPI 로
 * 측정했다. 같은 200 자 단독 글리프 줄에서 72/160 DPI 사이 줄당 글자 수가 갈리므로('1' 61/62 · 'J' 66/68 · '가' 36/37)
 * ①↔② 의 `LayoutChainDigest` 가 불일치했고, 측정 풀이 정준 72 로 고정된 지금은 동등하다. 격리 조립을 두 번 부른 ②↔③ 은
 * 같은 조립 · 같은 문서라 언제나 동등하며, 이 대조 leg 가 동등해야 digest 비교 자체가 공허하지 않다는 근거가 된다.
 *
 * # 오라클
 *
 * [LayoutChainDigest] — 리터럴 기대값이 아니라 두 조립의 지문을 그대로 비교한다. 불일치
 * 시 [LayoutChainDigest.firstDifference] 가 첫 불일치 문단·line 인덱스·값을 실패 메시지에
 * 찍는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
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
        // ① 화면 — 실 Koin editor scope 조립 (래스터 160, mdpi qualifier).
        val koin = GlobalContext.get()
        scope = koin.getOrCreateScope("cross-media-guard-scope", EDITOR_SCOPE_QUALIFIER)
        val screenDeps: EditorDependencies = scope.get { parametersOf(document) }
        val screenEngine: LayoutEngine = screenDeps.layoutEngine
        val screenDigest = LayoutChainDigest.of(screenEngine, screenDeps.document)

        // ② 격리 조립 — PDF 내보내기 · 썸네일 생성이 쓰는 경로 (래스터 72).
        val assembler: RenderStackAssembler = koin.get()
        val isolatedStack = assembler.assembleIsolated(document)
        val isolatedDigest = LayoutChainDigest.of(isolatedStack.layoutEngine, isolatedStack.document)

        // ③ 격리 조립 한 번 더 — 대조 leg 용 독립 인스턴스.
        val secondIsolatedStack = assembler.assembleIsolated(document)
        val secondIsolatedDigest = LayoutChainDigest.of(secondIsolatedStack.layoutEngine, secondIsolatedStack.document)

        // 두 조립 각각 — 표시 경계 보존(I-LE3) + mid-paragraph overflow 전제.
        listOf(
            Triple("screen", screenEngine, screenDeps.document),
            Triple("isolated", isolatedStack.layoutEngine, isolatedStack.document),
        ).forEach { (label, engine, laidOutDocument) ->
            val parent = laidOutDocument.pages.first() as PermanentPage
            assertWithMessage(
                "$label 조립이 mid-paragraph overflow 를 만들지 못했다 (ephemeralPageIds empty)"
            ).that(parent.ephemeralPageIds).isNotEmpty()
            assertDisplayConservation(engine, laidOutDocument, parent)
        }

        // 인접 안전 대조 leg — ②↔③ 은 같은 조립 · 같은 문서라 항상 동등해야 한다. 이 leg 가 깨지면 digest 오라클 자체가
        // 신뢰할 수 없다는 뜻이다.
        assertWithMessage(
            "격리 조립 두 번의 chain 은 항상 동등해야 한다 (대조 leg). " +
                "첫 불일치: ${isolatedDigest.firstDifference(secondIsolatedDigest)}"
        ).that(isolatedDigest).isEqualTo(secondIsolatedDigest)

        // 본 청구 — 화면(래스터 160)↔격리 조립(래스터 72) 은 같은 측정 격자(정준 72)를 쓰므로 같은 line 경계를 내야 한다.
        assertWithMessage(
            "화면(160)↔격리 조립(72) chain 이 같은 line 경계를 내야 한다 (측정 격자 정준 72 공유). " +
                "첫 불일치: ${screenDigest.firstDifference(isolatedDigest)}"
        ).that(screenDigest).isEqualTo(isolatedDigest)
    }
}
