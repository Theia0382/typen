package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.layout.model.PageInfo
import com.starpiece.docunote.domain.layout.model.ParagraphInPage
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.Rectangle2D

/**
 * LayoutEngine 기본 구현 (MVP Phase 1)
 *
 * 책임:
 * - Paragraph 단위 레이아웃 계산
 * - 레이아웃 무효화 관리
 * - Paragraph bounds 캐싱 및 조회
 * - Run 레벨 텍스트 폭 측정 (Phase 1.5+)
 *
 * MVP Phase 1 간소화:
 * - 전체 문서 재계산만 지원 (증분 업데이트 없음)
 * - 단순 수직 스택 레이아웃
 * - Paragraph 높이 추정 (정확한 텍스트 측정 없음)
 * - 순차 탐색만 사용 (공간 인덱싱 없음)
 *
 * Phase 1.5 개선:
 * - 텍스트 측정으로 정밀한 텍스트 폭 측정
 * - Selection bounds 정확도 개선
 *
 * v1.1 (DOCUNOTE-101) 개선:
 * - Page model support (PageInfo, ParagraphInPage)
 * - Page boundary detection and paragraph distribution
 * - getPages(), getPageForY(), getVisiblePages() methods
 * - pageInfoCache for efficient page lookups
 *
 * DOCUNOTE-149 Stage 2 (D6) 개선:
 * - **DIP 강화**: `TextRenderer` (Presentation Layer 구현체) 의존을 `ITextMeasurement` (Domain Layer interface) 의존으로 전환.
 * - Domain Layer Platform-agnostic 본질 회복 — Domain → Presentation import 1건 해소.
 * - `textRenderer.measureWidthPixel(run, text)` → `textMeasurement.measureTextWidth(run.format, text)` 위임
 *   (TextRenderer.measureWidthPixel 자체가 ITextMeasurement.measureTextWidth 1:1 위임이므로 의미 동등).
 * - `textRenderer.measureText(run, dpi).width` → `textMeasurement.measureTextWidth(run.format, run.text)` + `CoordinateSystem.pixelToEMU(...)`
 *   (EMU 변환은 호출자가 직접 수행 — Domain Layer 책임 영역 내).
 *
 * Phase 2+ 개선 계획:
 * - 정확한 높이 측정 (ITextMeasurement.getTextHeight)
 * - 증분 레이아웃 업데이트 (변경된 Paragraph만 재계산)
 * - 공간 인덱싱 (R-Tree 등)으로 빠른 조회
 * - 줄 바꿈 계산
 *
 * 사용 예:
 * ```kotlin
 * val layoutEngine = LayoutEngineImpl(textMeasurement)
 * layoutEngine.calculateLayout(document)
 *
 * val bounds = layoutEngine.getParagraphBounds(paragraph)
 * println("Paragraph 위치: (${bounds.left}, ${bounds.top})")
 * ```
 *
 * @property textMeasurement 텍스트 폭 측정 인터페이스 (DOCUNOTE-149 Stage 2: TextRenderer → ITextMeasurement DIP 강화)
 * @property defaultDpi 기본 DPI (DOCUNOTE-146 Stage 2 — `CoordinateSystem.DEFAULT_DPI` 위임).
 *                      이전 (DOCUNOTE-99 이전) 에는 `160f` 직접 하드코딩 + DPI 등식 SSoT 우회.
 *                      Stage 2 에서 SSoT 위임으로 정정되어 본 const 변경 시 자동 sync 보장.
 * @property lineBreaker 줄 바꿈 계산기 (DOCUNOTE-115, nullable: 미제공 시 1줄 가정)
 *
 * @see LayoutEngine
 * @see ITextMeasurement
 * @see CoordinateSystem
 * @see CoordinateSystem.DEFAULT_DPI
 * @see RectEMU
 */
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement? = null,    // DOCUNOTE-149 Stage 2 (D6): TextRenderer → ITextMeasurement (DIP 강화)
    private val defaultDpi: Float = CoordinateSystem.DEFAULT_DPI,    // DOCUNOTE-146 Stage 2: 160f 하드코딩 제거 → SSoT 위임
    private val lineBreaker: ILineBreaker? = null
) : LayoutEngine {

    /**
     * 레이아웃 계산 결과 캐시 (Paragraph ID → 경계 영역)
     *
     * Key: Paragraph.id (String, UUID)
     * Value: RectEMU (EMU 좌표계 기준 경계)
     *
     * MVP Phase 1: 단순 HashMap 사용
     * Phase 3: WeakHashMap 또는 LRU 캐시로 메모리 최적화
     */
    private val layoutCache: MutableMap<String, RectEMU> = mutableMapOf()

    /**
     * Page information cache (v1.1 - DOCUNOTE-101)
     *
     * Contains PageInfo objects for each page in the document.
     * Recalculated when calculateLayout() is called.
     *
     * Key characteristics:
     * - Ordered by page number (index 0 = page 1)
     * - Each PageInfo contains paragraphs on that page
     * - Cleared and rebuilt on layout recalculation
     */
    private val pageInfoCache: MutableList<PageInfo> = mutableListOf()

    /**
     * 줄 바꿈 레이아웃 캐시 (DOCUNOTE-115 Stage 1)
     *
     * ILineBreaker가 계산한 줄 바꿈 결과를 Paragraph ID로 캐싱한다.
     * PositionCalculatorImpl, RenderingPipeline에서 조회한다.
     *
     * Key: Paragraph.id (String, UUID)
     * Value: ParagraphLineLayout (줄 바꿈 결과)
     *
     * calculateLayout() 호출 시 전체 재계산,
     * invalidate() 호출 시 해당 Paragraph의 캐시 무효화.
     */
    private val lineLayoutCache: MutableMap<String, ParagraphLineLayout> = mutableMapOf()

    /**
     * 레이아웃 유효성 플래그
     *
     * true: 레이아웃 계산 완료, getParagraphBounds() 사용 가능
     * false: 레이아웃 무효화됨, calculateLayout() 재호출 필요
     *
     * MVP Phase 1: 단순 boolean 플래그
     * Phase 2: dirty Paragraph 추적으로 증분 업데이트
     */
    private var layoutValid: Boolean = false

    /**
     * 전체 문서 레이아웃 계산
     *
     * 모든 Section과 Paragraph를 순회하며 레이아웃을 계산합니다.
     * Section의 여백(margin)을 고려하여 Paragraph의 위치를 결정합니다.
     *
     * v1.1 (DOCUNOTE-101) 업데이트:
     * - Page boundary detection added
     * - pageInfoCache populated during layout calculation
     * - Paragraphs are moved to next page if they exceed page boundary
     *
     * 알고리즘:
     * 1. layoutCache 및 pageInfoCache 초기화
     * 2. 문서 전체 Y 좌표(globalY)를 0으로 초기화
     * 3. 각 Section에 대해:
     *    a. 페이지 정보 초기화 (pageNumber, contentY)
     *    b. 각 Paragraph에 대해:
     *       i.   Paragraph 높이 추정
     *       ii.  페이지 경계 체크 - 넘어가면 새 페이지 시작
     *       iii. RectEMU 계산 및 layoutCache에 저장
     *       iv.  ParagraphInPage 생성 및 현재 페이지에 추가
     *       v.   contentY에 height 누적
     *    c. 마지막 페이지 저장
     * 4. layoutValid = true
     *
     * 시간 복잡도: O(n), n = Paragraph 개수
     * 공간 복잡도: O(n + p), layoutCache + pageInfoCache
     *
     * MVP 제약사항:
     * - 모든 Paragraph 재계산 (증분 업데이트 없음)
     * - 줄 바꿈 무시 (항상 1줄로 가정)
     * - DrawingElement 높이 무시
     * - Paragraph가 페이지 경계를 넘으면 통째로 다음 페이지로 이동 (줄 단위 분할 없음)
     *
     * @param document 계산할 문서
     */
    override fun calculateLayout(document: Document) {
        layoutCache.clear()
        pageInfoCache.clear()
        lineLayoutCache.clear()
        layoutValid = false

        var globalY = 0  // 문서 전체 기준 Y 좌표 (EMU)

        for (section in document.sections) {
            calculateSectionLayout(section, globalY)

            // Update globalY for next section
            // Use the bottom of the last page in this section
            if (pageInfoCache.isNotEmpty()) {
                val lastPage = pageInfoCache.last()
                globalY = lastPage.pageBottomY
            }
        }

        layoutValid = true
    }

    /**
     * Calculate layout for a single section with page boundary handling
     *
     * v1.1 (DOCUNOTE-101): New method for section-level layout with pages
     * DOCUNOTE-115 Stage 3: ILineBreaker 통합으로 실제 줄 바꿈 기반 정확한 높이 계산
     * DOCUNOTE-115 Stage 4: 줄 단위 페이지 분할 - Paragraph를 페이지 경계에서 줄 단위로 분할
     *
     * 알고리즘:
     * 1. lineBreaker가 있으면 ILineBreaker.calculateLineLayout()으로 줄 바꿈 계산
     * 2. lineBreaker가 없으면 createSingleLineLayout()으로 기존 1줄 가정 fallback
     * 3. 줄 바꿈 결과(ParagraphLineLayout)를 lineLayoutCache에 저장
     * 4. 각 줄을 순회하면서 페이지 경계 확인:
     *    - 줄이 현재 페이지에 들어가면 누적
     *    - 줄이 페이지를 넘으면 현재까지의 줄로 ParagraphInPage 생성, 새 페이지 시작
     * 5. 하나의 Paragraph가 여러 ParagraphInPage로 분할될 수 있음
     *
     * @param section The section to calculate layout for
     * @param sectionStartY The starting Y coordinate for this section (EMU)
     */
    private fun calculateSectionLayout(section: Section, sectionStartY: Int) {
        val pageSettings = section.pageSettings
        val marginTop = pageSettings.marginTop
        val marginLeft = pageSettings.marginLeft
        val marginRight = pageSettings.marginRight
        val marginBottom = pageSettings.marginBottom
        val pageWidth = pageSettings.pageWidth
        val pageHeight = pageSettings.pageHeight

        // Content area height (usable area between margins)
        val contentAreaHeight = pageHeight - marginTop - marginBottom

        // Content width for line breaking (EMU, margins excluded)
        val contentWidthEMU = pageWidth - marginLeft - marginRight

        // Page tracking
        var currentPageNumber = pageInfoCache.size + 1
        var pageOffsetY = sectionStartY
        var contentY = marginTop  // Y position within current page content area
        val currentPageParagraphs = mutableListOf<ParagraphInPage>()

        // Track if this is the very first paragraph of the document
        var isFirstParagraphInDocument = (sectionStartY == 0 && pageInfoCache.isEmpty())

        for (paragraph in section.paragraphs) {
            // =================================================================
            // DOCUNOTE-119: 수동 Page Break 처리
            //
            // Paragraph의 pageBreakBefore 속성이 true이고, 의미있는 페이지 전환이
            // 되는 경우(shouldHonorPageBreak == true)에만 현재 페이지를 flush하고
            // 새 페이지로 전환한다.
            //
            // 무시되는 경우 (shouldHonorPageBreak == false):
            //  1. 문서의 첫 Paragraph인 경우 (어차피 1페이지부터 시작)
            //  2. 현재 페이지에 아무 Paragraph도 없는 경우 (자동 분할 직후 등)
            // =================================================================
            if (paragraph.format.pageBreakBefore &&
                shouldHonorPageBreak(currentPageParagraphs, isFirstParagraphInDocument)) {

                saveCurrentPage(
                    pageNumber = currentPageNumber,
                    pageOffsetY = pageOffsetY,
                    pageHeight = pageHeight,
                    marginTop = marginTop,
                    marginBottom = marginBottom,
                    paragraphs = currentPageParagraphs.toList()
                )

                currentPageNumber++
                pageOffsetY += pageHeight
                contentY = marginTop
                currentPageParagraphs.clear()
            }

            // DOCUNOTE-115 Stage 3: ILineBreaker를 사용하여 줄 바꿈 계산
            // lineBreaker가 null이면 기존 1줄 가정 fallback 사용
            val lineLayout = if (lineBreaker != null) {
                lineBreaker.calculateLineLayout(paragraph, contentWidthEMU, getDPI())
            } else {
                createSingleLineLayout(paragraph)
            }
            lineLayoutCache[paragraph.id] = lineLayout

            // 실제 줄 바꿈 결과의 총 높이를 Paragraph 높이로 사용
            val paragraphHeight = lineLayout.totalHeight

            // MVP: 첫 Paragraph에 추가 오프셋 적용하여 헤더 아래 충분한 공간 확보
            val topOffset = if (isFirstParagraphInDocument) {
                CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
            } else 0

            isFirstParagraphInDocument = false

            // -------------------------------------------------------------------
            // DOCUNOTE-115 Stage 4: 줄 단위 페이지 분할
            //
            // Paragraph의 각 줄을 순회하면서 페이지 경계를 확인한다.
            // 현재 줄이 페이지에 들어가지 않으면:
            //   1) 현재까지의 줄들로 ParagraphInPage 생성 (부분 Paragraph)
            //   2) 새 페이지 시작
            //   3) 남은 줄들을 새 페이지에서 계속 처리
            // -------------------------------------------------------------------

            // 현재 Paragraph에서 현재 페이지의 시작 줄 인덱스
            var startLineInCurrentPage = 0
            // 현재 줄 위치 (페이지 내 content area 기준)
            var lineContentY = contentY + topOffset

            // Document 좌표계에서 이 Paragraph 전체의 top/bottom (layoutCache 저장용)
            val paragraphDocTop = pageOffsetY + contentY + topOffset
            // paragraphDocBottom은 분할 여부와 관계없이 전체 Paragraph 높이 기반
            val paragraphDocBottom = paragraphDocTop + paragraphHeight

            // Document 좌표 기준 전체 Paragraph bounds (기존 API 호환성 유지)
            val bounds = RectEMU(
                left = marginLeft,
                top = paragraphDocTop,
                right = pageWidth - marginRight,
                bottom = paragraphDocBottom
            )
            layoutCache[paragraph.id] = bounds

            for ((lineIdx, line) in lineLayout.lines.withIndex()) {
                val lineHeight = line.lineHeight

                // 현재 줄이 페이지에 들어가는지 확인
                // contentAreaHeight는 marginTop 기준이 아닌 content area 자체의 높이이므로
                // lineContentY는 marginTop부터 시작하므로 (marginTop + contentAreaHeight)와 비교
                val pageContentLimit = marginTop + contentAreaHeight

                if (lineContentY + lineHeight > pageContentLimit) {
                    // 줄이 페이지를 넘음

                    // 현재까지 이 Paragraph의 줄들이 현재 페이지에 있는 경우 저장
                    if (lineIdx > startLineInCurrentPage) {
                        // 부분 줄들의 높이 합산
                        val partialHeight = calculateLineRangeHeight(lineLayout, startLineInCurrentPage, lineIdx)
                        val partialBoundsInPage = RectEMU(
                            left = marginLeft,
                            top = contentY + topOffset + lineLayout.getLineTopOffset(startLineInCurrentPage),
                            right = pageWidth - marginRight,
                            bottom = contentY + topOffset + lineLayout.getLineTopOffset(startLineInCurrentPage) + partialHeight
                        )
                        currentPageParagraphs.add(
                            ParagraphInPage(
                                paragraph = paragraph,
                                startLine = startLineInCurrentPage,
                                endLine = lineIdx,
                                boundsInPage = partialBoundsInPage
                            )
                        )
                    } else if (currentPageParagraphs.isEmpty()) {
                        // 현재 페이지에 아무 내용도 없고, 이 Paragraph의 첫 줄도 안 들어가는 경우
                        // 무한 루프 방지: 최소 1줄은 현재 페이지에 배치
                        val singleLineHeight = lineHeight
                        val singleLineBounds = RectEMU(
                            left = marginLeft,
                            top = contentY + topOffset,
                            right = pageWidth - marginRight,
                            bottom = contentY + topOffset + singleLineHeight
                        )
                        currentPageParagraphs.add(
                            ParagraphInPage(
                                paragraph = paragraph,
                                startLine = startLineInCurrentPage,
                                endLine = lineIdx + 1,
                                boundsInPage = singleLineBounds
                            )
                        )

                        // 현재 페이지 저장
                        saveCurrentPage(
                            pageNumber = currentPageNumber,
                            pageOffsetY = pageOffsetY,
                            pageHeight = pageHeight,
                            marginTop = marginTop,
                            marginBottom = marginBottom,
                            paragraphs = currentPageParagraphs.toList()
                        )

                        // 새 페이지 시작
                        currentPageNumber++
                        pageOffsetY += pageHeight
                        contentY = marginTop
                        lineContentY = marginTop
                        currentPageParagraphs.clear()
                        startLineInCurrentPage = lineIdx + 1
                        // topOffset은 페이지 넘어가면 리셋
                        continue
                    }

                    // 현재 페이지 저장 (비어있지 않은 경우)
                    if (currentPageParagraphs.isNotEmpty()) {
                        saveCurrentPage(
                            pageNumber = currentPageNumber,
                            pageOffsetY = pageOffsetY,
                            pageHeight = pageHeight,
                            marginTop = marginTop,
                            marginBottom = marginBottom,
                            paragraphs = currentPageParagraphs.toList()
                        )
                    }

                    // 새 페이지 시작
                    currentPageNumber++
                    pageOffsetY += pageHeight
                    contentY = marginTop
                    lineContentY = marginTop
                    currentPageParagraphs.clear()
                    startLineInCurrentPage = lineIdx
                    // topOffset은 페이지 넘어가면 리셋 (첫 Paragraph 오프셋은 문서 첫 페이지에만 적용)
                }

                // 줄을 현재 페이지에 누적
                lineContentY += lineHeight
            }

            // Paragraph 완료: 남은 줄들을 현재 페이지에 추가
            if (startLineInCurrentPage < lineLayout.lineCount) {
                val remainingHeight = calculateLineRangeHeight(lineLayout, startLineInCurrentPage, lineLayout.lineCount)

                // 첫 줄의 top offset 결정
                val boundsTop = if (startLineInCurrentPage == 0) {
                    // 분할 안 된 경우: 원래 위치
                    contentY + topOffset
                } else {
                    // 분할된 경우 (새 페이지에서 시작): marginTop 위치
                    contentY
                }

                val remainingBoundsInPage = RectEMU(
                    left = marginLeft,
                    top = boundsTop,
                    right = pageWidth - marginRight,
                    bottom = boundsTop + remainingHeight
                )
                currentPageParagraphs.add(
                    ParagraphInPage(
                        paragraph = paragraph,
                        startLine = startLineInCurrentPage,
                        endLine = lineLayout.lineCount,
                        boundsInPage = remainingBoundsInPage
                    )
                )
            }

            // 다음 Paragraph의 contentY 업데이트
            // lineContentY는 이미 모든 줄 높이가 누적된 상태
            contentY = lineContentY
        }

        // Save the last page if it has content
        if (currentPageParagraphs.isNotEmpty()) {
            saveCurrentPage(
                pageNumber = currentPageNumber,
                pageOffsetY = pageOffsetY,
                pageHeight = pageHeight,
                marginTop = marginTop,
                marginBottom = marginBottom,
                paragraphs = currentPageParagraphs.toList()
            )
        } else if (section.paragraphs.isEmpty() && pageInfoCache.isEmpty()) {
            // Create at least one empty page for empty document
            saveCurrentPage(
                pageNumber = currentPageNumber,
                pageOffsetY = pageOffsetY,
                pageHeight = pageHeight,
                marginTop = marginTop,
                marginBottom = marginBottom,
                paragraphs = emptyList()
            )
        }
    }

    /**
     * 수동 Page Break를 실제로 적용할지 판단한다 (DOCUNOTE-119).
     *
     * 의미없는 페이지 분할(빈 페이지 생성)을 방지하기 위해 다음 조건에서는
     * pageBreakBefore 속성을 무시한다. MS Word 동작과 일치한다.
     *
     * 적용(honor):
     *  - 현재 페이지에 1개 이상의 ParagraphInPage가 누적되어 있고,
     *  - 문서의 첫 Paragraph가 아닌 경우
     *
     * 무시(ignore):
     *  1. 문서 전체의 첫 Paragraph: 이미 1페이지부터 시작하므로 Break 불필요
     *  2. 현재 페이지가 비어있는 경우: 직전 Paragraph가 자동 분할로 페이지를
     *     넘겨버려 이미 빈 페이지 상태 → 또 다른 페이지를 만들면 빈 페이지 발생
     *
     * @param currentPageParagraphs 현재 축적 중인 페이지의 Paragraph 조각 목록
     * @param isFirstParagraphInDocument 문서 전체에서 이 Paragraph가 처음인지
     * @return true: pageBreakBefore 적용, false: 무시
     */
    private fun shouldHonorPageBreak(
        currentPageParagraphs: List<ParagraphInPage>,
        isFirstParagraphInDocument: Boolean
    ): Boolean {
        if (isFirstParagraphInDocument) return false
        if (currentPageParagraphs.isEmpty()) return false
        return true
    }

    /**
     * 줄 범위의 높이 합산
     *
     * DOCUNOTE-115 Stage 4: 줄 단위 페이지 분할에서 부분 Paragraph의 높이를 계산할 때 사용.
     * startLine(inclusive)부터 endLine(exclusive)까지의 줄 높이를 합산한다.
     *
     * @param lineLayout Paragraph의 줄 바꿈 레이아웃
     * @param startLine 시작 줄 인덱스 (inclusive)
     * @param endLine 끝 줄 인덱스 (exclusive)
     * @return 줄 높이 합산 (EMU)
     */
    private fun calculateLineRangeHeight(lineLayout: ParagraphLineLayout, startLine: Int, endLine: Int): Int {
        var height = 0
        for (i in startLine until endLine.coerceAtMost(lineLayout.lineCount)) {
            height += lineLayout.lines[i].lineHeight
        }
        return height
    }

    /**
     * Save a completed page to the page cache
     *
     * v1.1 (DOCUNOTE-101): Helper method for page creation
     */
    private fun saveCurrentPage(
        pageNumber: Int,
        pageOffsetY: Int,
        pageHeight: Int,
        marginTop: Int,
        marginBottom: Int,
        paragraphs: List<ParagraphInPage>
    ) {
        val pageInfo = PageInfo(
            pageNumber = pageNumber,
            pageOffsetY = pageOffsetY,
            pageHeight = pageHeight,
            contentStartY = pageOffsetY + marginTop,
            contentEndY = pageOffsetY + pageHeight - marginBottom,
            paragraphs = paragraphs
        )
        pageInfoCache.add(pageInfo)
    }

    /**
     * 특정 Paragraph 레이아웃 무효화
     *
     * Paragraph의 내용이나 서식이 변경되었을 때 호출됩니다.
     * 레이아웃 재계산이 필요함을 표시합니다.
     *
     * MVP Phase 1: layoutValid 플래그만 false로 설정
     * - 실제 재계산은 명시적 calculateLayout() 호출 필요
     * - 모든 Paragraph 재계산 (특정 Paragraph만 재계산 불가)
     *
     * v1.1 (DOCUNOTE-101): pageInfoCache도 무효화됨
     *
     * Phase 2+ 개선:
     * - dirty Paragraph 추적
     * - 영향받는 후속 Paragraph만 재계산
     * - 자동 재계산 트리거
     *
     * @param paragraph 변경된 Paragraph
     */
    override fun invalidate(paragraph: Paragraph) {
        // MVP: 플래그만 설정 (전체 재계산 필요 표시)
        layoutValid = false

        // DOCUNOTE-115: 해당 Paragraph의 lineLayout 캐시 무효화
        lineLayoutCache.remove(paragraph.id)

        // v1.1: Page cache is also invalidated and will be recalculated
        // on next calculateLayout() call
        // Note: We don't clear pageInfoCache here to allow read-only access
        // until the next layout calculation

        // Phase 2+: 영향받는 Paragraph 식별 및 재계산
        // dirtyParagraphs.add(paragraph.id)
        // markDirtyFrom(paragraph)
    }

    /**
     * 특정 Paragraph의 경계 영역 반환
     *
     * 렌더링 시 Paragraph의 화면 위치를 조회하기 위해 사용됩니다.
     *
     * @param paragraph 조회할 Paragraph
     * @return 문서 좌표계 기준 경계 (EMU), 레이아웃 미계산 시 빈 RectEMU
     */
    override fun getParagraphBounds(paragraph: Paragraph): RectEMU {
        // 캐시에서 조회
        return layoutCache[paragraph.id]
            ?: RectEMU.empty()  // 레이아웃 미계산 시 빈 영역
    }

    /**
     * 레이아웃 계산 완료 여부 확인
     *
     * @return true: 레이아웃 유효, false: 재계산 필요
     */
    override fun isLayoutValid(): Boolean = layoutValid

    /**
     * 문서 전체 높이 가져오기
     *
     * 모든 Paragraph의 bounds를 합산하여 문서의 실제 높이를 반환합니다.
     * MainEditorView의 getMaxScrollY() 계산에 사용됩니다.
     *
     * 계산 방식:
     * 1. layoutCache에서 모든 Paragraph의 bounds 조회
     * 2. bounds.bottom 값 중 최댓값을 찾음
     * 3. FIRST_PARAGRAPH_OFFSET_PT가 이미 bounds에 포함되어 있음
     *
     * MVP Phase 1 제약사항:
     * - calculateLayout() 호출 전에는 0 반환
     * - 실시간 갱신 없음 (전체 재계산 필요)
     *
     * Phase 2+ 개선:
     * - 캐시된 문서 높이 유지 (매번 재계산 방지)
     * - Paragraph 추가/삭제 시 증분 업데이트
     *
     * @return 문서 전체 높이 (EMU 단위), 레이아웃 미계산 시 0
     */
    override fun getDocumentHeight(): Int {
        if (layoutCache.isEmpty()) {
            return 0
        }

        // 모든 Paragraph bounds의 bottom 값 중 최댓값 찾기
        return layoutCache.values.maxOfOrNull { it.bottom } ?: 0
    }

    /**
     * 선택 영역의 정밀한 bounds를 계산합니다 (Phase 1.5 완전 구현)
     *
     * Run 레벨에서 실제 텍스트 폭을 측정하여 정확한 selection bounds를 반환합니다.
     * Paragraph 전체 폭이 아닌, 선택된 텍스트의 실제 픽셀 폭을 계산합니다.
     *
     * 알고리즘:
     * 1. 유효성 검증 (offset 범위 체크)
     * 2. Paragraph bounds 가져오기 (기준점)
     * 3. 선택 영역에 해당하는 Run들 찾기 및 offset 매핑
     * 4. ITextMeasurement로 각 Run의 실제 텍스트 폭 측정 (DOCUNOTE-149 Stage 2 D6)
     * 5. Screen Pixel → EMU 변환
     * 6. 정밀한 RectEMU 반환
     *
     * Phase 1.5 구현 (DOCUNOTE-149 Stage 2 D6 갱신):
     * - ITextMeasurement.measureTextWidth(format, text) 사용 (DIP 강화)
     * - Run의 폰트 속성(family, size, style, weight) 반영
     * - 여러 Run에 걸친 selection 처리
     * - Context Menu 위치 정확도 개선 (3158px → ~100-200px)
     *
     * @param paragraph 선택 영역이 속한 Paragraph
     * @param startOffset Paragraph 내에서의 선택 시작 offset (inclusive)
     * @param endOffset Paragraph 내에서의 선택 종료 offset (exclusive)
     * @return 선택 영역의 정밀한 bounds (EMU 단위), 유효하지 않거나 텍스트 측정기 없으면 null
     */
    override fun getSelectionBounds(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int
    ): RectEMU? {
        // 1. 유효성 검증
        if (startOffset < 0 || endOffset < startOffset) {
            return null
        }

        // ITextMeasurement가 없으면 정밀 측정 불가 (fallback to Paragraph bounds)
        // DOCUNOTE-149 Stage 2 (D6): TextRenderer null 체크 → ITextMeasurement null 체크
        if (textMeasurement == null) {
            val paragraphBounds = getParagraphBounds(paragraph)
            return if (paragraphBounds == RectEMU.empty()) null else paragraphBounds
        }

        // 2. Paragraph bounds 가져오기 (기준점)
        val paragraphBounds = layoutCache[paragraph.id] ?: run {
            return null
        }

        // 3. 선택 영역의 Run들 찾기 및 offset 매핑
        val selectedRuns = mutableListOf<Triple<Run, Int, Int>>()  // (run, relativeStart, relativeEnd)
        var currentOffset = 0

        for (run in paragraph.runs) {
            val runLength = run.text.length
            val runEnd = currentOffset + runLength

            // 이 Run이 선택 영역과 겹치는지 확인
            if (runEnd > startOffset && currentOffset < endOffset) {
                val relativeStart = maxOf(0, startOffset - currentOffset)
                val relativeEnd = minOf(runLength, endOffset - currentOffset)
                selectedRuns.add(Triple(run, relativeStart, relativeEnd))
            }

            currentOffset = runEnd
        }

        if (selectedRuns.isEmpty()) {
            return null
        }

        // 4. ITextMeasurement를 사용한 실제 텍스트 폭 측정
        // DOCUNOTE-149 Stage 2 (D6): TextRenderer.measureWidthPixel(run, text) → ITextMeasurement.measureTextWidth(run.format, text)
        // (TextRenderer.measureWidthPixel 자체가 ITextMeasurement.measureTextWidth 위임이므로 측정 결과 동등)
        var accumulatedWidth = 0f
        var selectionStartX = 0f  // 선택 영역 시작 X 좌표 (픽셀)
        var isFirstRun = true

        for ((run, relativeStart, relativeEnd) in selectedRuns) {
            // Run 시작 전까지의 텍스트 폭 (offset)
            if (relativeStart > 0) {
                val textBefore = run.text.substring(0, relativeStart)
                val widthBefore = textMeasurement.measureTextWidth(run.format, textBefore)

                if (isFirstRun) {
                    selectionStartX += widthBefore
                }
            }

            // 선택된 부분의 텍스트 폭
            val selectedText = run.text.substring(relativeStart, relativeEnd)
            val selectedWidth = textMeasurement.measureTextWidth(run.format, selectedText)
            accumulatedWidth += selectedWidth

            isFirstRun = false
        }

        // 5. EMU 단위로 변환하여 RectEMU 생성
        val currentX = CoordinateSystem.emuToPixel(paragraphBounds.left, getDPI())
        val leftPixel = currentX + selectionStartX
        val rightPixel = leftPixel + accumulatedWidth

        val leftEMU = pixelsToEMU(leftPixel)
        val rightEMU = pixelsToEMU(rightPixel)

        return RectEMU(
            left = leftEMU,
            top = paragraphBounds.top,
            right = rightEMU,
            bottom = paragraphBounds.bottom
        )
    }

    /**
     * Screen pixels를 EMU (English Metric Units)로 변환합니다.
     *
     * @param pixels Screen pixel 값
     * @return EMU 값 (1 inch = 914,400 EMU)
     */
    private fun pixelsToEMU(pixels: Float): Int {
        val dpi = getDPI()
        return CoordinateSystem.pixelToEMU(pixels, dpi)
    }

    /**
     * 현재 화면의 DPI를 가져옵니다.
     *
     * @return DPI 값 (생성자로 주입됨)
     */
    private fun getDPI(): Float {
        return defaultDpi
    }

    // ========================================================================
    // Private Helper Methods
    // ========================================================================

    /**
     * Paragraph 높이 추정
     *
     * MVP Phase 1: 단순 추정 방식
     * - Run 중 가장 큰 폰트 크기 사용
     * - 항상 1줄로 가정 (줄 바꿈 무시)
     * - DrawingElement 높이 무시
     *
     * Phase 2+ 개선:
     * - ITextMeasurement.measureTextWidth/getTextHeight 로 정확한 측정 (DOCUNOTE-149 Stage 2 D6)
     * - 줄 바꿈 계산 (pageWidth 고려)
     * - DrawingElement 높이 포함
     * - 줄 간격(lineSpacing) 고려
     *
     * @param paragraph 높이를 추정할 Paragraph
     * @return 추정된 높이 (EMU)
     */
    private fun estimateParagraphHeight(paragraph: Paragraph): Int {
        if (paragraph.runs.isEmpty()) {
            // 빈 Paragraph: 기본 줄 높이
            return CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        }

        // Run별 추정 높이 계산
        val runHeights = paragraph.runs.map { run ->
            val fontSize = run.format.getFontSizeInPoints()
            CoordinateSystem.pointToEMU(fontSize)
        }

        // MVP: 가장 큰 Run 높이 사용 (줄 바꿈 무시)
        val maxRunHeight = runHeights.maxOrNull() ?: CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_FONT_SIZE_PT)

        // MVP: 항상 1줄로 가정
        // Phase 2+: 실제 줄 수 계산
        val estimatedLines = 1

        return maxRunHeight * estimatedLines
    }

    /**
     * ILineBreaker가 없을 때 기존 1줄 가정 동작을 유지하는 fallback 메서드
     *
     * DOCUNOTE-115 Stage 3: calculateSectionLayout()에서 lineBreaker가 null일 때 호출.
     * 기존 estimateParagraphHeight()의 높이를 사용하여 1줄짜리 ParagraphLineLayout을 생성한다.
     *
     * 이 메서드는 ILineBreaker가 주입되면 호출되지 않으므로 사실상 dead code가 되지만,
     * lineBreaker 미주입 시의 안전한 fallback으로 유지한다.
     *
     * @param paragraph 레이아웃을 생성할 Paragraph
     * @return 1줄짜리 ParagraphLineLayout (기존 estimateParagraphHeight 높이 사용)
     */
    private fun createSingleLineLayout(paragraph: Paragraph): ParagraphLineLayout {
        val height = estimateParagraphHeight(paragraph)
        val segments = paragraph.runs.map { run ->
            // DOCUNOTE-149 Stage 2 (D6): TextRenderer.measureText(run, dpi).width → ITextMeasurement.measureTextWidth(run.format, run.text) + EMU 변환
            // (TextRenderer.measureText 본체가 ITextMeasurement.measureTextWidth + CoordinateSystem.pixelToEMU 위임이므로 의미 동등)
            val widthEMU = try {
                textMeasurement?.let {
                    val widthPixel = it.measureTextWidth(run.format, run.text)
                    CoordinateSystem.pixelToEMU(widthPixel, getDPI())
                } ?: 0
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Fallback: 텍스트 측정 실패 시 0으로 대체
                // 이 경로는 lineBreaker 미주입 시의 fallback이므로 정확한 폭은 필수가 아님
                0
            }
            LineSegment(
                run = run,
                startOffset = 0,
                endOffset = run.text.length,
                widthEMU = widthEMU
            )
        }
        // DOCUNOTE-146 Stage 7 (UDQ-2): magic 0.8 을 LayoutConstants.BASELINE_OFFSET_RATIO 로 위임
        val baselineOffset = (height * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        return ParagraphLineLayout(
            paragraphId = paragraph.id,
            lines = listOf(
                LineInfo(
                    lineIndex = 0,
                    segments = segments,
                    lineHeight = height,
                    baselineOffset = baselineOffset,
                    width = segments.sumOf { it.widthEMU }
                )
            ),
            totalHeight = height
        )
    }

    // ========================================================================
    // Line Layout Methods (DOCUNOTE-115)
    // ========================================================================

    /**
     * 특정 Paragraph의 줄 바꿈 레이아웃 결과 조회
     *
     * calculateLayout() 호출 후 캐싱된 줄 바꿈 결과를 반환한다.
     * lineBreaker가 null이면 (Stage 1 상태) null을 반환한다.
     *
     * @param paragraphId Paragraph UUID
     * @return ParagraphLineLayout 또는 null (레이아웃 미계산 또는 lineBreaker 미설정 시)
     */
    override fun getLineLayout(paragraphId: String): ParagraphLineLayout? {
        return lineLayoutCache[paragraphId]
    }

    // ========================================================================
    // Page Model Methods (v1.1 - DOCUNOTE-101)
    // ========================================================================

    /**
     * Get all pages in the document
     *
     * Returns a list of PageInfo objects representing each page in the document.
     * Pages are calculated during calculateLayout() and cached.
     *
     * v1.1 (DOCUNOTE-101): New method for multi-page document support.
     *
     * @return List of PageInfo objects, empty if layout not calculated
     */
    override fun getPages(): List<PageInfo> {
        return pageInfoCache.toList()
    }

    /**
     * Get the page containing a specific Y coordinate
     *
     * Finds which page contains the given document Y coordinate (EMU).
     * Uses binary search for O(log n) lookup performance.
     *
     * v1.1 (DOCUNOTE-101): New method for page navigation.
     *
     * @param y Document Y coordinate (EMU)
     * @return PageInfo for the page containing y, or null if y is out of bounds
     */
    override fun getPageForY(y: Int): PageInfo? {
        if (pageInfoCache.isEmpty() || y < 0) {
            return null
        }

        // Binary search for the page containing y
        var low = 0
        var high = pageInfoCache.size - 1

        while (low <= high) {
            val mid = (low + high) / 2
            val page = pageInfoCache[mid]

            when {
                y < page.pageOffsetY -> high = mid - 1
                y >= page.pageBottomY -> low = mid + 1
                else -> return page  // y is within this page
            }
        }

        // Check if y is beyond the last page
        val lastPage = pageInfoCache.lastOrNull()
        if (lastPage != null && y >= lastPage.pageOffsetY && y < lastPage.pageBottomY) {
            return lastPage
        }

        return null
    }

    /**
     * Get pages visible within the current viewport
     *
     * Returns a list of PageInfo objects that intersect with the given viewport.
     * Used for efficient rendering (only render visible pages).
     *
     * v1.1 (DOCUNOTE-101): New method for viewport-based page culling.
     * DOCUNOTE-149 Stage 1 (D7): RectF → Rectangle2D (Domain Layer 순수성 회복).
     *
     * Algorithm:
     * 1. Convert viewport from content pixels to EMU
     * 2. Find first page that intersects with viewport top
     * 3. Collect all pages until viewport bottom
     *
     * @param viewport Visible area in content pixels (after reverse transform)
     *                 — Rectangle2D (Platform-agnostic, Domain Layer 타입)
     * @return List of PageInfo objects visible in the viewport
     */
    override fun getVisiblePages(viewport: Rectangle2D): List<PageInfo> {
        if (pageInfoCache.isEmpty()) {
            return emptyList()
        }

        // Convert viewport to EMU
        val dpi = getDPI()
        val viewportTopEMU = CoordinateSystem.pixelToEMU(viewport.top, dpi)
        val viewportBottomEMU = CoordinateSystem.pixelToEMU(viewport.bottom, dpi)

        val visiblePages = mutableListOf<PageInfo>()

        for (page in pageInfoCache) {
            // Check if page intersects with viewport
            val pageTop = page.pageOffsetY
            val pageBottom = page.pageBottomY

            // Page is visible if: pageBottom > viewportTop AND pageTop < viewportBottom
            if (pageBottom > viewportTopEMU && pageTop < viewportBottomEMU) {
                visiblePages.add(page)
            }

            // Early exit if we've passed the viewport
            if (pageTop >= viewportBottomEMU) {
                break
            }
        }

        return visiblePages
    }

    /**
     * Get total number of pages in the document
     *
     * v1.1 (DOCUNOTE-101): New method for page count display.
     *
     * @return Total page count, 0 if layout not calculated
     */
    override fun getPageCount(): Int {
        return pageInfoCache.size
    }
}
