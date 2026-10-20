package com.starpiece.docunote.macrobenchmark

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * 측정 APK assets 의 시험 문서를 측정 앱이 읽을 수 있는 content URI 로 내놓는다.
 *
 * 측정 앱은 저장소 권한이 없어 공용 저장소의 파일을 읽지 못한다. 그래서 측정 APK 가 자기 cache 에 문서를 복사하고
 * FileProvider([AUTHORITY], manifest 선언) URI 를 읽기 권한과 함께 외부 열기 intent 로 넘긴다.
 * 시험 문서의 생성기는 `tools/dnote_testdoc.py --set frame` 이다(두 문서).
 */
internal object FixtureDocuments {
    /** 혼합 시험 문서 — 텍스트 · 도형 · 손글씨 · 이미지가 함께 있는 A4 세로 문서. */
    const val FRAME_MIXED = "fixtures/frame-mixed.dnote"

    /** 큰 묶음 끌기 시험 문서 — 1 쪽에 사각형 하나 · 손글씨 획 120 개 · 사진 하나(배치는 생성기 docstring). */
    const val FRAME_BUNDLE = "fixtures/frame-bundle.dnote"

    const val AUTHORITY = "com.starpiece.docunote.macrobenchmark.fixtures"

    /**
     * assets 의 [assetPath] 를 `cacheDir/fixtures/` 로 복사하고 그 파일의 FileProvider URI 를 돌려준다.
     *
     * 매번 복사한다 — 측정 APK 를 다시 설치해 assets 가 바뀌어도 이전 복사본을 넘기지 않는다. 복사는 회차 준비
     * ([openFreshEditor])에서 일어나 측정 창 밖이다.
     */
    fun contentUri(context: Context, assetPath: String): Uri {
        val dir = File(context.cacheDir, "fixtures").apply { mkdirs() }
        val target = File(dir, assetPath.substringAfterLast('/'))
        val tmp = File(dir, target.name + ".tmp")
        context.assets.open(assetPath).use { input ->
            tmp.outputStream().use { output -> input.copyTo(output) }
        }
        check(tmp.renameTo(target)) { "시험 문서 복사 실패: $target" }
        return FileProvider.getUriForFile(context, AUTHORITY, target)
    }
}
