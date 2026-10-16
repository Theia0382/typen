package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.viewmodel.PlacementPrepareResult
import org.junit.Test

/**
 * 단위 테스트 — 이미지 배치 준비 결과의 편집 화면 알림 문구([imagePlacementPrepareMessage]). 받아들이지 못했을 때만 문구가
 * 있고, 성공 · 취소는 알리지 않는다.
 */
class ImagePlacementPrepareMessageTest {

    @Test
    fun `받아들이지 못하면 형식 또는 손상을 알리는 문구다`() {
        assertThat(imagePlacementPrepareMessage(PlacementPrepareResult.UNREADABLE))
            .isEqualTo("이미지를 넣을 수 없습니다 — 읽을 수 없는 형식이거나 손상된 파일입니다")
    }

    @Test
    fun `성공과 취소는 알리지 않는다`() {
        assertThat(imagePlacementPrepareMessage(PlacementPrepareResult.PREPARED)).isNull()
        assertThat(imagePlacementPrepareMessage(PlacementPrepareResult.CANCELLED)).isNull()
    }
}
