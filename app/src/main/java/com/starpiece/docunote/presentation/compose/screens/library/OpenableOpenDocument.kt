package com.starpiece.docunote.presentation.compose.screens.library

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts

/**
 * SAF Import picker intent 에 [Intent.CATEGORY_OPENABLE] 을 부여하는
 * [ActivityResultContracts.OpenDocument] 서브클래스.
 *
 * 플랫폼 공식 지침은 `ACTION_OPEN_DOCUMENT` intent 에 MIME 타입과 함께
 * [Intent.CATEGORY_OPENABLE] 동반을 요구하지만, AndroidX 의 기본
 * [ActivityResultContracts.OpenDocument] 는 이 category 를 부여하지 않는다. 이 category 가
 * 없으면 일부 SAF 제공자가 byte stream 으로 열 수 없는 가상(클라우드 전용) 문서까지 picker 에
 * 노출할 수 있다. 로컬 저장소의 `.dnote` 파일은 항상 openable 이므로 이 category 부여는
 * 정상 Import 흐름에 영향을 주지 않는다.
 *
 * [createIntent] 만 재정의한다 — [ActivityResultContracts.OpenDocument] 의 결과 파싱
 * ([parseResult] / [getSynchronousResult])은 `final` 이라 재정의 범위 밖이며, 이 클래스는
 * 요청 intent 구성만 보강한다.
 */
internal class OpenableOpenDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
}
