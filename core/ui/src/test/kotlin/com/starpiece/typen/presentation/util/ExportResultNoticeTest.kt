package com.starpiece.typen.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 내보내기 결과 안내([collisionRenamedName] · [exportResultNotice]) 단위 테스트.
 *
 * 판별 규칙: 제안 이름을 마지막 `.` 에서 이름부 · `.확장자` 로 나눠, 실제 이름이 정확히 `이름부 (n).확장자`
 * (n 은 앞자리 0 없는 1 이상의 정수, 이름부 · 확장자는 문자 그대로)일 때만 충돌이다.
 *
 * | ID | 제안 | 실제 | 기대 |
 * |---|---|---|---|
 * | T-N1 | `새 문서.typen` | `새 문서 (1).typen` | 실제 이름 |
 * | T-N2 | `새 문서.typen` | `새 문서 (12).typen` | 실제 이름 |
 * | T-N3 | `새 문서.typen` | `새 문서.typen` | null |
 * | T-N4 | `새 문서.typen` | `다른 이름.typen` | null |
 * | T-N5 | `새 문서.typen` | `새 문서.typen (1)` | null — 확장자 뒤 번호는 충돌 꼴이 아니다 |
 * | T-N6 | `새 문서.typen` | `새 문서(1).typen` | null — 공백 없는 꼴 |
 * | T-N7 | `새 문서.typen` | `새 문서 (0)` · `(01)` · `(x)` + `.typen` | null |
 * | T-N8 | `a+b (2).pdf` | `a+b (2) (1).pdf` | 실제 이름 — 이름부의 `+` · 괄호는 문자 그대로 |
 * | T-N9 | `a+b.pdf` | `aab (1).pdf` | null — `+` 가 수량자로 읽히면 잘못 일치하는 반례 |
 * | T-N10 | `untitled` | `untitled (1)` | 실제 이름 — 확장자 없음 |
 * | T-N11 | `새 문서.typen` | null | null |
 * | T-N12 | `새 문서.typen` | `새 문서 (1).TYPEN` | null — 확장자 대소문자 다름 |
 * | T-N16 | `v1.2.typen` | `v1.2 (1).typen` | 실제 이름 — 마지막 `.` 에서 나눈다 |
 * | T-N17 | `v1.2.typen` | `v1 (1).2.typen` | null — 첫 `.` 에서 나누면 잘못 일치하는 반례 |
 *
 * 문면: T-N13 충돌 안내 · T-N14 충돌 없음 · T-N15 실제 이름 조회 실패.
 */
class ExportResultNoticeTest {

    @Test
    fun TN1_firstCollisionNumberIsDetected() {
        assertThat(collisionRenamedName("새 문서.typen", "새 문서 (1).typen")).isEqualTo("새 문서 (1).typen")
    }

    @Test
    fun TN2_multiDigitCollisionNumberIsDetected() {
        assertThat(collisionRenamedName("새 문서.typen", "새 문서 (12).typen")).isEqualTo("새 문서 (12).typen")
    }

    @Test
    fun TN3_sameNameIsNotCollision() {
        assertThat(collisionRenamedName("새 문서.typen", "새 문서.typen")).isNull()
    }

    @Test
    fun TN4_userRenamedIsNotCollision() {
        assertThat(collisionRenamedName("새 문서.typen", "다른 이름.typen")).isNull()
    }

    @Test
    fun TN5_numberAfterExtensionIsNotCollisionShape() {
        assertThat(collisionRenamedName("새 문서.typen", "새 문서.typen (1)")).isNull()
    }

    @Test
    fun TN6_numberWithoutSpaceIsNotCollisionShape() {
        assertThat(collisionRenamedName("새 문서.typen", "새 문서(1).typen")).isNull()
    }

    @Test
    fun TN7_zeroLeadingZeroOrNonNumericIsNotCollision() {
        for (actual in listOf("새 문서 (0).typen", "새 문서 (01).typen", "새 문서 (x).typen")) {
            assertThat(collisionRenamedName("새 문서.typen", actual)).isNull()
        }
    }

    @Test
    fun TN8_regexMetaCharactersInStemAreLiteral() {
        assertThat(collisionRenamedName("a+b (2).pdf", "a+b (2) (1).pdf")).isEqualTo("a+b (2) (1).pdf")
    }

    @Test
    fun TN9_plusInStemIsNotQuantifier() {
        assertThat(collisionRenamedName("a+b.pdf", "aab (1).pdf")).isNull()
    }

    @Test
    fun TN10_nameWithoutExtension() {
        assertThat(collisionRenamedName("untitled", "untitled (1)")).isEqualTo("untitled (1)")
    }

    @Test
    fun TN11_missingActualNameIsNotCollision() {
        assertThat(collisionRenamedName("새 문서.typen", null)).isNull()
    }

    @Test
    fun TN12_extensionCaseMustMatch() {
        assertThat(collisionRenamedName("새 문서.typen", "새 문서 (1).TYPEN")).isNull()
    }

    @Test
    fun TN16_splitsAtLastDot() {
        assertThat(collisionRenamedName("v1.2.typen", "v1.2 (1).typen")).isEqualTo("v1.2 (1).typen")
    }

    @Test
    fun TN17_firstDotSplitWouldMatchWrongly() {
        assertThat(collisionRenamedName("v1.2.typen", "v1 (1).2.typen")).isNull()
    }

    @Test
    fun TN13_collisionNoticeCarriesActualName() {
        assertThat(exportResultNotice("내보내기 완료", "새 문서.typen", "새 문서 (1).typen"))
            .isEqualTo(ExportNotice("같은 이름의 파일이 있어 '새 문서 (1).typen'(으)로 저장했습니다", true))
    }

    @Test
    fun TN14_noCollisionKeepsCompletedMessage() {
        assertThat(exportResultNotice("PDF 내보내기 완료", "doc.pdf", "doc.pdf"))
            .isEqualTo(ExportNotice("PDF 내보내기 완료", false))
    }

    @Test
    fun TN15_unknownActualNameKeepsCompletedMessage() {
        assertThat(exportResultNotice("PDF 내보내기 완료", "doc.pdf", null))
            .isEqualTo(ExportNotice("PDF 내보내기 완료", false))
    }
}
