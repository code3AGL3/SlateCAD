use std::collections::{BTreeMap, HashMap, HashSet};

use crate::block::{self, BlockDefinition};
use crate::entity::{Entity2D, EntityGeometry, EntityId};
use crate::geometry;
use crate::layer::Layer;
use crate::spatial::SpatialIndex;
use crate::types::{snap_flags, Bounds2D, Point2D, SnapKind, SnapResult};

/// Collect line segments belonging to an entity for intersection/perpendicular snap queries.
fn entity_segments(entity: &Entity2D) -> Vec<(Point2D, Point2D)> {
    match &entity.geometry {
        EntityGeometry::Line { start, end } => vec![(*start, *end)],
        EntityGeometry::Polyline { points, closed } => {
            let mut segs = Vec::new();
            for w in points.windows(2) {
                segs.push((w[0], w[1]));
            }
            if *closed && points.len() >= 2 {
                segs.push((*points.last().unwrap(), points[0]));
            }
            segs
        }
        EntityGeometry::Rectangle { p1, p2 } => {
            let c = geometry::rect_corners(*p1, *p2);
            vec![(c[0], c[1]), (c[1], c[2]), (c[2], c[3]), (c[3], c[0])]
        }
        _ => Vec::new(),
    }
}

/// Normalize a direction angle into `[0, π)` radians.
#[inline]
fn norm_tangent_rad(angle: f64) -> f64 {
    let pi = std::f64::consts::PI;
    let mut r = angle % pi;
    if r < 0.0 {
        r += pi;
    }
    if (pi - r).abs() < 1e-9 || r.abs() < 1e-9 {
        0.0
    } else {
        r
    }
}

#[inline]
fn seg_angle_opt(a: Point2D, b: Point2D) -> Option<f64> {
    let dx = b.x - a.x;
    let dy = b.y - a.y;
    if dx.hypot(dy) <= geometry::EPS {
        None
    } else {
        Some(norm_tangent_rad(dy.atan2(dx)))
    }
}

fn push_unique_tangent(out: &mut Vec<f64>, ang: f64) {
    let pi = std::f64::consts::PI;
    let n = norm_tangent_rad(ang);
    let exists = out.iter().any(|&x| {
        let d = (x - n).abs();
        d < 1e-4 || (pi - d).abs() < 1e-4
    });
    if !exists {
        out.push(n);
    }
}

fn polyline_vertex_tangents(points: &[Point2D], idx: usize, closed: bool) -> Vec<f64> {
    let n = points.len();
    let mut out = Vec::with_capacity(2);
    if n < 2 {
        return out;
    }
    if idx > 0 {
        if let Some(a) = seg_angle_opt(points[idx - 1], points[idx]) {
            push_unique_tangent(&mut out, a);
        }
    } else if closed {
        if let Some(a) = seg_angle_opt(points[n - 1], points[0]) {
            push_unique_tangent(&mut out, a);
        }
    }
    if idx + 1 < n {
        if let Some(a) = seg_angle_opt(points[idx], points[idx + 1]) {
            push_unique_tangent(&mut out, a);
        }
    } else if closed {
        if let Some(a) = seg_angle_opt(points[n - 1], points[0]) {
            push_unique_tangent(&mut out, a);
        }
    }
    out
}

/// Real-time Object Snap query backed by the R*-tree spatial index.
#[allow(clippy::too_many_arguments)]
pub fn find_snap(
    cursor: Point2D,
    tolerance_world: f64,
    snap_mask: u32,
    base_point: Option<Point2D>,
    entities: &HashMap<EntityId, Entity2D>,
    layers: &HashMap<u32, Layer>,
    spatial: &SpatialIndex,
    blocks: &BTreeMap<String, BlockDefinition>,
) -> Option<SnapResult> {
    if snap_mask == 0 || tolerance_world <= 0.0 {
        return None;
    }

    let query_box = Bounds2D::new(
        cursor.x - tolerance_world,
        cursor.y - tolerance_world,
        cursor.x + tolerance_world,
        cursor.y + tolerance_world,
    );

    let mut seen = HashSet::new();
    let mut candidates: Vec<&Entity2D> = spatial
        .query_bounds(query_box)
        .into_iter()
        .filter(|id| seen.insert(*id))
        .filter_map(|id| entities.get(&id))
        .filter(|e| layers.get(&e.layer_id).is_some_and(|l| l.visible))
        .collect();

    // XLines are infinite and intentionally excluded from the R-tree, so check nearby visible ones directly.
    for e in entities.values() {
        if let EntityGeometry::XLine { origin, direction } = e.geometry {
            if !seen.insert(e.id) {
                continue;
            }
            if !layers.get(&e.layer_id).is_some_and(|l| l.visible) {
                continue;
            }
            let b = origin.add(direction.x, direction.y);
            if let Some((proj, _)) = geometry::project_point_onto_line(cursor, origin, b) {
                if cursor.dist(proj) <= tolerance_world {
                    candidates.push(e);
                }
            }
        }
    }

    let mut best: Option<(f64, u8, SnapResult)> = None;
    let mut consider_t = |pt: Point2D, kind: SnapKind, entity_id: EntityId, priority: u8, tangents: Vec<f64>| {
        if !pt.is_finite() {
            return;
        }
        let d = cursor.dist(pt);
        if d <= tolerance_world {
            let replace = match &best {
                None => true,
                Some((bd, bp, _)) => {
                    // Nearest (priority 6) is always strictly a fallback when no exact snap is within tolerance.
                    let is_nearest = priority == 6;
                    let best_is_nearest = *bp == 6;
                    if best_is_nearest && !is_nearest {
                        true
                    } else if is_nearest && !best_is_nearest {
                        false
                    } else {
                        d + 1e-6 < *bd || ((d - *bd).abs() <= 1e-6 && priority < *bp)
                    }
                }
            };
            if replace {
                let mut clean_t = Vec::with_capacity(tangents.len());
                for t in tangents {
                    if t.is_finite() {
                        push_unique_tangent(&mut clean_t, t);
                    }
                }
                best = Some((
                    d,
                    priority,
                    SnapResult {
                        point: pt,
                        kind,
                        entity_id,
                        tangent_angles_rad: clean_t,
                    },
                ));
            } else if let Some((bd, bp, ref mut cur)) = best {
                // If another snap sits at virtually the exact same point (e.g. shared endpoint vertex),
                // merge its tangent angle(s) so OTRACK knows every attached edge direction!
                if d + 1e-5 >= bd && (d - bd).abs() <= 1e-5 && priority == bp && cur.point.dist(pt) <= 1e-4 {
                    for t in tangents {
                        if t.is_finite() {
                            push_unique_tangent(&mut cur.tangent_angles_rad, t);
                        }
                    }
                }
            }
        }
    };

    for e in &candidates {
        match &e.geometry {
            EntityGeometry::Line { start, end } => {
                let tvec = seg_angle_opt(*start, *end).into_iter().collect::<Vec<_>>();
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    consider_t(*start, SnapKind::Endpoint, e.id, 1, tvec.clone());
                    consider_t(*end, SnapKind::Endpoint, e.id, 1, tvec.clone());
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    consider_t(start.midpoint(*end), SnapKind::Midpoint, e.id, 2, tvec.clone());
                }
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        if let Some((proj, t)) =
                            geometry::project_point_onto_line(ref_pt, *start, *end)
                        {
                            if (0.0..=1.0).contains(&t) {
                                consider_t(proj, SnapKind::Perpendicular, e.id, 4, tvec.clone());
                            }
                        }
                    }
                }
                if snap_mask & snap_flags::NEAREST != 0 {
                    let (cp, _) = geometry::closest_point_on_segment(cursor, *start, *end);
                    consider_t(cp, SnapKind::Nearest, e.id, 6, tvec);
                }
            }
            EntityGeometry::Polyline { points, closed } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    for (idx, p) in points.iter().enumerate() {
                        consider_t(
                            *p,
                            SnapKind::Endpoint,
                            e.id,
                            1,
                            polyline_vertex_tangents(points, idx, *closed),
                        );
                    }
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    for w in points.windows(2) {
                        let tvec = seg_angle_opt(w[0], w[1]).into_iter().collect::<Vec<_>>();
                        consider_t(w[0].midpoint(w[1]), SnapKind::Midpoint, e.id, 2, tvec);
                    }
                    if *closed && points.len() >= 2 {
                        let a = *points.last().unwrap();
                        let b = points[0];
                        let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                        consider_t(a.midpoint(b), SnapKind::Midpoint, e.id, 2, tvec);
                    }
                }
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        for (a, b) in entity_segments(e) {
                            if let Some((proj, t)) = geometry::project_point_onto_line(ref_pt, a, b)
                            {
                                if (0.0..=1.0).contains(&t) {
                                    let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                                    consider_t(proj, SnapKind::Perpendicular, e.id, 4, tvec);
                                }
                            }
                        }
                    }
                }
                if snap_mask & snap_flags::NEAREST != 0 {
                    for (a, b) in entity_segments(e) {
                        let (cp, _) = geometry::closest_point_on_segment(cursor, a, b);
                        let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                        consider_t(cp, SnapKind::Nearest, e.id, 6, tvec);
                    }
                }
            }
            EntityGeometry::Rectangle { p1, p2 } => {
                let c = geometry::rect_corners(*p1, *p2);
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    for pt in c {
                        consider_t(
                            pt,
                            SnapKind::Endpoint,
                            e.id,
                            1,
                            vec![0.0, std::f64::consts::FRAC_PI_2],
                        );
                    }
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    for i in 0..4 {
                        let a = c[i];
                        let b = c[(i + 1) % 4];
                        let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                        consider_t(a.midpoint(b), SnapKind::Midpoint, e.id, 2, tvec);
                    }
                }
                if snap_mask & snap_flags::CENTER != 0 {
                    consider_t(c[0].midpoint(c[2]), SnapKind::Center, e.id, 3, Vec::new());
                }
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        for i in 0..4 {
                            let a = c[i];
                            let b = c[(i + 1) % 4];
                            if let Some((proj, t)) = geometry::project_point_onto_line(ref_pt, a, b)
                            {
                                if (0.0..=1.0).contains(&t) {
                                    let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                                    consider_t(proj, SnapKind::Perpendicular, e.id, 4, tvec);
                                }
                            }
                        }
                    }
                }
                if snap_mask & snap_flags::NEAREST != 0 {
                    for i in 0..4 {
                        let a = c[i];
                        let b = c[(i + 1) % 4];
                        let (cp, _) = geometry::closest_point_on_segment(cursor, a, b);
                        let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                        consider_t(cp, SnapKind::Nearest, e.id, 6, tvec);
                    }
                }
            }
            EntityGeometry::Circle { center, radius } => {
                if snap_mask & snap_flags::CENTER != 0 {
                    consider_t(*center, SnapKind::Center, e.id, 2, Vec::new());
                }
                if snap_mask & snap_flags::QUADRANT != 0 {
                    for q in [
                        center.add(*radius, 0.0),
                        center.add(0.0, *radius),
                        center.add(-*radius, 0.0),
                        center.add(0.0, -*radius),
                    ] {
                        consider_t(q, SnapKind::Quadrant, e.id, 3, Vec::new());
                    }
                }
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        let d = ref_pt.dist(*center);
                        if d > geometry::EPS {
                            let pt = Point2D::new(
                                center.x + (ref_pt.x - center.x) * (radius / d),
                                center.y + (ref_pt.y - center.y) * (radius / d),
                            );
                            consider_t(pt, SnapKind::Perpendicular, e.id, 4, Vec::new());
                        }
                    }
                }
            }
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                if snap_mask & snap_flags::CENTER != 0 {
                    consider_t(*center, SnapKind::Center, e.id, 2, Vec::new());
                }
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    let ps = Point2D::new(
                        center.x + radius * start_angle.cos(),
                        center.y + radius * start_angle.sin(),
                    );
                    let pe = Point2D::new(
                        center.x + radius * end_angle.cos(),
                        center.y + radius * end_angle.sin(),
                    );
                    let ts = norm_tangent_rad(start_angle + std::f64::consts::FRAC_PI_2);
                    let te = norm_tangent_rad(end_angle + std::f64::consts::FRAC_PI_2);
                    consider_t(ps, SnapKind::Endpoint, e.id, 1, vec![ts]);
                    consider_t(pe, SnapKind::Endpoint, e.id, 1, vec![te]);
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    let mid_a = start_angle + 0.5 * geometry::ccw_sweep(*start_angle, *end_angle);
                    let pm = Point2D::new(
                        center.x + radius * mid_a.cos(),
                        center.y + radius * mid_a.sin(),
                    );
                    let tm = norm_tangent_rad(mid_a + std::f64::consts::FRAC_PI_2);
                    consider_t(pm, SnapKind::Midpoint, e.id, 2, vec![tm]);
                }
            }
            EntityGeometry::Text { position, .. } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    consider_t(*position, SnapKind::Endpoint, e.id, 3, Vec::new());
                }
            }
            EntityGeometry::Dimension { p1, p2, angular, .. } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    if let Some(a) = angular {
                        consider_t(a.vertex, SnapKind::Endpoint, e.id, 3, Vec::new());
                        consider_t(a.arm1, SnapKind::Endpoint, e.id, 3, Vec::new());
                        consider_t(a.arm2, SnapKind::Endpoint, e.id, 3, Vec::new());
                    } else {
                        consider_t(*p1, SnapKind::Endpoint, e.id, 3, Vec::new());
                        consider_t(*p2, SnapKind::Endpoint, e.id, 3, Vec::new());
                    }
                }
            }
            EntityGeometry::XLine { origin, direction } => {
                let b = origin.add(direction.x, direction.y);
                let tvec = seg_angle_opt(*origin, b).into_iter().collect::<Vec<_>>();
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        if let Some((proj, _)) = geometry::project_point_onto_line(ref_pt, *origin, b) {
                            consider_t(proj, SnapKind::Perpendicular, e.id, 4, tvec.clone());
                        }
                    }
                }
                if snap_mask & snap_flags::NEAREST != 0 {
                    if let Some((proj, _)) = geometry::project_point_onto_line(cursor, *origin, b) {
                        consider_t(proj, SnapKind::Nearest, e.id, 6, tvec);
                    }
                }
            }
            EntityGeometry::Point { position } => {
                if snap_mask & snap_flags::NODE != 0 {
                    consider_t(*position, SnapKind::Node, e.id, 1, Vec::new());
                }
            }
            EntityGeometry::Ellipse {
                center,
                major_axis_vec,
                minor_ratio,
                ..
            } => {
                if snap_mask & snap_flags::CENTER != 0 {
                    consider_t(*center, SnapKind::Center, e.id, 2, Vec::new());
                }
                if snap_mask & snap_flags::QUADRANT != 0 {
                    for q in geometry::ellipse_quadrants(*center, *major_axis_vec, *minor_ratio) {
                        consider_t(q, SnapKind::Quadrant, e.id, 3, Vec::new());
                    }
                }
            }
            EntityGeometry::Spline { fit_points, .. } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    for fp in fit_points {
                        consider_t(*fp, SnapKind::Endpoint, e.id, 1, Vec::new());
                    }
                }
            }
            EntityGeometry::Hatch { .. } => {}
            EntityGeometry::RasterImage {
                insertion,
                u_vec,
                v_vec,
                ..
            } => {
                let c = crate::entity::raster_image_corners(*insertion, *u_vec, *v_vec);
                for i in 0..4 {
                    let a = c[i];
                    let b = c[(i + 1) % 4];
                    let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                    if snap_mask & snap_flags::ENDPOINT != 0 {
                        consider_t(a, SnapKind::Endpoint, e.id, 1, tvec.clone());
                    }
                    if snap_mask & snap_flags::MIDPOINT != 0 {
                        consider_t(a.midpoint(b), SnapKind::Midpoint, e.id, 2, tvec.clone());
                    }
                    if snap_mask & snap_flags::NEAREST != 0 {
                        let (cp, _) = geometry::closest_point_on_segment(cursor, a, b);
                        consider_t(cp, SnapKind::Nearest, e.id, 9, tvec);
                    }
                }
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
                for w in points.windows(2) {
                    let tvec = seg_angle_opt(w[0], w[1]).into_iter().collect::<Vec<_>>();
                    if snap_mask & snap_flags::ENDPOINT != 0 {
                        consider_t(w[0], SnapKind::Endpoint, e.id, 1, tvec.clone());
                        consider_t(w[1], SnapKind::Endpoint, e.id, 1, tvec.clone());
                    }
                    if snap_mask & snap_flags::MIDPOINT != 0 {
                        consider_t(w[0].midpoint(w[1]), SnapKind::Midpoint, e.id, 2, tvec.clone());
                    }
                    if snap_mask & snap_flags::NEAREST != 0 {
                        let (cp, _) = geometry::closest_point_on_segment(cursor, w[0], w[1]);
                        consider_t(cp, SnapKind::Nearest, e.id, 9, tvec);
                    }
                }
                if let Some((dogleg_end, _, _, _)) = crate::entity::leader_resolved_layout(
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
                    if last.dist(dogleg_end) > geometry::EPS {
                        let tvec = seg_angle_opt(last, dogleg_end).into_iter().collect::<Vec<_>>();
                        if snap_mask & snap_flags::ENDPOINT != 0 {
                            consider_t(dogleg_end, SnapKind::Endpoint, e.id, 1, tvec.clone());
                        }
                        if snap_mask & snap_flags::MIDPOINT != 0 {
                            consider_t(last.midpoint(dogleg_end), SnapKind::Midpoint, e.id, 2, tvec.clone());
                        }
                        if snap_mask & snap_flags::NEAREST != 0 {
                            let (cp, _) = geometry::closest_point_on_segment(cursor, last, dogleg_end);
                            consider_t(cp, SnapKind::Nearest, e.id, 9, tvec);
                        }
                    }
                }
            }
            EntityGeometry::BlockReference { insert, .. } => {
                if snap_mask & snap_flags::INSERTION != 0 {
                    consider_t(*insert, SnapKind::Insertion, e.id, 1, Vec::new());
                }
                let children = block::expand_block_reference(e, blocks);
                for ch in &children {
                    match &ch.geometry {
                        EntityGeometry::Line { start, end } => {
                            let tvec = seg_angle_opt(*start, *end).into_iter().collect::<Vec<_>>();
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                consider_t(*start, SnapKind::Endpoint, e.id, 1, tvec.clone());
                                consider_t(*end, SnapKind::Endpoint, e.id, 1, tvec.clone());
                            }
                            if snap_mask & snap_flags::MIDPOINT != 0 {
                                consider_t(start.midpoint(*end), SnapKind::Midpoint, e.id, 2, tvec);
                            }
                        }
                        EntityGeometry::Polyline { points, closed } => {
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                for (idx, p) in points.iter().enumerate() {
                                    consider_t(
                                        *p,
                                        SnapKind::Endpoint,
                                        e.id,
                                        1,
                                        polyline_vertex_tangents(points, idx, *closed),
                                    );
                                }
                            }
                            if snap_mask & snap_flags::MIDPOINT != 0 {
                                for w in points.windows(2) {
                                    let tvec = seg_angle_opt(w[0], w[1]).into_iter().collect::<Vec<_>>();
                                    consider_t(w[0].midpoint(w[1]), SnapKind::Midpoint, e.id, 2, tvec);
                                }
                                if *closed && points.len() >= 2 {
                                    let a = *points.last().unwrap();
                                    let b = points[0];
                                    let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                                    consider_t(a.midpoint(b), SnapKind::Midpoint, e.id, 2, tvec);
                                }
                            }
                        }
                        EntityGeometry::Rectangle { p1, p2 } => {
                            let c = geometry::rect_corners(*p1, *p2);
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                for pt in c {
                                    consider_t(
                                        pt,
                                        SnapKind::Endpoint,
                                        e.id,
                                        1,
                                        vec![0.0, std::f64::consts::FRAC_PI_2],
                                    );
                                }
                            }
                            if snap_mask & snap_flags::MIDPOINT != 0 {
                                for i in 0..4 {
                                    let a = c[i];
                                    let b = c[(i + 1) % 4];
                                    let tvec = seg_angle_opt(a, b).into_iter().collect::<Vec<_>>();
                                    consider_t(a.midpoint(b), SnapKind::Midpoint, e.id, 2, tvec);
                                }
                            }
                            if snap_mask & snap_flags::CENTER != 0 {
                                consider_t(c[0].midpoint(c[2]), SnapKind::Center, e.id, 3, Vec::new());
                            }
                        }
                        EntityGeometry::Circle { center, radius } => {
                            if snap_mask & snap_flags::CENTER != 0 {
                                consider_t(*center, SnapKind::Center, e.id, 2, Vec::new());
                            }
                            if snap_mask & snap_flags::QUADRANT != 0 {
                                for q in [
                                    center.add(*radius, 0.0),
                                    center.add(0.0, *radius),
                                    center.add(-*radius, 0.0),
                                    center.add(0.0, -*radius),
                                ] {
                                    consider_t(q, SnapKind::Quadrant, e.id, 3, Vec::new());
                                }
                            }
                        }
                        EntityGeometry::Arc {
                            center,
                            radius,
                            start_angle,
                            end_angle,
                        } => {
                            if snap_mask & snap_flags::CENTER != 0 {
                                consider_t(*center, SnapKind::Center, e.id, 2, Vec::new());
                            }
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                let ts = norm_tangent_rad(start_angle + std::f64::consts::FRAC_PI_2);
                                let te = norm_tangent_rad(end_angle + std::f64::consts::FRAC_PI_2);
                                consider_t(
                                    Point2D::new(
                                        center.x + radius * start_angle.cos(),
                                        center.y + radius * start_angle.sin(),
                                    ),
                                    SnapKind::Endpoint,
                                    e.id,
                                    1,
                                    vec![ts],
                                );
                                consider_t(
                                    Point2D::new(
                                        center.x + radius * end_angle.cos(),
                                        center.y + radius * end_angle.sin(),
                                    ),
                                    SnapKind::Endpoint,
                                    e.id,
                                    1,
                                    vec![te],
                                );
                            }
                        }
                        EntityGeometry::Point { position } => {
                            if snap_mask & snap_flags::NODE != 0 {
                                consider_t(*position, SnapKind::Node, e.id, 1, Vec::new());
                            }
                        }
                        _ => {}
                    }
                }
            }
        }
    }

    // Pairwise intersections among nearby entities.
    if snap_mask & snap_flags::INTERSECTION != 0 && candidates.len() >= 2 {
        let cap = candidates.len().min(32);
        for i in 0..cap {
            for j in (i + 1)..cap {
                let a = candidates[i];
                let b = candidates[j];
                // Segment-Segment
                let segs_a = entity_segments(a);
                let segs_b = entity_segments(b);
                for (a1, a2) in &segs_a {
                    for (b1, b2) in &segs_b {
                        if let Some(ip) = geometry::segment_segment_intersection(*a1, *a2, *b1, *b2)
                        {
                            let mut tvec = Vec::with_capacity(2);
                            if let Some(ang) = seg_angle_opt(*a1, *a2) { tvec.push(ang); }
                            if let Some(ang) = seg_angle_opt(*b1, *b2) { tvec.push(ang); }
                            consider_t(ip, SnapKind::Intersection, a.id, 1, tvec);
                        }
                    }
                }
                // XLine intersections with XLines, segments, circles, and arcs
                match (&a.geometry, &b.geometry) {
                    (
                        EntityGeometry::XLine {
                            origin: o1,
                            direction: d1,
                        },
                        EntityGeometry::XLine {
                            origin: o2,
                            direction: d2,
                        },
                    ) => {
                        if let Some((ip, _, _)) = geometry::line_line_intersection_infinite(
                            *o1,
                            o1.add(d1.x, d1.y),
                            *o2,
                            o2.add(d2.x, d2.y),
                        ) {
                            let mut tvec = Vec::with_capacity(2);
                            if let Some(ang) = seg_angle_opt(*o1, o1.add(d1.x, d1.y)) { tvec.push(ang); }
                            if let Some(ang) = seg_angle_opt(*o2, o2.add(d2.x, d2.y)) { tvec.push(ang); }
                            consider_t(ip, SnapKind::Intersection, a.id, 1, tvec);
                        }
                    }
                    (EntityGeometry::XLine { origin, direction }, _) => {
                        let o2 = origin.add(direction.x, direction.y);
                        let x_ang = seg_angle_opt(*origin, o2);
                        for (s1, s2) in &segs_b {
                            if let Some((ip, _, u)) =
                                geometry::line_line_intersection_infinite(*origin, o2, *s1, *s2)
                            {
                                if (-1e-7..=1.0 + 1e-7).contains(&u) {
                                    let mut tvec = Vec::with_capacity(2);
                                    if let Some(ang) = x_ang { tvec.push(ang); }
                                    if let Some(ang) = seg_angle_opt(*s1, *s2) { tvec.push(ang); }
                                    consider_t(ip, SnapKind::Intersection, a.id, 1, tvec);
                                }
                            }
                        }
                        if let EntityGeometry::Circle { center, radius } = b.geometry {
                            for (ip, _) in geometry::line_circle_intersections(*origin, o2, center, radius) {
                                consider_t(ip, SnapKind::Intersection, a.id, 1, x_ang.into_iter().collect());
                            }
                        } else if let EntityGeometry::Arc {
                            center,
                            radius,
                            start_angle,
                            end_angle,
                        } = b.geometry
                        {
                            for (ip, _) in geometry::line_circle_intersections(*origin, o2, center, radius) {
                                let ang = (ip.y - center.y).atan2(ip.x - center.x);
                                if geometry::angle_on_ccw_arc(ang, start_angle, end_angle) {
                                    let mut tvec: Vec<f64> = x_ang.into_iter().collect();
                                    tvec.push(norm_tangent_rad(ang + std::f64::consts::FRAC_PI_2));
                                    consider_t(ip, SnapKind::Intersection, a.id, 1, tvec);
                                }
                            }
                        }
                    }
                    (_, EntityGeometry::XLine { origin, direction }) => {
                        let o2 = origin.add(direction.x, direction.y);
                        let x_ang = seg_angle_opt(*origin, o2);
                        for (s1, s2) in &segs_a {
                            if let Some((ip, _, u)) =
                                geometry::line_line_intersection_infinite(*origin, o2, *s1, *s2)
                            {
                                if (-1e-7..=1.0 + 1e-7).contains(&u) {
                                    let mut tvec = Vec::with_capacity(2);
                                    if let Some(ang) = x_ang { tvec.push(ang); }
                                    if let Some(ang) = seg_angle_opt(*s1, *s2) { tvec.push(ang); }
                                    consider_t(ip, SnapKind::Intersection, b.id, 1, tvec);
                                }
                            }
                        }
                        if let EntityGeometry::Circle { center, radius } = a.geometry {
                            for (ip, _) in geometry::line_circle_intersections(*origin, o2, center, radius) {
                                consider_t(ip, SnapKind::Intersection, b.id, 1, x_ang.into_iter().collect());
                            }
                        } else if let EntityGeometry::Arc {
                            center,
                            radius,
                            start_angle,
                            end_angle,
                        } = a.geometry
                        {
                            for (ip, _) in geometry::line_circle_intersections(*origin, o2, center, radius) {
                                let ang = (ip.y - center.y).atan2(ip.x - center.x);
                                if geometry::angle_on_ccw_arc(ang, start_angle, end_angle) {
                                    let mut tvec: Vec<f64> = x_ang.into_iter().collect();
                                    tvec.push(norm_tangent_rad(ang + std::f64::consts::FRAC_PI_2));
                                    consider_t(ip, SnapKind::Intersection, b.id, 1, tvec);
                                }
                            }
                        }
                    }
                    _ => {}
                }
                // Segment-Circle/Arc
                match (&a.geometry, &b.geometry) {
                    (EntityGeometry::Circle { center, radius }, _) => {
                        for (s1, s2) in &segs_b {
                            for (ip, t) in geometry::line_circle_intersections(*s1, *s2, *center, *radius) {
                                if (-1e-7..=1.0 + 1e-7).contains(&t) {
                                    consider_t(ip, SnapKind::Intersection, a.id, 1, seg_angle_opt(*s1, *s2).into_iter().collect());
                                }
                            }
                        }
                    }
                    (_, EntityGeometry::Circle { center, radius }) => {
                        for (s1, s2) in &segs_a {
                            for (ip, t) in geometry::line_circle_intersections(*s1, *s2, *center, *radius) {
                                if (-1e-7..=1.0 + 1e-7).contains(&t) {
                                    consider_t(ip, SnapKind::Intersection, b.id, 1, seg_angle_opt(*s1, *s2).into_iter().collect());
                                }
                            }
                        }
                    }
                    (
                        EntityGeometry::Arc {
                            center,
                            radius,
                            start_angle,
                            end_angle,
                        },
                        _,
                    ) => {
                        for (s1, s2) in &segs_b {
                            for (ip, t) in geometry::line_circle_intersections(*s1, *s2, *center, *radius) {
                                let ang = (ip.y - center.y).atan2(ip.x - center.x);
                                if (-1e-7..=1.0 + 1e-7).contains(&t)
                                    && geometry::angle_on_ccw_arc(ang, *start_angle, *end_angle)
                                {
                                    let mut tvec: Vec<f64> = seg_angle_opt(*s1, *s2).into_iter().collect();
                                    tvec.push(norm_tangent_rad(ang + std::f64::consts::FRAC_PI_2));
                                    consider_t(ip, SnapKind::Intersection, a.id, 1, tvec);
                                }
                            }
                        }
                    }
                    (
                        _,
                        EntityGeometry::Arc {
                            center,
                            radius,
                            start_angle,
                            end_angle,
                        },
                    ) => {
                        for (s1, s2) in &segs_a {
                            for (ip, t) in geometry::line_circle_intersections(*s1, *s2, *center, *radius) {
                                let ang = (ip.y - center.y).atan2(ip.x - center.x);
                                if (-1e-7..=1.0 + 1e-7).contains(&t)
                                    && geometry::angle_on_ccw_arc(ang, *start_angle, *end_angle)
                                {
                                    let mut tvec: Vec<f64> = seg_angle_opt(*s1, *s2).into_iter().collect();
                                    tvec.push(norm_tangent_rad(ang + std::f64::consts::FRAC_PI_2));
                                    consider_t(ip, SnapKind::Intersection, b.id, 1, tvec);
                                }
                            }
                        }
                    }
                    _ => {}
                }
                // Circle-Circle
                if let (
                    EntityGeometry::Circle {
                        center: c1,
                        radius: r1,
                    },
                    EntityGeometry::Circle {
                        center: c2,
                        radius: r2,
                    },
                ) = (&a.geometry, &b.geometry)
                {
                    for ip in geometry::circle_circle_intersections(*c1, *r1, *c2, *r2) {
                        consider_t(ip, SnapKind::Intersection, a.id, 1, Vec::new());
                    }
                }
            }
        }
    }

    best.map(|(_, _, r)| r)
}
