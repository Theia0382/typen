package com.starpiece.typen.architecture

/**
 * 이 저장소의 목표 모듈과 지금 패키지의 배치 — 구조 검사의 배치표다.
 *
 * 줄([placements])은 아직 새 틀로 옮기지 않은 패키지만 적는다. 새 틀로 옮긴 모듈은 폴더 이름에서 자리가 나오므로 줄이 필요
 * 없고, 모듈을 옮기는 일이 그 줄을 지운다. 위에서부터 처음 맞는 줄이 이긴다 — 파일 이름으로 가르는 줄을 앞에 둔다.
 *
 * 의존 표([DEPENDENCIES])는 지금의 의존과 같아야 한다. 쓰지 않는 줄이 남거나 표에 없는 의존이 생기면 검사가 실패한다.
 * 목표 모듈의 책임과 이 표의 설명은 Overview §4.4 에 있다.
 *
 * @param rootNames 루트로 갈 이름 — 테스트 리소스 `architecture/root-names.txt`
 */
internal class TypenModuleLayout(rootNames: Set<RootName>) {

    val layout = ModuleLayout(
        basePackage = BASE,
        placements = PLACEMENTS,
        dependencies = DEPENDENCIES,
        rootNames = rootNames,
        entityModule = "document",
        entities = ENTITIES,
        rootClasses = ROOT_CLASSES,
        entryPoints = setOf("TypenApplication.kt"),
    )

    companion object {
        const val BASE = "com.starpiece.typen"

        private val isViewModel: (String) -> Boolean = { it.endsWith("ViewModel.kt") }

        /** 옮기지 않은 패키지의 자리. */
        val PLACEMENTS: List<Placement> = listOf(
            // document — 하위 모듈 model · layout · storage · editing · residency
            Placement("core/document/", Place("document", "model", Layer.DOMAIN)),
            Placement("core/layout/", Place("document", "layout", Layer.DOMAIN)),
            Placement("core/storage/file/", Place("document", "storage", Layer.ADAPTER, "file")),
            Placement("core/storage/", Place("document", "storage", Layer.ADAPTER, "typen")),
            Placement("domain/editor/", Place("document", "editing", Layer.APPLICATION)),
            Placement("application/residency/", Place("document", "residency", Layer.APPLICATION)),

            // 화면 공용 · 글자 측정 · 그리기 · 수식 · 로깅
            Placement("core/ui/", Place("ui", layer = Layer.ADAPTER, adapter = "compose")),
            Placement("core/typography/", Place("typography", layer = Layer.ADAPTER, adapter = "android")),
            Placement("core/rendering/", Place("rendering", layer = Layer.ADAPTER, adapter = "canvas")),
            Placement("core/formula/rendering/", Place("formula", layer = Layer.ADAPTER, adapter = "canvas")),
            Placement("core/formula/", Place("formula", layer = Layer.ADAPTER, adapter = "typst")),
            Placement("platform/logging/api/", Place("logging", layer = Layer.DOMAIN)),
            Placement("platform/logging/android/", Place("logging", layer = Layer.ADAPTER, adapter = "android")),

            // library — 끝까지 실행하는 연산 실행기도 여기에 둔다
            Placement("domain/library/", Place("library", layer = Layer.DOMAIN)),
            Placement("application/operation/", Place("library", layer = Layer.APPLICATION)),
            Placement("application/library/", Place("library", layer = Layer.ADAPTER, adapter = "screen")) {
                it == "LibraryViewModel.kt" || it == "LibraryUiState.kt"
            },
            Placement("presentation/compose/screens/library/", Place("library", layer = Layer.ADAPTER, adapter = "screen")),
            Placement("presentation/util/", Place("library", layer = Layer.ADAPTER, adapter = "screen")) { it == "FileSizeFormatter.kt" },
            Placement("data/library/", Place("library", layer = Layer.ADAPTER, adapter = "store")),
            Placement("presentation/library/thumbnail/", Place("library", layer = Layer.ADAPTER, adapter = "thumbnail")),
            Placement("presentation/saf/", Place("library", layer = Layer.ADAPTER, adapter = "saf")),
            Placement("presentation/util/", Place("library", layer = Layer.ADAPTER, adapter = "saf")) { it == "SafDocuments.kt" },

            // preferences · export · licenses
            Placement("domain/preferences/", Place("preferences", layer = Layer.DOMAIN)),
            Placement("application/preferences/", Place("preferences", layer = Layer.APPLICATION)),
            Placement("data/preferences/", Place("preferences", layer = Layer.ADAPTER, adapter = "store")),
            Placement("domain/export/", Place("export", layer = Layer.DOMAIN)),
            Placement("presentation/export/", Place("export", layer = Layer.ADAPTER, adapter = "pdf")),
            Placement("presentation/compose/screens/licenses/", Place("licenses", layer = Layer.ADAPTER, adapter = "screen")),

            // 진입점 — 앱의 di 폴더와 TypenApplication.kt 는 배치표가 따로 안다
            Placement("presentation/view/", Place.ENTRY),
            Placement("presentation/compose/navigation/", Place.ENTRY),

            // editor — 나머지 전부
            Placement("domain/", Place("editor", layer = Layer.DOMAIN)),
            Placement("presentation/gesture/", Place("editor", layer = Layer.DOMAIN)),
            Placement("presentation/input/", Place("editor", layer = Layer.DOMAIN)),
            Placement("application/", Place("editor", layer = Layer.ADAPTER, adapter = "screen"), isViewModel),
            Placement("application/", Place("editor", layer = Layer.APPLICATION)),
            Placement("presentation/", Place("editor", layer = Layer.ADAPTER, adapter = "screen")),
        )

        /** 모듈 → 쓸 수 있는 모듈. */
        val DEPENDENCIES: Map<String, Set<String>> = mapOf(
            "logging" to emptySet(),
            "document" to setOf("logging"),
            "document/model" to emptySet(),
            "document/layout" to setOf("document/model"),
            "document/storage" to setOf("document/model"),
            "document/editing" to setOf("document/layout", "document/model"),
            "document/residency" to setOf("document/model"),
            "typography" to setOf("document"),
            "rendering" to setOf("document", "logging", "typography"),
            "formula" to setOf("document", "logging", "rendering", "typography"),
            "ui" to setOf("document", "logging", "typography"),
            "export" to setOf("document", "logging", "rendering"),
            "preferences" to setOf("document", "logging"),
            "licenses" to setOf("ui"),
            "library" to setOf("document", "export", "logging", "rendering", "ui"),
            "editor" to setOf("document", "export", "library", "logging", "preferences", "rendering", "ui"),
        )

        /** 문서 엔티티 — `document` 밖으로 나가지 않는다. */
        val ENTITIES: Set<String> = setOf(
            "Document", "Page", "PermanentPage", "EphemeralPage", "TextFlow", "Paragraph", "Run",
            "PageElement", "StrokeElement", "ShapeElement", "ImageElement",
        ).mapTo(sortedSetOf()) { "core.document.model.$it" }

        /** 일반 클래스이지만 루트에 둘 수 있는 원본 키와 원본 — 표시용 데이터가 키로 가리키고 렌더러가 조회해 받는다. */
        val ROOT_CLASSES: Set<String> = setOf(
            "core.document.body.StrokeBodyKey",
            "core.document.body.MediaBodyKey",
            "core.document.body.StrokeBody",
            "core.document.body.MediaBody",
            "core.document.image.MediaBytes",
        )
    }
}
