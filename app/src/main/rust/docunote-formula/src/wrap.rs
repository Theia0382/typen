//! 수식 하나를 typst 문서로 감싸는 형상의 유일한 정본.
//!
//! 수식은 `#box(...)` 하나로 감싼다 — box 그룹 프레임이 수식의 baseline 을 가진다. 글자 경계를
//! `bounds` 로 두어 그 프레임 크기가 수식의 잉크 경계가 된다(글자 기본 경계면 분모 · 첨자가 크기 밖으로 나간다).
//! 기본 글자 색은 표지 색 [`MARKER_FILL`] 로 두어, 소스가 색을 정하지 않은 글리프 · 선 · 채움을 소스가 정한 색과 가른다.

/// 수식 표시 형식. JNI 정수 값은 Kotlin `FormulaDisplay` 의 순서와 같다.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Display {
    /// 텍스트 줄 안 수식 — `$소스$`.
    Inline,
    /// display 형식 수식 — `$ 소스 $`(큰 연산자 · 극한 위치 · 분수 크기가 인라인과 다르다).
    Block,
}

impl Display {
    /// JNI 정수(0 인라인 · 1 블록)에서 만든다. 그 밖의 값은 `None`.
    pub fn from_jni(value: i32) -> Option<Self> {
        match value {
            0 => Some(Display::Inline),
            1 => Some(Display::Block),
            _ => None,
        }
    }
}

/// 기본 글자 색의 표지(sRGB 8 비트). 이 색으로 칠해진 글리프 · 선 · 채움은 "색을 정하지 않음" 으로 읽는다.
pub const MARKER_FILL: [u8; 3] = [1, 2, 3];

/// 수식 폰트 이름 — World 에 등록하는 수식 폰트의 typst 계열 이름.
const MATH_FAMILY: &str = "New Computer Modern Math";
/// 수식 안 한글 · 문자열 텍스트용 본문 폰트 계열 이름.
const TEXT_FAMILY: &str = "Noto Sans KR";

/// 감싼 문서와, 그 안에서 사용자 소스가 시작하는 바이트 위치.
pub struct Wrapped {
    pub document: String,
    pub source_start: usize,
}

/// `source` 를 `size_pt` 크기 · `display` 형식의 수식 문서로 감싼다.
pub fn wrap(source: &str, display: Display, size_pt: f64) -> Wrapped {
    let [r, g, b] = MARKER_FILL;
    let (open, close) = match display {
        Display::Inline => ("#box($", "$)"),
        Display::Block => ("#box($ ", " $)"),
    };
    let head = format!(
        "#set page(width: auto, height: auto, margin: 0pt)\n\
         #set text(font: (\"{MATH_FAMILY}\", \"{TEXT_FAMILY}\"), size: {size_pt}pt, fill: rgb({r}, {g}, {b}), \
         top-edge: \"bounds\", bottom-edge: \"bounds\")\n\
         {open}"
    );
    let source_start = head.len();
    let mut document = head;
    document.push_str(source);
    document.push_str(close);
    Wrapped { document, source_start }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn source_start_points_at_the_user_source() {
        for display in [Display::Inline, Display::Block] {
            let source = "frac(\"한글\", x^2)";
            let wrapped = wrap(source, display, 11.0);
            assert_eq!(&wrapped.document[wrapped.source_start..wrapped.source_start + source.len()], source);
        }
    }

    #[test]
    fn inline_and_block_differ_only_by_the_display_spaces() {
        let inline = wrap("x", Display::Inline, 11.0).document;
        let block = wrap("x", Display::Block, 11.0).document;
        assert!(inline.ends_with("#box($x$)"));
        assert!(block.ends_with("#box($ x $)"));
    }

    #[test]
    fn size_is_written_in_points() {
        assert!(wrap("x", Display::Inline, 5.5).document.contains("size: 5.5pt"));
    }

    #[test]
    fn jni_display_values() {
        assert_eq!(Display::from_jni(0), Some(Display::Inline));
        assert_eq!(Display::from_jni(1), Some(Display::Block));
        assert_eq!(Display::from_jni(2), None);
    }
}
