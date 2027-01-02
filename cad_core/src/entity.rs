use crate::geometry;
use crate::hatch::{self, HatchPattern};
use crate::layer::LineTypeKind;
use crate::types::{Bounds2D, Point2D};

pub type EntityId = u64;

/// Cached line segment extracted from an imported DWG/DXF `*D...` dimension block.
#[derive(Debug, Clone, PartialEq)]
pub struct CachedDimSegment {
    pub start: Point2D,
    pub end: Point2D,
    pub color_override: Option<u32>,
    pub lineweight_override: Option<f32>,
    pub linetype_override: Option<LineTypeKind>,
}

/// Cached single text label extracted from an imported DWG/DXF `*D...` dimension block.
#[derive(Debug, Clone, PartialEq)]
pub struct CachedDimText {
    pub position: Point2D,
    pub content: String,
    pub height: f64,
    pub rotation_rad: f64,
    pub h_align: u8,
    pub v_align: u8,
    pub wrap_width: f64,
    pub color_override: Option<u32>,
}

/// Cached visual representation of an imported dimension's anonymous `*D...` block.
/// Keeps imported dimensions as a single unified `EntityGeometry::Dimension` entity.
#[derive(Debug, Clone, PartialEq)]
pub struct DimensionBlockCache {
    pub segments: Vec<CachedDimSegment>,
    pub label: Option<CachedDimText>,
}

/// Geometry data for an Angular Dimension (`DIMANGULAR` / `DAN`).
#[derive(Debug, Clone, PartialEq)]
pub struct AngularDimData {
    pub vertex: Point2D,
    pub arm1: Point2D,
    pub arm2: Point2D,
    pub arc_point: Point2D,
    /// `true` for 2-line angular dim (4-quadrant `< 180°` sector mode),
    /// `false` for 3-point / single-arc mode (supports reflex `> 180°` arcs).
    pub two_line: bool,
}

/// Strictly 2D entity geometry variants.
#[derive(Debug, Clone, PartialEq)]
pub enum EntityGeometry {
    Line {
        start: Point2D,
        end: Point2D,
    },
    Polyline {
        points: Vec<Point2D>,
        closed: bool,
    },
    Rectangle {
        p1: Point2D,
        p2: Point2D,
    },
    Circle {
        center: Point2D,
        radius: f64,
    },
    Arc {
        center: Point2D,
        radius: f64,
        /// Start angle in radians (CCW from +X axis).
        start_angle: f64,
        /// End angle in radians (CCW from +X axis).
        end_angle: f64,
    },
    Text {
        position: Point2D,
        content: String,
        height: f64,
        rotation_rad: f64,
        /// 0 = left, 1 = center, 2 = right
        h_align: u8,
        /// 0 = baseline/bottom, 1 = middle, 2 = top
        v_align: u8,
        /// Optional MTEXT wrap width in world units (0 = no wrap).
        wrap_width: f64,
        /// Named text style referencing `CadDocument2D.text_styles`.
        style_name: String,
        /// Optional direct font override (`None` = ByLayer layer default font).
        font_name: Option<String>,
        /// Optional direct bold override (`None` = ByLayer).
        is_bold: Option<bool>,
        /// Optional direct italic override (`None` = ByLayer).
        is_italic: Option<bool>,
        /// Horizontal character width factor (default `1.0`).
        width_factor: f64,
        /// Oblique slant angle in degrees (default `0.0`).
        oblique_angle_deg: f64,
    },
    Dimension {
        p1: Point2D,
        p2: Point2D,
        /// Location defining the offset of the dimension line from p1-p2.
        dim_line_point: Point2D,
        /// true = Aligned dimension, false = Linear (horizontal or vertical) dimension.
        aligned: bool,
        text_override: Option<String>,
        text_height: f64,
        /// Optional `*D...` block visual cache for imported DWG/DXF dimensions.
        /// Cleared when geometry/text override/height is edited so dynamic rendering takes over.
        block_cache: Option<DimensionBlockCache>,
        /// Present when this entity is an Angular Dimension (`DIMANGULAR` / `DAN`).
        angular: Option<AngularDimData>,
        /// Named dimension style referencing `CadDocument2D.dim_styles`.
        dim_style_name: String,
        /// Optional per-entity vertical text placement override (`None` = inherit DimStyle).
        text_placement_v_override: Option<crate::styles::DimTextVertical>,
        /// Optional per-entity text orientation override (`None` = inherit DimStyle, `Some(true)` = Aligned, `Some(false)` = Horizontal).
        text_aligned_override: Option<bool>,
    },
    /// Infinite construction line (excluded from document_bounds / Zoom Extents).
    XLine {
        origin: Point2D,
        /// Unit direction vector.
        direction: Point2D,
    },
    /// Standalone 2D drafting point marker.
    Point {
        position: Point2D,
    },
    /// 2D ellipse or elliptical arc.
    Ellipse {
        center: Point2D,
        /// Vector from center to major axis endpoint.
        major_axis_vec: Point2D,
        /// Ratio of minor radius to major radius in `(0, 1]`.
        minor_ratio: f64,
        /// Start parameter in radians.
        start_angle: f64,
        /// End parameter in radians.
        end_angle: f64,
    },
    /// 2D cubic Catmull-Rom spline through fit points.
    Spline {
        fit_points: Vec<Point2D>,
        closed: bool,
    },
    /// 2D closed hatch region (outer loop + optional island holes).
    Hatch {
        outer_loop: Vec<Point2D>,
        islands: Vec<Vec<Point2D>>,
        pattern: HatchPattern,
        scale: f64,
        angle_deg: f64,
    },
    /// Reference (insert) to a named reusable BlockDefinition.
    BlockReference {
        block_name: String,
        insert: Point2D,
        scale_x: f64,
        scale_y: f64,
        rotation_rad: f64,
    },
    /// AutoCAD-style Leader / MultiLeader annotation (`LEADER` / `MLEADER` / `LE`).
    /// `points[0]` is the arrowhead tip; `points.last()` is where the horizontal landing dogleg begins.
    Leader {
        points: Vec<Point2D>,
        landing_length: f64,
        text: String,
        text_height: f64,
        arrow_type: crate::styles::DimArrowType,
        arrow_size: f64,
        font_name: Option<String>,
        is_bold: Option<bool>,
        is_italic: Option<bool>,
        text_placement: crate::styles::LeaderTextPlacement,
        /// Optional imported companion MText/Text anchor point (preserves exact AutoCAD placement).
        /// Cleared when the user explicitly edits `text_placement`.
        text_anchor_override: Option<Point2D>,
        text_h_align_override: Option<u8>,
        text_v_align_override: Option<u8>,
    },
    /// AutoCAD-style attached raster image underlay/overlay (`IMAGE`).
    /// `insertion` is the bottom-left corner; `u_vec` goes bottom-left -> bottom-right;
    /// `v_vec` goes bottom-left -> top-left (Y-up world coordinates).
    RasterImage {
        image_path: String,
        insertion: Point2D,
        u_vec: Point2D,
        v_vec: Point2D,
        width_px: u32,
        height_px: u32,
        fade: f32,
        show_image: bool,
        show_border: bool,
        draw_order: i32,
    },
}

/// Return the 4 world-space corners of a raster image in CCW order:
/// `[bottom_left, bottom_right, top_right, top_left]`.
pub fn raster_image_corners(insertion: Point2D, u_vec: Point2D, v_vec: Point2D) -> [Point2D; 4] {
    let bl = insertion;
    let br = insertion.add(u_vec.x, u_vec.y);
    let tr = br.add(v_vec.x, v_vec.y);
    let tl = insertion.add(v_vec.x, v_vec.y);
    [bl, br, tr, tl]
}

/// Compute horizontal landing dogleg endpoint, text anchor position, and alignment:
/// `h_align`: `0`=Left, `1`=Center, `2`=Right
/// `v_align`: `0`=Baseline, `1`=Middle, `2`=Top, `3`=Bottom
pub fn leader_layout(
    points: &[Point2D],
    landing_length: f64,
    text: &str,
    text_height: f64,
    text_placement: crate::styles::LeaderTextPlacement,
) -> Option<(Point2D, Point2D, u8, u8)> {
    if points.len() < 2 {
        return None;
    }
    let last = *points.last()?;
    let prev = points[points.len() - 2];
    let dir_x = if last.x >= prev.x { 1.0 } else { -1.0 };
    let h = text_height.max(0.001);
    let landing = landing_length.max(0.0);

    match text_placement {
        crate::styles::LeaderTextPlacement::AtEnd => {
            let dogleg_end = Point2D::new(last.x + dir_x * landing, last.y);
            let gap = h * 0.35;
            let text_pos = Point2D::new(dogleg_end.x + dir_x * gap, dogleg_end.y);
            let h_align = if dir_x >= 0.0 { 0u8 } else { 2u8 };
            Some((dogleg_end, text_pos, h_align, 1u8))
        }
        crate::styles::LeaderTextPlacement::Above => {
            let max_chars = text.lines().map(|l| l.chars().count()).max().unwrap_or(0);
            let approx_w = (max_chars as f64) * h * 0.62;
            let span = landing.max(approx_w + 0.4 * h);
            let dogleg_end = Point2D::new(last.x + dir_x * span, last.y);
            let pad_x = 0.2 * h;
            let gap_y = 0.25 * h;
            let text_pos = Point2D::new(last.x + dir_x * pad_x, last.y + gap_y);
            let h_align = if dir_x >= 0.0 { 0u8 } else { 2u8 };
            Some((dogleg_end, text_pos, h_align, 3u8))
        }
        crate::styles::LeaderTextPlacement::Below => {
            let max_chars = text.lines().map(|l| l.chars().count()).max().unwrap_or(0);
            let approx_w = (max_chars as f64) * h * 0.62;
            let span = landing.max(approx_w + 0.4 * h);
            let dogleg_end = Point2D::new(last.x + dir_x * span, last.y);
            let pad_x = 0.2 * h;
            let gap_y = 0.25 * h;
            let text_pos = Point2D::new(last.x + dir_x * pad_x, last.y - gap_y);
            let h_align = if dir_x >= 0.0 { 0u8 } else { 2u8 };
            Some((dogleg_end, text_pos, h_align, 2u8))
        }
    }
}

/// Resolve leader layout honoring an imported companion MText/Text anchor override when present.
/// When `text_anchor_override` is `Some` and `landing_length <= EPS`, returns `dogleg_end = last`
/// so already full-width imported bars or secondary shafts are preserved without extra lines.
/// When `landing_length > EPS`, extends horizontally from `last` along the horizontal stub direction
/// (or toward the companion text's approximate horizontal center for angled shafts).
#[allow(clippy::too_many_arguments)]
pub fn leader_resolved_layout(
    points: &[Point2D],
    landing_length: f64,
    text: &str,
    text_height: f64,
    text_placement: crate::styles::LeaderTextPlacement,
    text_anchor_override: Option<Point2D>,
    text_h_align_override: Option<u8>,
    text_v_align_override: Option<u8>,
) -> Option<(Point2D, Point2D, u8, u8)> {
    if points.len() < 2 {
        return None;
    }
    if let Some(anchor) = text_anchor_override {
        let last = *points.last()?;
        let prev = points[points.len() - 2];
        let h = text_height.max(0.001);
        let default_h = if last.x >= prev.x { 0u8 } else { 2u8 };
        let h_align = text_h_align_override.unwrap_or(default_h);
        let default_v = match text_placement {
            crate::styles::LeaderTextPlacement::Above => 3u8,
            crate::styles::LeaderTextPlacement::Below => 2u8,
            crate::styles::LeaderTextPlacement::AtEnd => 1u8,
        };
        let v_align = text_v_align_override.unwrap_or(default_v);
        let max_chars = text.lines().map(|l| l.chars().count()).max().unwrap_or(0);
        let approx_w = (max_chars as f64) * h * 0.62;
        let text_center_x_approx = match h_align {
            1 => anchor.x,
            2 => anchor.x - approx_w * 0.5,
            _ => anchor.x + approx_w * 0.5,
        };
        let last_seg_len = last.dist(prev);
        let is_last_seg_horiz =
            last_seg_len > geometry::EPS && (last.y - prev.y).abs() <= last_seg_len * 0.05;
        let dir_x = if is_last_seg_horiz && (last.x - prev.x).abs() > geometry::EPS {
            if last.x >= prev.x { 1.0 } else { -1.0 }
        } else if text_center_x_approx >= last.x {
            1.0
        } else {
            -1.0
        };
        let dogleg_end = if landing_length <= geometry::EPS {
            last
        } else {
            Point2D::new(last.x + dir_x * landing_length.max(0.0), last.y)
        };
        return Some((dogleg_end, anchor, h_align, v_align));
    }
    leader_layout(points, landing_length, text, text_height, text_placement)
}

/// Complete 2D CAD entity with layer and optional style overrides.
#[derive(Debug, Clone, PartialEq)]
pub struct Entity2D {
    pub id: EntityId,
    pub layer_id: u32,
    pub color_override: Option<u32>,
    pub lineweight_override: Option<f32>,
    pub linetype_override: Option<LineTypeKind>,
    pub geometry: EntityGeometry,
}

impl Entity2D {
    pub fn new(id: EntityId, layer_id: u32, geometry: EntityGeometry) -> Self {
        Self {
            id,
            layer_id,
            color_override: None,
            lineweight_override: None,
            linetype_override: None,
            geometry,
        }
    }

    pub fn kind_name(&self) -> &'static str {
        match self.geometry {
            EntityGeometry::Line { .. } => "Line",
            EntityGeometry::Polyline { .. } => "Polyline",
            EntityGeometry::Rectangle { .. } => "Rectangle",
            EntityGeometry::Circle { .. } => "Circle",
            EntityGeometry::Arc { .. } => "Arc",
            EntityGeometry::Text { .. } => "Text",
            EntityGeometry::Dimension { angular: Some(_), .. } => "Angular Dimension",
            EntityGeometry::Dimension { aligned: true, .. } => "Aligned Dimension",
            EntityGeometry::Dimension { aligned: false, .. } => "Linear Dimension",
            EntityGeometry::XLine { .. } => "Construction Line",
            EntityGeometry::Point { .. } => "Point",
            EntityGeometry::Ellipse { .. } => "Ellipse",
            EntityGeometry::Spline { .. } => "Spline",
            EntityGeometry::Hatch { .. } => "Hatch",
            EntityGeometry::BlockReference { .. } => "Block Reference",
            EntityGeometry::Leader { .. } => "Leader",
            EntityGeometry::RasterImage { .. } => "RasterImage",
        }
    }

    /// Return tight finite 2D bounds, or `None` if infinite (`XLine`), empty, or containing NaN/Inf.
    /// Never synthesizes a fake `(0, 0)` origin box.
    pub fn try_bounds(&self) -> Option<Bounds2D> {
        let b = match &self.geometry {
            EntityGeometry::Line { start, end } => Bounds2D::new(start.x, start.y, end.x, end.y),
            EntityGeometry::Polyline { points, .. } => Bounds2D::from_points(points)?,
            EntityGeometry::Rectangle { p1, p2 } => Bounds2D::new(p1.x, p1.y, p2.x, p2.y),
            EntityGeometry::Circle { center, radius } => {
                if !radius.is_finite() || *radius < 0.0 {
                    return None;
                }
                Bounds2D::new(
                    center.x - radius,
                    center.y - radius,
                    center.x + radius,
                    center.y + radius,
                )
            }
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                if !radius.is_finite() || *radius < 0.0 {
                    return None;
                }
                geometry::arc_bounds(*center, *radius, *start_angle, *end_angle)
            }
            EntityGeometry::Text {
                position,
                content,
                height,
                ..
            } => {
                if !position.is_finite() || !height.is_finite() || *height <= 0.0 {
                    return None;
                }
                let max_line_chars = content
                    .split('\n')
                    .map(|l| l.chars().count())
                    .max()
                    .unwrap_or(1)
                    .max(1);
                let line_count = content.split('\n').count().max(1);
                let w = (max_line_chars as f64) * height * 0.6;
                let h = (line_count as f64) * height * 1.2;
                Bounds2D::new(position.x, position.y, position.x + w, position.y + h)
            }
            EntityGeometry::Dimension {
                p1,
                p2,
                dim_line_point,
                aligned,
                text_height,
                block_cache,
                angular,
                ..
            } => {
                let mut acc: Option<Bounds2D> = None;
                let mut include = |pt: Point2D| {
                    if !pt.is_finite() {
                        return;
                    }
                    acc = Some(match acc {
                        None => Bounds2D::new(pt.x, pt.y, pt.x, pt.y),
                        Some(mut prev) => {
                            prev.include_point(pt);
                            prev
                        }
                    });
                };

                if let Some(cache) = block_cache {
                    for seg in &cache.segments {
                        include(seg.start);
                        include(seg.end);
                    }
                    if let Some(lbl) = &cache.label {
                        include(lbl.position);
                        if lbl.height.is_finite() && lbl.height > 0.0 {
                            let chars = lbl.content.chars().count().max(1) as f64;
                            let pad = (chars * lbl.height * 0.35).max(lbl.height);
                            acc = acc.map(|bb| bb.expand(pad));
                        }
                    }
                } else if let Some(ang) = angular {
                    if let Some(comp) = geometry::compute_angular_dim(
                        ang.vertex,
                        ang.arm1,
                        ang.arm2,
                        ang.arc_point,
                        ang.two_line,
                        *text_height * 0.25,
                        *text_height * 0.7,
                        *text_height,
                        None,
                    ) {
                        include(comp.ext1.0);
                        include(comp.ext1.1);
                        include(comp.ext2.0);
                        include(comp.ext2.1);
                        include(comp.label_pos);
                        let ab = geometry::arc_bounds(
                            comp.vertex,
                            comp.radius,
                            comp.start_angle,
                            comp.start_angle + comp.sweep_angle,
                        );
                        include(Point2D::new(ab.min_x, ab.min_y));
                        include(Point2D::new(ab.max_x, ab.max_y));
                    } else {
                        include(ang.vertex);
                        include(ang.arm1);
                        include(ang.arm2);
                        include(ang.arc_point);
                    }
                    if text_height.is_finite() && *text_height > 0.0 {
                        acc = acc.map(|bb| bb.expand(*text_height * 1.2));
                    }
                } else {
                    include(*p1);
                    include(*p2);
                    if p1.is_finite() && p2.is_finite() && dim_line_point.is_finite() {
                        let (d1, d2) =
                            geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                        include(d1);
                        include(d2);
                    }
                    if text_height.is_finite() && *text_height > 0.0 {
                        acc = acc.map(|bb| bb.expand(*text_height * 1.2));
                    }
                }
                acc?
            }
            EntityGeometry::XLine { .. } => return None,
            EntityGeometry::Point { position } => {
                if !position.is_finite() {
                    return None;
                }
                Bounds2D::new(position.x, position.y, position.x, position.y)
            }
            EntityGeometry::Ellipse {
                center,
                major_axis_vec,
                minor_ratio,
                start_angle,
                end_angle,
            } => {
                if !center.is_finite()
                    || !major_axis_vec.is_finite()
                    || major_axis_vec.len() <= geometry::EPS
                    || !minor_ratio.is_finite()
                    || *minor_ratio <= 0.0
                {
                    return None;
                }
                geometry::ellipse_bounds(*center, *major_axis_vec, *minor_ratio, *start_angle, *end_angle)
            }
            EntityGeometry::Spline { fit_points, closed } => {
                if fit_points.len() < 2 || fit_points.iter().any(|p| !p.is_finite()) {
                    return None;
                }
                let sampled = geometry::tessellate_catmull_rom_spline(fit_points, *closed, 12);
                Bounds2D::from_points(&sampled)?
            }
            EntityGeometry::Hatch {
                outer_loop,
                islands,
                ..
            } => {
                if outer_loop.len() < 3 || outer_loop.iter().any(|p| !p.is_finite()) {
                    return None;
                }
                let mut b = Bounds2D::from_points(outer_loop)?;
                for hole in islands {
                    if let Some(hb) = Bounds2D::from_points(hole) {
                        if hb.is_finite() {
                            b = b.union(&hb);
                        }
                    }
                }
                b
            }
            EntityGeometry::BlockReference { insert, .. } => {
                if !insert.is_finite() {
                    return None;
                }
                Bounds2D::new(insert.x, insert.y, insert.x, insert.y)
            }
            EntityGeometry::Leader {
                points,
                landing_length,
                text,
                text_height,
                text_placement,
                text_anchor_override,
                text_h_align_override,
                text_v_align_override,
                ..
            } => {
                if points.is_empty() || points.iter().any(|p| !p.is_finite()) {
                    return None;
                }
                let mut b = Bounds2D::new(points[0].x, points[0].y, points[0].x, points[0].y);
                let mut incl = |pt: Point2D| {
                    b = b.union(&Bounds2D::new(pt.x, pt.y, pt.x, pt.y));
                };
                for p in points.iter().skip(1) {
                    incl(*p);
                }
                if let Some((dogleg_end, text_pos, h_align, v_align)) = leader_resolved_layout(
                    points,
                    *landing_length,
                    text,
                    *text_height,
                    *text_placement,
                    *text_anchor_override,
                    *text_h_align_override,
                    *text_v_align_override,
                ) {
                    incl(dogleg_end);
                    incl(text_pos);
                    if !text.is_empty() {
                        let lines: Vec<&str> = text.lines().collect();
                        let max_chars = lines.iter().map(|l| l.chars().count()).max().unwrap_or(0);
                        let est_w = max_chars as f64 * text_height.max(0.01) * 0.65;
                        let est_h = lines.len().max(1) as f64 * text_height.max(0.01) * 1.2;
                        let (tx0, tx1) = match h_align {
                            1 => (text_pos.x - est_w * 0.5, text_pos.x + est_w * 0.5),
                            2 => (text_pos.x - est_w, text_pos.x),
                            _ => (text_pos.x, text_pos.x + est_w),
                        };
                        let (ty0, ty1) = match v_align {
                            2 => (text_pos.y - est_h, text_pos.y),
                            3 | 0 => (text_pos.y, text_pos.y + est_h),
                            _ => (text_pos.y - est_h * 0.5, text_pos.y + est_h * 0.5),
                        };
                        incl(Point2D::new(tx0, ty0));
                        incl(Point2D::new(tx1, ty1));
                    }
                }
                b
            }
            EntityGeometry::RasterImage {
                insertion,
                u_vec,
                v_vec,
                ..
            } => {
                if !insertion.is_finite() || !u_vec.is_finite() || !v_vec.is_finite() {
                    return None;
                }
                let corners = raster_image_corners(*insertion, *u_vec, *v_vec);
                Bounds2D::from_points(&corners)?
            }
        };
        if b.is_finite() { Some(b) } else { None }
    }

    pub fn bounds(&self) -> Bounds2D {
        self.try_bounds().unwrap_or(Bounds2D::new(0.0, 0.0, 0.0, 0.0))
    }

    /// Distance from world point `p` to this entity (for hit-testing).
    pub fn distance_to(&self, p: Point2D) -> f64 {
        match &self.geometry {
            EntityGeometry::Line { start, end } => geometry::dist_point_to_segment(p, *start, *end),
            EntityGeometry::Polyline { points, closed } => {
                if points.is_empty() {
                    return f64::INFINITY;
                }
                if points.len() == 1 {
                    return p.dist(points[0]);
                }
                let mut best = f64::INFINITY;
                for w in points.windows(2) {
                    best = best.min(geometry::dist_point_to_segment(p, w[0], w[1]));
                }
                if *closed && points.len() >= 2 {
                    best = best.min(geometry::dist_point_to_segment(p, *points.last().unwrap(), points[0]));
                }
                best
            }
            EntityGeometry::Rectangle { p1, p2 } => {
                let corners = geometry::rect_corners(*p1, *p2);
                let mut best = f64::INFINITY;
                for i in 0..4 {
                    best = best.min(geometry::dist_point_to_segment(p, corners[i], corners[(i + 1) % 4]));
                }
                best
            }
            EntityGeometry::Circle { center, radius } => (p.dist(*center) - radius).abs(),
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => geometry::dist_point_to_arc(p, *center, *radius, *start_angle, *end_angle),
            EntityGeometry::Text { .. } => {
                let b = self.bounds();
                geometry::dist_point_to_bounds(p, b)
            }
            EntityGeometry::Dimension {
                p1,
                p2,
                dim_line_point,
                aligned,
                text_height,
                block_cache,
                angular,
                ..
            } => {
                if let Some(cache) = block_cache {
                    let mut best = f64::INFINITY;
                    for seg in &cache.segments {
                        best = best.min(geometry::dist_point_to_segment(p, seg.start, seg.end));
                    }
                    if let Some(lbl) = &cache.label {
                        let chars = lbl.content.chars().count().max(1) as f64;
                        let hw = (chars * lbl.height * 0.35).max(lbl.height * 0.5);
                        let hh = lbl.height * 0.7;
                        let lb = Bounds2D::new(
                            lbl.position.x - hw,
                            lbl.position.y - hh,
                            lbl.position.x + hw,
                            lbl.position.y + hh,
                        );
                        best = best.min(geometry::dist_point_to_bounds(p, lb));
                    }
                    best
                } else if let Some(ang) = angular {
                    if let Some(comp) = geometry::compute_angular_dim(
                        ang.vertex,
                        ang.arm1,
                        ang.arm2,
                        ang.arc_point,
                        ang.two_line,
                        *text_height * 0.25,
                        *text_height * 0.7,
                        *text_height,
                        None,
                    ) {
                        let d_arc = geometry::dist_point_to_arc(
                            p,
                            comp.vertex,
                            comp.radius,
                            comp.start_angle,
                            comp.start_angle + comp.sweep_angle,
                        );
                        let d_e1 = geometry::dist_point_to_segment(p, comp.ext1.0, comp.ext1.1);
                        let d_e2 = geometry::dist_point_to_segment(p, comp.ext2.0, comp.ext2.1);
                        let chars = comp.label.chars().count().max(1) as f64;
                        let hw = (chars * *text_height * 0.35).max(*text_height * 0.5);
                        let hh = *text_height * 0.7;
                        let lb = Bounds2D::new(
                            comp.label_pos.x - hw,
                            comp.label_pos.y - hh,
                            comp.label_pos.x + hw,
                            comp.label_pos.y + hh,
                        );
                        let d_lbl = geometry::dist_point_to_bounds(p, lb);
                        d_arc.min(d_e1).min(d_e2).min(d_lbl)
                    } else {
                        p.dist(ang.vertex)
                            .min(p.dist(ang.arm1))
                            .min(p.dist(ang.arm2))
                    }
                } else {
                    let (d1, d2) =
                        geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                    let dm = geometry::dist_point_to_segment(p, d1, d2);
                    let e1 = geometry::dist_point_to_segment(p, *p1, d1);
                    let e2 = geometry::dist_point_to_segment(p, *p2, d2);
                    dm.min(e1).min(e2)
                }
            }
            EntityGeometry::XLine { origin, direction } => {
                let b = origin.add(direction.x, direction.y);
                geometry::project_point_onto_line(p, *origin, b)
                    .map(|(proj, _)| p.dist(proj))
                    .unwrap_or(f64::INFINITY)
            }
            EntityGeometry::Point { position } => p.dist(*position),
            EntityGeometry::Ellipse {
                center,
                major_axis_vec,
                minor_ratio,
                start_angle,
                end_angle,
            } => geometry::dist_point_to_ellipse(
                p,
                *center,
                *major_axis_vec,
                *minor_ratio,
                *start_angle,
                *end_angle,
            ),
            EntityGeometry::Spline { fit_points, closed } => {
                if fit_points.len() < 2 {
                    return fit_points.first().map(|fp| p.dist(*fp)).unwrap_or(f64::INFINITY);
                }
                let sampled = geometry::tessellate_catmull_rom_spline(fit_points, *closed, 12);
                let mut best = f64::INFINITY;
                for w in sampled.windows(2) {
                    best = best.min(geometry::dist_point_to_segment(p, w[0], w[1]));
                }
                best
            }
            EntityGeometry::Hatch {
                outer_loop,
                islands,
                ..
            } => {
                if hatch::point_in_hatch(p, outer_loop, islands) {
                    return 0.0;
                }
                let mut best = f64::INFINITY;
                let n = outer_loop.len();
                for i in 0..n {
                    best = best.min(geometry::dist_point_to_segment(
                        p,
                        outer_loop[i],
                        outer_loop[(i + 1) % n],
                    ));
                }
                for hole in islands {
                    let m = hole.len();
                    for i in 0..m {
                        best = best.min(geometry::dist_point_to_segment(
                            p,
                            hole[i],
                            hole[(i + 1) % m],
                        ));
                    }
                }
                best
            }
            EntityGeometry::BlockReference { insert, .. } => p.dist(*insert),
            EntityGeometry::Leader {
                points,
                landing_length,
                text,
                text_height,
                text_placement,
                text_anchor_override,
                text_h_align_override,
                text_v_align_override,
                ..
            } => {
                let mut best = f64::INFINITY;
                for w in points.windows(2) {
                    best = best.min(geometry::dist_point_to_segment(p, w[0], w[1]));
                }
                if let Some((dogleg_end, text_pos, _, _)) = leader_resolved_layout(
                    points,
                    *landing_length,
                    text,
                    *text_height,
                    *text_placement,
                    *text_anchor_override,
                    *text_h_align_override,
                    *text_v_align_override,
                ) {
                    let last = *points.last().unwrap();
                    best = best.min(geometry::dist_point_to_segment(p, last, dogleg_end));
                    best = best.min(p.dist(text_pos));
                }
                best
            }
            EntityGeometry::RasterImage {
                insertion,
                u_vec,
                v_vec,
                ..
            } => {
                let c = raster_image_corners(*insertion, *u_vec, *v_vec);
                let mut best = f64::INFINITY;
                for i in 0..4 {
                    best = best.min(geometry::dist_point_to_segment(p, c[i], c[(i + 1) % 4]));
                }
                best
            }
        }
    }

    /// Key control grip points for visual selection & grip editing.
    pub fn grips(&self) -> Vec<Point2D> {
        match &self.geometry {
            EntityGeometry::Line { start, end } => vec![*start, start.midpoint(*end), *end],
            EntityGeometry::Polyline { points, .. } => points.clone(),
            EntityGeometry::Rectangle { p1, p2 } => geometry::rect_corners(*p1, *p2).to_vec(),
            EntityGeometry::Circle { center, radius } => vec![
                *center,
                center.add(*radius, 0.0),
                center.add(0.0, *radius),
                center.add(-*radius, 0.0),
                center.add(0.0, -*radius),
            ],
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
                let mid_a = start_angle + 0.5 * sweep;
                vec![
                    *center,
                    Point2D::new(center.x + radius * start_angle.cos(), center.y + radius * start_angle.sin()),
                    Point2D::new(center.x + radius * mid_a.cos(), center.y + radius * mid_a.sin()),
                    Point2D::new(center.x + radius * end_angle.cos(), center.y + radius * end_angle.sin()),
                ]
            }
            EntityGeometry::Text { position, .. } => vec![*position],
            EntityGeometry::Dimension {
                p1,
                p2,
                dim_line_point,
                angular,
                ..
            } => {
                if let Some(ang) = angular {
                    vec![ang.vertex, ang.arm1, ang.arm2, ang.arc_point]
                } else {
                    vec![*p1, *p2, *dim_line_point]
                }
            }
            EntityGeometry::XLine { origin, .. } => vec![*origin],
            EntityGeometry::Point { position } => vec![*position],
            EntityGeometry::Ellipse {
                center,
                major_axis_vec,
                minor_ratio,
                ..
            } => {
                let q = geometry::ellipse_quadrants(*center, *major_axis_vec, *minor_ratio);
                vec![*center, q[0], q[1], q[2], q[3]]
            }
            EntityGeometry::Spline { fit_points, .. } => fit_points.clone(),
            EntityGeometry::Hatch { outer_loop, .. } => {
                if outer_loop.is_empty() {
                    Vec::new()
                } else {
                    let cx = outer_loop.iter().map(|p| p.x).sum::<f64>() / outer_loop.len() as f64;
                    let cy = outer_loop.iter().map(|p| p.y).sum::<f64>() / outer_loop.len() as f64;
                    vec![Point2D::new(cx, cy)]
                }
            }
            EntityGeometry::BlockReference { insert, .. } => vec![*insert],
            EntityGeometry::Leader {
                points,
                landing_length,
                text,
                text_height,
                text_placement,
                text_anchor_override,
                text_h_align_override,
                text_v_align_override,
                ..
            } => {
                let mut g = points.clone();
                if let Some((dogleg_end, _, _, _)) = leader_resolved_layout(
                    points,
                    *landing_length,
                    text,
                    *text_height,
                    *text_placement,
                    *text_anchor_override,
                    *text_h_align_override,
                    *text_v_align_override,
                ) {
                    if dogleg_end.dist(*points.last().unwrap()) > geometry::EPS {
                        g.push(dogleg_end);
                    }
                }
                g
            }
            EntityGeometry::RasterImage {
                insertion,
                u_vec,
                v_vec,
                ..
            } => raster_image_corners(*insertion, *u_vec, *v_vec).to_vec(),
        }
    }
}

/// UniFFI-friendly entity property summary for the Properties bottom sheet.
#[derive(Debug, Clone, uniffi::Record)]
pub struct EntityProperties {
    pub id: u64,
    pub kind_name: String,
    pub layer_id: u32,
    pub color_override: Option<u32>,
    pub lineweight_override: Option<f32>,
    pub linetype_override: Option<LineTypeKind>,
    /// Primary coordinate/geometry fields formatted strictly in 2D.
    pub p1: Point2D,
    pub p2: Option<Point2D>,
    pub radius: Option<f64>,
    pub start_angle_deg: Option<f64>,
    pub end_angle_deg: Option<f64>,
    pub length_or_area: f64,
    pub text_content: Option<String>,
    pub text_height: Option<f64>,
    pub closed: bool,
    pub hatch_pattern: Option<HatchPattern>,
    pub hatch_scale: Option<f64>,
    pub hatch_angle_deg: Option<f64>,
    pub block_name: Option<String>,
    pub scale_x: Option<f64>,
    pub scale_y: Option<f64>,
    pub text_style_name: Option<String>,
    pub dim_style_name: Option<String>,
    pub text_font_name: Option<String>,
    pub text_is_bold: Option<bool>,
    pub text_is_italic: Option<bool>,
    pub text_width_factor: Option<f64>,
    pub text_oblique_angle_deg: Option<f64>,
    pub leader_arrow_type: Option<crate::styles::DimArrowType>,
    pub leader_arrow_size: Option<f64>,
    pub leader_landing_length: Option<f64>,
    pub leader_text_placement: Option<crate::styles::LeaderTextPlacement>,
    pub dim_text_placement_v_override: Option<crate::styles::DimTextVertical>,
    pub dim_text_aligned_override: Option<bool>,
    pub image_path: Option<String>,
    pub image_width: Option<f64>,
    pub image_height: Option<f64>,
    pub image_rotation_rad: Option<f64>,
    pub image_width_px: Option<u32>,
    pub image_height_px: Option<u32>,
    pub image_fade: Option<f32>,
    pub image_show_image: Option<bool>,
    pub image_show_border: Option<bool>,
    pub image_draw_order: Option<i32>,
    pub grips: Vec<Point2D>,
}

impl Entity2D {
    pub fn to_properties(&self) -> EntityProperties {
        let mut p = match &self.geometry {
            EntityGeometry::Line { start, end } => EntityProperties {
                id: self.id,
                kind_name: "Line".into(),
                layer_id: self.layer_id,
                color_override: self.color_override,
                lineweight_override: self.lineweight_override,
                linetype_override: self.linetype_override,
                p1: *start,
                p2: Some(*end),
                radius: None,
                start_angle_deg: Some((end.y - start.y).atan2(end.x - start.x).to_degrees()),
                end_angle_deg: None,
                length_or_area: start.dist(*end),
                text_content: None,
                text_height: None,
                closed: false,
                hatch_pattern: None,
                hatch_scale: None,
                hatch_angle_deg: None,
                block_name: None,
                scale_x: None,
                scale_y: None,
                text_style_name: None,
                dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                grips: self.grips(),
            },
            EntityGeometry::Polyline { points, closed } => {
                let mut len = 0.0;
                for w in points.windows(2) {
                    len += w[0].dist(w[1]);
                }
                if *closed && points.len() >= 2 {
                    len += points.last().unwrap().dist(points[0]);
                }
                EntityProperties {
                    id: self.id,
                    kind_name: "Polyline".into(),
                    layer_id: self.layer_id,
                    color_override: self.color_override,
                    lineweight_override: self.lineweight_override,
                    linetype_override: self.linetype_override,
                    p1: points.first().copied().unwrap_or(Point2D::ZERO),
                    p2: points.last().copied(),
                    radius: None,
                    start_angle_deg: None,
                    end_angle_deg: None,
                    length_or_area: len,
                    text_content: None,
                    text_height: None,
                    closed: *closed,
                    hatch_pattern: None,
                    hatch_scale: None,
                    hatch_angle_deg: None,
                    block_name: None,
                    scale_x: None,
                    scale_y: None,
                    text_style_name: None,
                    dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                    grips: self.grips(),
                }
            }
            EntityGeometry::Rectangle { p1, p2 } => EntityProperties {
                id: self.id,
                kind_name: "Rectangle".into(),
                layer_id: self.layer_id,
                color_override: self.color_override,
                lineweight_override: self.lineweight_override,
                linetype_override: self.linetype_override,
                p1: *p1,
                p2: Some(*p2),
                radius: None,
                start_angle_deg: None,
                end_angle_deg: None,
                length_or_area: ((p2.x - p1.x).abs() * (p2.y - p1.y).abs()),
                text_content: None,
                text_height: None,
                closed: true,
                hatch_pattern: None,
                hatch_scale: None,
                hatch_angle_deg: None,
                block_name: None,
                scale_x: None,
                scale_y: None,
                text_style_name: None,
                dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                grips: self.grips(),
            },
            EntityGeometry::Circle { center, radius } => EntityProperties {
                id: self.id,
                kind_name: "Circle".into(),
                layer_id: self.layer_id,
                color_override: self.color_override,
                lineweight_override: self.lineweight_override,
                linetype_override: self.linetype_override,
                p1: *center,
                p2: None,
                radius: Some(*radius),
                start_angle_deg: None,
                end_angle_deg: None,
                length_or_area: std::f64::consts::PI * radius * radius,
                text_content: None,
                text_height: None,
                closed: true,
                hatch_pattern: None,
                hatch_scale: None,
                hatch_angle_deg: None,
                block_name: None,
                scale_x: None,
                scale_y: None,
                text_style_name: None,
                dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                grips: self.grips(),
            },
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
                EntityProperties {
                    id: self.id,
                    kind_name: "Arc".into(),
                    layer_id: self.layer_id,
                    color_override: self.color_override,
                    lineweight_override: self.lineweight_override,
                    linetype_override: self.linetype_override,
                    p1: *center,
                    p2: None,
                    radius: Some(*radius),
                    start_angle_deg: Some(start_angle.to_degrees()),
                    end_angle_deg: Some(end_angle.to_degrees()),
                    length_or_area: radius * sweep,
                    text_content: None,
                    text_height: None,
                    closed: false,
                    hatch_pattern: None,
                    hatch_scale: None,
                    hatch_angle_deg: None,
                    block_name: None,
                    scale_x: None,
                    scale_y: None,
                    text_style_name: None,
                    dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                    grips: self.grips(),
                }
            }
            EntityGeometry::Text {
                position,
                content,
                height,
                rotation_rad,
                style_name,
                font_name,
                is_bold,
                is_italic,
                width_factor,
                oblique_angle_deg,
                ..
            } => EntityProperties {
                id: self.id,
                kind_name: "Text".into(),
                layer_id: self.layer_id,
                color_override: self.color_override,
                lineweight_override: self.lineweight_override,
                linetype_override: self.linetype_override,
                p1: *position,
                p2: None,
                radius: None,
                start_angle_deg: Some(rotation_rad.to_degrees()),
                end_angle_deg: None,
                length_or_area: 0.0,
                text_content: Some(content.clone()),
                text_height: Some(*height),
                closed: false,
                hatch_pattern: None,
                hatch_scale: None,
                hatch_angle_deg: None,
                block_name: None,
                scale_x: None,
                scale_y: None,
                text_style_name: Some(style_name.clone()),
                dim_style_name: None,
                text_font_name: font_name.clone(),
                text_is_bold: *is_bold,
                text_is_italic: *is_italic,
                text_width_factor: Some(*width_factor),
                text_oblique_angle_deg: Some(*oblique_angle_deg),
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                grips: self.grips(),
            },
            EntityGeometry::Dimension {
                p1,
                p2,
                dim_line_point,
                aligned,
                text_override,
                text_height,
                block_cache,
                angular,
                dim_style_name,
                text_placement_v_override,
                text_aligned_override,
            } => {
                if let Some(ang) = angular {
                    let comp = geometry::compute_angular_dim(
                        ang.vertex,
                        ang.arm1,
                        ang.arm2,
                        ang.arc_point,
                        ang.two_line,
                        *text_height * 0.25,
                        *text_height * 0.7,
                        *text_height,
                        text_override.as_deref(),
                    );
                    let deg = comp.as_ref().map(|c| c.angle_deg).unwrap_or(0.0);
                    let eff_text = text_override
                        .clone()
                        .or_else(|| comp.as_ref().map(|c| c.label.clone()))
                        .or_else(|| {
                            block_cache
                                .as_ref()
                                .and_then(|c| c.label.as_ref())
                                .map(|l| l.content.clone())
                        });
                    EntityProperties {
                        id: self.id,
                        kind_name: "Angular Dimension".into(),
                        layer_id: self.layer_id,
                        color_override: self.color_override,
                        lineweight_override: self.lineweight_override,
                        linetype_override: self.linetype_override,
                        p1: ang.vertex,
                        p2: Some(ang.arm1),
                        radius: comp.as_ref().map(|c| c.radius),
                        start_angle_deg: Some(deg),
                        end_angle_deg: comp
                            .as_ref()
                            .map(|c| (c.start_angle + c.sweep_angle).to_degrees()),
                        length_or_area: deg,
                        text_content: eff_text,
                        text_height: Some(*text_height),
                        closed: false,
                        hatch_pattern: None,
                        hatch_scale: None,
                        hatch_angle_deg: None,
                        block_name: None,
                        scale_x: None,
                        scale_y: None,
                        text_style_name: None,
                        dim_style_name: Some(dim_style_name.clone()),
                        text_font_name: None,
                        text_is_bold: None,
                        text_is_italic: None,
                        text_width_factor: None,
                        text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: *text_placement_v_override,
                dim_text_aligned_override: *text_aligned_override,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                        grips: self.grips(),
                    }
                } else {
                    let (d1, d2) =
                        geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                    let eff_text = text_override.clone().or_else(|| {
                        block_cache
                            .as_ref()
                            .and_then(|c| c.label.as_ref())
                            .map(|l| l.content.clone())
                    });
                    EntityProperties {
                        id: self.id,
                        kind_name: if *aligned {
                            "Aligned Dimension".into()
                        } else {
                            "Linear Dimension".into()
                        },
                        layer_id: self.layer_id,
                        color_override: self.color_override,
                        lineweight_override: self.lineweight_override,
                        linetype_override: self.linetype_override,
                        p1: *p1,
                        p2: Some(*p2),
                        radius: None,
                        start_angle_deg: None,
                        end_angle_deg: None,
                        length_or_area: d1.dist(d2),
                        text_content: eff_text,
                        text_height: Some(*text_height),
                        closed: false,
                        hatch_pattern: None,
                        hatch_scale: None,
                        hatch_angle_deg: None,
                        block_name: None,
                        scale_x: None,
                        scale_y: None,
                        text_style_name: None,
                        dim_style_name: Some(dim_style_name.clone()),
                        text_font_name: None,
                        text_is_bold: None,
                        text_is_italic: None,
                        text_width_factor: None,
                        text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: *text_placement_v_override,
                dim_text_aligned_override: *text_aligned_override,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                        grips: self.grips(),
                    }
                }
            }
            EntityGeometry::XLine { origin, direction } => EntityProperties {
                id: self.id,
                kind_name: "Construction Line".into(),
                layer_id: self.layer_id,
                color_override: self.color_override,
                lineweight_override: self.lineweight_override,
                linetype_override: self.linetype_override,
                p1: *origin,
                p2: Some(origin.add(direction.x, direction.y)),
                radius: None,
                start_angle_deg: Some(direction.y.atan2(direction.x).to_degrees()),
                end_angle_deg: None,
                length_or_area: f64::INFINITY,
                text_content: None,
                text_height: None,
                closed: false,
                hatch_pattern: None,
                hatch_scale: None,
                hatch_angle_deg: None,
                block_name: None,
                scale_x: None,
                scale_y: None,
                text_style_name: None,
                dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                grips: self.grips(),
            },
            EntityGeometry::Point { position } => EntityProperties {
                id: self.id,
                kind_name: "Point".into(),
                layer_id: self.layer_id,
                color_override: self.color_override,
                lineweight_override: self.lineweight_override,
                linetype_override: self.linetype_override,
                p1: *position,
                p2: None,
                radius: None,
                start_angle_deg: None,
                end_angle_deg: None,
                length_or_area: 0.0,
                text_content: None,
                text_height: None,
                closed: false,
                hatch_pattern: None,
                hatch_scale: None,
                hatch_angle_deg: None,
                block_name: None,
                scale_x: None,
                scale_y: None,
                text_style_name: None,
                dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                grips: self.grips(),
            },
            EntityGeometry::Ellipse {
                center,
                major_axis_vec,
                minor_ratio,
                start_angle,
                end_angle,
            } => {
                let a = major_axis_vec.len();
                let b = a * minor_ratio;
                EntityProperties {
                    id: self.id,
                    kind_name: "Ellipse".into(),
                    layer_id: self.layer_id,
                    color_override: self.color_override,
                    lineweight_override: self.lineweight_override,
                    linetype_override: self.linetype_override,
                    p1: *center,
                    p2: Some(center.add(major_axis_vec.x, major_axis_vec.y)),
                    radius: Some(a),
                    start_angle_deg: Some(start_angle.to_degrees()),
                    end_angle_deg: Some(end_angle.to_degrees()),
                    length_or_area: std::f64::consts::PI * a * b,
                    text_content: None,
                    text_height: None,
                    closed: geometry::is_full_ellipse(*start_angle, *end_angle),
                    hatch_pattern: None,
                    hatch_scale: None,
                    hatch_angle_deg: None,
                    block_name: None,
                    scale_x: None,
                    scale_y: None,
                    text_style_name: None,
                    dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                    grips: self.grips(),
                }
            }
            EntityGeometry::Spline { fit_points, closed } => {
                let sampled = geometry::tessellate_catmull_rom_spline(fit_points, *closed, 12);
                let mut len = 0.0;
                for w in sampled.windows(2) {
                    len += w[0].dist(w[1]);
                }
                EntityProperties {
                    id: self.id,
                    kind_name: "Spline".into(),
                    layer_id: self.layer_id,
                    color_override: self.color_override,
                    lineweight_override: self.lineweight_override,
                    linetype_override: self.linetype_override,
                    p1: fit_points.first().copied().unwrap_or(Point2D::ZERO),
                    p2: fit_points.last().copied(),
                    radius: None,
                    start_angle_deg: None,
                    end_angle_deg: None,
                    length_or_area: len,
                    text_content: None,
                    text_height: None,
                    closed: *closed,
                    hatch_pattern: None,
                    hatch_scale: None,
                    hatch_angle_deg: None,
                    block_name: None,
                    scale_x: None,
                    scale_y: None,
                    text_style_name: None,
                    dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                    grips: self.grips(),
                }
            }
            EntityGeometry::Hatch {
                outer_loop,
                islands,
                pattern,
                scale,
                angle_deg,
            } => {
                let mut area = hatch::signed_area(outer_loop).abs();
                for h in islands {
                    area = (area - hatch::signed_area(h).abs()).max(0.0);
                }
                let p1 = outer_loop.first().copied().unwrap_or(Point2D::ZERO);
                EntityProperties {
                    id: self.id,
                    kind_name: "Hatch".into(),
                    layer_id: self.layer_id,
                    color_override: self.color_override,
                    lineweight_override: self.lineweight_override,
                    linetype_override: self.linetype_override,
                    p1,
                    p2: None,
                    radius: None,
                    start_angle_deg: None,
                    end_angle_deg: None,
                    length_or_area: area,
                    text_content: None,
                    text_height: None,
                    closed: true,
                    hatch_pattern: Some(*pattern),
                    hatch_scale: Some(*scale),
                    hatch_angle_deg: Some(*angle_deg),
                    block_name: None,
                    scale_x: None,
                    scale_y: None,
                    text_style_name: None,
                    dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                    grips: self.grips(),
                }
            }
            EntityGeometry::BlockReference {
                block_name,
                insert,
                scale_x,
                scale_y,
                rotation_rad,
            } => EntityProperties {
                id: self.id,
                kind_name: "Block Reference".into(),
                layer_id: self.layer_id,
                color_override: self.color_override,
                lineweight_override: self.lineweight_override,
                linetype_override: self.linetype_override,
                p1: *insert,
                p2: None,
                radius: None,
                start_angle_deg: Some(rotation_rad.to_degrees()),
                end_angle_deg: None,
                length_or_area: 0.0,
                text_content: None,
                text_height: None,
                closed: false,
                hatch_pattern: None,
                hatch_scale: None,
                hatch_angle_deg: None,
                block_name: Some(block_name.clone()),
                scale_x: Some(*scale_x),
                scale_y: Some(*scale_y),
                text_style_name: None,
                dim_style_name: None,
                text_font_name: None,
                text_is_bold: None,
                text_is_italic: None,
                text_width_factor: None,
                text_oblique_angle_deg: None,
                leader_arrow_type: None,
                leader_arrow_size: None,
                leader_landing_length: None,
                leader_text_placement: None,
                dim_text_placement_v_override: None,
                dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                grips: self.grips(),
            },
            EntityGeometry::Leader {
                points,
                landing_length,
                text,
                text_height,
                arrow_type,
                arrow_size,
                font_name,
                is_bold,
                is_italic,
                text_placement,
                ..
            } => {
                let p1 = points.first().copied().unwrap_or(Point2D::ZERO);
                let p2 = points.last().copied();
                let total_len: f64 = points
                    .windows(2)
                    .map(|w| w[0].dist(w[1]))
                    .sum::<f64>()
                    + landing_length.max(0.0);
                EntityProperties {
                    id: self.id,
                    kind_name: "Leader".into(),
                    layer_id: self.layer_id,
                    color_override: self.color_override,
                    lineweight_override: self.lineweight_override,
                    linetype_override: self.linetype_override,
                    p1,
                    p2,
                    radius: None,
                    start_angle_deg: None,
                    end_angle_deg: None,
                    length_or_area: total_len,
                    text_content: Some(text.clone()),
                    text_height: Some(*text_height),
                    closed: false,
                    hatch_pattern: None,
                    hatch_scale: None,
                    hatch_angle_deg: None,
                    block_name: None,
                    scale_x: None,
                    scale_y: None,
                    text_style_name: None,
                    dim_style_name: None,
                    text_font_name: font_name.clone(),
                    text_is_bold: *is_bold,
                    text_is_italic: *is_italic,
                    text_width_factor: None,
                    text_oblique_angle_deg: None,
                    leader_arrow_type: Some(*arrow_type),
                    leader_arrow_size: Some(*arrow_size),
                    leader_landing_length: Some(*landing_length),
                    leader_text_placement: Some(*text_placement),
                    dim_text_placement_v_override: None,
                    dim_text_aligned_override: None,
                image_path: None,
                image_width: None,
                image_height: None,
                image_rotation_rad: None,
                image_width_px: None,
                image_height_px: None,
                image_fade: None,
                image_show_image: None,
                image_show_border: None,
                image_draw_order: None,
                    grips: self.grips(),
                }
            }
            EntityGeometry::RasterImage {
                image_path,
                insertion,
                u_vec,
                v_vec,
                width_px,
                height_px,
                fade,
                show_image,
                show_border,
                draw_order,
            } => {
                let w = u_vec.len();
                let h = v_vec.len();
                let rot = u_vec.y.atan2(u_vec.x);
                let br = insertion.add(u_vec.x, u_vec.y);
                EntityProperties {
                    id: self.id,
                    kind_name: "RasterImage".into(),
                    layer_id: self.layer_id,
                    color_override: self.color_override,
                    lineweight_override: self.lineweight_override,
                    linetype_override: self.linetype_override,
                    p1: *insertion,
                    p2: Some(br),
                    radius: None,
                    start_angle_deg: Some(rot.to_degrees()),
                    end_angle_deg: None,
                    length_or_area: w * h,
                    text_content: None,
                    text_height: None,
                    closed: true,
                    hatch_pattern: None,
                    hatch_scale: None,
                    hatch_angle_deg: None,
                    block_name: None,
                    scale_x: None,
                    scale_y: None,
                    text_style_name: None,
                    dim_style_name: None,
                    text_font_name: None,
                    text_is_bold: None,
                    text_is_italic: None,
                    text_width_factor: None,
                    text_oblique_angle_deg: None,
                    leader_arrow_type: None,
                    leader_arrow_size: None,
                    leader_landing_length: None,
                    leader_text_placement: None,
                    dim_text_placement_v_override: None,
                    dim_text_aligned_override: None,
                    image_path: Some(image_path.clone()),
                    image_width: Some(w),
                    image_height: Some(h),
                    image_rotation_rad: Some(rot),
                    image_width_px: Some(*width_px),
                    image_height_px: Some(*height_px),
                    image_fade: Some(*fade),
                    image_show_image: Some(*show_image),
                    image_show_border: Some(*show_border),
                    image_draw_order: Some(*draw_order),
                    grips: self.grips(),
                }
            }
        };
        p.grips = self.grips();
        p
    }
}
