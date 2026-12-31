use std::collections::{HashMap, HashSet};
use std::f64::consts::PI;

use crate::entity::{Entity2D, EntityGeometry, EntityId};
use crate::geometry;
use crate::layer::Layer;
use crate::types::{Bounds2D, Point2D};

/// Standard 2D CAD hatch patterns supported by SlateCAD.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum HatchPattern {
    Solid,
    Ansi31,
    Ansi37,
    Cross,
    Dash,
    Dots,
    Brick,
    Concrete,
}

impl HatchPattern {
    pub fn as_acad_name(self) -> &'static str {
        match self {
            HatchPattern::Solid => "SOLID",
            HatchPattern::Ansi31 => "ANSI31",
            HatchPattern::Ansi37 => "ANSI37",
            HatchPattern::Cross => "CROSS",
            HatchPattern::Dash => "DASH",
            HatchPattern::Dots => "DOTS",
            HatchPattern::Brick => "AR-BRSTD",
            HatchPattern::Concrete => "AR-CONC",
        }
    }

    pub fn from_acad_name(name: &str, is_solid: bool) -> Self {
        if is_solid {
            return HatchPattern::Solid;
        }
        let u = name.trim().to_ascii_uppercase();
        if u.contains("SOLID") {
            HatchPattern::Solid
        } else if u.contains("ANSI37") || u.contains("NET3") {
            HatchPattern::Ansi37
        } else if u.contains("CROSS") || u.contains("NET") || u.contains("GRID") {
            HatchPattern::Cross
        } else if u.contains("BRICK") || u.contains("BRSTD") {
            HatchPattern::Brick
        } else if u.contains("CONC") {
            HatchPattern::Concrete
        } else if u.contains("DASH") {
            HatchPattern::Dash
        } else if u.contains("DOT") {
            HatchPattern::Dots
        } else {
            HatchPattern::Ansi31
        }
    }
}

/// Detected closed hatch boundary (outer contour + nested island holes).
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct HatchBoundary {
    pub outer_loop: Vec<Point2D>,
    pub islands: Vec<Vec<Point2D>>,
}

/// Flat solid-fill polygon primitive (even-odd fill with optional holes) for `RenderBuffer`.
#[derive(Debug, Clone, uniffi::Record)]
pub struct FilledPolygon {
    pub entity_id: u64,
    pub color_argb: u32,
    pub selected: bool,
    /// Flat outer loop coordinates `[x0, y0, x1, y1, ...]`.
    pub outer: Vec<f32>,
    /// Optional island hole contours, each flat `[x0, y0, x1, y1, ...]`.
    pub holes: Vec<Vec<f32>>,
}

/// Live preview payload returned by `preview_hatch_boundaries` using the exact Rust clipping engine.
#[derive(Debug, Clone, uniffi::Record)]
pub struct HatchPreview {
    /// Flat clipped pattern segments `[x1, y1, x2, y2, ...]`.
    pub segments: Vec<f32>,
    /// Solid-fill polygon previews (populated when `pattern == HatchPattern::Solid`).
    pub filled_polygons: Vec<FilledPolygon>,
    /// Boundary loops echoed for crisp dashed outline rendering.
    pub boundaries: Vec<HatchBoundary>,
}

/// Generate a live hatch preview across one or more picked boundaries using the exact Rust clipper.
pub fn preview_hatch_boundaries(
    boundaries: &[HatchBoundary],
    pattern: HatchPattern,
    scale: f64,
    angle_deg: f64,
) -> HatchPreview {
    let mut segments = Vec::new();
    let mut filled_polygons = Vec::new();
    for b in boundaries {
        if b.outer_loop.len() < 3 {
            continue;
        }
        if pattern == HatchPattern::Solid {
            let outer_flat: Vec<f32> = b
                .outer_loop
                .iter()
                .flat_map(|p| [p.x as f32, p.y as f32])
                .collect();
            let hole_flats: Vec<Vec<f32>> = b
                .islands
                .iter()
                .map(|h| h.iter().flat_map(|p| [p.x as f32, p.y as f32]).collect())
                .collect();
            filled_polygons.push(FilledPolygon {
                entity_id: 0,
                color_argb: 0x5500D4FF,
                selected: true,
                outer: outer_flat,
                holes: hole_flats,
            });
        } else {
            let clipped = generate_hatch_segments(&b.outer_loop, &b.islands, pattern, scale, angle_deg);
            for (p1, p2) in clipped {
                segments.push(p1.x as f32);
                segments.push(p1.y as f32);
                segments.push(p2.x as f32);
                segments.push(p2.y as f32);
            }
        }
    }
    HatchPreview {
        segments,
        filled_polygons,
        boundaries: boundaries.to_vec(),
    }
}

/// Ray-casting even-odd point-in-polygon test.
pub fn point_in_polygon(p: Point2D, poly: &[Point2D]) -> bool {
    let n = poly.len();
    if n < 3 {
        return false;
    }
    let mut inside = false;
    let mut j = n - 1;
    for i in 0..n {
        let pi = poly[i];
        let pj = poly[j];
        let intersects = ((pi.y > p.y) != (pj.y > p.y))
            && (p.x < (pj.x - pi.x) * (p.y - pi.y) / ((pj.y - pi.y) + 1e-30) + pi.x);
        if intersects {
            inside = !inside;
        }
        j = i;
    }
    inside
}

/// Signed shoelace area (positive = CCW, negative = CW).
pub fn signed_area(poly: &[Point2D]) -> f64 {
    let n = poly.len();
    if n < 3 {
        return 0.0;
    }
    let mut acc = 0.0;
    for i in 0..n {
        let a = poly[i];
        let b = poly[(i + 1) % n];
        acc += a.x * b.y - b.x * a.y;
    }
    0.5 * acc
}

/// Returns true if `p` is inside the hatch area (even-odd parity across outer loop & all islands).
pub fn point_in_hatch(p: Point2D, outer: &[Point2D], islands: &[Vec<Point2D>]) -> bool {
    if !point_in_polygon(p, outer) {
        return false;
    }
    let mut inside = true;
    for hole in islands {
        if point_in_polygon(p, hole) {
            inside = !inside;
        }
    }
    inside
}

/// Clip segment `(a, b)` against `outer` minus `islands` using parametric even-odd splitting.
pub fn clip_segment_to_hatch(
    a: Point2D,
    b: Point2D,
    outer: &[Point2D],
    islands: &[Vec<Point2D>],
) -> Vec<(Point2D, Point2D)> {
    let dx = b.x - a.x;
    let dy = b.y - a.y;
    let seg_len = dx.hypot(dy);
    if seg_len <= geometry::EPS || !seg_len.is_finite() {
        return Vec::new();
    }

    let mut ts: Vec<f64> = vec![0.0, 1.0];
    let mut intersect_loop = |poly: &[Point2D]| {
        let n = poly.len();
        if n < 2 {
            return;
        }
        for i in 0..n {
            let c = poly[i];
            let d = poly[(i + 1) % n];
            let sx = d.x - c.x;
            let sy = d.y - c.y;
            let denom = dx * sy - dy * sx;
            if denom.abs() <= 1e-12 {
                continue;
            }
            let qpx = c.x - a.x;
            let qpy = c.y - a.y;
            let t = (qpx * sy - qpy * sx) / denom;
            let u = (qpx * dy - qpy * dx) / denom;
            if (0.0..=1.0).contains(&t) && (0.0..=1.0).contains(&u) {
                ts.push(t);
            }
        }
    };

    intersect_loop(outer);
    for hole in islands {
        intersect_loop(hole);
    }

    ts.sort_by(|x, y| x.partial_cmp(y).unwrap_or(std::cmp::Ordering::Equal));
    ts.dedup_by(|x, y| (*x - *y).abs() <= 1e-9);

    let mut out = Vec::new();
    for w in ts.windows(2) {
        let t0 = w[0];
        let t1 = w[1];
        if t1 - t0 <= 1e-8 {
            continue;
        }
        let tm = 0.5 * (t0 + t1);
        let mid = Point2D::new(a.x + dx * tm, a.y + dy * tm);
        if point_in_hatch(mid, outer, islands) {
            out.push((
                Point2D::new(a.x + dx * t0, a.y + dy * t0),
                Point2D::new(a.x + dx * t1, a.y + dy * t1),
            ));
        }
    }
    out
}

/// Generate clipped world-space pattern line segments for non-Solid hatch patterns.
pub fn generate_hatch_segments(
    outer: &[Point2D],
    islands: &[Vec<Point2D>],
    pattern: HatchPattern,
    scale: f64,
    angle_deg: f64,
) -> Vec<(Point2D, Point2D)> {
    if pattern == HatchPattern::Solid || outer.len() < 3 {
        return Vec::new();
    }
    let Some(bounds) = Bounds2D::from_points(outer) else {
        return Vec::new();
    };
    let s = if scale.is_finite() && scale > 1e-5 {
        scale
    } else {
        1.0
    };
    let base_angle = angle_deg.to_radians();
    let max_dim = (bounds.max_x - bounds.min_x)
        .hypot(bounds.max_y - bounds.min_y)
        .max(1e-3);
    let min_safe_step = max_dim / 180.0;
    let mut raw: Vec<(Point2D, Point2D)> = Vec::new();

    // Helper: emit parallel lines at angle `theta` across the bounding box,
    // optionally broken into dashes/dots with row stagger.
    let push_family = |raw: &mut Vec<(Point2D, Point2D)>,
                       theta: f64,
                       spacing: f64,
                       dash_len: Option<f64>,
                       gap_len: Option<f64>,
                       stagger_frac: f64| {
        let step = spacing.max(min_safe_step);
        let (sin_t, cos_t) = theta.sin_cos();
        // Normal pointing perpendicular to line direction
        let nx = -sin_t;
        let ny = cos_t;

        let corners = [
            Point2D::new(bounds.min_x, bounds.min_y),
            Point2D::new(bounds.max_x, bounds.min_y),
            Point2D::new(bounds.max_x, bounds.max_y),
            Point2D::new(bounds.min_x, bounds.max_y),
        ];
        let (mut u_min, mut u_max) = (f64::INFINITY, f64::NEG_INFINITY);
        let (mut v_min, mut v_max) = (f64::INFINITY, f64::NEG_INFINITY);
        for c in corners {
            let u = c.x * cos_t + c.y * sin_t;
            let v = c.x * nx + c.y * ny;
            u_min = u_min.min(u);
            u_max = u_max.max(u);
            v_min = v_min.min(v);
            v_max = v_max.max(v);
        }

        let start_row = (v_min / step).floor() as i64 - 1;
        let end_row = (v_max / step).ceil() as i64 + 1;
        let max_rows = 220i64;
        let actual_end_row = end_row.min(start_row + max_rows);

        for row in start_row..=actual_end_row {
            let v = row as f64 * step;
            match (dash_len, gap_len) {
                (Some(dl), Some(gl)) => {
                    let period = (dl + gl).max(min_safe_step * 0.5);
                    let eff_dl = dl.min(period * 0.9).max(step * 0.04);
                    let shift = (row.rem_euclid(2) as f64) * stagger_frac * period;
                    let start_u = ((u_min - shift) / period).floor() * period + shift - period;
                    let mut u = start_u;
                    let mut count = 0usize;
                    while u <= u_max + period && count < 180 {
                        let u1 = u;
                        let u2 = u + eff_dl;
                        let p1 = Point2D::new(u1 * cos_t + v * nx, u1 * sin_t + v * ny);
                        let p2 = Point2D::new(u2 * cos_t + v * nx, u2 * sin_t + v * ny);
                        raw.push((p1, p2));
                        u += period;
                        count += 1;
                    }
                }
                _ => {
                    let u1 = u_min - step;
                    let u2 = u_max + step;
                    raw.push((
                        Point2D::new(u1 * cos_t + v * nx, u1 * sin_t + v * ny),
                        Point2D::new(u2 * cos_t + v * nx, u2 * sin_t + v * ny),
                    ));
                }
            }
        }
    };

    match pattern {
        HatchPattern::Solid => {}
        HatchPattern::Ansi31 => {
            push_family(&mut raw, base_angle + PI / 4.0, 3.175 * s, None, None, 0.0);
        }
        HatchPattern::Ansi37 => {
            push_family(&mut raw, base_angle + PI / 4.0, 3.175 * s, None, None, 0.0);
            push_family(&mut raw, base_angle + 3.0 * PI / 4.0, 3.175 * s, None, None, 0.0);
        }
        HatchPattern::Cross => {
            push_family(&mut raw, base_angle, 5.0 * s, None, None, 0.0);
            push_family(&mut raw, base_angle + PI / 2.0, 5.0 * s, None, None, 0.0);
        }
        HatchPattern::Dash => {
            push_family(
                &mut raw,
                base_angle,
                3.5 * s,
                Some(3.0 * s),
                Some(2.0 * s),
                0.5,
            );
        }
        HatchPattern::Dots => {
            push_family(
                &mut raw,
                base_angle,
                3.5 * s,
                Some(0.35 * s),
                Some(3.15 * s),
                0.5,
            );
        }
        HatchPattern::Brick => {
            let course_h = 3.0 * s;
            let brick_w = 6.0 * s;
            let step_h = course_h.max(min_safe_step);
            let step_w = (brick_w / course_h) * step_h;
            let (sin_t, cos_t) = base_angle.sin_cos();
            let nx = -sin_t;
            let ny = cos_t;

            // Project bounds onto rotated frame
            let corners = [
                Point2D::new(bounds.min_x, bounds.min_y),
                Point2D::new(bounds.max_x, bounds.min_y),
                Point2D::new(bounds.max_x, bounds.max_y),
                Point2D::new(bounds.min_x, bounds.max_y),
            ];
            let (mut u_min, mut u_max) = (f64::INFINITY, f64::NEG_INFINITY);
            let (mut v_min, mut v_max) = (f64::INFINITY, f64::NEG_INFINITY);
            for c in corners {
                let u = c.x * cos_t + c.y * sin_t;
                let v = c.x * nx + c.y * ny;
                u_min = u_min.min(u);
                u_max = u_max.max(u);
                v_min = v_min.min(v);
                v_max = v_max.max(v);
            }
            let r0 = (v_min / step_h).floor() as i64 - 1;
            let r1 = ((v_max / step_h).ceil() as i64 + 1).min(r0 + 180);
            let c0 = (u_min / step_w).floor() as i64 - 1;
            let c1 = ((u_max / step_w).ceil() as i64 + 1).min(c0 + 120);

            for r in r0..=r1 {
                let v = r as f64 * step_h;
                let vn = (r + 1) as f64 * step_h;
                // Horizontal mortar line
                raw.push((
                    Point2D::new((u_min - step_w) * cos_t + v * nx, (u_min - step_w) * sin_t + v * ny),
                    Point2D::new((u_max + step_w) * cos_t + v * nx, (u_max + step_w) * sin_t + v * ny),
                ));
                // Staggered vertical mortar joints
                let offset = if r.rem_euclid(2) == 0 { 0.0 } else { 0.5 * step_w };
                for c in c0..=c1 {
                    let u = c as f64 * step_w + offset;
                    raw.push((
                        Point2D::new(u * cos_t + v * nx, u * sin_t + v * ny),
                        Point2D::new(u * cos_t + vn * nx, u * sin_t + vn * ny),
                    ));
                }
            }
        }
        HatchPattern::Concrete => {
            // Deterministic tiled aggregate triangles & stipple ticks
            let cell = (12.0 * s).max(min_safe_step * 2.5);
            let (sin_t, cos_t) = base_angle.sin_cos();
            let to_world = |u: f64, v: f64| Point2D::new(u * cos_t - v * sin_t, u * sin_t + v * cos_t);
            let corners = [
                Point2D::new(bounds.min_x, bounds.min_y),
                Point2D::new(bounds.max_x, bounds.min_y),
                Point2D::new(bounds.max_x, bounds.max_y),
                Point2D::new(bounds.min_x, bounds.max_y),
            ];
            let (mut u_min, mut u_max) = (f64::INFINITY, f64::NEG_INFINITY);
            let (mut v_min, mut v_max) = (f64::INFINITY, f64::NEG_INFINITY);
            for c in corners {
                let u = c.x * cos_t + c.y * sin_t;
                let v = -c.x * sin_t + c.y * cos_t;
                u_min = u_min.min(u);
                u_max = u_max.max(u);
                v_min = v_min.min(v);
                v_max = v_max.max(v);
            }
            let cx0 = (u_min / cell).floor() as i64;
            let cx1 = ((u_max / cell).ceil() as i64).min(cx0 + 40);
            let cy0 = (v_min / cell).floor() as i64;
            let cy1 = ((v_max / cell).ceil() as i64).min(cy0 + 40);

            let tri = [(0.12, 0.18), (0.34, 0.24), (0.20, 0.42)];
            let tri2 = [(0.58, 0.62), (0.82, 0.56), (0.72, 0.80)];
            let dots = [
                (0.45, 0.15),
                (0.84, 0.22),
                (0.14, 0.72),
                (0.48, 0.86),
                (0.62, 0.36),
                (0.32, 0.58),
                (0.88, 0.88),
            ];

            for ix in cx0..=cx1 {
                for iy in cy0..=cy1 {
                    let ox = ix as f64 * cell;
                    let oy = iy as f64 * cell;
                    let jitter = |k: i64| -> f64 {
                        let h = ix
                            .wrapping_mul(73856093)
                            ^ iy.wrapping_mul(19349663)
                            ^ k.wrapping_mul(83492791);
                        (((h.abs() % 1000) as f64) / 1000.0 - 0.5) * 0.12
                    };
                    let jx = jitter(1);
                    let jy = jitter(2);
                    for (t_idx, pts) in [tri, tri2].iter().enumerate() {
                        let tjx = if t_idx == 0 { jx } else { -jy };
                        let tjy = if t_idx == 0 { jy } else { jx };
                        let wpts: [Point2D; 3] = [
                            to_world(ox + (pts[0].0 + tjx) * cell, oy + (pts[0].1 + tjy) * cell),
                            to_world(ox + (pts[1].0 + tjx) * cell, oy + (pts[1].1 + tjy) * cell),
                            to_world(ox + (pts[2].0 + tjx) * cell, oy + (pts[2].1 + tjy) * cell),
                        ];
                        raw.push((wpts[0], wpts[1]));
                        raw.push((wpts[1], wpts[2]));
                        raw.push((wpts[2], wpts[0]));
                    }
                    let tick = 0.03 * cell;
                    for (k, (dx, dy)) in dots.iter().enumerate() {
                        let p = to_world(
                            ox + (dx + jitter(k as i64 + 10) * 0.5) * cell,
                            oy + (dy + jitter(k as i64 + 20) * 0.5) * cell,
                        );
                        raw.push((p, p.add(tick, tick * 0.6)));
                    }
                }
            }
        }
    }

    let mut clipped = Vec::new();
    for (a, b) in raw {
        clipped.extend(clip_segment_to_hatch(a, b, outer, islands));
    }
    clipped
}

/// Convert a single closed entity into a sampled polygon loop if it represents a closed region.
pub fn entity_as_closed_loop(entity: &Entity2D) -> Option<Vec<Point2D>> {
    match &entity.geometry {
        EntityGeometry::Rectangle { p1, p2 } => {
            Some(geometry::rect_corners(*p1, *p2).to_vec())
        }
        EntityGeometry::Polyline { points, closed } => {
            if points.len() < 3 {
                return None;
            }
            let explicitly_closed = *closed || points.first().unwrap().dist(*points.last().unwrap()) <= 1e-4;
            if !explicitly_closed {
                return None;
            }
            let mut loop_pts = points.clone();
            if loop_pts.len() >= 2 && loop_pts.first().unwrap().dist(*loop_pts.last().unwrap()) <= 1e-5 {
                loop_pts.pop();
            }
            if loop_pts.len() >= 3 { Some(loop_pts) } else { None }
        }
        EntityGeometry::Circle { center, radius } => {
            if *radius <= geometry::EPS || !radius.is_finite() {
                return None;
            }
            let n = 48usize;
            Some(
                (0..n)
                    .map(|i| {
                        let a = (i as f64) * std::f64::consts::TAU / (n as f64);
                        Point2D::new(center.x + radius * a.cos(), center.y + radius * a.sin())
                    })
                    .collect(),
            )
        }
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => {
            if !geometry::is_full_ellipse(*start_angle, *end_angle) {
                return None;
            }
            let n = 48usize;
            Some(
                (0..n)
                    .map(|i| {
                        let t = (i as f64) * std::f64::consts::TAU / (n as f64);
                        geometry::ellipse_point(*center, *major_axis_vec, *minor_ratio, t)
                    })
                    .collect(),
            )
        }
        EntityGeometry::Spline { fit_points, closed } => {
            if !closed || fit_points.len() < 3 {
                return None;
            }
            let mut sampled = geometry::tessellate_catmull_rom_spline(fit_points, true, 8);
            if sampled.len() >= 2 && sampled.first().unwrap().dist(*sampled.last().unwrap()) <= 1e-5 {
                sampled.pop();
            }
            if sampled.len() >= 3 { Some(sampled) } else { None }
        }
        _ => None,
    }
}

/// Build a hatch boundary from one or more selected closed objects (nested loops become islands).
pub fn boundary_from_selected_entities(entities: &[&Entity2D]) -> Option<HatchBoundary> {
    let mut loops: Vec<(f64, Vec<Point2D>)> = entities
        .iter()
        .filter_map(|e| {
            let pts = entity_as_closed_loop(e)?;
            let a = signed_area(&pts).abs();
            (a > 1e-6).then_some((a, pts))
        })
        .collect();
    if loops.is_empty() {
        return None;
    }
    loops.sort_by(|a, b| b.0.partial_cmp(&a.0).unwrap_or(std::cmp::Ordering::Equal));
    let outer_loop = loops.remove(0).1;
    let islands: Vec<Vec<Point2D>> = loops
        .into_iter()
        .filter(|(_, l)| l.first().is_some_and(|p| point_in_polygon(*p, &outer_loop)))
        .map(|(_, l)| l)
        .collect();
    Some(HatchBoundary { outer_loop, islands })
}

/// Extract line segments from visible geometry for planar face boundary tracing.
fn entity_boundary_segments(entity: &Entity2D) -> Vec<(Point2D, Point2D)> {
    match &entity.geometry {
        EntityGeometry::Line { start, end } => vec![(*start, *end)],
        EntityGeometry::Rectangle { p1, p2 } => {
            let c = geometry::rect_corners(*p1, *p2);
            (0..4).map(|i| (c[i], c[(i + 1) % 4])).collect()
        }
        EntityGeometry::Polyline { points, closed } => {
            let mut segs: Vec<_> = points.windows(2).map(|w| (w[0], w[1])).collect();
            if *closed && points.len() >= 3 {
                segs.push((*points.last().unwrap(), points[0]));
            }
            segs
        }
        EntityGeometry::Circle { center, radius } => {
            let n = 48usize;
            (0..n)
                .map(|i| {
                    let a0 = (i as f64) * std::f64::consts::TAU / (n as f64);
                    let a1 = ((i + 1) as f64) * std::f64::consts::TAU / (n as f64);
                    (
                        Point2D::new(center.x + radius * a0.cos(), center.y + radius * a0.sin()),
                        Point2D::new(center.x + radius * a1.cos(), center.y + radius * a1.sin()),
                    )
                })
                .collect()
        }
        EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        } => {
            let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
            let n = 24usize;
            (0..n)
                .map(|i| {
                    let a0 = start_angle + sweep * (i as f64) / (n as f64);
                    let a1 = start_angle + sweep * ((i + 1) as f64) / (n as f64);
                    (
                        Point2D::new(center.x + radius * a0.cos(), center.y + radius * a0.sin()),
                        Point2D::new(center.x + radius * a1.cos(), center.y + radius * a1.sin()),
                    )
                })
                .collect()
        }
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => {
            let mut flat = Vec::new();
            geometry::tessellate_ellipse(
                *center,
                *major_axis_vec,
                *minor_ratio,
                *start_angle,
                *end_angle,
                0.0,
                &mut flat,
            );
            flat.chunks_exact(4)
                .map(|c| {
                    (
                        Point2D::new(c[0] as f64, c[1] as f64),
                        Point2D::new(c[2] as f64, c[3] as f64),
                    )
                })
                .collect()
        }
        EntityGeometry::Spline { fit_points, closed } => {
            let sampled = geometry::tessellate_catmull_rom_spline(fit_points, *closed, 8);
            sampled.windows(2).map(|w| (w[0], w[1])).collect()
        }
        _ => Vec::new(),
    }
}

/// Detect the minimal enclosing closed boundary cycle containing `pick_point`
/// plus any nested islands inside it (Mode B: Pick Internal Point).
pub fn find_hatch_boundary_at(
    pick_point: Point2D,
    entities: &HashMap<EntityId, Entity2D>,
    layers: &HashMap<u32, Layer>,
) -> Option<HatchBoundary> {
    if !pick_point.is_finite() {
        return None;
    }

    // Collect visible closed entity loops for fast exact-match & island detection.
    let mut visible_closed: Vec<(f64, Vec<Point2D>)> = Vec::new();
    let mut raw_segs: Vec<(Point2D, Point2D)> = Vec::new();
    for e in entities.values() {
        if !layers.get(&e.layer_id).is_some_and(|l| l.visible) {
            continue;
        }
        if matches!(
            e.geometry,
            EntityGeometry::Hatch { .. }
                | EntityGeometry::Text { .. }
                | EntityGeometry::Dimension { .. }
                | EntityGeometry::Point { .. }
                | EntityGeometry::XLine { .. }
        ) {
            continue;
        }
        if let Some(lp) = entity_as_closed_loop(e) {
            let a = signed_area(&lp).abs();
            if a > 1e-6 {
                visible_closed.push((a, lp));
            }
        }
        raw_segs.extend(entity_boundary_segments(e));
    }

    if raw_segs.is_empty() {
        return None;
    }

    // Compute snap tolerance from scene scale so touching endpoints fuse cleanly.
    let mut scene_bounds = Bounds2D::new(pick_point.x, pick_point.y, pick_point.x, pick_point.y);
    for (a, b) in &raw_segs {
        if a.is_finite() && b.is_finite() {
            scene_bounds.include_point(*a);
            scene_bounds.include_point(*b);
        }
    }
    let span = (scene_bounds.max_x - scene_bounds.min_x)
        .hypot(scene_bounds.max_y - scene_bounds.min_y)
        .max(1.0);
    let snap_eps = (span * 1e-4).max(1e-4);

    // Split segments at all mutual intersections (cap to avoid quadratic blowup on huge drawings).
    let seg_cap = raw_segs.len().min(600);
    let segs = &raw_segs[..seg_cap];
    let mut split_params: Vec<Vec<f64>> = (0..segs.len()).map(|_| vec![0.0, 1.0]).collect();

    for i in 0..segs.len() {
        let (a, b) = segs[i];
        let dx1 = b.x - a.x;
        let dy1 = b.y - a.y;
        if dx1.hypot(dy1) <= snap_eps * 0.25 {
            continue;
        }
        let bi = Bounds2D::new(a.x, a.y, b.x, b.y).expand(snap_eps);
        for j in (i + 1)..segs.len() {
            let (c, d) = segs[j];
            let bj = Bounds2D::new(c.x, c.y, d.x, d.y).expand(snap_eps);
            if !bi.intersects(&bj) {
                continue;
            }
            let dx2 = d.x - c.x;
            let dy2 = d.y - c.y;
            let denom = dx1 * dy2 - dy1 * dx2;
            if denom.abs() <= 1e-12 {
                continue;
            }
            let qpx = c.x - a.x;
            let qpy = c.y - a.y;
            let t = (qpx * dy2 - qpy * dx2) / denom;
            let u = (qpx * dy1 - qpy * dx1) / denom;
            if t > 1e-6 && t < 1.0 - 1e-6 && u > 1e-6 && u < 1.0 - 1e-6 {
                split_params[i].push(t);
                split_params[j].push(u);
            } else if (-1e-4..=1.0001).contains(&t) && (-1e-4..=1.0001).contains(&u) {
                split_params[i].push(t.clamp(0.0, 1.0));
                split_params[j].push(u.clamp(0.0, 1.0));
            }
        }
    }

    // Build quantized planar graph nodes & undirected edges.
    let mut nodes: Vec<Point2D> = Vec::new();
    let mut cell_map: HashMap<(i64, i64), usize> = HashMap::new();
    let quant = |p: Point2D| -> (i64, i64) {
        ((p.x / snap_eps).round() as i64, (p.y / snap_eps).round() as i64)
    };
    let mut intern = |p: Point2D| -> usize {
        let key = quant(p);
        for dx in -1..=1 {
            for dy in -1..=1 {
                if let Some(&idx) = cell_map.get(&(key.0 + dx, key.1 + dy)) {
                    if nodes[idx].dist(p) <= snap_eps {
                        return idx;
                    }
                }
            }
        }
        let idx = nodes.len();
        nodes.push(p);
        cell_map.insert(key, idx);
        idx
    };

    let mut edge_set: HashSet<(usize, usize)> = HashSet::new();
    let mut adj: HashMap<usize, Vec<usize>> = HashMap::new();
    for (i, (a, b)) in segs.iter().enumerate() {
        let mut ts = split_params[i].clone();
        ts.sort_by(|x, y| x.partial_cmp(y).unwrap_or(std::cmp::Ordering::Equal));
        ts.dedup_by(|x, y| (*x - *y).abs() <= 1e-6);
        let dx = b.x - a.x;
        let dy = b.y - a.y;
        for w in ts.windows(2) {
            let p0 = Point2D::new(a.x + dx * w[0], a.y + dy * w[0]);
            let p1 = Point2D::new(a.x + dx * w[1], a.y + dy * w[1]);
            let u = intern(p0);
            let v = intern(p1);
            if u == v {
                continue;
            }
            let ek = (u.min(v), u.max(v));
            if edge_set.insert(ek) {
                adj.entry(u).or_default().push(v);
                adj.entry(v).or_default().push(u);
            }
        }
    }

    // Sort outgoing neighbors by angle around each node.
    for (&u, nbrs) in adj.iter_mut() {
        let pu = nodes[u];
        nbrs.sort_by(|&a, &b| {
            let aa = (nodes[a].y - pu.y).atan2(nodes[a].x - pu.x);
            let ab = (nodes[b].y - pu.y).atan2(nodes[b].x - pu.x);
            aa.partial_cmp(&ab).unwrap_or(std::cmp::Ordering::Equal)
        });
    }

    // Trace all minimal positive-area (CCW) faces via half-edge traversal.
    let mut visited: HashSet<(usize, usize)> = HashSet::new();
    let mut candidate_faces: Vec<(f64, Vec<Point2D>)> = Vec::new();
    for (&u, nbrs) in &adj {
        for &v in nbrs {
            if visited.contains(&(u, v)) {
                continue;
            }
            let mut cur_u = u;
            let mut cur_v = v;
            let mut face_pts: Vec<Point2D> = Vec::new();
            let mut ok = false;
            for _ in 0..2048 {
                if !visited.insert((cur_u, cur_v)) {
                    ok = cur_u == u && cur_v == v;
                    break;
                }
                face_pts.push(nodes[cur_u]);
                let Some(v_nbrs) = adj.get(&cur_v) else {
                    break;
                };
                if v_nbrs.len() < 2 {
                    break;
                }
                // Find index of cur_u in cur_v's sorted neighbor list, then step -1 (sharpest left turn => CCW face).
                let Some(pos) = v_nbrs.iter().position(|&x| x == cur_u) else {
                    break;
                };
                let next_idx = (pos + v_nbrs.len() - 1) % v_nbrs.len();
                let next_w = v_nbrs[next_idx];
                cur_u = cur_v;
                cur_v = next_w;
                if cur_u == u && cur_v == v {
                    ok = true;
                    break;
                }
            }
            if ok && face_pts.len() >= 3 {
                let area = signed_area(&face_pts);
                if area > 1e-5 {
                    candidate_faces.push((area, face_pts));
                }
            }
        }
    }

    // Combine traced planar faces with exact visible closed loops, then pick smallest containing pick_point.
    let mut all_containing: Vec<(f64, Vec<Point2D>)> = candidate_faces
        .iter()
        .chain(visible_closed.iter())
        .filter(|(_, poly)| point_in_polygon(pick_point, poly))
        .cloned()
        .collect();
    if all_containing.is_empty() {
        return None;
    }
    all_containing.sort_by(|a, b| a.0.partial_cmp(&b.0).unwrap_or(std::cmp::Ordering::Equal));
    let (outer_area, outer_loop) = all_containing.remove(0);

    // Collect nested closed islands inside outer_loop that do NOT contain pick_point.
    let mut island_candidates: Vec<(f64, Vec<Point2D>)> = visible_closed
        .into_iter()
        .filter(|(a, poly)| {
            *a < outer_area * 0.999
                && poly.first().is_some_and(|p| point_in_polygon(*p, &outer_loop))
                && !point_in_polygon(pick_point, poly)
        })
        .collect();
    island_candidates.sort_by(|a, b| b.0.partial_cmp(&a.0).unwrap_or(std::cmp::Ordering::Equal));

    // Deduplicate overlapping identical island loops by centroid + area.
    let mut islands: Vec<Vec<Point2D>> = Vec::new();
    let mut seen_islands: Vec<(f64, Point2D)> = Vec::new();
    for (area, poly) in island_candidates {
        let cx = poly.iter().map(|p| p.x).sum::<f64>() / (poly.len() as f64);
        let cy = poly.iter().map(|p| p.y).sum::<f64>() / (poly.len() as f64);
        let c = Point2D::new(cx, cy);
        let dup = seen_islands
            .iter()
            .any(|(sa, sc)| (*sa - area).abs() <= area * 0.02 + 1e-4 && sc.dist(c) <= snap_eps * 5.0);
        if !dup {
            seen_islands.push((area, c));
            islands.push(poly);
        }
    }

    Some(HatchBoundary { outer_loop, islands })
}
