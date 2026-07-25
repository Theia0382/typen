package com.starpiece.docunote.presentation.compose.preview

import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.LineStyle

/**
 * census 커버리지 대상 컨테이너 전체(4탭 대표 변형 + libraryEmptyState) 의 [RowRecord] 를
 * 한 번에 모은다 — [RowRecorderGeometryReferenceTest] 의 표↔계급 계약 확장과
 * [DesignPreviewGeometryEngineTextRoleCoverageGateTest] 의 EN-3 축① 이 공유하는 단일 수집
 * 지점이다(중복 재수집 방지, SSoT). 밀도는 기하 산출과 무관하다(순수 recorder 적재 데이터
 * 채취) — 임의의 프로파일이면 충분하다.
 */
internal fun allChromeCensusRecords(profile: DesignPreviewDisplayProfile = DesignPreviewDisplayProfile(280)): List<RowRecord> {
    val generator = DesignPreviewChromeMockupGenerator(profile)
    val records = mutableListOf<RowRecord>()
    generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, recorderOut = { records += it.records })
    generator.drawTabContent(rowRecorderOut = { records += it.records })
    generator.layoutTabContent(rowRecorderOut = { records += it.records })
    generator.insertTabContent(rowRecorderOut = { records += it.records })
    generator.insertTabContent(
        selectedImageStyle = ImageStyle(border = LineStyle()),
        rowRecorderOut = { records += it.records }
    )
    generator.libraryEmptyState(recorderOut = { records += it.records })
    return records
}
