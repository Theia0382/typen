package com.starpiece.typen.renderbaseline

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assume.assumeTrue
import java.io.File
import java.util.Locale

/**
 * 한 매체의 그림 묶음을 기준과 비교하거나, 갱신 실행이면 기준을 다시 쓴다.
 *
 * 묶음의 그림은 이름이 [prefix] 로 시작한다(`pdf-1` · `thumbnail` · `screen-lod`).
 */
internal class RenderBaselineImages(private val prefix: String) {

    /**
     * 비교 실행이면 [actual](이름 → 그림)이 기준과 화소까지 같은지 본다. 그림 이름의 집합과 크기도 같아야 한다. 다른 그림을 모두
     * 모아 한 번에 실패시키고, 이전 · 지금 · 차이 그림을 [RenderBaselineFiles.reports] 에 남긴다.
     *
     * 갱신 실행이면 이 묶음의 기준을 지우고 [actual] 을 쓴 뒤 테스트를 skipped 로 끝낸다 — 갱신은 통과가 아니다.
     */
    fun check(actual: Map<String, Bitmap>) {
        require(actual.isNotEmpty() && actual.keys.all { it.startsWith(prefix) }) { "$prefix 묶음의 그림이 아니다: ${actual.keys}" }
        when (RenderBaselineFiles.update) {
            RenderBaselineUpdate.NONE -> compare(actual)
            RenderBaselineUpdate.IMAGES -> rewrite(actual)
            RenderBaselineUpdate.DOCUMENT -> error("기준 문서를 쓰는 실행은 그림을 그리지 않는다")
        }
    }

    private fun compare(actual: Map<String, Bitmap>) {
        val problems = mutableListOf<String>()
        val expectedNames = baselineFiles().map { it.nameWithoutExtension }.toSet()
        (actual.keys - expectedNames).sorted().forEach { problems += "$it: 기준 그림이 없다" }
        (expectedNames - actual.keys).sorted().forEach { problems += "$it: 기준에는 있는데 그려지지 않았다" }
        for (name in actual.keys.intersect(expectedNames).sorted()) {
            compareImage(name, read(baselineFile(name)), actual.getValue(name))?.let { problems += it }
        }
        if (problems.isNotEmpty()) {
            val outside = if (RenderBaselineFiles.devEnv == "standard") "" else "\n표준 개발 환경 밖에서 돈 비교다 — 다른 환경은 같은 코드도 " +
                "화소가 다를 수 있다. `tools/dev-env/run.sh` 로 다시 돌려 확인한다 (테스트 전략 §13.3)"
            throw AssertionError("렌더 결과가 기준과 다르다 — ${problems.size}건\n" + problems.joinToString("\n") + outside)
        }
    }

    private fun compareImage(name: String, expected: Bitmap, actual: Bitmap): String? {
        if (expected.width != actual.width || expected.height != actual.height) {
            writeReport("$name-expected", expected)
            writeReport("$name-actual", actual)
            return "$name: 크기가 다르다 — 기준 ${expected.width} x ${expected.height}, 지금 ${actual.width} x ${actual.height}"
        }
        val before = expected.pixels()
        val after = actual.pixels()
        val difference = comparePixels(before, after) ?: return null
        writeReport("$name-expected", expected)
        writeReport("$name-actual", actual)
        val report = writeReport("$name-diff", differenceImage(before, after))
        val percent = String.format(Locale.ROOT, "%.4f", 100.0 * difference.count / before.argb.size)
        return "$name: 화소 ${difference.count}개가 다르다 ($percent %), " +
            "영역 (${difference.left}, ${difference.top}) ~ (${difference.right}, ${difference.bottom}), " +
            "채널 최대 차 ${difference.maxChannelDelta} — $report"
    }

    private fun rewrite(actual: Map<String, Bitmap>) {
        RenderBaselineFiles.images.mkdirs()
        baselineFiles().forEach { check(it.delete()) { "기준 그림을 지우지 못했다: $it" } }
        for ((name, bitmap) in actual) {
            val file = baselineFile(name)
            writePng(file, bitmap)
            // 파일을 거치며 화소가 바뀌면 다음 비교가 언제나 실패한다 — 쓰는 자리에서 드러낸다
            check(comparePixels(bitmap.pixels(), read(file).pixels()) == null) { "PNG 로 쓰면서 화소가 바뀌었다: $file" }
        }
        assumeTrue("$prefix 기준 그림 ${actual.size}장을 다시 썼다 — 갱신 옵션 없이 다시 돌려 비교한다", false)
    }

    private fun baselineFiles(): List<File> =
        RenderBaselineFiles.images.listFiles { file -> file.extension == "png" && file.name.startsWith(prefix) }.orEmpty().toList()

    private fun baselineFile(name: String) = File(RenderBaselineFiles.images, "$name.png")

    private fun read(file: File): Bitmap = checkNotNull(BitmapFactory.decodeFile(file.path)) { "그림을 읽지 못했다: $file" }

    private fun writeReport(name: String, bitmap: Bitmap): File {
        RenderBaselineFiles.reports.mkdirs()
        return File(RenderBaselineFiles.reports, "$name.png").also { writePng(it, bitmap) }
    }

    private fun writePng(file: File, bitmap: Bitmap) =
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "PNG 로 쓰지 못했다: $file" } }

    /** 흰 바탕에 달라진 화소만 빨강인 그림. */
    private fun differenceImage(before: PixelGrid, after: PixelGrid): Bitmap {
        val marks = IntArray(before.argb.size) { if (before.argb[it] == after.argb[it]) Color.WHITE else Color.RED }
        return Bitmap.createBitmap(marks, before.width, before.height, Bitmap.Config.ARGB_8888)
    }

    private fun Bitmap.pixels(): PixelGrid =
        PixelGrid(width, height, IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) })
}
