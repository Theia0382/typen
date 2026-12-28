package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 규칙마다 견본 앱([SampleCode])에서 정확히 손으로 적은 위반을 내는지 본다.
 *
 * 기대값은 규칙이 낸 집합 전체와 비교한다 — 어긴 견본을 놓쳐도, 지킨 견본(대조)을 위반으로 내도 실패한다. 견본 파일마다 무엇을
 * 어기고 무엇을 지키는지는 그 파일의 KDoc 에 있다.
 */
class ArchitectureRuleSamplesTest {

    private val code = SampleCode.model
    private val layout = SampleCode.layout()

    private fun linesOf(rule: ArchitectureRule): List<String> = rule.violations(code, layout).map { it.line }

    @Test
    fun `견본을 빠짐없이 읽는다`() {
        assertThat(code.files.map { it.path }).containsAtLeast("SampleEntry.kt", "doc/model/Note.kt", "beta/adapter/two/TwoAdapter.kt")
        assertWithMessage("빈 통과의 조짐").that(ScanCompleteness(code, layout).problems()).isEmpty()
    }

    @Test
    fun `module-dependency - 의존 표에 없는 모듈이나 진입점을 쓰면 위반이다`() {
        assertThat(linesOf(ModuleDependencyRule())).containsExactly(
            "beta/application/BetaNotes.kt -> di.SampleWiring",
            "beta/application/BetaNotes.kt -> doc.NoteSession",
        ).inOrder()
    }

    @Test
    fun `module-dependency - 견본의 의존 표에는 결함이 없다`() {
        assertThat(ModuleDependencyRule().tableProblems(code, layout)).isEmpty()
    }

    @Test
    fun `module-dependency - 순환과 쓰지 않는 의존은 표의 결함이다`() {
        val cyclic = SampleCode.layout(SampleCode.DEPENDENCIES + ("beta" to setOf("alpha")))
        assertThat(ModuleDependencyRule().tableProblems(code, cyclic))
            .containsExactly("순환: alpha -> beta -> alpha", "쓰지 않는 의존: beta -> alpha")

        val unused = SampleCode.layout(SampleCode.DEPENDENCIES + ("doc" to setOf("beta")))
        assertThat(ModuleDependencyRule().tableProblems(code, unused)).containsExactly("쓰지 않는 의존: doc -> beta")
    }

    @Test
    fun `module-root - 다른 모듈의 안쪽 · 다른 모듈의 하위 모듈 · 형제의 안쪽을 쓰면 위반이다`() {
        assertThat(linesOf(ModuleRootRule())).containsExactly(
            "alpha/di/AlphaWiring.kt -> beta.adapter.one.OneAdapter",
            "alpha/di/AlphaWiring.kt -> beta.adapter.two.TwoAdapter",
            "alpha/domain/AlphaRules.kt -> beta.domain.BetaRecord",
            "alpha/domain/AlphaRules.kt -> doc.layout.Measure",
            "doc/layout/domain/Layouter.kt -> doc.model.domain.NoteRules",
        ).inOrder()
    }

    @Test
    fun `root-content - 루트의 일반 클래스 · object · Composable 과 엔티티를 드러내는 루트 타입은 위반이다`() {
        assertThat(linesOf(RootContentRule())).containsExactly(
            "beta/BetaBadge.kt -> beta.BetaBadge",
            "beta/BetaDefault.kt -> beta.BetaDefault",
            "beta/BetaHelper.kt -> beta.BetaHelper",
            "beta/BetaLimits.kt -> beta.BetaLimits",
            "beta/BetaTools.kt -> beta.BetaTools",
            "doc/NoteSource.kt -> doc.NoteSource",
        ).inOrder()
    }

    @Test
    fun `entity-boundary - 추론된 타입으로 쓰는 것도 앱의 di 가 쓰는 것도 위반이다`() {
        assertThat(linesOf(EntityBoundaryRule())).containsExactly(
            "alpha/application/AlphaReader.kt -> doc.model.Note",
            "di/SampleWiring.kt -> doc.model.Note",
        ).inOrder()
    }

    @Test
    fun `layer-direction - 바깥 층과 Android 를 쓰는 안쪽 층은 위반이다`() {
        assertThat(linesOf(LayerDirectionRule())).containsExactly(
            "alpha/application/AlphaSetup.kt -> alpha.di.AlphaWiring",
            "beta/application/BetaPainter.kt -> android.graphics.Paint",
            "beta/domain/BetaRules.kt -> beta.adapter.two.TwoAdapter",
        ).inOrder()
    }

    @Test
    fun `adapter-isolation - 다른 어댑터를 쓰면 위반이다`() {
        assertThat(linesOf(AdapterIsolationRule())).containsExactly("beta/adapter/one/OneAdapter.kt -> beta.adapter.two.TwoAdapter")
    }

    @Test
    fun `global-object - 함수를 가진 object 를 쓰면 위반이고 const val 만 쓰는 것은 아니다`() {
        assertThat(linesOf(GlobalObjectRule())).containsExactly(
            "alpha/adapter/screen/AlphaScreen.kt -> beta.BetaDefault",
            "alpha/adapter/screen/AlphaScreen.kt -> beta.BetaTools",
        ).inOrder()
    }

    @Test
    fun `free-function - 다른 파일의 함수 · 확장 함수 · Composable · 계산하는 속성을 쓰거나 공개 최상위 인라인 함수를 두면 위반이다`() {
        assertThat(linesOf(FreeFunctionRule())).containsExactly(
            "alpha/adapter/screen/AlphaScreen.kt -> alpha.adapter.screen.AlphaBadge",
            "alpha/domain/AlphaCalc.kt -> alpha.domain.double",
            "alpha/domain/AlphaCalc.kt -> alpha.domain.half",
            "alpha/domain/AlphaCalc.kt -> alpha.domain.scaled",
            "alpha/domain/AlphaCalc.kt -> alpha.domain.triple",
            "alpha/domain/AlphaInline.kt -> alpha.domain.doubledInline",
            "alpha/domain/AlphaInline.kt -> alpha.domain.halfInline",
        ).inOrder()
    }

    @Test
    fun `di-container - 화면이 DI 컨테이너를 쓰면 위반이고 진입점은 아니다`() {
        assertThat(linesOf(DiContainerRule())).containsExactly("alpha/adapter/screen/AlphaScreen.kt -> org.koin")
    }

    @Test
    fun `preview-placement - 제품 소스의 미리보기는 import 하지 않고 써도 위반이다`() {
        assertThat(linesOf(PreviewPlacementRule())).containsExactly(
            "alpha/adapter/screen/AlphaPreview.kt -> androidx.compose.ui.tooling.preview",
            "alpha/adapter/screen/AlphaQualifiedPreview.kt -> androidx.compose.ui.tooling.preview",
        ).inOrder()
    }

    @Test
    fun `규칙 목록은 규칙 열을 이름이 겹치지 않게 담는다`() {
        val ids = ArchitectureRules().all.map { it.id }
        assertThat(ids).containsExactly(
            "module-dependency", "module-root", "root-content", "entity-boundary", "layer-direction",
            "adapter-isolation", "global-object", "free-function", "di-container", "preview-placement",
        )
    }
}
