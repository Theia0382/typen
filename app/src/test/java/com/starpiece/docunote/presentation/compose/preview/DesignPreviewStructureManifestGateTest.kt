package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [DesignPreviewChromeMockupGenerator.stageContent] 산출물의 구조 완전성(패널·섹션 자체가
 * 빠지는 부재 결함)을 required-set manifest(class → 개수)로 검증한다.
 *
 * [DesignPreviewChromeMockupGeneratorTest] 는 chrome 목업의 라벨·좌표·팔레트 등 콘텐츠 충실도를
 * 다루고, `EditorAppBarMockupParityTest` 는 AppBar 콘텐츠·기하를 다룬다 — 본 파일은
 * 그 사이에 낀 구조적 부재를 전담한다(SRP).
 *
 * required-set 은 실 산출물 실측 표를 원천으로 한 손전사 독립 리터럴이다 — 생성기 상수·순회를
 * 재유도하지 않는다.
 *
 * 입력은 [DesignPreviewChromeMockupGenerator.stageContent](variant 당 1회)다 — `generate()` 전체는
 * Light/Dark 중복 emit 이라 리터럴 개수가 2배로 오염되므로 스코프에서 배제한다. 갤러리 2섹션은
 * chrome 화면 구조가 아니므로 대상에서 제외한다.
 */
class DesignPreviewStructureManifestGateTest {

    /**
     * required-set 은 프로파일 불변이다(chrome-card=3 유지) — 밀도 5세트 전건에서
     * 구조가 동일한지 이 목록을 순회해 확인한다(단일 BASE 인스턴스만으로는 다른 4개 세트의
     * 구조 회귀를 놓친다).
     */
    private val chromeMockups = DesignPreviewProfile.DISPLAY_PROFILES.map { DesignPreviewChromeMockupGenerator(it) }

    /**
     * class 속성 내 임의 위치의 [token] 완전 일치 출현 수 — 1순위 전용 카운터와 달리
     * 2순위 클래스(`class="chrome-panel chrome-thumb"`)를 계수한다. 부분 문자열 오계수 없음
     * (`chrome-tab` 은 `chrome-tab--active` 와 불일치 — 공백 분리 완전 일치이기 때문).
     */
    private fun String.countClassTokenAnywhere(token: String): Int =
        Regex("""class="([^"]*)"""").findAll(this)
            .sumOf { m -> m.groupValues[1].split(' ').count { it == token } }

    private fun violationsFor(content: String, label: String, requiredSet: Map<String, Int>): List<String> =
        requiredSet.mapNotNull { (className, expected) ->
            val actual = content.countClassTokenAnywhere(className)
            if (actual != expected) "$label.$className: expected=$expected actual=$actual" else null
        }

    // ===== T1 — pre-fix RED 관측 대상 행 (group-toolbar 9변형) =====

    @Test
    fun `T1 group-toolbar 9변형이 required-set을 만족한다`() {
        val requiredSet = mapOf(
            "chrome-statusbar" to 1,
            "chrome-appbar" to 1,
            "chrome-thumb" to 1,
            "chrome-canvas" to 1,
            "chrome-toolbar" to 1,
            "chrome-tab" to 4
        )
        val toolbarVariants = listOf(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_HIGHLIGHTER,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_ERASER,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_SOLID_FILL,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_IMAGE_SELECTED,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_DEFAULT,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_CUSTOM_MARGIN
        )
        val violations = chromeMockups.flatMap { mockup ->
            toolbarVariants.flatMap { variant ->
                violationsFor(mockup.stageContent(variant), "${variant.name}", requiredSet)
            }
        }
        assertWithMessage("T1 위반 ${violations.size}건:\n${violations.joinToString("\n")}")
            .that(violations).isEmpty()
    }

    // ===== T2 — LIBRARY 계열 소급 =====

    @Test
    fun `T2 LIBRARY 계열이 required-set을 만족한다`() {
        val violations = chromeMockups.flatMap { mockup ->
            val libraryContent =
                mockup.stageContent(DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY)
            val libraryEmptyContent =
                mockup.stageContent(DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY_EMPTY)

            violationsFor(
                libraryContent,
                "LIBRARY",
                mapOf(
                    "chrome-statusbar" to 1,
                    "chrome-appbar" to 1,
                    "chrome-card" to 3,
                    "chrome-card-thumb" to 3,
                    "chrome-fab" to 1
                )
            ) + violationsFor(
                libraryEmptyContent,
                "LIBRARY_EMPTY",
                mapOf("chrome-statusbar" to 1, "chrome-appbar" to 1, "chrome-fab" to 1)
            )
        }
        assertWithMessage("T2 위반 ${violations.size}건:\n${violations.joinToString("\n")}")
            .that(violations).isEmpty()
    }

    // ===== T3 — OVERLAYS 소급 =====

    @Test
    fun `T3 OVERLAYS가 required-set을 만족한다`() {
        val violations = chromeMockups.flatMap { mockup ->
            val content =
                mockup.stageContent(DesignPreviewChromeMockupGenerator.ChromeStageVariant.OVERLAYS)
            violationsFor(
                content,
                "OVERLAYS",
                mapOf("chrome-dialog" to 3, "chrome-dialog-scrim" to 3, "chrome-snackbar" to 1, "chrome-menu" to 2)
            )
        }
        assertWithMessage("T3 위반 ${violations.size}건:\n${violations.joinToString("\n")}")
            .that(violations).isEmpty()
    }
}
