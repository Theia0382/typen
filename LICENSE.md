# Docunote License

Copyright (c) 2026 Docunote. All Rights Reserved.

## Application License

This software is proprietary and confidential. Unauthorized copying,
modification, distribution, or use is strictly prohibited.

## Bundled Fonts License

This application bundles the following font files, each distributed
under the SIL Open Font License, Version 1.1 (OFL 1.1):

- **Noto Sans CJK KR** (Regular, Bold) — `app/src/main/assets/fonts/NotoSansKR-{Regular,Bold}.otf`
  - Copyright 2014-2021 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'.
  - Copyright 2014-2021 Google Inc. All Rights Reserved.
  - Source: https://github.com/notofonts/noto-cjk (`Sans/SubsetOTF/KR/`)

- **Noto Serif CJK KR** (Regular, Bold) — `app/src/main/assets/fonts/NotoSerifKR-{Regular,Bold}.otf`
  - Copyright 2014-2021 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'.
  - Copyright 2014-2021 Google Inc. All Rights Reserved.
  - Source: https://github.com/notofonts/noto-cjk (`Serif/SubsetOTF/KR/`)

- **Noto Sans Mono** (Regular, Bold) — `app/src/main/assets/fonts/NotoSansMono-{Regular,Bold}.ttf`
  - Copyright 2022 The Noto Project Authors (https://github.com/notofonts/latin-greek-cyrillic)
  - Source: https://github.com/notofonts/notofonts.github.io (`fonts/NotoSansMono/hinted/ttf/`)

The fonts are used unmodified, with their Reserved Font Names preserved.
They are not redistributed as standalone fonts.

The fonts are distributed under the SIL Open Font License, Version 1.1:
http://scripts.sil.org/OFL

The full font license text is bundled with the APK at
`app/src/main/assets/LICENSE.txt`.

## Bundled Icon License

This application includes two icon glyphs from Google's Material Symbols,
distributed under the Apache License, Version 2.0:

- **ink_highlighter** (Fill) — ported as a Compose `ImageVector` at
  `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/MaterialSymbolsIcons.kt`
  (`InkHighlighterIcon`), used for the DRAW tab pen-type "형광펜" segment.
- **ink_eraser** (Fill) — ported the same way (`InkEraserIcon`), used for the
  DRAW tab pen-type "지우개" segment.

Copyright Google. Source: https://fonts.google.com/icons

The icons are not bundled as asset files; their SVG path data is copied
verbatim into the Kotlin source file above and rebuilt as an `ImageVector`
(coordinate system converted from the source's 960-unit viewport to a
24-unit viewport; the path geometry itself is unchanged).

The icons are distributed under the Apache License, Version 2.0:
http://www.apache.org/licenses/LICENSE-2.0

The full license text is bundled with the APK at
`app/src/main/assets/LICENSE.txt`.
