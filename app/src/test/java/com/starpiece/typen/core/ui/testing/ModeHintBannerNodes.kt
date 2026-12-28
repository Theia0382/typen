package com.starpiece.typen.core.ui.testing

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.starpiece.typen.core.ui.components.ModeHintBanner
import com.starpiece.typen.core.ui.components.ModeHintBannerTestTags

/*
 * 모드 안내 배너([ModeHintBanner])를 화면 트리에서 찾는 함수 — 배너를 띄우는 화면의 테스트가 쓴다. 화면의 테스트는 태그 문자열을
 * 직접 쓰지 않는다.
 */

/** 배너 하나. */
fun SemanticsNodeInteractionsProvider.onModeHintBanner(): SemanticsNodeInteraction = onNodeWithTag(ModeHintBannerTestTags.BANNER)

/** 떠 있는 배너 전부 — 배너가 없는지 셀 때 쓴다. */
fun SemanticsNodeInteractionsProvider.onAllModeHintBanners(): SemanticsNodeInteractionCollection =
    onAllNodesWithTag(ModeHintBannerTestTags.BANNER)

/** 배너의 취소 단추. */
fun SemanticsNodeInteractionsProvider.onModeHintBannerCancel(): SemanticsNodeInteraction = onNodeWithTag(ModeHintBannerTestTags.CANCEL)
