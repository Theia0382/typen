package com.starpiece.typen.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.starpiece.typen.data.library.LibraryFiles
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 실제 파일 연산 — [context] 의 `cacheDir` 에 tmp 를 두고 Android 의 공간 부족 판별을 쓴다. 로그는 남기지 않는다.
 *
 * Robolectric 테스트가 Library · 저장소를 실제 파일 시스템 위에서 조립할 때 쓴다.
 */
fun testFileManager(context: Context): LocalFileManager =
    LocalFileManager(context, NoOpLogger, AndroidStorageFailureClassifier())

/**
 * Robolectric 앱 문맥의 `filesDir` 위 Library 디렉터리 배치 — 운영 DI 의 `LibraryFiles(androidContext().filesDir)` 와 같은 자리다.
 */
fun testLibraryFiles(): LibraryFiles = LibraryFiles(ApplicationProvider.getApplicationContext<Context>().filesDir)
