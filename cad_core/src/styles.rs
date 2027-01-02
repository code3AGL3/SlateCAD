use std::collections::BTreeMap;

/// Text style definition (`STYLE` / `ST`), mapped to bundled open-source fonts on Android.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct CadTextStyle {
    pub name: String,
    pub font_name: String,
    pub is_bold: bool,
    pub is_italic: bool,
    /// Fixed text height in world units (`0.0` = variable at placement).
    pub fixed_height: f64,
    /// Horizontal scale factor (`1.0` = normal).
    pub width_factor: f64,
    /// Slant angle in degrees (`0.0` = upright, positive = lean right).
    pub oblique_angle_deg: f64,
}

impl CadTextStyle {
    pub fn standard() -> Self {
        Self {
            name: "Standard".to_string(),
            font_name: "OSIFont".to_string(),
            is_bold: false,
            is_italic: false,
            fixed_height: 0.0,
            width_factor: 1.0,
            oblique_angle_deg: 0.0,
        }
    }
}

/// Dimension arrowhead glyph type (10 standard AutoCAD styles).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum DimArrowType {
    #[default]
    ClosedFilled,
    ClosedBlank,
    Open30,
    Open90,
    ArchitecturalTick,
    Oblique,
    Dot,
    DotBlank,
    OriginIndicator,
    None,
}

/// Vertical placement of dimension text relative to the dimension line.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum DimTextVertical {
    #[default]
    Above,
    Centered,
    Below,
    Outside,
}

/// Text placement relative to a Leader's horizontal landing line.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum LeaderTextPlacement {
    Above,
    Below,
    #[default]
    AtEnd,
}

/// AutoCAD-compatible Dimension Style definition (`DIMSTYLE` / `D`).
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct CadDimStyle {
    pub name: String,
    // Lines
    pub dim_line_color: Option<u32>,
    pub ext_line_color: Option<u32>,
    /// Extension beyond dimension line (`DIMEXE`).
    pub ext_line_extend: f64,
    /// Gap from origin point (`DIMEXO`).
    pub ext_line_offset: f64,
    pub suppress_ext_1: bool,
    pub suppress_ext_2: bool,
    // Arrows
    pub arrow_type: DimArrowType,
    /// Arrowhead size (`DIMASZ`).
    pub arrow_size: f64,
    // Text
    pub text_style: String,
    /// Direct bundled font name (synced with linked TextStyle on DXF/DWG export).
    pub font_name: String,
    pub text_bold: bool,
    pub text_italic: bool,
    pub text_color: Option<u32>,
    /// Dimension text height (`DIMTXT`).
    pub text_height: f64,
    pub text_placement_v: DimTextVertical,
    /// `true` = aligned with dimension line, `false` = always horizontal.
    pub text_aligned: bool,
    /// Gap between dimension line and text (`DIMGAP`).
    pub text_gap: f64,
    // Fit / Scale
    /// Overall scale factor (`DIMSCALE`) applied to text height, arrow size, offsets, and gap.
    pub overall_scale: f64,
    // Primary Units
    /// Linear decimal places (`0..=4`, `DIMDEC`).
    pub precision: u8,
    pub prefix: String,
    pub suffix: String,
    /// Linear measurement multiplier (`DIMLFAC`).
    pub scale_factor: f64,
    pub suppress_trailing_zeros: bool,
    /// Angular decimal places (`0..=4`, `DIMADEC`).
    pub angular_precision: u8,
}

impl CadDimStyle {
    pub fn standard() -> Self {
        Self {
            name: "Standard".to_string(),
            dim_line_color: None,
            ext_line_color: None,
            ext_line_extend: 0.625,
            ext_line_offset: 0.625,
            suppress_ext_1: false,
            suppress_ext_2: false,
            arrow_type: DimArrowType::ClosedFilled,
            arrow_size: 1.25,
            text_style: "Standard".to_string(),
            font_name: "OSIFont".to_string(),
            text_bold: false,
            text_italic: false,
            text_color: None,
            text_height: 2.5,
            text_placement_v: DimTextVertical::Above,
            text_aligned: true,
            text_gap: 0.625,
            overall_scale: 1.0,
            precision: 2,
            prefix: String::new(),
            suffix: String::new(),
            scale_factor: 1.0,
            suppress_trailing_zeros: true,
            angular_precision: 1,
        }
    }

    pub fn iso_25() -> Self {
        Self {
            name: "ISO-25".to_string(),
            dim_line_color: None,
            ext_line_color: None,
            ext_line_extend: 1.25,
            ext_line_offset: 0.625,
            suppress_ext_1: false,
            suppress_ext_2: false,
            arrow_type: DimArrowType::ClosedFilled,
            arrow_size: 2.5,
            text_style: "Standard".to_string(),
            font_name: "OSIFont".to_string(),
            text_bold: false,
            text_italic: false,
            text_color: None,
            text_height: 2.5,
            text_placement_v: DimTextVertical::Above,
            text_aligned: true,
            text_gap: 0.625,
            overall_scale: 1.0,
            precision: 2,
            prefix: String::new(),
            suffix: String::new(),
            scale_factor: 1.0,
            suppress_trailing_zeros: true,
            angular_precision: 1,
        }
    }

    #[inline]
    pub fn eff_scale(&self) -> f64 {
        if self.overall_scale.is_finite() && self.overall_scale > 1e-6 {
            self.overall_scale
        } else {
            1.0
        }
    }

    #[inline]
    pub fn eff_text_height(&self) -> f64 {
        (self.text_height.max(0.001)) * self.eff_scale()
    }

    #[inline]
    pub fn eff_arrow_size(&self) -> f64 {
        self.arrow_size.max(0.0) * self.eff_scale()
    }

    #[inline]
    pub fn eff_ext_offset(&self) -> f64 {
        self.ext_line_offset.max(0.0) * self.eff_scale()
    }

    #[inline]
    pub fn eff_ext_extend(&self) -> f64 {
        self.ext_line_extend.max(0.0) * self.eff_scale()
    }

    #[inline]
    pub fn eff_text_gap(&self) -> f64 {
        self.text_gap.max(0.0) * self.eff_scale()
    }
}

pub fn seed_default_text_styles() -> BTreeMap<String, CadTextStyle> {
    let mut map = BTreeMap::new();
    let std_style = CadTextStyle::standard();
    map.insert(std_style.name.clone(), std_style);
    map
}

pub fn seed_default_dim_styles() -> BTreeMap<String, CadDimStyle> {
    let mut map = BTreeMap::new();
    let std_style = CadDimStyle::standard();
    let iso = CadDimStyle::iso_25();
    map.insert(std_style.name.clone(), std_style);
    map.insert(iso.name.clone(), iso);
    map
}

fn format_number(value: f64, precision: u8, suppress_trailing_zeros: bool) -> String {
    if !value.is_finite() {
        return "0".to_string();
    }
    let prec = precision.min(4) as usize;
    let mut s = format!("{:.*}", prec, value);
    if s == "-0" || s.starts_with("-0.") && s.chars().skip(3).all(|c| c == '0') {
        s = s.trim_start_matches('-').to_string();
    }
    if suppress_trailing_zeros && prec > 0 && s.contains('.') {
        while s.ends_with('0') {
            s.pop();
        }
        if s.ends_with('.') {
            s.pop();
        }
    }
    s
}

/// Format a linear/aligned dimension measurement using the style's precision, scale factor,
/// trailing-zero suppression, prefix, and suffix.
pub fn format_dim_linear(raw_len: f64, style: &CadDimStyle) -> String {
    let lf = if style.scale_factor.is_finite() && style.scale_factor.abs() > 1e-9 {
        style.scale_factor
    } else {
        1.0
    };
    let num = format_number(raw_len * lf, style.precision, style.suppress_trailing_zeros);
    format!("{}{}{}", style.prefix, num, style.suffix)
}

/// Format an angular dimension measurement (degrees) using the style's angular precision
/// and trailing-zero suppression.
pub fn format_dim_angular(deg: f64, style: &CadDimStyle) -> String {
    let num = format_number(deg, style.angular_precision, style.suppress_trailing_zeros);
    format!("{}°", num)
}

/// Parse AutoCAD `DIMPOST` (e.g. `"<> mm"` or `"R<>\"`") into `(prefix, suffix)`.
pub fn parse_dimpost(dimpost: &str) -> (String, String) {
    let trimmed = dimpost.trim();
    if trimmed.is_empty() {
        return (String::new(), String::new());
    }
    if let Some((pre, suf)) = trimmed.split_once("<>") {
        (pre.to_string(), suf.to_string())
    } else {
        (String::new(), trimmed.to_string())
    }
}

/// Compose AutoCAD `DIMPOST` string from `(prefix, suffix)`.
pub fn format_dimpost(prefix: &str, suffix: &str) -> String {
    if prefix.is_empty() && suffix.is_empty() {
        String::new()
    } else if prefix.is_empty() {
        suffix.to_string()
    } else {
        format!("{}<>{}", prefix, suffix)
    }
}
