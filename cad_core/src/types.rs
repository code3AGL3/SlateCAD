/// Strictly 2D coordinate in world space. Z coordinates from DXF/DWG are always projected away.
#[derive(Debug, Clone, Copy, PartialEq, Default, uniffi::Record)]
pub struct Point2D {
    pub x: f64,
    pub y: f64,
}

impl Point2D {
    pub const ZERO: Self = Self { x: 0.0, y: 0.0 };

    #[inline]
    pub fn new(x: f64, y: f64) -> Self {
        Self { x, y }
    }

    #[inline]
    pub fn dist(self, other: Self) -> f64 {
        (self.x - other.x).hypot(self.y - other.y)
    }

    #[inline]
    pub fn dist_sq(self, other: Self) -> f64 {
        let dx = self.x - other.x;
        let dy = self.y - other.y;
        dx * dx + dy * dy
    }

    #[inline]
    pub fn midpoint(self, other: Self) -> Self {
        Self {
            x: 0.5 * (self.x + other.x),
            y: 0.5 * (self.y + other.y),
        }
    }

    #[inline]
    pub fn add(self, dx: f64, dy: f64) -> Self {
        Self {
            x: self.x + dx,
            y: self.y + dy,
        }
    }

    #[inline]
    pub fn sub(self, other: Self) -> Self {
        Self {
            x: self.x - other.x,
            y: self.y - other.y,
        }
    }

    #[inline]
    pub fn dot(self, other: Self) -> f64 {
        self.x * other.x + self.y * other.y
    }

    #[inline]
    pub fn cross(self, other: Self) -> f64 {
        self.x * other.y - self.y * other.x
    }

    #[inline]
    pub fn len(self) -> f64 {
        self.x.hypot(self.y)
    }

    #[inline]
    pub fn is_finite(self) -> bool {
        self.x.is_finite() && self.y.is_finite()
    }
}

/// Axis-aligned 2D bounding box in world coordinates.
#[derive(Debug, Clone, Copy, PartialEq, uniffi::Record)]
pub struct Bounds2D {
    pub min_x: f64,
    pub min_y: f64,
    pub max_x: f64,
    pub max_y: f64,
}

impl Bounds2D {
    pub fn new(min_x: f64, min_y: f64, max_x: f64, max_y: f64) -> Self {
        Self {
            min_x: min_x.min(max_x),
            min_y: min_y.min(max_y),
            max_x: min_x.max(max_x),
            max_y: min_y.max(max_y),
        }
    }

    pub fn from_points(pts: &[Point2D]) -> Option<Self> {
        let first = pts.first()?;
        let mut b = Self::new(first.x, first.y, first.x, first.y);
        for p in &pts[1..] {
            b.include_point(*p);
        }
        Some(b)
    }

    pub fn include_point(&mut self, p: Point2D) {
        self.min_x = self.min_x.min(p.x);
        self.min_y = self.min_y.min(p.y);
        self.max_x = self.max_x.max(p.x);
        self.max_y = self.max_y.max(p.y);
    }

    pub fn union(&self, other: &Self) -> Self {
        Self {
            min_x: self.min_x.min(other.min_x),
            min_y: self.min_y.min(other.min_y),
            max_x: self.max_x.max(other.max_x),
            max_y: self.max_y.max(other.max_y),
        }
    }

    pub fn expand(&self, margin: f64) -> Self {
        Self {
            min_x: self.min_x - margin,
            min_y: self.min_y - margin,
            max_x: self.max_x + margin,
            max_y: self.max_y + margin,
        }
    }

    pub fn intersects(&self, other: &Self) -> bool {
        self.min_x <= other.max_x
            && self.max_x >= other.min_x
            && self.min_y <= other.max_y
            && self.max_y >= other.min_y
    }

    pub fn width(&self) -> f64 {
        (self.max_x - self.min_x).max(0.0)
    }

    pub fn height(&self) -> f64 {
        (self.max_y - self.min_y).max(0.0)
    }

    #[inline]
    pub fn is_finite(&self) -> bool {
        self.min_x.is_finite()
            && self.min_y.is_finite()
            && self.max_x.is_finite()
            && self.max_y.is_finite()
    }
}

/// Drafting display units. Internal storage is always drawing units (default mm).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum UnitSystem {
    #[default]
    Millimeters,
    Meters,
    FeetInches,
}

/// Supported OSNAP modes.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum SnapKind {
    Endpoint,
    Midpoint,
    Center,
    Intersection,
    Perpendicular,
    Node,
    Quadrant,
    Nearest,
    Insertion,
}

/// Bitmask constants for enabling/disabling OSNAP modes.
pub mod snap_flags {
    pub const ENDPOINT: u32 = 1 << 0;
    pub const MIDPOINT: u32 = 1 << 1;
    pub const CENTER: u32 = 1 << 2;
    pub const INTERSECTION: u32 = 1 << 3;
    pub const PERPENDICULAR: u32 = 1 << 4;
    pub const NODE: u32 = 1 << 5;
    pub const QUADRANT: u32 = 1 << 6;
    pub const NEAREST: u32 = 1 << 7;
    pub const INSERTION: u32 = 1 << 8;
    pub const ALL: u32 = ENDPOINT
        | MIDPOINT
        | CENTER
        | INTERSECTION
        | PERPENDICULAR
        | NODE
        | QUADRANT
        | NEAREST
        | INSERTION;
}

/// Result of a real-time OSNAP query.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct SnapResult {
    pub point: Point2D,
    pub kind: SnapKind,
    pub entity_id: u64,
    /// Direction angle(s) in `[0, π)` radians of segment(s)/tangent(s) attached to the snapped point.
    /// Used by off-angle OTRACK for Extension, Perpendicular, and Parallel tracking rays.
    pub tangent_angles_rad: Vec<f64>,
}

/// DWG/DXF target format version for exports.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum CadFileVersion {
    R13,
    R14,
    R2000,
    R2004,
    R2007,
    R2010,
    R2013,
    #[default]
    R2018,
}

/// Error returned across the UniFFI boundary.
#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum CadError {
    #[error("Entity not found: {id}")]
    EntityNotFound { id: u64 },
    #[error("Layer not found: {id}")]
    LayerNotFound { id: u32 },
    #[error("Layer '{name}' is locked")]
    LayerLocked { name: String },
    #[error("Invalid operation: {reason}")]
    InvalidOperation { reason: String },
    #[error("I/O error: {reason}")]
    Io { reason: String },
    #[error("CAD format error: {reason}")]
    Format { reason: String },
}

/// Property filter flags for AutoCAD-style Match Properties (`MATCHPROP` / `MA`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct MatchPropFlags {
    pub layer: bool,
    pub color: bool,
    pub linetype: bool,
    pub lineweight: bool,
    pub text_style: bool,
    pub dim_style: bool,
    pub hatch: bool,
}

impl Default for MatchPropFlags {
    fn default() -> Self {
        Self {
            layer: true,
            color: true,
            linetype: true,
            lineweight: true,
            text_style: true,
            dim_style: true,
            hatch: true,
        }
    }
}

/// Standard ISO and ANSI paper sizes for Page Setup & Plot.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum PaperSize {
    #[default]
    A4,
    A3,
    A2,
    A1,
    A0,
    Letter,
}

/// Sheet orientation for Page Setup & Plot.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum PlotOrientation {
    #[default]
    Landscape,
    Portrait,
}

/// Region of the drawing to plot.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum PlotArea {
    #[default]
    Extents,
    Display,
    Window,
}

/// Plot Style (CTB-equivalent) color rendering mode.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum PlotStyle {
    #[default]
    Monochrome,
    Grayscale,
    Color,
}

/// Physical unit represented by 1.0 world unit in the drawing during scaled plotting.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, uniffi::Enum)]
pub enum DrawingUnit {
    #[default]
    Millimeters,
    Centimeters,
    Meters,
    Inches,
}

/// AutoCAD-style Page Setup & Plot configuration stored per document.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct PageSetup {
    pub paper_size: PaperSize,
    pub orientation: PlotOrientation,
    pub plot_area: PlotArea,
    pub window_min: Point2D,
    pub window_max: Point2D,
    pub fit_to_paper: bool,
    pub drawing_unit: DrawingUnit,
    pub scale_numerator_mm: f64,
    pub scale_denominator_units: f64,
    pub center_plot: bool,
    pub margin_mm: f64,
    pub plot_style: PlotStyle,
    pub plot_lineweights: bool,
    pub plot_sheet_border: bool,
}

impl Default for PageSetup {
    fn default() -> Self {
        Self {
            paper_size: PaperSize::A4,
            orientation: PlotOrientation::Landscape,
            plot_area: PlotArea::Extents,
            window_min: Point2D::ZERO,
            window_max: Point2D::ZERO,
            fit_to_paper: true,
            drawing_unit: DrawingUnit::Millimeters,
            scale_numerator_mm: 1.0,
            scale_denominator_units: 100.0,
            center_plot: true,
            margin_mm: 10.0,
            plot_style: PlotStyle::Monochrome,
            plot_lineweights: true,
            plot_sheet_border: false,
        }
    }
}

/// Active OTRACK/Ext/Polar/Perp/Par infinite tracking ray passed from Android to Rust for exact entity intersection queries.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct TrackRay {
    pub origin: Point2D,
    pub angle_rad: f64,
    /// `"Ortho"`, `"Polar"`, `"Ext"`, `"Perp"`, or `"Par"`.
    pub kind: String,
    pub label: String,
}

/// Exact analytic intersection between an active tracking ray and a CAD entity.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct TrackRayHit {
    pub point: Point2D,
    pub ray_index: u32,
    pub entity_id: u64,
    /// Display badge such as `"Ext × Int"` or `"Track × Int"`.
    pub label: String,
}

