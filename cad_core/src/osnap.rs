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
    let mut consider = |pt: Point2D, kind: SnapKind, entity_id: EntityId, priority: u8| {
        if !pt.is_finite() {
            return;
        }
        let d = cursor.dist(pt);
        if d <= tolerance_world {
            let replace = match best {
                None => true,
                Some((bd, bp, _)) => {
                    // Nearest (priority 6) is always strictly a fallback when no exact snap is within tolerance.
                    let is_nearest = priority == 6;
                    let best_is_nearest = bp == 6;
                    if best_is_nearest && !is_nearest {
                        true
                    } else if is_nearest && !best_is_nearest {
                        false
                    } else {
                        d + 1e-6 < bd || ((d - bd).abs() <= 1e-6 && priority < bp)
                    }
                }
            };
            if replace {
                best = Some((
                    d,
                    priority,
                    SnapResult {
                        point: pt,
                        kind,
                        entity_id,
                    },
                ));
            }
        }
    };

    for e in &candidates {
        match &e.geometry {
            EntityGeometry::Line { start, end } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    consider(*start, SnapKind::Endpoint, e.id, 1);
                    consider(*end, SnapKind::Endpoint, e.id, 1);
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    consider(start.midpoint(*end), SnapKind::Midpoint, e.id, 2);
                }
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        if let Some((proj, t)) =
                            geometry::project_point_onto_line(ref_pt, *start, *end)
                        {
                            if (0.0..=1.0).contains(&t) {
                                consider(proj, SnapKind::Perpendicular, e.id, 4);
                            }
                        }
                    }
                }
                if snap_mask & snap_flags::NEAREST != 0 {
                    let (cp, _) = geometry::closest_point_on_segment(cursor, *start, *end);
                    consider(cp, SnapKind::Nearest, e.id, 6);
                }
            }
            EntityGeometry::Polyline { points, closed } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    for p in points {
                        consider(*p, SnapKind::Endpoint, e.id, 1);
                    }
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    for w in points.windows(2) {
                        consider(w[0].midpoint(w[1]), SnapKind::Midpoint, e.id, 2);
                    }
                    if *closed && points.len() >= 2 {
                        consider(
                            points.last().unwrap().midpoint(points[0]),
                            SnapKind::Midpoint,
                            e.id,
                            2,
                        );
                    }
                }
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        for (a, b) in entity_segments(e) {
                            if let Some((proj, t)) = geometry::project_point_onto_line(ref_pt, a, b)
                            {
                                if (0.0..=1.0).contains(&t) {
                                    consider(proj, SnapKind::Perpendicular, e.id, 4);
                                }
                            }
                        }
                    }
                }
            }
            EntityGeometry::Rectangle { p1, p2 } => {
                let c = geometry::rect_corners(*p1, *p2);
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    for pt in c {
                        consider(pt, SnapKind::Endpoint, e.id, 1);
                    }
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    for i in 0..4 {
                        consider(c[i].midpoint(c[(i + 1) % 4]), SnapKind::Midpoint, e.id, 2);
                    }
                }
                if snap_mask & snap_flags::CENTER != 0 {
                    consider(c[0].midpoint(c[2]), SnapKind::Center, e.id, 3);
                }
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        for i in 0..4 {
                            if let Some((proj, t)) =
                                geometry::project_point_onto_line(ref_pt, c[i], c[(i + 1) % 4])
                            {
                                if (0.0..=1.0).contains(&t) {
                                    consider(proj, SnapKind::Perpendicular, e.id, 4);
                                }
                            }
                        }
                    }
                }
            }
            EntityGeometry::Circle { center, radius } => {
                if snap_mask & snap_flags::CENTER != 0 {
                    consider(*center, SnapKind::Center, e.id, 2);
                }
                if snap_mask & snap_flags::QUADRANT != 0 {
                    for q in [
                        center.add(*radius, 0.0),
                        center.add(0.0, *radius),
                        center.add(-*radius, 0.0),
                        center.add(0.0, -*radius),
                    ] {
                        consider(q, SnapKind::Quadrant, e.id, 3);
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
                            consider(pt, SnapKind::Perpendicular, e.id, 4);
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
                    consider(*center, SnapKind::Center, e.id, 2);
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
                    consider(ps, SnapKind::Endpoint, e.id, 1);
                    consider(pe, SnapKind::Endpoint, e.id, 1);
                }
                if snap_mask & snap_flags::MIDPOINT != 0 {
                    let mid_a = start_angle + 0.5 * geometry::ccw_sweep(*start_angle, *end_angle);
                    let pm = Point2D::new(
                        center.x + radius * mid_a.cos(),
                        center.y + radius * mid_a.sin(),
                    );
                    consider(pm, SnapKind::Midpoint, e.id, 2);
                }
            }
            EntityGeometry::Text { position, .. } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    consider(*position, SnapKind::Endpoint, e.id, 3);
                }
            }
            EntityGeometry::Dimension { p1, p2, angular, .. } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    if let Some(a) = angular {
                        consider(a.vertex, SnapKind::Endpoint, e.id, 3);
                        consider(a.arm1, SnapKind::Endpoint, e.id, 3);
                        consider(a.arm2, SnapKind::Endpoint, e.id, 3);
                    } else {
                        consider(*p1, SnapKind::Endpoint, e.id, 3);
                        consider(*p2, SnapKind::Endpoint, e.id, 3);
                    }
                }
            }
            EntityGeometry::XLine { origin, direction } => {
                let b = origin.add(direction.x, direction.y);
                if snap_mask & snap_flags::PERPENDICULAR != 0 {
                    if let Some(ref_pt) = base_point {
                        if let Some((proj, _)) = geometry::project_point_onto_line(ref_pt, *origin, b) {
                            consider(proj, SnapKind::Perpendicular, e.id, 4);
                        }
                    }
                }
                if snap_mask & snap_flags::NEAREST != 0 {
                    if let Some((proj, _)) = geometry::project_point_onto_line(cursor, *origin, b) {
                        consider(proj, SnapKind::Nearest, e.id, 6);
                    }
                }
            }
            EntityGeometry::Point { position } => {
                if snap_mask & snap_flags::NODE != 0 {
                    consider(*position, SnapKind::Node, e.id, 1);
                }
            }
            EntityGeometry::Ellipse {
                center,
                major_axis_vec,
                minor_ratio,
                ..
            } => {
                if snap_mask & snap_flags::CENTER != 0 {
                    consider(*center, SnapKind::Center, e.id, 2);
                }
                if snap_mask & snap_flags::QUADRANT != 0 {
                    for q in geometry::ellipse_quadrants(*center, *major_axis_vec, *minor_ratio) {
                        consider(q, SnapKind::Quadrant, e.id, 3);
                    }
                }
            }
            EntityGeometry::Spline { fit_points, .. } => {
                if snap_mask & snap_flags::ENDPOINT != 0 {
                    for fp in fit_points {
                        consider(*fp, SnapKind::Endpoint, e.id, 1);
                    }
                }
            }
            EntityGeometry::Hatch { .. } => {}
            EntityGeometry::BlockReference { insert, .. } => {
                if snap_mask & snap_flags::INSERTION != 0 {
                    consider(*insert, SnapKind::Insertion, e.id, 1);
                }
                let children = block::expand_block_reference(e, blocks);
                for ch in &children {
                    match &ch.geometry {
                        EntityGeometry::Line { start, end } => {
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                consider(*start, SnapKind::Endpoint, e.id, 1);
                                consider(*end, SnapKind::Endpoint, e.id, 1);
                            }
                            if snap_mask & snap_flags::MIDPOINT != 0 {
                                consider(start.midpoint(*end), SnapKind::Midpoint, e.id, 2);
                            }
                        }
                        EntityGeometry::Polyline { points, closed } => {
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                for p in points {
                                    consider(*p, SnapKind::Endpoint, e.id, 1);
                                }
                            }
                            if snap_mask & snap_flags::MIDPOINT != 0 {
                                for w in points.windows(2) {
                                    consider(w[0].midpoint(w[1]), SnapKind::Midpoint, e.id, 2);
                                }
                                if *closed && points.len() >= 2 {
                                    consider(
                                        points.last().unwrap().midpoint(points[0]),
                                        SnapKind::Midpoint,
                                        e.id,
                                        2,
                                    );
                                }
                            }
                        }
                        EntityGeometry::Rectangle { p1, p2 } => {
                            let c = geometry::rect_corners(*p1, *p2);
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                for pt in c {
                                    consider(pt, SnapKind::Endpoint, e.id, 1);
                                }
                            }
                            if snap_mask & snap_flags::MIDPOINT != 0 {
                                for i in 0..4 {
                                    consider(
                                        c[i].midpoint(c[(i + 1) % 4]),
                                        SnapKind::Midpoint,
                                        e.id,
                                        2,
                                    );
                                }
                            }
                            if snap_mask & snap_flags::CENTER != 0 {
                                consider(c[0].midpoint(c[2]), SnapKind::Center, e.id, 3);
                            }
                        }
                        EntityGeometry::Circle { center, radius } => {
                            if snap_mask & snap_flags::CENTER != 0 {
                                consider(*center, SnapKind::Center, e.id, 2);
                            }
                            if snap_mask & snap_flags::QUADRANT != 0 {
                                for q in [
                                    center.add(*radius, 0.0),
                                    center.add(0.0, *radius),
                                    center.add(-*radius, 0.0),
                                    center.add(0.0, -*radius),
                                ] {
                                    consider(q, SnapKind::Quadrant, e.id, 3);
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
                                consider(*center, SnapKind::Center, e.id, 2);
                            }
                            if snap_mask & snap_flags::ENDPOINT != 0 {
                                consider(
                                    Point2D::new(
                                        center.x + radius * start_angle.cos(),
                                        center.y + radius * start_angle.sin(),
                                    ),
                                    SnapKind::Endpoint,
                                    e.id,
                                    1,
                                );
                                consider(
                                    Point2D::new(
                                        center.x + radius * end_angle.cos(),
                                        center.y + radius * end_angle.sin(),
                                    ),
                                    SnapKind::Endpoint,
                                    e.id,
                                    1,
                                );
                            }
                        }
                        EntityGeometry::Point { position } => {
                            if snap_mask & snap_flags::NODE != 0 {
                                consider(*position, SnapKind::Node, e.id, 1);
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
                            consider(ip, SnapKind::Intersection, a.id, 1);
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
                            consider(ip, SnapKind::Intersection, a.id, 1);
                        }
                    }
                    (EntityGeometry::XLine { origin, direction }, _) => {
                        let o2 = origin.add(direction.x, direction.y);
                        for (s1, s2) in &segs_b {
                            if let Some((ip, _, u)) =
                                geometry::line_line_intersection_infinite(*origin, o2, *s1, *s2)
                            {
                                if (-1e-7..=1.0 + 1e-7).contains(&u) {
                                    consider(ip, SnapKind::Intersection, a.id, 1);
                                }
                            }
                        }
                        if let EntityGeometry::Circle { center, radius } = b.geometry {
                            for (ip, _) in geometry::line_circle_intersections(*origin, o2, center, radius) {
                                consider(ip, SnapKind::Intersection, a.id, 1);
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
                                    consider(ip, SnapKind::Intersection, a.id, 1);
                                }
                            }
                        }
                    }
                    (_, EntityGeometry::XLine { origin, direction }) => {
                        let o2 = origin.add(direction.x, direction.y);
                        for (s1, s2) in &segs_a {
                            if let Some((ip, _, u)) =
                                geometry::line_line_intersection_infinite(*origin, o2, *s1, *s2)
                            {
                                if (-1e-7..=1.0 + 1e-7).contains(&u) {
                                    consider(ip, SnapKind::Intersection, b.id, 1);
                                }
                            }
                        }
                        if let EntityGeometry::Circle { center, radius } = a.geometry {
                            for (ip, _) in geometry::line_circle_intersections(*origin, o2, center, radius) {
                                consider(ip, SnapKind::Intersection, b.id, 1);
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
                                    consider(ip, SnapKind::Intersection, b.id, 1);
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
                                    consider(ip, SnapKind::Intersection, a.id, 1);
                                }
                            }
                        }
                    }
                    (_, EntityGeometry::Circle { center, radius }) => {
                        for (s1, s2) in &segs_a {
                            for (ip, t) in geometry::line_circle_intersections(*s1, *s2, *center, *radius) {
                                if (-1e-7..=1.0 + 1e-7).contains(&t) {
                                    consider(ip, SnapKind::Intersection, b.id, 1);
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
                                    consider(ip, SnapKind::Intersection, a.id, 1);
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
                                    consider(ip, SnapKind::Intersection, b.id, 1);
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
                        consider(ip, SnapKind::Intersection, a.id, 1);
                    }
                }
            }
        }
    }

    best.map(|(_, _, r)| r)
}
