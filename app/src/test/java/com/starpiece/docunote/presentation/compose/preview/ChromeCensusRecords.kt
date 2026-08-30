package com.starpiece.docunote.presentation.compose.preview

import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.LineStyle

/**
 * census 커버리지 대상 컨테이너 전체의 [RowRecord] 를 한 번에 모은다 —
 * [RowRecorderGeometryReferenceTest] 의 표↔계급 계약 확장과
 * [DesignPreviewGeometryEngineTextRoleCoverageGateTest] 의 EN-3 축① 이 공유하는 단일 수집
 * 지점이다(중복 재수집 방지, SSoT). 밀도는 기하 산출과 무관하다(순수 recorder 적재 데이터
 * 채취) — 임의의 프로파일이면 충분하다.
 *
 * 수집 범위는 **kind 표면 폐쇄** 기준이다 — 탭 밴드 + 4탭 콘텐츠 전 kind 가 최소 1회씩
 * 나타나는 변형 집합(HOME 기본 / DRAW 기본 / LAYOUT 기본·사용자 정의 여백(textFieldGridRow·
 * textFieldGridLabelRow 유일 출현 변형) / INSERT 기본·이미지 선택) + libraryEmptyState. GEO 의 나머지 변형(DRAW
 * 형광펜/지우개, INSERT 단색 채우기)은 기수집 kind 의 인스턴스 수만 바꿀 뿐 새 kind 를
 * 추가하지 않아 제외한다 — 신규 kind 가 미수집 변형에만 나타나면 kind 완전성 가드
 * (미등재 kind 즉시 RED)가 아니라 이 KDoc 의 선정 기준을 함께 재검토해야 한다.
 */
internal fun allChromeCensusRecords(profile: DesignPreviewDisplayProfile = DesignPreviewDisplayProfile(280)): List<RowRecord> {
    val generator = DesignPreviewChromeMockupGenerator(profile)
    val records = mutableListOf<RowRecord>()
    generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, recorderOut = { records += it.records })
    generator.homeTabContent(rowRecorderOut = { records += it.records })
    generator.drawTabContent(rowRecorderOut = { records += it.records })
    generator.layoutTabContent(rowRecorderOut = { records += it.records })
    generator.layoutTabContent(customMargin = true, rowRecorderOut = { records += it.records })
    generator.insertTabContent(rowRecorderOut = { records += it.records })
    generator.insertTabContent(
        selectedImageStyle = ImageStyle(border = LineStyle()),
        rowRecorderOut = { records += it.records }
    )
    generator.libraryEmptyState(recorderOut = { records += it.records })
    return records
}
