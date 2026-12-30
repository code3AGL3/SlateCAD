use std::f64::consts::{PI, TAU};

use crate::types::{Bounds2D, Point2D};

pub const EPS: f64 = 1e-9;

/// Normalize angle into [0, TAU).
#[inline]
pub fn normalize_angle(a: f64) -> f64 {
    let r = a % TAU;
    if r < 0.0 { r + TAU } else { r }
}

/// Counter-clockwise angular sweep from `start` to `end` in (0, TAU].
#[inline]
pub fn ccw_sweep(start: f64, end: f64) -> f64 {
    let s = normalize_angle(start);
    let e = normalize_angle(end);
    let mut d = e - s;
    if d <= 0.0 {
        d += TAU;
    }
    d
}

/// Check if angle `a` lies on the CCW arc from `start` to `end`.
#[inline]
pub fn angle_on_ccw_arc(a: f64, start: f64, end: f64) -> bool {
    let sweep = ccw_sweep(start, end);
    let rel = normalize_angle(a - start);
    rel <= sweep + 1e-9
}

#[inline]
pub fn rect_corners(p1: Point2D, p2: Point2D) -> [Point2D; 4] {
    let min_x = p1.x.min(p2.x);
    let min_y = p1.y.min(p2.y);
    let max_x = p1.x.max(p2.x);
    let max_y = p1.y.max(p2.y);
    [
        Point2D::new(min_x, min_y),
        Point2D::new(max_x, min_y),
        Point2D::new(max_x, max_y),
        Point2D::new(min_x, max_y),
    ]
}

pub fn arc_bounds(center: Point2D, radius: f64, start_angle: f64, end_angle: f64) -> Bounds2D {
    let mut b = Bounds2D::new(
        center.x + radius * start_angle.cos(),
        center.y + radius * start_angle.sin(),
        center.x + radius * end_angle.cos(),
        center.y + radius * end_angle.sin(),
    );
    for cardinal in [0.0, PI * 0.5, PI, PI * 1.5] {
        if angle_on_ccw_arc(cardinal, start_angle, end_angle) {
            b.include_point(Point2D::new(
                center.x + radius * cardinal.cos(),
                center.y + radius * cardinal.sin(),
            ));
        }
    }
    b
}

/// Closest point on finite segment [a, b] to point p.
pub fn closest_point_on_segment(p: Point2D, a: Point2D, b: Point2D) -> (Point2D, f64) {
    let ab = b.sub(a);
    let len_sq = ab.dot(ab);
    if len_sq <= EPS * EPS {
        return (a, 0.0);
    }
    let t = (p.sub(a).dot(ab) / len_sq).clamp(0.0, 1.0);
    (Point2D::new(a.x + t * ab.x, a.y + t * ab.y), t)
}

/// Closest point on infinite line through [a, b] to point p.
pub fn project_point_onto_line(p: Point2D, a: Point2D, b: Point2D) -> Option<(Point2D, f64)> {
    let ab = b.sub(a);
    let len_sq = ab.dot(ab);
    if len_sq <= EPS * EPS {
        return None;
    }
    let t = p.sub(a).dot(ab) / len_sq;
    Some((Point2D::new(a.x + t * ab.x, a.y + t * ab.y), t))
}

#[inline]
pub fn dist_point_to_segment(p: Point2D, a: Point2D, b: Point2D) -> f64 {
    closest_point_on_segment(p, a, b).0.dist(p)
}

pub fn dist_point_to_arc(p: Point2D, center: Point2D, radius: f64, start_angle: f64, end_angle: f64) -> f64 {
    let ang = (p.y - center.y).atan2(p.x - center.x);
    if angle_on_ccw_arc(ang, start_angle, end_angle) {
        (p.dist(center) - radius).abs()
    } else {
        let p_s = Point2D::new(center.x + radius * start_angle.cos(), center.y + radius * start_angle.sin());
        let p_e = Point2D::new(center.x + radius * end_angle.cos(), center.y + radius * end_angle.sin());
        p.dist(p_s).min(p.dist(p_e))
    }
}

pub fn dist_point_to_bounds(p: Point2D, b: Bounds2D) -> f64 {
    let dx = if p.x < b.min_x {
        b.min_x - p.x
    } else if p.x > b.max_x {
        p.x - b.max_x
    } else {
        0.0
    };
    let dy = if p.y < b.min_y {
        b.min_y - p.y
    } else if p.y > b.max_y {
        p.y - b.max_y
    } else {
        0.0
    };
    dx.hypot(dy)
}

/// Intersection of two infinite lines (p1-p2) and (p3-p4). Returns (point, t, u).
pub fn line_line_intersection_infinite(
    p1: Point2D,
    p2: Point2D,
    p3: Point2D,
    p4: Point2D,
) -> Option<(Point2D, f64, f64)> {
    let r = p2.sub(p1);
    let s = p4.sub(p3);
    let denom = r.cross(s);
    if denom.abs() <= EPS {
        return None;
    }
    let qp = p3.sub(p1);
    let t = qp.cross(s) / denom;
    let u = qp.cross(r) / denom;
    Some((Point2D::new(p1.x + t * r.x, p1.y + t * r.y), t, u))
}

/// Intersection of two finite line segments.
pub fn segment_segment_intersection(a1: Point2D, a2: Point2D, b1: Point2D, b2: Point2D) -> Option<Point2D> {
    let (pt, t, u) = line_line_intersection_infinite(a1, a2, b1, b2)?;
    if (-1e-7..=1.0 + 1e-7).contains(&t) && (-1e-7..=1.0 + 1e-7).contains(&u) {
        Some(pt)
    } else {
        None
    }
}

/// Intersection of an infinite line (a1-a2) with a circle (center, radius). Returns (point, t).
pub fn line_circle_intersections(a1: Point2D, a2: Point2D, center: Point2D, radius: f64) -> Vec<(Point2D, f64)> {
    let d = a2.sub(a1);
    let f = a1.sub(center);
    let a = d.dot(d);
    if a <= EPS * EPS {
        return Vec::new();
    }
    let b = 2.0 * f.dot(d);
    let c = f.dot(f) - radius * radius;
    let disc = b * b - 4.0 * a * c;
    if disc < -1e-7 {
        return Vec::new();
    }
    let disc_sqrt = disc.max(0.0).sqrt();
    let t1 = (-b - disc_sqrt) / (2.0 * a);
    let t2 = (-b + disc_sqrt) / (2.0 * a);
    let mut out = vec![(Point2D::new(a1.x + t1 * d.x, a1.y + t1 * d.y), t1)];
    if (t2 - t1).abs() > 1e-7 {
        out.push((Point2D::new(a1.x + t2 * d.x, a1.y + t2 * d.y), t2));
    }
    out
}

/// Intersection of two circles.
pub fn circle_circle_intersections(c1: Point2D, r1: f64, c2: Point2D, r2: f64) -> Vec<Point2D> {
    let d = c1.dist(c2);
    if d <= EPS || d > r1 + r2 + 1e-7 || d < (r1 - r2).abs() - 1e-7 {
        return Vec::new();
    }
    let a = (r1 * r1 - r2 * r2 + d * d) / (2.0 * d);
    let h_sq = (r1 * r1 - a * a).max(0.0);
    let h = h_sq.sqrt();
    let dir = Point2D::new((c2.x - c1.x) / d, (c2.y - c1.y) / d);
    let mid = Point2D::new(c1.x + a * dir.x, c1.y + a * dir.y);
    let perp = Point2D::new(-dir.y * h, dir.x * h);
    let p1 = mid.add(perp.x, perp.y);
    let mut out = vec![p1];
    if h > 1e-7 {
        out.push(mid.add(-perp.x, -perp.y));
    }
    out
}

/// Compute dimension line endpoints `(d1, d2)` for Linear (H/V) or Aligned dimensions.
pub fn dimension_line_endpoints(
    p1: Point2D,
    p2: Point2D,
    dim_line_point: Point2D,
    aligned: bool,
) -> (Point2D, Point2D) {
    if aligned {
        let dir = p2.sub(p1);
        let len = dir.len();
        if len <= EPS {
            return (dim_line_point, dim_line_point);
        }
        let n = Point2D::new(-dir.y / len, dir.x / len);
        let offset = dim_line_point.sub(p1).dot(n);
        (
            p1.add(n.x * offset, n.y * offset),
            p2.add(n.x * offset, n.y * offset),
        )
    } else {
        let dx = (p2.x - p1.x).abs();
        let dy = (p2.y - p1.y).abs();
        let mid = p1.midpoint(p2);
        let off_x = (dim_line_point.x - mid.x).abs();
        let off_y = (dim_line_point.y - mid.y).abs();
        // Horizontal dim if cursor is moved vertically relative to the span (standard CAD UX).
        let horizontal = if dx < EPS {
            false
        } else if dy < EPS {
            true
        } else {
            off_y >= off_x
        };
        if horizontal {
            (
                Point2D::new(p1.x, dim_line_point.y),
                Point2D::new(p2.x, dim_line_point.y),
            )
        } else {
            (
                Point2D::new(dim_line_point.x, p1.y),
                Point2D::new(dim_line_point.x, p2.y),
            )
        }
    }
}

/// Constrain a cursor point orthogonally (horizontal or vertical) from `base`.
#[inline]
pub fn apply_ortho(base: Point2D, cursor: Point2D) -> Point2D {
    let dx = (cursor.x - base.x).abs();
    let dy = (cursor.y - base.y).abs();
    if dx >= dy {
        Point2D::new(cursor.x, base.y)
    } else {
        Point2D::new(base.x, cursor.y)
    }
}

/// Rotate point `p` around `center` by `angle_rad` (CCW).
#[inline]
pub fn rotate_point(p: Point2D, center: Point2D, angle_rad: f64) -> Point2D {
    let (s, c) = angle_rad.sin_cos();
    let dx = p.x - center.x;
    let dy = p.y - center.y;
    Point2D::new(center.x + dx * c - dy * s, center.y + dx * s + dy * c)
}

/// Mirror point `p` across infinite line through `a` and `b`.
pub fn mirror_point(p: Point2D, a: Point2D, b: Point2D) -> Point2D {
    if let Some((proj, _)) = project_point_onto_line(p, a, b) {
        Point2D::new(2.0 * proj.x - p.x, 2.0 * proj.y - p.y)
    } else {
        p
    }
}

/// Append tessellated arc line segments `(x1, y1, x2, y2)` to `out`.
pub fn tessellate_arc(
    center: Point2D,
    radius: f64,
    start_angle: f64,
    end_angle: f64,
    segments: usize,
    out: &mut Vec<f32>,
) {
    let steps = segments.max(4);
    let sweep = ccw_sweep(start_angle, end_angle);
    let step = sweep / (steps as f64);
    let mut prev_x = center.x + radius * start_angle.cos();
    let mut prev_y = center.y + radius * start_angle.sin();
    for i in 1..=steps {
        let a = start_angle + (i as f64) * step;
        let nx = center.x + radius * a.cos();
        let ny = center.y + radius * a.sin();
        out.push(prev_x as f32);
        out.push(prev_y as f32);
        out.push(nx as f32);
        out.push(ny as f32);
        prev_x = nx;
        prev_y = ny;
    }
}

/// Compute adaptive tessellation segment count based on screen-space pixel radius.
pub fn adaptive_arc_segments(radius: f64, sweep_rad: f64, world_per_px: f64) -> usize {
    let px_radius = if world_per_px > 0.0 {
        radius / world_per_px
    } else {
        64.0
    };
    let ideal = ((px_radius * sweep_rad.abs()) / 6.0).ceil() as usize;
    ideal.clamp(12, 128)
}

/// Compute a 3-point circular arc (center, radius, start_angle, end_angle) passing through p1, p2, p3.
pub fn arc_from_three_points(p1: Point2D, p2: Point2D, p3: Point2D) -> Option<(Point2D, f64, f64, f64)> {
    let d = 2.0 * (p1.x * (p2.y - p3.y) + p2.x * (p3.y - p1.y) + p3.x * (p1.y - p2.y));
    if d.abs() <= EPS {
        return None;
    }
    let p1_sq = p1.x * p1.x + p1.y * p1.y;
    let p2_sq = p2.x * p2.x + p2.y * p2.y;
    let p3_sq = p3.x * p3.x + p3.y * p3.y;
    let cx = (p1_sq * (p2.y - p3.y) + p2_sq * (p3.y - p1.y) + p3_sq * (p1.y - p2.y)) / d;
    let cy = (p1_sq * (p3.x - p2.x) + p2_sq * (p1.x - p3.x) + p3_sq * (p2.x - p1.x)) / d;
    let center = Point2D::new(cx, cy);
    let radius = center.dist(p1);
    let a1 = (p1.y - cy).atan2(p1.x - cx);
    let a2 = (p2.y - cy).atan2(p2.x - cx);
    let a3 = (p3.y - cy).atan2(p3.x - cx);
    if angle_on_ccw_arc(a2, a1, a3) {
        Some((center, radius, a1, a3))
    } else {
        Some((center, radius, a3, a1))
    }
}
