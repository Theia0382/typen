package com.starpiece.typen.architecture

/**
 * 층의 의존은 안쪽으로만 흐르고, 엔티티 · 유스케이스 층은 Android 를 모른다.
 *
 * - 같은 모듈(하위 모듈이면 같은 하위 모듈) 안에서 바깥 층의 것을 쓰면 위반이다. 루트는 층이 없어 보지 않는다
 * - 엔티티 · 유스케이스 층이 `android` · `androidx` 와 빌드가 만든 `BuildConfig` · `R` 을 쓰면 위반이다
 */
internal class LayerDirectionRule : ArchitectureRule {
    override val id = "layer-direction"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { site ->
            val layer = site.place.layer ?: return@filter false
            val target = site.targetPlace
            when {
                site.reference.targetFile == null -> layer <= Layer.APPLICATION && isFramework(site.reference.target, layout)
                target == null || target.isEntry || target.layer == null || target.unit != site.place.unit -> false
                else -> target.layer > layer
            }
        }.mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, it.reference.target) }

    private fun isFramework(name: String, layout: ModuleLayout): Boolean =
        name.startsWith("android.") || name.startsWith("androidx.") ||
            (name.startsWith("${layout.basePackage}.") && name.substringAfterLast('.') in CodeModelReader.GENERATED)
}

/** 같은 모듈의 어댑터끼리 서로 부르지 않는다 — `adapter/` 바로 아래의 폴더 하나가 어댑터 하나다. */
internal class AdapterIsolationRule : ArchitectureRule {
    override val id = "adapter-isolation"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { site ->
            val target = site.targetPlace ?: return@filter false
            site.place.layer == Layer.ADAPTER && target.layer == Layer.ADAPTER &&
                target.unit == site.place.unit && target.adapter != site.place.adapter
        }.mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, it.reference.target) }
}
