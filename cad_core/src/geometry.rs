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

/// Normalize a 2D direction vector, returning `None` if zero-length or non-finite.
#[inline]
pub fn normalize_dir(dir: Point2D) -> Option<Point2D> {
    if !dir.is_finite() {
        return None;
    }
    let l = dir.len();
    if l <= EPS || !l.is_finite() {
        return None;
    }
    Some(Point2D::new(dir.x / l, dir.y / l))
}

/// Clip an infinite line (`origin + t * dir`, `t in (-inf, +inf)`) to an axis-aligned rectangle.
/// Uses Liang-Barsky interval clipping with a symmetric large bound to preserve exact endpoints.
pub fn clip_infinite_line_to_bounds(
    origin: Point2D,
    direction: Point2D,
    bounds: Bounds2D,
) -> Option<(Point2D, Point2D)> {
    let d = normalize_dir(direction)?;
    if !origin.is_finite() || !bounds.is_finite() {
        return None;
    }
    let mut t_min = f64::NEG_INFINITY;
    let mut t_max = f64::INFINITY;

    if d.x.abs() > EPS {
        let tx1 = (bounds.min_x - origin.x) / d.x;
        let tx2 = (bounds.max_x - origin.x) / d.x;
        t_min = t_min.max(tx1.min(tx2));
        t_max = t_max.min(tx1.max(tx2));
    } else if origin.x < bounds.min_x || origin.x > bounds.max_x {
        return None;
    }

    if d.y.abs() > EPS {
        let ty1 = (bounds.min_y - origin.y) / d.y;
        let ty2 = (bounds.max_y - origin.y) / d.y;
        t_min = t_min.max(ty1.min(ty2));
        t_max = t_max.min(ty1.max(ty2));
    } else if origin.y < bounds.min_y || origin.y > bounds.max_y {
        return None;
    }

    if !t_min.is_finite() || !t_max.is_finite() || t_max < t_min {
        return None;
    }
    Some((
        Point2D::new(origin.x + d.x * t_min, origin.y + d.y * t_min),
        Point2D::new(origin.x + d.x * t_max, origin.y + d.y * t_max),
    ))
}

/// Evaluate a point on an ellipse at parameter `param` (radians).
#[inline]
pub fn ellipse_point(
    center: Point2D,
    major_axis_vec: Point2D,
    minor_ratio: f64,
    param: f64,
) -> Point2D {
    let minor_vec = Point2D::new(-major_axis_vec.y * minor_ratio, major_axis_vec.x * minor_ratio);
    let (s, c) = param.sin_cos();
    Point2D::new(
        center.x + major_axis_vec.x * c + minor_vec.x * s,
        center.y + major_axis_vec.y * c + minor_vec.y * s,
    )
}

/// Return the four cardinal quadrant points of a full ellipse (0, PI/2, PI, 3*PI/2).
pub fn ellipse_quadrants(
    center: Point2D,
    major_axis_vec: Point2D,
    minor_ratio: f64,
) -> [Point2D; 4] {
    [
        ellipse_point(center, major_axis_vec, minor_ratio, 0.0),
        ellipse_point(center, major_axis_vec, minor_ratio, PI * 0.5),
        ellipse_point(center, major_axis_vec, minor_ratio, PI),
        ellipse_point(center, major_axis_vec, minor_ratio, PI * 1.5),
    ]
}

/// Check if ellipse is effectively a full closed curve.
#[inline]
pub fn is_full_ellipse(start_angle: f64, end_angle: f64) -> bool {
    let diff = (end_angle - start_angle).abs();
    diff >= TAU - 1e-6 || diff <= 1e-6
}

/// Compute tight axis-aligned bounding box for an ellipse or elliptical arc.
pub fn ellipse_bounds(
    center: Point2D,
    major_axis_vec: Point2D,
    minor_ratio: f64,
    start_angle: f64,
    end_angle: f64,
) -> Bounds2D {
    let ux = major_axis_vec.x;
    let uy = major_axis_vec.y;
    let vx = -uy * minor_ratio;
    let vy = ux * minor_ratio;

    if is_full_ellipse(start_angle, end_angle) {
        let half_w = ux.hypot(vx);
        let half_h = uy.hypot(vy);
        return Bounds2D::new(
            center.x - half_w,
            center.y - half_h,
            center.x + half_w,
            center.y + half_h,
        );
    }

    let mut b = Bounds2D::new(
        ellipse_point(center, major_axis_vec, minor_ratio, start_angle).x,
        ellipse_point(center, major_axis_vec, minor_ratio, start_angle).y,
        ellipse_point(center, major_axis_vec, minor_ratio, end_angle).x,
        ellipse_point(center, major_axis_vec, minor_ratio, end_angle).y,
    );
    let tx = vx.atan2(ux);
    let ty = vy.atan2(uy);
    for cand in [tx, tx + PI, ty, ty + PI] {
        if angle_on_ccw_arc(cand, start_angle, end_angle) {
            b.include_point(ellipse_point(center, major_axis_vec, minor_ratio, cand));
        }
    }
    b
}

/// Tessellate an ellipse (or elliptical arc) into flat line segments `(x1, y1, x2, y2)`.
pub fn tessellate_ellipse(
    center: Point2D,
    major_axis_vec: Point2D,
    minor_ratio: f64,
    start_angle: f64,
    end_angle: f64,
    world_per_px: f64,
    out: &mut Vec<f32>,
) {
    let major_len = major_axis_vec.len();
    let full = is_full_ellipse(start_angle, end_angle);
    let sweep = if full {
        TAU
    } else {
        ccw_sweep(start_angle, end_angle)
    };
    let steps = adaptive_arc_segments(major_len, sweep, world_per_px).max(24);
    let step = sweep / (steps as f64);
    let mut prev = ellipse_point(center, major_axis_vec, minor_ratio, start_angle);
    for i in 1..=steps {
        let param = if full && i == steps {
            start_angle
        } else {
            start_angle + (i as f64) * step
        };
        let next = ellipse_point(center, major_axis_vec, minor_ratio, param);
        out.push(prev.x as f32);
        out.push(prev.y as f32);
        out.push(next.x as f32);
        out.push(next.y as f32);
        prev = next;
    }
}

/// Approximate minimum distance from a 2D point to an ellipse/elliptical arc.
pub fn dist_point_to_ellipse(
    p: Point2D,
    center: Point2D,
    major_axis_vec: Point2D,
    minor_ratio: f64,
    start_angle: f64,
    end_angle: f64,
) -> f64 {
    let full = is_full_ellipse(start_angle, end_angle);
    let sweep = if full {
        TAU
    } else {
        ccw_sweep(start_angle, end_angle)
    };
    let samples = 64usize;
    let step = sweep / (samples as f64);
    let mut best = f64::INFINITY;
    let mut prev = ellipse_point(center, major_axis_vec, minor_ratio, start_angle);
    for i in 1..=samples {
        let param = if full && i == samples {
            start_angle
        } else {
            start_angle + (i as f64) * step
        };
        let next = ellipse_point(center, major_axis_vec, minor_ratio, param);
        best = best.min(dist_point_to_segment(p, prev, next));
        prev = next;
    }
    best
}

/// Smoothly tessellate a cubic Catmull-Rom spline passing through `fit_points`.
pub fn tessellate_catmull_rom_spline(
    fit_points: &[Point2D],
    closed: bool,
    samples_per_span: usize,
) -> Vec<Point2D> {
    let n = fit_points.len();
    if n < 2 {
        return fit_points.to_vec();
    }
    if n == 2 && !closed {
        return fit_points.to_vec();
    }
    let steps = samples_per_span.max(4);
    let spans = if closed { n } else { n - 1 };
    let mut out = Vec::with_capacity(spans * steps + 1);

    let get_pt = |idx: isize| -> Point2D {
        if closed {
            let m = idx.rem_euclid(n as isize) as usize;
            fit_points[m]
        } else if idx < 0 {
            let p0 = fit_points[0];
            let p1 = fit_points[1];
            Point2D::new(2.0 * p0.x - p1.x, 2.0 * p0.y - p1.y)
        } else if idx >= n as isize {
            let pn = fit_points[n - 1];
            let pm = fit_points[n - 2];
            Point2D::new(2.0 * pn.x - pm.x, 2.0 * pn.y - pm.y)
        } else {
            fit_points[idx as usize]
        }
    };

    out.push(fit_points[0]);
    for i in 0..spans {
        let p0 = get_pt(i as isize - 1);
        let p1 = get_pt(i as isize);
        let p2 = get_pt(i as isize + 1);
        let p3 = get_pt(i as isize + 2);

        for s in 1..=steps {
            let t = (s as f64) / (steps as f64);
            let t2 = t * t;
            let t3 = t2 * t;
            let x = 0.5
                * ((2.0 * p1.x)
                    + (-p0.x + p2.x) * t
                    + (2.0 * p0.x - 5.0 * p1.x + 4.0 * p2.x - p3.x) * t2
                    + (-p0.x + 3.0 * p1.x - 3.0 * p2.x + p3.x) * t3);
            let y = 0.5
                * ((2.0 * p1.y)
                    + (-p0.y + p2.y) * t
                    + (2.0 * p0.y - 5.0 * p1.y + 4.0 * p2.y - p3.y) * t2
                    + (-p0.y + 3.0 * p1.y - 3.0 * p2.y + p3.y) * t3);
            out.push(Point2D::new(x, y));
        }
    }
    out
}

/// True if `p` lies inside or on the boundary of axis-aligned rectangle `r`.
#[inline]
pub fn point_in_rect(p: Point2D, r: Bounds2D) -> bool {
    p.x >= r.min_x && p.x <= r.max_x && p.y >= r.min_y && p.y <= r.max_y
}

/// True if `inner` is completely enclosed within (or touching the border of) `outer`.
#[inline]
pub fn bounds_contains_bounds(outer: Bounds2D, inner: Bounds2D) -> bool {
    inner.min_x >= outer.min_x
        && inner.max_x <= outer.max_x
        && inner.min_y >= outer.min_y
        && inner.max_y <= outer.max_y
}

/// Exact test for whether finite segment `[a, b]` intersects or lies inside rectangle `r`.
pub fn segment_intersects_rect(a: Point2D, b: Point2D, r: Bounds2D) -> bool {
    if !a.is_finite() || !b.is_finite() || !r.is_finite() {
        return false;
    }
    if point_in_rect(a, r) || point_in_rect(b, r) {
        return true;
    }
    // Fast AABB rejection before Liang-Barsky interval clipping.
    if a.x.max(b.x) < r.min_x
        || a.x.min(b.x) > r.max_x
        || a.y.max(b.y) < r.min_y
        || a.y.min(b.y) > r.max_y
    {
        return false;
    }
    let dx = b.x - a.x;
    let dy = b.y - a.y;
    let mut t0 = 0.0f64;
    let mut t1 = 1.0f64;

    let clip = |p: f64, q: f64, t0: &mut f64, t1: &mut f64| -> bool {
        if p.abs() <= EPS {
            q >= 0.0
        } else {
            let t = q / p;
            if p < 0.0 {
                if t > *t1 {
                    return false;
                }
                if t > *t0 {
                    *t0 = t;
                }
            } else {
                if t < *t0 {
                    return false;
                }
                if t < *t1 {
                    *t1 = t;
                }
            }
            true
        }
    };

    clip(-dx, a.x - r.min_x, &mut t0, &mut t1)
        && clip(dx, r.max_x - a.x, &mut t0, &mut t1)
        && clip(-dy, a.y - r.min_y, &mut t0, &mut t1)
        && clip(dy, r.max_y - a.y, &mut t0, &mut t1)
        && t0 <= t1
}

/// Exact test for whether a polyline (open or closed) intersects or lies inside rectangle `r`.
pub fn polyline_intersects_rect(points: &[Point2D], closed: bool, r: Bounds2D) -> bool {
    if points.is_empty() {
        return false;
    }
    if points.len() == 1 {
        return point_in_rect(points[0], r);
    }
    for w in points.windows(2) {
        if segment_intersects_rect(w[0], w[1], r) {
            return true;
        }
    }
    if closed && points.len() >= 2 && segment_intersects_rect(*points.last().unwrap(), points[0], r)
    {
        return true;
    }
    false
}

/// Exact test for whether a circle perimeter (NOT filled disk) intersects or lies inside rectangle `r`.
pub fn circle_intersects_rect(center: Point2D, radius: f64, r: Bounds2D) -> bool {
    if !center.is_finite() || !radius.is_finite() || radius < 0.0 || !r.is_finite() {
        return false;
    }
    let closest_x = center.x.clamp(r.min_x, r.max_x);
    let closest_y = center.y.clamp(r.min_y, r.max_y);
    let min_dist = (center.x - closest_x).hypot(center.y - closest_y);
    if min_dist > radius + EPS {
        return false;
    }
    // Check farthest rectangle corner: if all 4 corners are strictly inside the circle,
    // the circle perimeter completely encloses `r` without touching it.
    let corners = [
        Point2D::new(r.min_x, r.min_y),
        Point2D::new(r.max_x, r.min_y),
        Point2D::new(r.max_x, r.max_y),
        Point2D::new(r.min_x, r.max_y),
    ];
    let max_dist = corners
        .iter()
        .map(|c| c.dist(center))
        .fold(0.0f64, f64::max);
    max_dist >= radius - EPS
}

/// Exact test for whether a circular arc intersects or lies inside rectangle `r`.
pub fn arc_intersects_rect(
    center: Point2D,
    radius: f64,
    start_angle: f64,
    end_angle: f64,
    r: Bounds2D,
) -> bool {
    if !center.is_finite() || !radius.is_finite() || radius < 0.0 || !r.is_finite() {
        return false;
    }
    let p_start = Point2D::new(
        center.x + radius * start_angle.cos(),
        center.y + radius * start_angle.sin(),
    );
    let p_end = Point2D::new(
        center.x + radius * end_angle.cos(),
        center.y + radius * end_angle.sin(),
    );
    if point_in_rect(p_start, r) || point_in_rect(p_end, r) {
        return true;
    }
    let edges = [
        (Point2D::new(r.min_x, r.min_y), Point2D::new(r.max_x, r.min_y)),
        (Point2D::new(r.max_x, r.min_y), Point2D::new(r.max_x, r.max_y)),
        (Point2D::new(r.max_x, r.max_y), Point2D::new(r.min_x, r.max_y)),
        (Point2D::new(r.min_x, r.max_y), Point2D::new(r.min_x, r.min_y)),
    ];
    for (a, b) in edges {
        for (ip, t) in line_circle_intersections(a, b, center, radius) {
            if (-1e-7..=1.0 + 1e-7).contains(&t) {
                let ang = (ip.y - center.y).atan2(ip.x - center.x);
                if angle_on_ccw_arc(ang, start_angle, end_angle) {
                    return true;
                }
            }
        }
    }
    false
}

/// Format an angle in degrees cleanly (`90°`, `45.5°`, etc.), stripping trailing `.0`.
pub fn format_angle_deg(deg: f64) -> String {
    if !deg.is_finite() {
        return "0°".to_string();
    }
    let rounded = (deg * 10.0).round() / 10.0;
    let clean = if rounded.abs() < 1e-6 { 0.0 } else { rounded };
    if (clean - clean.round()).abs() < 1e-6 {
        format!("{:.0}°", clean.round())
    } else {
        format!("{:.1}°", clean)
    }
}

/// Computed visual geometry for an Angular Dimension.
#[derive(Debug, Clone)]
pub struct AngularDimComputed {
    pub vertex: Point2D,
    pub arm1: Point2D,
    pub arm2: Point2D,
    pub arc_point: Point2D,
    pub radius: f64,
    /// CCW start angle in radians `[0, TAU)`.
    pub start_angle: f64,
    /// Positive CCW angular sweep in radians `(0, TAU)`.
    pub sweep_angle: f64,
    pub angle_deg: f64,
    pub ext1: (Point2D, Point2D),
    pub ext2: (Point2D, Point2D),
    pub label_pos: Point2D,
    pub label_rot_rad: f64,
    pub label: String,
    pub arrow_segments: Vec<(Point2D, Point2D)>,
}

/// Compute swept arc, radial extension lines, tangent arrowheads, and readable text label
/// for an Angular dimension.
/// - `two_line == true`: 4-quadrant sector mode between two infinite lines (always `<= 180°`).
/// - `two_line == false`: 3-point / single-arc mode (supports both `< 180°` and reflex `> 180°`).
#[allow(clippy::too_many_arguments)]
pub fn compute_angular_dim(
    vertex: Point2D,
    arm1: Point2D,
    arm2: Point2D,
    arc_point: Point2D,
    two_line: bool,
    ext_offset: f64,
    arrow_size: f64,
    text_height: f64,
    text_override: Option<&str>,
) -> Option<AngularDimComputed> {
    if !vertex.is_finite() || !arm1.is_finite() || !arm2.is_finite() || !arc_point.is_finite() {
        return None;
    }
    let v1 = arm1.sub(vertex);
    let v2 = arm2.sub(vertex);
    let vp = arc_point.sub(vertex);
    let r = vp.len();
    if v1.len() <= EPS || v2.len() <= EPS || r <= EPS || !r.is_finite() {
        return None;
    }

    let a1 = normalize_angle(v1.y.atan2(v1.x));
    let a2 = normalize_angle(v2.y.atan2(v2.x));
    let ap = normalize_angle(vp.y.atan2(vp.x));

    let (start_angle, sweep_angle, ray1_ref, ray2_ref) = if two_line {
        // 4 rays from the 2 infinite lines sorted around the circle.
        let mut rays = [
            (a1, arm1),
            (normalize_angle(a1 + PI), vertex),
            (a2, arm2),
            (normalize_angle(a2 + PI), vertex),
        ];
        rays.sort_by(|x, y| x.0.partial_cmp(&y.0).unwrap_or(std::cmp::Ordering::Equal));
        // Deduplicate collinear rays.
        let mut unique: Vec<(f64, Point2D)> = Vec::with_capacity(4);
        for (ang, pt) in rays {
            if let Some(last) = unique.last_mut() {
                if (ang - last.0).abs() < 1e-6 {
                    if pt != vertex {
                        last.1 = pt;
                    }
                    continue;
                }
            }
            unique.push((ang, pt));
        }
        if unique.len() >= 2 && (TAU - unique.last().unwrap().0 + unique[0].0).abs() < 1e-6 {
            let last = unique.pop().unwrap();
            if last.1 != vertex {
                unique[0].1 = last.1;
            }
        }
        if unique.len() < 3 {
            // Parallel / coincident lines have no well-defined quadrant.
            return None;
        }
        let n = unique.len();
        let mut picked = 0usize;
        for i in 0..n {
            let s = unique[i].0;
            let e = unique[(i + 1) % n].0;
            let sw = ccw_sweep(s, e);
            let rel = normalize_angle(ap - s);
            if rel <= sw + 1e-9 {
                picked = i;
                break;
            }
        }
        let (s, r1_pt) = unique[picked];
        let (e, r2_pt) = unique[(picked + 1) % n];
        let sw = ccw_sweep(s, e);
        if sw <= 1e-6 || sw >= PI - 1e-6 && n == 4 {
            // Guard against degenerate zero sweep
            if sw <= 1e-6 {
                return None;
            }
        }
        (s, sw, r1_pt, r2_pt)
    } else {
        let s1 = ccw_sweep(a1, a2);
        let s2 = ccw_sweep(a2, a1);
        if s1 <= 1e-6 || s2 <= 1e-6 {
            return None;
        }
        let rel1 = normalize_angle(ap - a1);
        if rel1 <= s1 + 1e-9 {
            (a1, s1, arm1, arm2)
        } else {
            (a2, s2, arm2, arm1)
        }
    };

    let end_angle = start_angle + sweep_angle;
    let angle_deg = sweep_angle.to_degrees();
    let eff_h = if text_height.is_finite() && text_height > 0.0 {
        text_height
    } else {
        (r * 0.14).clamp(0.05, 500.0)
    };
    let eff_ext_off = if ext_offset.is_finite() && ext_offset >= 0.0 {
        ext_offset
    } else {
        eff_h * 0.25
    };
    let eff_arrow = if arrow_size.is_finite() && arrow_size > 0.0 {
        arrow_size
    } else {
        eff_h * 0.7
    };
    let overshoot = eff_arrow.max(eff_h * 0.35) * 0.6;

    let make_ext = |ray_angle: f64, ref_pt: Point2D| -> (Point2D, Point2D) {
        let dir = Point2D::new(ray_angle.cos(), ray_angle.sin());
        let proj = ref_pt.sub(vertex).dot(dir);
        if proj > EPS && proj < r {
            let start_d = (proj + eff_ext_off).min(r);
            (
                vertex.add(dir.x * start_d, dir.y * start_d),
                vertex.add(dir.x * (r + overshoot), dir.y * (r + overshoot)),
            )
        } else if proj >= r {
            let start_d = (proj - eff_ext_off).max(r);
            (
                vertex.add(dir.x * start_d, dir.y * start_d),
                vertex.add(dir.x * (r - overshoot).max(0.0), dir.y * (r - overshoot).max(0.0)),
            )
        } else {
            let start_d = eff_ext_off.min(r * 0.5);
            (
                vertex.add(dir.x * start_d, dir.y * start_d),
                vertex.add(dir.x * (r + overshoot), dir.y * (r + overshoot)),
            )
        }
    };

    let ext1 = make_ext(start_angle, ray1_ref);
    let ext2 = make_ext(end_angle, ray2_ref);

    // Tangent arrowheads at both ends of the arc.
    let arc_len = r * sweep_angle;
    let arrow_len = eff_arrow.min((arc_len * 0.35).max(0.0));
    let mut arrow_segments = Vec::with_capacity(4);
    if arrow_len > EPS {
        let wing = arrow_len * 0.32;
        let ps = Point2D::new(
            vertex.x + r * start_angle.cos(),
            vertex.y + r * start_angle.sin(),
        );
        // Unit tangent pointing along +CCW (into the arc from start).
        let ts = Point2D::new(-start_angle.sin(), start_angle.cos());
        let ns = Point2D::new(start_angle.cos(), start_angle.sin());
        let base_s = ps.add(ts.x * arrow_len, ts.y * arrow_len);
        arrow_segments.push((ps, base_s.add(ns.x * wing, ns.y * wing)));
        arrow_segments.push((ps, base_s.add(-ns.x * wing, -ns.y * wing)));

        let pe = Point2D::new(
            vertex.x + r * end_angle.cos(),
            vertex.y + r * end_angle.sin(),
        );
        // Unit tangent pointing along -CCW (into the arc from end).
        let te = Point2D::new(end_angle.sin(), -end_angle.cos());
        let ne = Point2D::new(end_angle.cos(), end_angle.sin());
        let base_e = pe.add(te.x * arrow_len, te.y * arrow_len);
        arrow_segments.push((pe, base_e.add(ne.x * wing, ne.y * wing)));
        arrow_segments.push((pe, base_e.add(-ne.x * wing, -ne.y * wing)));
    }

    let mid_a = start_angle + 0.5 * sweep_angle;
    let label_r = r + eff_h * 0.55;
    let label_pos = Point2D::new(
        vertex.x + label_r * mid_a.cos(),
        vertex.y + label_r * mid_a.sin(),
    );
    let mut rot = normalize_angle(mid_a + std::f64::consts::FRAC_PI_2);
    if rot > PI {
        rot -= TAU;
    }
    if rot > std::f64::consts::FRAC_PI_2 {
        rot -= PI;
    } else if rot <= -std::f64::consts::FRAC_PI_2 {
        rot += PI;
    }

    let formatted = format_angle_deg(angle_deg);
    let label = match text_override {
        Some(ov) if !ov.trim().is_empty() => {
            let replaced = ov.replace("<>", &formatted);
            crate::mtext::parse_mtext(&replaced, eff_h).text
        }
        _ => formatted,
    };

    Some(AngularDimComputed {
        vertex,
        arm1,
        arm2,
        arc_point,
        radius: r,
        start_angle,
        sweep_angle,
        angle_deg,
        ext1,
        ext2,
        label_pos,
        label_rot_rad: rot,
        label,
        arrow_segments,
    })
}


