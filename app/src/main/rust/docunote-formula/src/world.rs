//! 수식 하나를 컴파일하는 typst `World` — 엔진의 외부 접점을 전부 막는다.

use typst::diag::{FileError, FileResult};
use typst::foundations::{Bytes, Datetime, Duration};
use typst::syntax::{FileId, Source};
use typst::text::{Font, FontBook};
use typst::utils::LazyHash;
use typst::{Library, LibraryExt, World};

/// 수식 조판용 World.
///
/// - 폰트는 생성 때 받은 두 바이트열(수식 폰트 · 수식 안 한글 본문 폰트)뿐이다 — 시스템 폰트를 찾지 않는다.
/// - 소스는 [`FormulaWorld::set_main`] 으로 넣은 문서 하나뿐이다.
/// - 파일 읽기(`#read` · `#image(경로)` · `#plugin` · 패키지 매니페스트)는 항상 접근 거부다.
/// - 날짜는 없다 — 날짜에 따라 그림이 바뀌지 않게 한다.
pub struct FormulaWorld {
    library: LazyHash<Library>,
    book: LazyHash<FontBook>,
    fonts: Vec<Font>,
    /// `fonts` 앞쪽의 수식 폰트 개수 — 그 뒤는 본문 폰트다.
    math_fonts: usize,
    source: Source,
}

impl FormulaWorld {
    /// 폰트 바이트열에서 World 를 만든다. 어느 바이트열에서도 폰트를 읽지 못하면 `None`.
    pub fn new(math_font: Vec<u8>, text_font: Vec<u8>) -> Option<Self> {
        let math: Vec<Font> = Font::iter(Bytes::new(math_font)).collect();
        let text: Vec<Font> = Font::iter(Bytes::new(text_font)).collect();
        if math.is_empty() || text.is_empty() {
            return None;
        }
        let math_fonts = math.len();
        let fonts: Vec<Font> = math.into_iter().chain(text).collect();
        let book = FontBook::from_fonts(fonts.iter());
        Some(Self {
            library: LazyHash::new(Library::default()),
            book: LazyHash::new(book),
            fonts,
            math_fonts,
            source: Source::detached(""),
        })
    }

    /// 조판 결과의 글리프가 쓴 폰트의 등록 순번 — 0 수식 폰트 · 1 본문 폰트. 등록하지 않은 폰트면 `None`.
    pub fn font_slot(&self, font: &Font) -> Option<u8> {
        let index = self.fonts.iter().position(|f| f == font)?;
        Some(if index < self.math_fonts { 0 } else { 1 })
    }

    /// 컴파일할 문서를 바꾼다.
    pub fn set_main(&mut self, text: String) {
        self.source = Source::detached(text);
    }
}

impl World for FormulaWorld {
    fn library(&self) -> &LazyHash<Library> {
        &self.library
    }

    fn book(&self) -> &LazyHash<FontBook> {
        &self.book
    }

    fn main(&self) -> FileId {
        self.source.id()
    }

    fn source(&self, id: FileId) -> FileResult<Source> {
        if id == self.source.id() {
            Ok(self.source.clone())
        } else {
            Err(FileError::AccessDenied)
        }
    }

    fn file(&self, _id: FileId) -> FileResult<Bytes> {
        Err(FileError::AccessDenied)
    }

    fn font(&self, index: usize) -> Option<Font> {
        self.fonts.get(index).cloned()
    }

    fn today(&self, _offset: Option<Duration>) -> Option<Datetime> {
        None
    }
}
