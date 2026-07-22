package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [PreviewHtmlBoxParser] 자체의 정확성을 합성 HTML 스니펫(손제작 입력 + 손계산 기대값)으로
 * 검증한다 — 실 산출물([DesignPreviewHtmlGenerator.generate])에 의존하지 않는다(guard-first
 * containment 게이트가 소비할 파서 엔진의 독립 유닛 검증).
 */
class PreviewHtmlBoxParserTest {

    @Test
    fun `단일 행에 중첩된 subtree 를 정확히 부모-자식으로 복원한다`() {
        // preview/DesignPreviewChromeMockupGenerator.kt:794-801 의 appbar+icon-btn 단일 appendLine
        // 중첩 subtree 형태를 그대로 미러링한 합성 스니펫 — 개행이 전혀 없다.
        val html = "<div class=\"chrome-appbar\" style=\"top:0.00px;left:0.00px;width:100.00px;" +
            "height:64.00px;\">라이브러리<div class=\"chrome-icon-btn\" style=\"left:50.00px;" +
            "top:12.00px;width:40.00px;height:40.00px;\">X</div></div>"

        val boxes = PreviewHtmlBoxParser.parseBoxes(html)

        assertThat(boxes).hasSize(1)
        val appbar = boxes.single()
        assertThat(appbar.classes).contains("chrome-appbar")
        assertThat(appbar.geometry.left).isEqualTo(0.0)
        assertThat(appbar.geometry.top).isEqualTo(0.0)
        assertThat(appbar.children).hasSize(1)
        val iconBtn = appbar.children.single()
        assertThat(iconBtn.classes).contains("chrome-icon-btn")
        assertThat(iconBtn.geometry.left).isEqualTo(50.00)
        assertThat(iconBtn.geometry.top).isEqualTo(12.00)
        // 부모 조상 기하 1건 — appbar 자신의 기하와 정확히 일치(단일라인 중첩 경로의 조상 확인).
        assertThat(iconBtn.parentChain).containsExactly(appbar.geometry)
    }

    @Test
    fun `void br 태그는 예외 없이 무시되고 자식으로 기여하지 않는다`() {
        // preview/DesignPreviewChromeMockupGenerator.kt:922 의 다이얼로그 본문 <br> 대응.
        val html = "<div class=\"chrome-dialog\" style=\"left:10.00px;top:20.00px;" +
            "width:400.00px;\"><div class=\"chrome-dialog-text\">1행<br>2행</div></div>"

        val boxes = PreviewHtmlBoxParser.parseBoxes(html)

        assertThat(boxes).hasSize(1)
        val dialog = boxes.single()
        // chrome-dialog-text 는 positioned 아님(in-flow) — <br> 은 어차피 자식 기여가 없으므로
        // dialog 의 자식은 0개다.
        assertThat(dialog.children).isEmpty()
    }

    @Test
    fun `right anchored 요소는 left auto 와 right 값을 그대로 보존한다`() {
        // preview/DesignPreviewChromeMockupGenerator.kt:842-845 의 카드 우상단 아이콘 버튼 대응.
        val html = "<div class=\"chrome-card\" style=\"left:24.00px;top:60.00px;" +
            "width:260.00px;height:364.00px;\"><div class=\"chrome-icon-btn\" style=\"" +
            "right:4.00px;top:4.00px;left:auto;width:28.00px;height:28.00px;\"></div></div>"

        val iconBtn = PreviewHtmlBoxParser.parseBoxes(html).single().children.single()

        assertThat(iconBtn.geometry.left).isNull()
        assertThat(iconBtn.geometry.leftAuto).isTrue()
        assertThat(iconBtn.geometry.right).isEqualTo(4.00)
        assertThat(iconBtn.geometry.isRightAnchored).isTrue()
    }

    @Test
    fun `class 기하 테이블이 기본값을 제공하고 인라인 명시값이 그 축만 override 한다`() {
        // .chrome-panel 은 top=0 만 CSS 로 제공한다(preview/DesignPreviewChromeMockupGenerator.kt:131).
        val table = mapOf("chrome-panel" to PreviewHtmlBoxParser.BoxGeometry(top = 0.0))

        val withoutInlineTop = PreviewHtmlBoxParser.parseBoxes(
            "<div class=\"chrome-panel\" style=\"left:16.00px;width:200.00px;\"></div>",
            table
        ).single()
        assertThat(withoutInlineTop.geometry.top).isEqualTo(0.0) // 테이블 기본값
        assertThat(withoutInlineTop.geometry.left).isEqualTo(16.00) // 인라인 값

        val withInlineTopOverride = PreviewHtmlBoxParser.parseBoxes(
            "<div class=\"chrome-panel\" style=\"left:16.00px;top:99.00px;width:200.00px;\"></div>",
            table
        ).single()
        assertThat(withInlineTopOverride.geometry.top).isEqualTo(99.00) // 인라인이 테이블 기본값을 override
    }

    @Test
    fun `class 기하 테이블 등재만으로도 positioned 로 판별된다`() {
        val table = mapOf("chrome-panel" to PreviewHtmlBoxParser.BoxGeometry(top = 0.0))
        // 인라인 left top right 가 전혀 없어도 class 테이블 등재만으로 positioned — 트리 루트에 나타난다.
        val boxes = PreviewHtmlBoxParser.parseBoxes(
            "<div class=\"chrome-panel\" style=\"width:200.00px;\"></div>",
            table
        )
        assertThat(boxes).hasSize(1)
    }

    @Test
    fun `in-flow 래퍼는 투과되어 positioned 손자의 부모가 positioned 조부가 된다`() {
        val html = "<div class=\"chrome-appbar\" style=\"top:0.00px;left:0.00px;" +
            "width:500.00px;height:64.00px;\"><div class=\"chrome-inflow-wrapper\">" +
            "<div class=\"chrome-icon-btn\" style=\"left:50.00px;top:10.00px;" +
            "width:40.00px;height:40.00px;\"></div></div></div>"

        val appbar = PreviewHtmlBoxParser.parseBoxes(html).single()

        // 래퍼(in-flow, 인라인 좌표도 class 테이블 등재도 없음)는 트리에 나타나지 않고
        // 손자(icon-btn)가 appbar 의 직접 자식으로 승격된다.
        assertThat(appbar.children).hasSize(1)
        val iconBtn = appbar.children.single()
        assertThat(iconBtn.classes).contains("chrome-icon-btn")
        // parentChain 은 조부(appbar) 하나뿐 — 래퍼는 조상 목록에도 나타나지 않는다.
        assertThat(iconBtn.parentChain).containsExactly(appbar.geometry)
    }

    @Test
    fun `허용되지 않은 태그는 즉시 예외를 던진다`() {
        assertThrows(IllegalStateException::class.java) {
            PreviewHtmlBoxParser.parseBoxes("<p class=\"x\">불허 태그</p>")
        }
    }

    @Test
    fun `기하 프로퍼티가 px 리터럴이 아니면 즉시 예외를 던진다`() {
        assertThrows(IllegalStateException::class.java) {
            PreviewHtmlBoxParser.parseBoxes("<div class=\"chrome-panel\" style=\"left:10em;\"></div>")
        }
    }

    @Test
    fun `닫는 태그가 여는 태그와 불일치하면 즉시 예외를 던진다`() {
        assertThrows(IllegalStateException::class.java) {
            PreviewHtmlBoxParser.parseBoxes(
                "<div class=\"chrome-panel\" style=\"left:1.00px;\"></span>"
            )
        }
    }

    @Test
    fun `음수 좌표를 정확히 파싱한다`() {
        val box = PreviewHtmlBoxParser.parseBoxes(
            "<div class=\"chrome-x\" style=\"left:-12.50px;top:-3.00px;" +
                "width:10.00px;height:10.00px;\"></div>"
        ).single()

        assertThat(box.geometry.left).isEqualTo(-12.50)
        assertThat(box.geometry.top).isEqualTo(-3.00)
    }

    @Test
    fun `grid-template-columns 폭 파생 — repeat 형이 손계산 기대값과 일치한다`() {
        // preview/DesignPreviewHtmlGenerator.kt:190 (.color-grid) / :207 (.shape-row) 실 상수 대응.
        assertThat(PreviewHtmlBoxParser.deriveGridColumnsWidth("repeat(7, 400.00px)", 6.0))
            .isEqualTo(2836.00) // 7×400 + 6×6 (트랙 6개 간격)
        assertThat(PreviewHtmlBoxParser.deriveGridColumnsWidth("repeat(5, 560.00px)", 6.0))
            .isEqualTo(2824.00) // 5×560 + 4×6
    }

    @Test
    fun `grid-template-columns 폭 파생 — px 열거형이 손계산 기대값과 일치한다`() {
        assertThat(PreviewHtmlBoxParser.deriveGridColumnsWidth("100.00px 100.00px 100.00px", 6.0))
            .isEqualTo(312.00) // 3×100 + 2×6
    }

    @Test
    fun `grid-template-columns 에 1fr 이 섞이면 폭 파생이 불가능해 예외를 던진다`() {
        // preview/DesignPreviewHtmlGenerator.kt:39 TYPE_GRID_COLUMNS 실 리터럴 대응 —
        // 이 컨테이너(.type-table)는 명시 width 를 별도로 사용해야 한다.
        assertThrows(IllegalStateException::class.java) {
            PreviewHtmlBoxParser.deriveGridColumnsWidth("260px 1fr 160px 160px 130px 100px", 6.0)
        }
    }

    @Test
    fun `grid-template-columns 트랙이 px 단위가 아니면 예외를 던진다`() {
        assertThrows(IllegalStateException::class.java) {
            PreviewHtmlBoxParser.deriveGridColumnsWidth("100em 100em", 6.0)
        }
    }

    @Test
    fun `parse 는 viewer-chrome 마커 진입 이전 섹션을 갤러리로 이후 섹션을 chrome 으로 분류한다`() {
        val document = "<section class=\"stage stage--light\"><div class=\"stage-heading\" " +
            "style=\"left:24.00px;top:0.00px;\"></div></section>" +
            "<section class=\"stage stage--dark\"><div class=\"stage-heading\" " +
            "style=\"left:24.00px;top:0.00px;\"></div></section>" +
            "<div class=\"viewer-chrome\"><section class=\"stage stage--light\">" +
            "<div class=\"chrome-panel\" style=\"left:0.00px;top:0.00px;width:100.00px;" +
            "height:100.00px;\"></div></section></div>"

        val stages = PreviewHtmlBoxParser.parse(document)

        assertThat(stages).hasSize(3)
        assertThat(stages[0].isChrome).isFalse()
        assertThat(stages[1].isChrome).isFalse()
        assertThat(stages[2].isChrome).isTrue()
        assertThat(stages.map { it.stageIndex }).containsExactly(0, 1, 2).inOrder()
    }
}
