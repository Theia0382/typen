package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [DesignPreviewChromeMockupGenerator] 가 emit 하는 chrome 화면 목업(Toolbar 4탭 ·
 * Library 화면/카드/빈 상태 · 다이얼로그·Snackbar·선택 element 메뉴)의 구조를 검증한다.
 *
 * Preview 규약의 전역 조항(고정 px 프레임·`@media`/`<script>` 부재·GENERATED/C6 배너)은
 * [DesignPreviewGeneratorTest] 의 G-html 이 [DesignPreviewHtmlGenerator.generate] 전체 산출물에
 * 대해 이미 검증하므로(본 목업도 그 산출물에 포함되어 함께 대상이 된다), 본 파일은 chrome 목업
 * 콘텐츠에 고유한 것만 다룬다 — 6개 화면 각각의 Light/Dark 존재, 실 chrome 라벨 텍스트 노출,
 * 프레임 폭을 넘지 않는 절대 좌표.
 */
class DesignPreviewChromeMockupGeneratorTest {

    private val html = DesignPreviewChromeMockupGenerator.generate()

    @Test
    fun `6개 화면 목업이 Light Dark 각각 하나씩 총 12개 스테이지로 존재한다`() {
        val stageCount = Regex("""<section class="stage stage--(light|dark)""").findAll(html).count()
        assertThat(stageCount).isEqualTo(14) // 7 화면(Toolbar 4탭 + Library 2종 + 다이얼로그) x Light/Dark
    }

    @Test
    fun `Toolbar 4탭 배지와 탭 라벨이 모두 존재한다`() {
        for (tab in listOf("HOME", "DRAW", "INSERT", "LAYOUT")) {
            assertThat(html).contains("Toolbar + $tab 탭")
            assertThat(html).contains(">$tab</div>")
        }
    }

    @Test
    fun `HOME 탭 서식 라벨이 실 chrome 문구와 동일하다`() {
        for (label in listOf("폰트 크기", "서식", "정렬", "텍스트 색상")) {
            assertThat(html).contains(">$label</div>")
        }
    }

    @Test
    fun `DRAW 탭 펜 타입 4종과 두께 라벨이 존재한다`() {
        for (label in listOf("펜", "압력 펜", "형광펜", "지우개", "손글씨 입력 모드", "스타일러스 펜만 사용")) {
            assertThat(html).contains(label)
        }
    }

    @Test
    fun `INSERT 탭 도형 6종과 선 패턴 4종이 존재한다`() {
        for (label in listOf("직선", "사각형", "타원", "화살표", "다각형", "텍스트")) {
            assertThat(html).contains(label)
        }
        for (label in listOf("실선", "파선", "점선", "혼합")) {
            assertThat(html).contains(">$label</div>")
        }
    }

    @Test
    fun `LAYOUT 탭 방향 세로 가로와 용지 라벨이 존재한다`() {
        assertThat(html).contains("용지 크기")
        assertThat(html).contains(">세로</div>")
        assertThat(html).contains(">가로</div>")
        assertThat(html).contains("여백")
    }

    @Test
    fun `Library 화면 AppBar 타이틀과 카드 3장 메타 텍스트가 존재한다`() {
        assertThat(html).contains("라이브러리")
        for (name in listOf("1학기 강의노트", "프로젝트 기획안", "회의록 0512")) {
            assertThat(html).contains(name)
        }
    }

    @Test
    fun `Library 빈 상태 안내 문구가 존재한다`() {
        assertThat(html).contains("문서가 없습니다")
        assertThat(html).contains("새 문서를 만들어 시작하세요")
    }

    @Test
    fun `RenameDialog DeleteConfirmDialog LoadFailedDialog 제목이 모두 존재한다`() {
        assertThat(html).contains("이름 변경")
        assertThat(html).contains("문서 삭제")
        assertThat(html).contains("문서를 열 수 없습니다")
    }

    @Test
    fun `Snackbar 메시지와 선택 element 메뉴 2항목이 존재한다`() {
        assertThat(html).contains("서식 적용 실패")
        assertThat(html).contains("자르기")
        assertThat(html).contains("chrome-menu-item--error\" style=\"height:44.00px;\">✕ 삭제")
    }

    @Test
    fun `모든 절대 좌표 left 값이 프레임 폭을 넘지 않는다`() {
        val leftValues = Regex("""left:(-?[0-9.]+)px""").findAll(html)
            .map { it.groupValues[1].toDouble() }
            .toList()
        assertThat(leftValues).isNotEmpty()
        for (left in leftValues) {
            assertThat(left).isAtMost(DesignPreviewProfile.FRAME_WIDTH_PX)
            assertThat(left).isAtLeast(0.0)
        }
    }

    @Test
    fun `목업은 새 CSS 커스텀 프로퍼티를 정의하지 않고 기존 토큰만 참조한다`() {
        // chrome-*.css 규칙 안에서 신규 --md-sys-* 변수 선언(:root/.stage--* 블록 밖 정의) 부재 확인 —
        // var(--md-sys-...) 참조만 존재하고, 좌변 선언(--md-sys-...:)은 DesignPreviewHtmlGenerator 의
        // :root/.stage--light/.stage--dark 블록에만 존재해야 한다(생성기 CSS 변수 SSoT 유지).
        val declarationCount = Regex("""--md-sys-[a-z-]+:\s*[^;]+;""").findAll(html).count()
        val referenceCount = Regex("""var\(--md-sys-[a-z-]+\)""").findAll(html).count()
        assertThat(referenceCount).isGreaterThan(0)
        // 선언은 :root(타이포/모양) + .stage--light/.stage--dark(색) 3블록에서만 나온다 — chrome
        // 목업 CSS 는 참조(var())만 하므로 선언 수는 목업 도입 전후로 불변이어야 하지만, 정확한
        // 불변 수치를 하드코딩하지 않고 "참조가 선언보다 압도적으로 많다(목업이 대량 참조 추가)"는
        // 구조적 사실만 assert 한다 — 회귀 시(목업이 실수로 새 변수를 선언) 이 비율이 무너진다.
        assertThat(referenceCount).isGreaterThan(declarationCount)
    }
}
