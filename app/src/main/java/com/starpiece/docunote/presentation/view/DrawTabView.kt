package com.starpiece.docunote.presentation.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.starpiece.docunote.R
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.input.InputMode

/**
 * DRAW 탭 UI 컴포넌트 (MVP Phase 2 - Handwriting Module Integration)
 *
 * 기능:
 * 1. 입력 모드 전환 (텍스트/손글씨)
 * 2. 펜 타입 선택 (일반 펜/압력 펜/형광펜)
 * 3. 펜 색상 선택 (펜 타입별 색상 팔레트)
 * 4. 펜 굵기 조절 (1.0~10.0pt, 0.5pt 단위)
 * 5. 실행 취소/다시 실행
 *
 * @property tabContentView 탭 컨텐츠 ViewGroup
 * @property onInputModeChanged 입력 모드 변경 콜백
 * @property onPenConfigChanged 펜 설정 변경 콜백
 * @property onUndoClicked 실행 취소 버튼 클릭 콜백
 * @property onRedoClicked 다시 실행 버튼 클릭 콜백
 */
class DrawTabView(
    private val tabContentView: ViewGroup,
    private val onInputModeChanged: (InputMode) -> Unit,
    private val onPenConfigChanged: (PenConfig) -> Unit,
    private val onUndoClicked: () -> Unit,
    private val onRedoClicked: () -> Unit,
    private val onStylusOnlyModeChanged: (Boolean) -> Unit
) {
    private val context: Context = tabContentView.context

    // UI 요소
    private lateinit var btnModeText: Button
    private lateinit var btnModeHandwriting: Button

    private lateinit var btnPenNormal: Button
    private lateinit var btnPenPressure: Button
    private lateinit var btnPenHighlighter: Button

    private lateinit var colorPaletteNormal: View
    private lateinit var colorPaletteHighlighter: View

    private lateinit var seekbarThickness: SeekBar
    private lateinit var tvThickness: TextView
    private lateinit var previewLine: View

    private lateinit var switchStylusOnly: androidx.appcompat.widget.SwitchCompat
    private lateinit var tvStylusModeDescription: TextView

    private lateinit var btnUndo: Button
    private lateinit var btnRedo: Button

    // 색상 버튼 맵 (일반 펜/압력 펜)
    private val normalColorButtons = mutableMapOf<Int, Int>()

    // 색상 버튼 맵 (형광펜)
    private val highlighterColorButtons = mutableMapOf<Int, Int>()

    // 현재 펜 설정 상태
    private var currentPenConfig = PenConfig(
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f
    )

    // 현재 입력 모드 (true: 손글씨, false: 텍스트)
    private var isHandwritingMode = true

    /**
     * 설정
     *
     * UI 요소를 찾고 이벤트 리스너를 설정합니다.
     * HomeTabView와 유사한 패턴 사용
     */
    fun setup() {
        // UI 요소 찾기
        btnModeText = tabContentView.findViewById(R.id.btn_mode_text)
        btnModeHandwriting = tabContentView.findViewById(R.id.btn_mode_handwriting)

        btnPenNormal = tabContentView.findViewById(R.id.btn_pen_normal)
        btnPenPressure = tabContentView.findViewById(R.id.btn_pen_pressure)
        btnPenHighlighter = tabContentView.findViewById(R.id.btn_pen_highlighter)

        colorPaletteNormal = tabContentView.findViewById(R.id.color_palette_normal)
        colorPaletteHighlighter = tabContentView.findViewById(R.id.color_palette_highlighter)

        seekbarThickness = tabContentView.findViewById(R.id.seekbar_pen_thickness)
        tvThickness = tabContentView.findViewById(R.id.tv_pen_thickness)
        previewLine = tabContentView.findViewById(R.id.preview_line)

        switchStylusOnly = tabContentView.findViewById(R.id.switch_stylus_only)
        tvStylusModeDescription = tabContentView.findViewById(R.id.tv_stylus_mode_description)

        btnUndo = tabContentView.findViewById(R.id.btn_undo)
        btnRedo = tabContentView.findViewById(R.id.btn_redo)

        // 색상 버튼 맵 초기화
        initializeColorMaps()

        // 이벤트 리스너 설정
        setupInputModeButtons()
        setupPenTypeButtons()
        setupColorPalettes()
        setupThicknessControl()
        setupStylusModeToggle()
        setupToolButtons()

        // 초기 상태 설정
        updateInputModeUI()
        updatePenTypeUI()
        selectColor(R.id.color_pen_black)
        updatePreview()
    }

    /**
     * 색상 버튼 맵 초기화
     */
    private fun initializeColorMaps() {
        normalColorButtons[R.id.color_pen_black] = ContextCompat.getColor(context, R.color.pen_black)
        normalColorButtons[R.id.color_pen_red] = ContextCompat.getColor(context, R.color.pen_red)
        normalColorButtons[R.id.color_pen_blue] = ContextCompat.getColor(context, R.color.pen_blue)
        normalColorButtons[R.id.color_pen_green] = ContextCompat.getColor(context, R.color.pen_green)
        normalColorButtons[R.id.color_pen_yellow] = ContextCompat.getColor(context, R.color.pen_yellow)

        highlighterColorButtons[R.id.color_highlighter_yellow] = ContextCompat.getColor(context, R.color.highlighter_yellow)
        highlighterColorButtons[R.id.color_highlighter_green] = ContextCompat.getColor(context, R.color.highlighter_green)
        highlighterColorButtons[R.id.color_highlighter_magenta] = ContextCompat.getColor(context, R.color.highlighter_magenta)
        highlighterColorButtons[R.id.color_highlighter_orange] = ContextCompat.getColor(context, R.color.highlighter_orange)
        highlighterColorButtons[R.id.color_highlighter_sky_blue] = ContextCompat.getColor(context, R.color.highlighter_sky_blue)
        highlighterColorButtons[R.id.color_highlighter_purple] = ContextCompat.getColor(context, R.color.highlighter_purple)
    }

    /**
     * 입력 모드 토글 버튼 설정
     */
    private fun setupInputModeButtons() {
        btnModeText.setOnClickListener {
            isHandwritingMode = false
            updateInputModeUI()
            onInputModeChanged(InputMode.TextInput)
        }

        btnModeHandwriting.setOnClickListener {
            isHandwritingMode = true
            updateInputModeUI()
            onInputModeChanged(InputMode.HandwritingInput)
        }
    }

    /**
     * 펜 타입 버튼 설정
     */
    private fun setupPenTypeButtons() {
        btnPenNormal.setOnClickListener {
            currentPenConfig = currentPenConfig.copy(penType = PenType.PEN)
            updatePenTypeUI()
            notifyPenConfigChanged()
        }

        btnPenPressure.setOnClickListener {
            currentPenConfig = currentPenConfig.copy(penType = PenType.PRESSURE_PEN)
            updatePenTypeUI()
            notifyPenConfigChanged()
        }

        btnPenHighlighter.setOnClickListener {
            currentPenConfig = currentPenConfig.copy(penType = PenType.HIGHLIGHTER)
            updatePenTypeUI()
            notifyPenConfigChanged()
        }
    }

    /**
     * 색상 팔레트 설정
     */
    private fun setupColorPalettes() {
        // 일반 펜/압력 펜 색상
        normalColorButtons.forEach { (viewId, color) ->
            tabContentView.findViewById<View>(viewId)?.setOnClickListener {
                currentPenConfig = currentPenConfig.copy(color = color)
                selectColor(viewId)
                notifyPenConfigChanged()
            }
        }

        // 형광펜 색상
        highlighterColorButtons.forEach { (viewId, color) ->
            tabContentView.findViewById<View>(viewId)?.setOnClickListener {
                currentPenConfig = currentPenConfig.copy(color = color)
                selectColor(viewId)
                notifyPenConfigChanged()
            }
        }
    }

    /**
     * 펜 굵기 조절 설정
     */
    private fun setupThicknessControl() {
        seekbarThickness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                // SeekBar 값: 0~18 → 펜 굵기: 1.0~10.0pt (0.5pt 단위)
                val thickness = 1.0f + (progress * 0.5f)
                currentPenConfig = currentPenConfig.copy(baseWidth = thickness)
                tvThickness.text = String.format("%.1fpt", thickness)
                updatePreview()

                if (fromUser) {
                    notifyPenConfigChanged()
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    /**
     * 스타일러스 모드 토글 설정
     */
    private fun setupStylusModeToggle() {
        switchStylusOnly.setOnCheckedChangeListener { _, isChecked ->
            onStylusOnlyModeChanged(isChecked)
            updateStylusModeDescription(isChecked)
        }
    }

    /**
     * 도구 버튼 설정
     */
    private fun setupToolButtons() {
        btnUndo.setOnClickListener { onUndoClicked() }
        btnRedo.setOnClickListener { onRedoClicked() }
    }

    /**
     * 입력 모드 UI 업데이트
     */
    private fun updateInputModeUI() {
        if (isHandwritingMode) {
            setButtonActive(btnModeHandwriting)
            setButtonInactive(btnModeText)
        } else {
            setButtonActive(btnModeText)
            setButtonInactive(btnModeHandwriting)
        }
    }

    /**
     * 펜 타입 UI 업데이트
     */
    private fun updatePenTypeUI() {
        // 버튼 활성화 상태
        when (currentPenConfig.penType) {
            PenType.PEN -> {
                setButtonActive(btnPenNormal)
                setButtonInactive(btnPenPressure)
                setButtonInactive(btnPenHighlighter)
            }
            PenType.PRESSURE_PEN -> {
                setButtonInactive(btnPenNormal)
                setButtonActive(btnPenPressure)
                setButtonInactive(btnPenHighlighter)
            }
            PenType.HIGHLIGHTER -> {
                setButtonInactive(btnPenNormal)
                setButtonInactive(btnPenPressure)
                setButtonActive(btnPenHighlighter)
            }
            PenType.ERASER -> {
                setButtonInactive(btnPenNormal)
                setButtonInactive(btnPenPressure)
                setButtonInactive(btnPenHighlighter)
                // 지우개는 색상 팔레트 숨김
            }
        }

        // 색상 팔레트 전환
        if (currentPenConfig.penType == PenType.HIGHLIGHTER) {
            colorPaletteNormal.visibility = View.GONE
            colorPaletteHighlighter.visibility = View.VISIBLE

            // 형광펜 첫 번째 색상으로 초기화
            val firstHighlighterColor = highlighterColorButtons.entries.first()
            currentPenConfig = currentPenConfig.copy(color = firstHighlighterColor.value)
            selectColor(firstHighlighterColor.key)
        } else if (currentPenConfig.penType == PenType.ERASER) {
            // 지우개는 색상 팔레트 숨김
            colorPaletteNormal.visibility = View.GONE
            colorPaletteHighlighter.visibility = View.GONE
        } else {
            colorPaletteNormal.visibility = View.VISIBLE
            colorPaletteHighlighter.visibility = View.GONE

            // 일반 펜 첫 번째 색상으로 초기화
            val firstNormalColor = normalColorButtons.entries.first()
            currentPenConfig = currentPenConfig.copy(color = firstNormalColor.value)
            selectColor(firstNormalColor.key)
        }

        updatePreview()
    }

    /**
     * 색상 선택 (활성 테두리 표시)
     */
    private fun selectColor(selectedViewId: Int) {
        // 모든 색상 버튼의 테두리 제거
        (normalColorButtons.keys + highlighterColorButtons.keys).forEach { viewId ->
            val colorView = tabContentView.findViewById<View>(viewId)
            val color = normalColorButtons[viewId] ?: highlighterColorButtons[viewId] ?: Color.BLACK
            colorView?.background = createColorBackground(color, isSelected = false)
        }

        // 선택된 색상 버튼에 테두리 추가
        tabContentView.findViewById<View>(selectedViewId)?.let { colorView ->
            val color = normalColorButtons[selectedViewId]
                ?: highlighterColorButtons[selectedViewId]
                ?: Color.BLACK

            colorView.background = createColorBackground(color, isSelected = true)
        }
    }

    /**
     * 색상 버튼 배경 생성 (원형, 선택 시 테두리)
     */
    private fun createColorBackground(color: Int, isSelected: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            if (isSelected) {
                setStroke(
                    dpToPx(4f).toInt(),
                    ContextCompat.getColor(context, R.color.pen_color_border_active)
                )
            }
        }
    }

    /**
     * 미리보기 선 업데이트
     */
    private fun updatePreview() {
        val layoutParams = previewLine.layoutParams
        layoutParams.height = dpToPx(currentPenConfig.baseWidth).toInt()
        previewLine.layoutParams = layoutParams

        previewLine.setBackgroundColor(currentPenConfig.color)
    }

    /**
     * 버튼 활성 상태 설정
     */
    private fun setButtonActive(button: Button) {
        button.setBackgroundColor(
            ContextCompat.getColor(context, R.color.accent_blue_light)
        )
        button.setTextColor(
            ContextCompat.getColor(context, R.color.accent_blue)
        )
    }

    /**
     * 버튼 비활성 상태 설정
     */
    private fun setButtonInactive(button: Button) {
        button.setBackgroundColor(
            ContextCompat.getColor(context, R.color.background_white)
        )
        button.setTextColor(
            ContextCompat.getColor(context, R.color.text_primary)
        )
    }

    /**
     * 펜 설정 변경 알림
     */
    private fun notifyPenConfigChanged() {
        onPenConfigChanged(currentPenConfig)
        updatePreview()
    }

    /**
     * 외부에서 펜 설정 업데이트
     */
    fun updatePenConfig(penConfig: PenConfig) {
        currentPenConfig = penConfig
        updatePenTypeUI()
        updatePreview()

        // SeekBar 업데이트
        val progress = ((penConfig.baseWidth - 1.0f) / 0.5f).toInt()
        seekbarThickness.progress = progress
        tvThickness.text = String.format("%.1fpt", penConfig.baseWidth)
    }

    /**
     * 입력 모드 설정
     */
    fun setInputMode(mode: InputMode) {
        isHandwritingMode = (mode == InputMode.HandwritingInput)
        updateInputModeUI()
    }

    /**
     * 스타일러스 전용 모드 설정
     */
    fun setStylusOnlyMode(enabled: Boolean) {
        switchStylusOnly.isChecked = enabled
        updateStylusModeDescription(enabled)
    }

    /**
     * 스타일러스 모드 설명 텍스트 업데이트
     */
    private fun updateStylusModeDescription(stylusOnlyMode: Boolean) {
        val descriptionResId = if (stylusOnlyMode) {
            R.string.stylus_only_mode_description_on
        } else {
            R.string.stylus_only_mode_description_off
        }
        tvStylusModeDescription.setText(descriptionResId)
    }

    /**
     * dp를 px로 변환
     */
    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        )
    }
}
