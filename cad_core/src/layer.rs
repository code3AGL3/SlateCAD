/// Standard CAD linetypes supported in viewport rendering and DXF/DWG I/O.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum LineTypeKind {
    #[default]
    Continuous,
    Dashed,
    Center,
    Hidden,
    DashDot,
}

impl LineTypeKind {
    pub fn as_acad_name(self) -> &'static str {
        match self {
            Self::Continuous => "Continuous",
            Self::Dashed => "Dashed",
            Self::Center => "Center",
            Self::Hidden => "Hidden",
            Self::DashDot => "DashDot",
        }
    }

    pub fn from_acad_name(name: &str) -> Self {
        let lower = name.trim().to_ascii_lowercase();
        if lower.contains("dashdot") || lower.contains("dash_dot") || lower.contains("dash-dot") {
            Self::DashDot
        } else if lower.contains("center") {
            Self::Center
        } else if lower.contains("hidden") {
            Self::Hidden
        } else if lower.contains("dash") {
            Self::Dashed
        } else {
            Self::Continuous
        }
    }

    pub fn code(self) -> u8 {
        match self {
            Self::Continuous => 0,
            Self::Dashed => 1,
            Self::Center => 2,
            Self::Hidden => 3,
            Self::DashDot => 4,
        }
    }
}

/// CAD layer definition.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct Layer {
    pub id: u32,
    pub name: String,
    /// Packed ARGB8888 color (e.g. 0xFFFFFFFF for white on AMOLED dark canvas).
    pub color_argb: u32,
    /// Stroke lineweight in millimeters.
    pub lineweight_mm: f32,
    /// Standard linetype assigned to this layer.
    pub linetype: LineTypeKind,
    pub visible: bool,
    pub locked: bool,
    /// Default font name for `ByLayer` Text/MText entities on this layer.
    pub text_font: String,
    pub text_bold: bool,
    pub text_italic: bool,
    /// Default text height (`0.0` = variable/manual at placement).
    pub text_height: f64,
}

impl Layer {
    pub fn default_layer_zero() -> Self {
        Self {
            id: 0,
            name: "0".to_string(),
            color_argb: 0xFFEAEFF5,
            lineweight_mm: 0.25,
            linetype: LineTypeKind::Continuous,
            visible: true,
            locked: false,
            text_font: "OSIFont".to_string(),
            text_bold: false,
            text_italic: false,
            text_height: 0.0,
        }
    }
}
