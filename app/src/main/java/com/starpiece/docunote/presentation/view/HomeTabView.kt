package com.starpiece.docunote.presentation.view

import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.Button
import android.widget.Spinner
import com.starpiece.docunote.R
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.application.viewmodel.FormattingViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel

/**
 * HOME 탭 뷰 (MVP Phase 1)
 *
 * 책임:
 * - 텍스트 서식 도구 UI 관리
 * - 도구 버튼 클릭 이벤트 처리
 * - ViewModel 상태에 따른 버튼 상태 업데이트
 *
 * MVP Phase 1 도구:
 * - Bold (토글 버튼)
 * - Italic (토글 버튼)
 * - Underline (토글 버튼)
 * - 폰트 패밀리 (Sans Serif/Serif/Monospace 스피너)
 * - 폰트 크기 (Small/Normal/Large 스피너)
 * - 정렬 (좌/중/우 버튼)
 *
 * Phase 2 추가 예정:
 * - 텍스트 색상
 * - 배경 색상
 * - 글머리 기호
 * - 줄 간격
 *
 * 사용 예시:
 * ```kotlin
 * val homeTabView = HomeTabView(tabContentView, viewModel)
 * homeTabView.setup()
 * ```
 *
 * @property tabContentView HOME 탭 컨텐츠 ViewGroup
 * @property viewModel 편집 ViewModel
 */
class HomeTabView(
    private val tabContentView: ViewGroup,
    private val formattingViewModel: FormattingViewModel,
    private val paragraphViewModel: ParagraphViewModel
) {

    // 스타일 버튼
    private lateinit var btnBold: Button
    private lateinit var btnItalic: Button
    private lateinit var btnUnderline: Button

    // 폰트 패밀리 스피너
    private lateinit var spinnerFontFamily: Spinner

    // 폰트 크기 스피너
    private lateinit var spinnerFontSize: Spinner

    // 정렬 버튼
    private lateinit var btnAlignLeft: Button
    private lateinit var btnAlignCenter: Button
    private lateinit var btnAlignRight: Button

    // 문서 버튼
    private lateinit var btnSave: Button
    private lateinit var btnLoad: Button

    // 현재 선택된 폰트 패밀리 인덱스
    private var currentFontFamilyIndex: Int = 0 // SANS_SERIF (기본값)

    // 현재 선택된 폰트 크기 인덱스
    private var currentFontSizeIndex: Int = 1 // Normal (기본값)

    /**
     * 설정
     *
     * UI 요소를 찾고 이벤트 리스너를 설정합니다.
     */
    fun setup() {
        // UI 요소 찾기
        btnBold = tabContentView.findViewById(R.id.btn_bold)
        btnItalic = tabContentView.findViewById(R.id.btn_italic)
        btnUnderline = tabContentView.findViewById(R.id.btn_underline)
        spinnerFontFamily = tabContentView.findViewById(R.id.spinner_font_family)
        spinnerFontSize = tabContentView.findViewById(R.id.spinner_font_size)
        btnAlignLeft = tabContentView.findViewById(R.id.btn_align_left)
        btnAlignCenter = tabContentView.findViewById(R.id.btn_align_center)
        btnAlignRight = tabContentView.findViewById(R.id.btn_align_right)
        btnSave = tabContentView.findViewById(R.id.btn_save)
        btnLoad = tabContentView.findViewById(R.id.btn_load)

        // 이벤트 리스너 설정
        setupStyleButtons()
        setupFontFamilySpinner()
        setupFontSizeSpinner()
        setupAlignmentButtons()
        setupDocumentButtons()
    }

    /**
     * 스타일 버튼 설정
     */
    private fun setupStyleButtons() {
        // Bold 버튼
        btnBold.setOnClickListener {
            onBoldClicked()
        }

        // Italic 버튼
        btnItalic.setOnClickListener {
            onItalicClicked()
        }

        // Underline 버튼
        btnUnderline.setOnClickListener {
            onUnderlineClicked()
        }
    }

    /**
     * 폰트 패밀리 스피너 설정
     */
    private fun setupFontFamilySpinner() {
        spinnerFontFamily.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != currentFontFamilyIndex) {
                    currentFontFamilyIndex = position
                    onFontFamilyChanged(position)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                // 아무것도 하지 않음
            }
        }
    }

    /**
     * 폰트 크기 스피너 설정
     */
    private fun setupFontSizeSpinner() {
        spinnerFontSize.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != currentFontSizeIndex) {
                    currentFontSizeIndex = position
                    onFontSizeChanged(position)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                // 아무것도 하지 않음
            }
        }
    }

    /**
     * 정렬 버튼 설정
     */
    private fun setupAlignmentButtons() {
        btnAlignLeft.setOnClickListener {
            onAlignmentChanged(TextAlignment.LEFT)
        }

        btnAlignCenter.setOnClickListener {
            onAlignmentChanged(TextAlignment.CENTER)
        }

        btnAlignRight.setOnClickListener {
            onAlignmentChanged(TextAlignment.RIGHT)
        }
    }

    /**
     * 문서 버튼 설정 (저장/불러오기)
     */
    private fun setupDocumentButtons() {
        btnSave.setOnClickListener {
            onSaveClicked()
        }

        btnLoad.setOnClickListener {
            onLoadClicked()
        }
    }

    /**
     * Bold 버튼 클릭 이벤트
     */
    private fun onBoldClicked() {
        formattingViewModel.toggleBold()
    }

    /**
     * Italic 버튼 클릭 이벤트
     */
    private fun onItalicClicked() {
        formattingViewModel.toggleItalic()
    }

    /**
     * Underline 버튼 클릭 이벤트
     */
    private fun onUnderlineClicked() {
        formattingViewModel.toggleUnderline()
    }

    /**
     * 폰트 패밀리 변경 이벤트
     *
     * @param familyIndex 폰트 패밀리 인덱스 (0: Sans Serif, 1: Serif, 2: Monospace)
     */
    private fun onFontFamilyChanged(familyIndex: Int) {
        val fontFamily = when (familyIndex) {
            0 -> FontFamily.SANS_SERIF
            1 -> FontFamily.SERIF
            2 -> FontFamily.MONOSPACE
            else -> FontFamily.SANS_SERIF
        }
        formattingViewModel.setFontFamily(fontFamily)
    }

    /**
     * 폰트 크기 변경 이벤트 (DOCUNOTE-39)
     *
     * @param sizeIndex 폰트 크기 인덱스 (0: Small/12pt, 1: Normal/14pt, 2: Large/18pt)
     */
    private fun onFontSizeChanged(sizeIndex: Int) {
        // DOCUNOTE-39: Float 타입으로 변경
        val fontSize = when (sizeIndex) {
            0 -> 12f  // Small
            1 -> 14f  // Normal (기본값과 동일)
            2 -> 18f  // Large
            else -> FontSizePresets.DEFAULT
        }
        formattingViewModel.setFontSize(fontSize)
    }

    /**
     * 정렬 변경 이벤트
     *
     * @param alignment 새로운 정렬
     */
    private fun onAlignmentChanged(alignment: TextAlignment) {
        paragraphViewModel.applyAlignment(alignment)
    }

    /**
     * 저장 버튼 클릭 이벤트
     *
     * EditorActivity의 saveDocument()를 호출하여 SAF를 통해 저장합니다.
     */
    private fun onSaveClicked() {
        Log.d("HomeTabView", "Save button clicked")

        // MainActivity의 saveDocument() 호출
        val activity = tabContentView.context as? com.starpiece.docunote.presentation.view.EditorActivity
        activity?.saveDocument() ?: Log.e("HomeTabView", "Activity is not EditorActivity")
    }

    /**
     * 불러오기 버튼 클릭 이벤트
     *
     * EditorActivity의 loadDocument()를 호출하여 SAF를 통해 불러옵니다.
     */
    private fun onLoadClicked() {
        Log.d("HomeTabView", "Load button clicked")

        // MainActivity의 loadDocument() 호출
        val activity = tabContentView.context as? com.starpiece.docunote.presentation.view.EditorActivity
        activity?.loadDocument() ?: Log.e("HomeTabView", "Activity is not EditorActivity")
    }

    /**
     * 서식 상태 업데이트
     *
     * ViewModel의 서식 상태가 변경될 때 호출됩니다.
     * 버튼 상태를 업데이트합니다.
     *
     * @param format 현재 서식 상태
     */
    fun updateFormatState(format: SimpleTextFormat) {
        // Bold 버튼 상태
        if (format.isBold) {
            btnBold.setBackgroundColor(tabContentView.context.getColor(R.color.accent_blue_light))
            btnBold.setTextColor(tabContentView.context.getColor(R.color.accent_blue))
        } else {
            btnBold.setBackgroundColor(tabContentView.context.getColor(android.R.color.transparent))
            btnBold.setTextColor(tabContentView.context.getColor(R.color.text_primary))
        }

        // Italic 버튼 상태
        if (format.isItalic) {
            btnItalic.setBackgroundColor(tabContentView.context.getColor(R.color.accent_blue_light))
            btnItalic.setTextColor(tabContentView.context.getColor(R.color.accent_blue))
        } else {
            btnItalic.setBackgroundColor(tabContentView.context.getColor(android.R.color.transparent))
            btnItalic.setTextColor(tabContentView.context.getColor(R.color.text_primary))
        }

        // Underline 버튼 상태
        if (format.isUnderline) {
            btnUnderline.setBackgroundColor(tabContentView.context.getColor(R.color.accent_blue_light))
            btnUnderline.setTextColor(tabContentView.context.getColor(R.color.accent_blue))
        } else {
            btnUnderline.setBackgroundColor(tabContentView.context.getColor(android.R.color.transparent))
            btnUnderline.setTextColor(tabContentView.context.getColor(R.color.text_primary))
        }

        // 폰트 패밀리 스피너 상태
        val fontFamilyIndex = when (format.fontFamily) {
            FontFamily.SANS_SERIF -> 0
            FontFamily.SERIF -> 1
            FontFamily.MONOSPACE -> 2
        }
        if (spinnerFontFamily.selectedItemPosition != fontFamilyIndex) {
            spinnerFontFamily.setSelection(fontFamilyIndex)
            currentFontFamilyIndex = fontFamilyIndex
        }

        // 폰트 크기 스피너 상태 (DOCUNOTE-39: Float 타입으로 변경)
        val fontSizeIndex = when {
            format.fontSize <= 13f -> 0  // Small (12pt 이하)
            format.fontSize <= 16f -> 1  // Normal (14pt 근처)
            else -> 2                    // Large (18pt 이상)
        }
        if (spinnerFontSize.selectedItemPosition != fontSizeIndex) {
            spinnerFontSize.setSelection(fontSizeIndex)
            currentFontSizeIndex = fontSizeIndex
        }
    }

    /**
     * 정렬 상태 업데이트
     *
     * ViewModel의 정렬 상태가 변경될 때 호출됩니다.
     * 정렬 버튼 상태를 업데이트합니다.
     *
     * @param alignment 현재 정렬 상태
     */
    fun updateAlignmentState(alignment: TextAlignment) {
        // 모든 정렬 버튼 초기화
        val normalColor = tabContentView.context.getColor(android.R.color.transparent)
        val normalTextColor = tabContentView.context.getColor(R.color.text_primary)
        val activeColor = tabContentView.context.getColor(R.color.accent_blue_light)
        val activeTextColor = tabContentView.context.getColor(R.color.accent_blue)

        btnAlignLeft.setBackgroundColor(normalColor)
        btnAlignLeft.setTextColor(normalTextColor)
        btnAlignCenter.setBackgroundColor(normalColor)
        btnAlignCenter.setTextColor(normalTextColor)
        btnAlignRight.setBackgroundColor(normalColor)
        btnAlignRight.setTextColor(normalTextColor)

        // 현재 정렬 버튼 강조
        when (alignment) {
            TextAlignment.LEFT -> {
                btnAlignLeft.setBackgroundColor(activeColor)
                btnAlignLeft.setTextColor(activeTextColor)
            }
            TextAlignment.CENTER -> {
                btnAlignCenter.setBackgroundColor(activeColor)
                btnAlignCenter.setTextColor(activeTextColor)
            }
            TextAlignment.RIGHT -> {
                btnAlignRight.setBackgroundColor(activeColor)
                btnAlignRight.setTextColor(activeTextColor)
            }
            else -> {
                // JUSTIFY는 MVP Phase 1에서 지원하지 않음
                btnAlignLeft.setBackgroundColor(activeColor)
                btnAlignLeft.setTextColor(activeTextColor)
            }
        }
    }
}
