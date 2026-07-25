package com.starpiece.docunote.presentation.compose.preview

/**
 * 계측 대상 행의 세로 방향 성장 계급 — [DesignPreviewGeometryReference] 가 fs 별 행 높이를
 * 산출하는 산식 분기를 결정한다.
 *
 * `A`(텍스트-랩 성장, [ChromeFontScaleLineCounts] 표 소비 — 등재 행)와 `B`(min-height 클램프,
 * 표 불요 — 항상 1줄 전제)는 [DesignPreviewGeometryReference] 관점에서 동일한 성장 산식(클램프
 * 하한 대비 텍스트 슬롯 높이)을 쓴다 — 둘의 차이는 [RowTextSlot.lcRef] 유무(등재 여부)로만
 * 갈리고, 성장 계급 값 자체가 산식을 바꾸지 않는다. `C`/`D`(고정 — 구분선·스와치·아이콘 버튼
 * 등)는 fs 와 무관하게 emit 시점 값을 그대로 유지한다. [isGrowing] 이 이 이분법을 노출한다.
 */
enum class RowGrowthClass {
    A, B, C, D;

    /** 이 행이 [DesignPreviewGeometryReference] 의 fs-파라메트릭 높이 산식 대상인지. */
    val isGrowing: Boolean get() = this == A || this == B
}

/** 행의 텍스트 슬롯 여럿을 결합하는 방식 — 세로로 쌓이면 [SUM], 같은 y 를 공유하면 [MAX]. */
enum class TextSlotCombine { SUM, MAX }

/**
 * 행 내부 텍스트 조각 하나 — typescale 역할([DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP]
 * 의 키, 예: `"body-medium"`)과 [ChromeFontScaleLineCounts] 표의 행 인스턴스 주소([lcRef]).
 *
 * @property role typescale line-height sp 표의 키
 * @property lcRef [ChromeFontScaleLineCounts.table] 의 행 인스턴스 주소 — 없으면(census
 * 비대상 텍스트) [DesignPreviewGeometryReference] 가 항상 1줄로 간주한다(fs=1.0 전제 유지)
 */
data class RowTextSlot(val role: String, val lcRef: String? = null)

/**
 * [DesignPreviewChromeMockupGenerator.Cursor]/`tabRow`/`libraryEmptyState` 의 emit 헬퍼가 HTML
 * 을 [StringBuilder] 에 쓰는 그 자리에서 [RowRecorder.record] 로 적재하는 행 레코드 하나 —
 * emit 문자열 경로와 완전히 독립인 부수 출력이라 이 레코드의 존재·내용은 emit 되는 byte 에
 * 어떤 영향도 주지 않는다(세로 예산 부수 출력 채널 `chainBottomDpOut` 이 이미 확립한 "emit
 * 실행 그 자체가 값 SSoT" 패턴의 확장).
 *
 * @property ord 컨테이너-상대 문서 순서 서수(0-base) — [RowRecorder] 가 기록 순서대로 부여
 * @property kind 행 종류 식별자(예: `"switchRow"`/`"tab"`/`"outlinedButton"`) — 참고·디버깅용,
 * 산식 분기는 [growthClass] 가 전담한다
 * @property growthClass 세로 성장 모델
 * @property hasDom `true` 면 실 DOM div 를 하나 보유(positional order-manifest 대상), `false`
 * 면 `Spacer` 처럼 DOM 을 보유하지 않고 [Cursor] 의 y 진행에만 기여한다
 * @property texts 행이 보유한 텍스트 슬롯([RowGrowthClass.isGrowing] 행만 비어있지 않다)
 * @property combine [texts] 가 둘 이상일 때 결합 방식 — switchRow 의 제목+설명은 세로로 쌓여
 * [TextSlotCombine.SUM], segmented 의 형제 항목은 같은 행에서 최대값을 취해 [TextSlotCombine.MAX]
 * @property minH `growthClass`.[RowGrowthClass.isGrowing] 행의 클램프 하한(dp) — 그 값 자체가
 * fs=1.0 시점의 emit 높이이므로, fs=1.0 에서는 항상 이 값이 [DesignPreviewGeometryReference]
 * 산출과 일치한다
 * @property fixedHeightDp 고정 행(`growthClass` 가 [RowGrowthClass.isGrowing] 아님)의 실 emit
 * 높이(dp) — fs 와 무관하게 그대로 쓰인다
 * @property gapAfterDp 이 행 뒤에 다음 행 시작까지의 간격(dp) — [Cursor.advance] 의
 * `spacing` 인자와 동일 값을 기본으로 쓰되, `swatchGrid`/`shapeGrid`/`textFieldGrid` 처럼 그룹
 * 내부 행간이 컨테이너 `spacing` 과 다른 특수 primitive 는 행마다 실제 간격을 그대로 기록한다
 */
data class RowRecord(
    val ord: Int,
    val kind: String,
    val growthClass: RowGrowthClass,
    val hasDom: Boolean,
    val texts: List<RowTextSlot>,
    val combine: TextSlotCombine,
    val minH: Double,
    val fixedHeightDp: Double,
    val gapAfterDp: Double
) {
    /**
     * 엔진이 재기입하는 프로퍼티 집합 — 고정 행([RowGrowthClass.isGrowing] 아님)은 하류
     * y-전파를 위해 `top` 만, 성장 행은 `top`+`height` 를 재기입한다.
     */
    val props: Set<String>
        get() = if (growthClass.isGrowing) setOf("top", "height") else setOf("top")
}

/**
 * 컨테이너(Toolbar 패널 내부의 한 탭 콘텐츠, 탭 밴드, Library 빈 상태 centered block) 하나의
 * 행 레코드를 문서 순서로 적재하는 계측기.
 *
 * 인스턴스 하나가 컨테이너 하나에 대응한다 — [DesignPreviewChromeMockupGenerator.Cursor] 는
 * 자기 소유 인스턴스를 갖고, `tabRow`/`libraryEmptyState` 는 호출마다 로컬 인스턴스를 만들어
 * 선택적 out-lambda 로 노출한다(`chainBottomDpOut` 과 동형의 부수 출력 관례).
 */
class RowRecorder {
    private val _records = mutableListOf<RowRecord>()

    /** 서수를 자동 부여하며 레코드 하나를 적재하고 반환한다. */
    fun record(
        kind: String,
        growthClass: RowGrowthClass,
        gapAfterDp: Double,
        hasDom: Boolean = true,
        texts: List<RowTextSlot> = emptyList(),
        combine: TextSlotCombine = TextSlotCombine.SUM,
        minH: Double = 0.0,
        fixedHeightDp: Double = 0.0
    ): RowRecord {
        val row = RowRecord(
            ord = _records.size,
            kind = kind,
            growthClass = growthClass,
            hasDom = hasDom,
            texts = texts,
            combine = combine,
            minH = minH,
            fixedHeightDp = fixedHeightDp,
            gapAfterDp = gapAfterDp
        )
        _records += row
        return row
    }

    /** 지금까지 적재된 레코드 전수(문서 순서, 서수 단조 증가). */
    val records: List<RowRecord> get() = _records

    /** [records] 중 실 DOM div 를 보유한 행만 — positional order-manifest 대상. */
    fun manifestRows(): List<RowRecord> = _records.filter { it.hasDom }
}
