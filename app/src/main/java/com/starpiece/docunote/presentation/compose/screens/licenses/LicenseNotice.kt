package com.starpiece.docunote.presentation.compose.screens.licenses

import android.content.res.AssetManager

/**
 * 앱에 번들된 서드파티 고지 자산 — 폰트 · 아이콘 · 런타임 라이브러리의 저작권 고지와 라이선스 전문을 담은 고지 정본이다
 * (ADR-0275). 코드 저장소 루트 `LICENSE.md` 는 이 자산을 가리키기만 한다.
 */
object LicenseNotice {

    /** 자산 경로 — `app/src/main/assets/LICENSE.txt`. */
    const val ASSET_PATH = "LICENSE.txt"

    /**
     * 고지 전문을 UTF-8 로 읽는다. 메인이 아닌 스레드에서 부른다.
     *
     * @param assets 앱 자산 관리자
     * @return 고지 전문
     * @throws java.io.IOException 자산을 열거나 읽지 못하면
     */
    fun read(assets: AssetManager): String =
        assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
}

/** 라이선스 화면이 그리는 고지 상태. */
sealed interface LicenseNoticeState {

    /** 자산을 읽는 중. */
    data object Loading : LicenseNoticeState

    /** 읽기를 마쳤다 — [text] 는 고지 전문. */
    data class Loaded(val text: String) : LicenseNoticeState

    /** 자산을 열거나 읽지 못했다. */
    data object Failed : LicenseNoticeState
}
