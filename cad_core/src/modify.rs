use crate::entity::{Entity2D, EntityGeometry};
use crate::geometry;
use crate::types::Point2D;

/// Translate an entity by `(dx, dy)`.
pub fn translate_entity(entity: &Entity2D, dx: f64, dy: f64) -> Entity2D {
    let mut out = entity.clone();
    out.geometry = match &entity.geometry {
        EntityGeometry::Line { start, end } => EntityGeometry::Line {
            start: start.add(dx, dy),
            end: end.add(dx, dy),
        },
        EntityGeometry::Polyline { points, closed } => EntityGeometry::Polyline {
            points: points.iter().map(|p| p.add(dx, dy)).collect(),
            closed: *closed,
        },
        EntityGeometry::Rectangle { p1, p2 } => EntityGeometry::Rectangle {
            p1: p1.add(dx, dy),
            p2: p2.add(dx, dy),
        },
        EntityGeometry::Circle { center, radius } => EntityGeometry::Circle {
            center: center.add(dx, dy),
            radius: *radius,
        },
        EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        } => EntityGeometry::Arc {
            center: center.add(dx, dy),
            radius: *radius,
            start_angle: *start_angle,
            end_angle: *end_angle,
        },
        EntityGeometry::Text {
            position,
            content,
            height,
            rotation_rad,
            h_align,
            v_align,
            wrap_width,
        } => EntityGeometry::Text {
            position: position.add(dx, dy),
            content: content.clone(),
            height: *height,
            rotation_rad: *rotation_rad,
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width,
        },
        EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override,
            text_height,
            block_cache,
        } => EntityGeometry::Dimension {
            p1: p1.add(dx, dy),
            p2: p2.add(dx, dy),
            dim_line_point: dim_line_point.add(dx, dy),
            aligned: *aligned,
            text_override: text_override.clone(),
            text_height: *text_height,
            block_cache: block_cache.as_ref().map(|c| translate_dim_cache(c, dx, dy)),
        },
        EntityGeometry::XLine { origin, direction } => EntityGeometry::XLine {
            origin: origin.add(dx, dy),
            direction: *direction,
        },
        EntityGeometry::Point { position } => EntityGeometry::Point {
            position: position.add(dx, dy),
        },
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => EntityGeometry::Ellipse {
            center: center.add(dx, dy),
            major_axis_vec: *major_axis_vec,
            minor_ratio: *minor_ratio,
            start_angle: *start_angle,
            end_angle: *end_angle,
        },
        EntityGeometry::Spline { fit_points, closed } => EntityGeometry::Spline {
            fit_points: fit_points.iter().map(|p| p.add(dx, dy)).collect(),
            closed: *closed,
        },
    };
    out
}

/// Rotate an entity CCW around `center` by `angle_rad`.
pub fn rotate_entity(entity: &Entity2D, center: Point2D, angle_rad: f64) -> Entity2D {
    let mut out = entity.clone();
    out.geometry = match &entity.geometry {
        EntityGeometry::Line { start, end } => EntityGeometry::Line {
            start: geometry::rotate_point(*start, center, angle_rad),
            end: geometry::rotate_point(*end, center, angle_rad),
        },
        EntityGeometry::Polyline { points, closed } => EntityGeometry::Polyline {
            points: points
                .iter()
                .map(|p| geometry::rotate_point(*p, center, angle_rad))
                .collect(),
            closed: *closed,
        },
        EntityGeometry::Rectangle { p1, p2 } => {
            // Rotating a rectangle generally turns it into a closed polyline.
            let c = geometry::rect_corners(*p1, *p2);
            EntityGeometry::Polyline {
                points: c
                    .iter()
                    .map(|p| geometry::rotate_point(*p, center, angle_rad))
                    .collect(),
                closed: true,
            }
        }
        EntityGeometry::Circle {
            center: c,
            radius,
        } => EntityGeometry::Circle {
            center: geometry::rotate_point(*c, center, angle_rad),
            radius: *radius,
        },
        EntityGeometry::Arc {
            center: c,
            radius,
            start_angle,
            end_angle,
        } => EntityGeometry::Arc {
            center: geometry::rotate_point(*c, center, angle_rad),
            radius: *radius,
            start_angle: geometry::normalize_angle(start_angle + angle_rad),
            end_angle: geometry::normalize_angle(end_angle + angle_rad),
        },
        EntityGeometry::Text {
            position,
            content,
            height,
            rotation_rad,
            h_align,
            v_align,
            wrap_width,
        } => EntityGeometry::Text {
            position: geometry::rotate_point(*position, center, angle_rad),
            content: content.clone(),
            height: *height,
            rotation_rad: geometry::normalize_angle(rotation_rad + angle_rad),
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width,
        },
        EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override,
            text_height,
            block_cache,
        } => EntityGeometry::Dimension {
            p1: geometry::rotate_point(*p1, center, angle_rad),
            p2: geometry::rotate_point(*p2, center, angle_rad),
            dim_line_point: geometry::rotate_point(*dim_line_point, center, angle_rad),
            aligned: *aligned,
            text_override: text_override.clone(),
            text_height: *text_height,
            block_cache: block_cache
                .as_ref()
                .map(|c| rotate_dim_cache(c, center, angle_rad)),
        },
        EntityGeometry::XLine { origin, direction } => EntityGeometry::XLine {
            origin: geometry::rotate_point(*origin, center, angle_rad),
            direction: geometry::rotate_point(*direction, Point2D::ZERO, angle_rad),
        },
        EntityGeometry::Point { position } => EntityGeometry::Point {
            position: geometry::rotate_point(*position, center, angle_rad),
        },
        EntityGeometry::Ellipse {
            center: c,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => EntityGeometry::Ellipse {
            center: geometry::rotate_point(*c, center, angle_rad),
            major_axis_vec: geometry::rotate_point(*major_axis_vec, Point2D::ZERO, angle_rad),
            minor_ratio: *minor_ratio,
            start_angle: *start_angle,
            end_angle: *end_angle,
        },
        EntityGeometry::Spline { fit_points, closed } => EntityGeometry::Spline {
            fit_points: fit_points
                .iter()
                .map(|p| geometry::rotate_point(*p, center, angle_rad))
                .collect(),
            closed: *closed,
        },
    };
    out
}

/// Mirror an entity across the infinite axis defined by `(a, b)`.
pub fn mirror_entity(entity: &Entity2D, a: Point2D, b: Point2D) -> Entity2D {
    let mut out = entity.clone();
    let axis_angle = (b.y - a.y).atan2(b.x - a.x);
    out.geometry = match &entity.geometry {
        EntityGeometry::Line { start, end } => EntityGeometry::Line {
            start: geometry::mirror_point(*start, a, b),
            end: geometry::mirror_point(*end, a, b),
        },
        EntityGeometry::Polyline { points, closed } => EntityGeometry::Polyline {
            points: points
                .iter()
                .map(|p| geometry::mirror_point(*p, a, b))
                .collect(),
            closed: *closed,
        },
        EntityGeometry::Rectangle { p1, p2 } => {
            let c = geometry::rect_corners(*p1, *p2);
            EntityGeometry::Polyline {
                points: c.iter().map(|p| geometry::mirror_point(*p, a, b)).collect(),
                closed: true,
            }
        }
        EntityGeometry::Circle { center, radius } => EntityGeometry::Circle {
            center: geometry::mirror_point(*center, a, b),
            radius: *radius,
        },
        EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        } => {
            let mc = geometry::mirror_point(*center, a, b);
            // Mirroring reverses orientation so swap start/end angles.
            let m_start = geometry::normalize_angle(2.0 * axis_angle - end_angle);
            let m_end = geometry::normalize_angle(2.0 * axis_angle - start_angle);
            EntityGeometry::Arc {
                center: mc,
                radius: *radius,
                start_angle: m_start,
                end_angle: m_end,
            }
        }
        EntityGeometry::Text {
            position,
            content,
            height,
            rotation_rad,
            h_align,
            v_align,
            wrap_width,
        } => EntityGeometry::Text {
            position: geometry::mirror_point(*position, a, b),
            content: content.clone(),
            height: *height,
            rotation_rad: *rotation_rad,
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width,
        },
        EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override,
            text_height,
            block_cache,
        } => EntityGeometry::Dimension {
            p1: geometry::mirror_point(*p1, a, b),
            p2: geometry::mirror_point(*p2, a, b),
            dim_line_point: geometry::mirror_point(*dim_line_point, a, b),
            aligned: *aligned,
            text_override: text_override.clone(),
            text_height: *text_height,
            block_cache: block_cache.as_ref().map(|c| mirror_dim_cache(c, a, b)),
        },
        EntityGeometry::XLine { origin, direction } => {
            let p2 = origin.add(direction.x, direction.y);
            let mo = geometry::mirror_point(*origin, a, b);
            let mp = geometry::mirror_point(p2, a, b);
            let md = geometry::normalize_dir(mp.sub(mo)).unwrap_or(*direction);
            EntityGeometry::XLine {
                origin: mo,
                direction: md,
            }
        }
        EntityGeometry::Point { position } => EntityGeometry::Point {
            position: geometry::mirror_point(*position, a, b),
        },
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => {
            let mc = geometry::mirror_point(*center, a, b);
            let maj_end = center.add(major_axis_vec.x, major_axis_vec.y);
            let mmaj = geometry::mirror_point(maj_end, a, b).sub(mc);
            let (ms, me) = if geometry::is_full_ellipse(*start_angle, *end_angle) {
                (*start_angle, *end_angle)
            } else {
                (-end_angle, -start_angle)
            };
            EntityGeometry::Ellipse {
                center: mc,
                major_axis_vec: mmaj,
                minor_ratio: *minor_ratio,
                start_angle: ms,
                end_angle: me,
            }
        }
        EntityGeometry::Spline { fit_points, closed } => EntityGeometry::Spline {
            fit_points: fit_points
                .iter()
                .map(|p| geometry::mirror_point(*p, a, b))
                .collect(),
            closed: *closed,
        },
    };
    out
}

/// Offset a Line, Circle, Arc, Rectangle, or Polyline toward `side_point` by `distance`.
pub fn offset_geometry(
    geom: &EntityGeometry,
    distance: f64,
    side_point: Point2D,
) -> Option<EntityGeometry> {
    if distance <= geometry::EPS || !distance.is_finite() {
        return None;
    }
    match geom {
        EntityGeometry::Line { start, end } => {
            let dir = end.sub(*start);
            let len = dir.len();
            if len <= geometry::EPS {
                return None;
            }
            let n = Point2D::new(-dir.y / len, dir.x / len);
            let sign = if side_point.sub(*start).dot(n) >= 0.0 {
                1.0
            } else {
                -1.0
            };
            let ox = n.x * distance * sign;
            let oy = n.y * distance * sign;
            Some(EntityGeometry::Line {
                start: start.add(ox, oy),
                end: end.add(ox, oy),
            })
        }
        EntityGeometry::Circle { center, radius } => {
            let d = side_point.dist(*center);
            let new_r = if d >= *radius {
                radius + distance
            } else {
                radius - distance
            };
            if new_r <= geometry::EPS {
                None
            } else {
                Some(EntityGeometry::Circle {
                    center: *center,
                    radius: new_r,
                })
            }
        }
        EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        } => {
            let d = side_point.dist(*center);
            let new_r = if d >= *radius {
                radius + distance
            } else {
                radius - distance
            };
            if new_r <= geometry::EPS {
                None
            } else {
                Some(EntityGeometry::Arc {
                    center: *center,
                    radius: new_r,
                    start_angle: *start_angle,
                    end_angle: *end_angle,
                })
            }
        }
        EntityGeometry::Rectangle { p1, p2 } => {
            let min_x = p1.x.min(p2.x);
            let min_y = p1.y.min(p2.y);
            let max_x = p1.x.max(p2.x);
            let max_y = p1.y.max(p2.y);
            let inside = side_point.x >= min_x
                && side_point.x <= max_x
                && side_point.y >= min_y
                && side_point.y <= max_y;
            let delta = if inside { -distance } else { distance };
            let nx1 = min_x - delta;
            let ny1 = min_y - delta;
            let nx2 = max_x + delta;
            let ny2 = max_y + delta;
            if nx2 - nx1 <= geometry::EPS || ny2 - ny1 <= geometry::EPS {
                None
            } else {
                Some(EntityGeometry::Rectangle {
                    p1: Point2D::new(nx1, ny1),
                    p2: Point2D::new(nx2, ny2),
                })
            }
        }
        EntityGeometry::Polyline { points, closed } => {
            if points.len() < 2 {
                return None;
            }
            // Pick overall side using first segment normal to closest segment.
            let mut best_i = 0usize;
            let mut best_d = f64::INFINITY;
            for (i, w) in points.windows(2).enumerate() {
                let d = geometry::dist_point_to_segment(side_point, w[0], w[1]);
                if d < best_d {
                    best_d = d;
                    best_i = i;
                }
            }
            let w0 = points[best_i];
            let w1 = points[best_i + 1];
            let d0 = w1.sub(w0);
            let l0 = d0.len();
            if l0 <= geometry::EPS {
                return None;
            }
            let n0 = Point2D::new(-d0.y / l0, d0.x / l0);
            let sign = if side_point.sub(w0).dot(n0) >= 0.0 {
                1.0
            } else {
                -1.0
            };

            let n_pts = points.len();
            let seg_count = if *closed { n_pts } else { n_pts - 1 };
            let mut offset_lines: Vec<(Point2D, Point2D)> = Vec::with_capacity(seg_count);
            for i in 0..seg_count {
                let a = points[i];
                let b = points[(i + 1) % n_pts];
                let dir = b.sub(a);
                let len = dir.len();
                if len <= geometry::EPS {
                    continue;
                }
                let n = Point2D::new(-dir.y / len, dir.x / len);
                let ox = n.x * distance * sign;
                let oy = n.y * distance * sign;
                offset_lines.push((a.add(ox, oy), b.add(ox, oy)));
            }
            if offset_lines.is_empty() {
                return None;
            }
            let mut new_pts = Vec::with_capacity(points.len());
            if *closed {
                for i in 0..offset_lines.len() {
                    let prev = offset_lines[(i + offset_lines.len() - 1) % offset_lines.len()];
                    let curr = offset_lines[i];
                    if let Some((ip, _, _)) =
                        geometry::line_line_intersection_infinite(prev.0, prev.1, curr.0, curr.1)
                    {
                        new_pts.push(ip);
                    } else {
                        new_pts.push(curr.0);
                    }
                }
            } else {
                new_pts.push(offset_lines[0].0);
                for w in offset_lines.windows(2) {
                    if let Some((ip, _, _)) =
                        geometry::line_line_intersection_infinite(w[0].0, w[0].1, w[1].0, w[1].1)
                    {
                        new_pts.push(ip);
                    } else {
                        new_pts.push(w[1].0);
                    }
                }
                new_pts.push(offset_lines.last().unwrap().1);
            }
            Some(EntityGeometry::Polyline {
                points: new_pts,
                closed: *closed,
            })
        }
        EntityGeometry::XLine { origin, direction } => {
            let d = geometry::normalize_dir(*direction)?;
            let n = Point2D::new(-d.y, d.x);
            let sign = if side_point.sub(*origin).dot(n) >= 0.0 {
                1.0
            } else {
                -1.0
            };
            Some(EntityGeometry::XLine {
                origin: origin.add(n.x * distance * sign, n.y * distance * sign),
                direction: d,
            })
        }
        _ => None,
    }
}

/// Collect cutting/boundary line segments from another entity.
fn entity_cutting_segments(entity: &Entity2D) -> Vec<(Point2D, Point2D)> {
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

/// Trim a line at intersections with all other visible entities, removing the segment clicked at `pick_point`.
/// Returns `Some(vec_of_remaining_geometries)` (0, 1, or 2 lines).
pub fn trim_line_at_pick(
    target_start: Point2D,
    target_end: Point2D,
    pick_point: Point2D,
    cutters: &[&Entity2D],
) -> Option<Vec<EntityGeometry>> {
    let mut ts: Vec<f64> = vec![0.0, 1.0];
    for cutter in cutters {
        match &cutter.geometry {
            EntityGeometry::XLine { origin, direction } => {
                let c2 = origin.add(direction.x, direction.y);
                if let Some((_, t, _)) =
                    geometry::line_line_intersection_infinite(target_start, target_end, *origin, c2)
                {
                    if t > 1e-6 && t < 1.0 - 1e-6 {
                        ts.push(t);
                    }
                }
            }
            EntityGeometry::Circle { center, radius } => {
                for (_, t) in geometry::line_circle_intersections(target_start, target_end, *center, *radius) {
                    if t > 1e-6 && t < 1.0 - 1e-6 {
                        ts.push(t);
                    }
                }
            }
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                for (ip, t) in geometry::line_circle_intersections(target_start, target_end, *center, *radius) {
                    let ang = (ip.y - center.y).atan2(ip.x - center.x);
                    if t > 1e-6
                        && t < 1.0 - 1e-6
                        && geometry::angle_on_ccw_arc(ang, *start_angle, *end_angle)
                    {
                        ts.push(t);
                    }
                }
            }
            _ => {
                for (c1, c2) in entity_cutting_segments(cutter) {
                    if let Some((_, t, u)) =
                        geometry::line_line_intersection_infinite(target_start, target_end, c1, c2)
                    {
                        if t > 1e-6 && t < 1.0 - 1e-6 && (-1e-6..=1.0 + 1e-6).contains(&u) {
                            ts.push(t);
                        }
                    }
                }
            }
        }
    }

    if ts.len() <= 2 {
        return None; // No cutting intersection found.
    }
    ts.sort_by(|a, b| a.partial_cmp(b).unwrap());
    ts.dedup_by(|a, b| (*a - *b).abs() < 1e-6);

    let (_, t_pick) = geometry::closest_point_on_segment(pick_point, target_start, target_end);
    let mut remove_idx = None;
    for i in 0..ts.len() - 1 {
        if t_pick >= ts[i] - 1e-6 && t_pick <= ts[i + 1] + 1e-6 {
            remove_idx = Some(i);
            break;
        }
    }
    let remove_idx = remove_idx?;

    let pt_at = |t: f64| {
        Point2D::new(
            target_start.x + t * (target_end.x - target_start.x),
            target_start.y + t * (target_end.y - target_start.y),
        )
    };

    let mut remaining = Vec::new();
    if remove_idx == 0 {
        remaining.push(EntityGeometry::Line {
            start: pt_at(ts[1]),
            end: target_end,
        });
    } else if remove_idx == ts.len() - 2 {
        remaining.push(EntityGeometry::Line {
            start: target_start,
            end: pt_at(ts[ts.len() - 2]),
        });
    } else {
        remaining.push(EntityGeometry::Line {
            start: target_start,
            end: pt_at(ts[remove_idx]),
        });
        remaining.push(EntityGeometry::Line {
            start: pt_at(ts[remove_idx + 1]),
            end: target_end,
        });
    }
    Some(remaining)
}

/// Extend a line from the end nearest to `pick_point` to the closest boundary entity along its ray.
pub fn extend_line_at_pick(
    start: Point2D,
    end: Point2D,
    pick_point: Point2D,
    boundaries: &[&Entity2D],
) -> Option<EntityGeometry> {
    let extend_end = pick_point.dist(end) <= pick_point.dist(start);
    let mut best_t = f64::INFINITY;
    let mut best_pt = None;

    for b in boundaries {
        match &b.geometry {
            EntityGeometry::XLine { origin, direction } => {
                let c2 = origin.add(direction.x, direction.y);
                if let Some((ip, t, _)) =
                    geometry::line_line_intersection_infinite(start, end, *origin, c2)
                {
                    if extend_end && t > 1.0 + 1e-6 && t < best_t {
                        best_t = t;
                        best_pt = Some(ip);
                    } else if !extend_end && t < -1e-6 && t.abs() < best_t {
                        best_t = t.abs();
                        best_pt = Some(ip);
                    }
                }
            }
            EntityGeometry::Circle { center, radius } => {
                for (ip, t) in geometry::line_circle_intersections(start, end, *center, *radius) {
                    if extend_end && t > 1.0 + 1e-6 && t < best_t {
                        best_t = t;
                        best_pt = Some(ip);
                    } else if !extend_end && t < -1e-6 && t.abs() < best_t {
                        best_t = t.abs();
                        best_pt = Some(ip);
                    }
                }
            }
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                for (ip, t) in geometry::line_circle_intersections(start, end, *center, *radius) {
                    let ang = (ip.y - center.y).atan2(ip.x - center.x);
                    if !geometry::angle_on_ccw_arc(ang, *start_angle, *end_angle) {
                        continue;
                    }
                    if extend_end && t > 1.0 + 1e-6 && t < best_t {
                        best_t = t;
                        best_pt = Some(ip);
                    } else if !extend_end && t < -1e-6 && t.abs() < best_t {
                        best_t = t.abs();
                        best_pt = Some(ip);
                    }
                }
            }
            _ => {
                for (c1, c2) in entity_cutting_segments(b) {
                    if let Some((ip, t, u)) =
                        geometry::line_line_intersection_infinite(start, end, c1, c2)
                    {
                        if !(-1e-6..=1.0 + 1e-6).contains(&u) {
                            continue;
                        }
                        if extend_end && t > 1.0 + 1e-6 && t < best_t {
                            best_t = t;
                            best_pt = Some(ip);
                        } else if !extend_end && t < -1e-6 && t.abs() < best_t {
                            best_t = t.abs();
                            best_pt = Some(ip);
                        }
                    }
                }
            }
        }
    }

    let ip = best_pt?;
    if extend_end {
        Some(EntityGeometry::Line { start, end: ip })
    } else {
        Some(EntityGeometry::Line { start: ip, end })
    }
}

/// Basic 2D fillet between two lines.
/// When `radius == 0`, trims/extends both lines to meet sharply at their intersection.
/// When `radius > 0`, returns updated `(line1, line2, Some(fillet_arc))`.
pub fn fillet_two_lines(
    l1_a: Point2D,
    l1_b: Point2D,
    l1_pick: Point2D,
    l2_a: Point2D,
    l2_b: Point2D,
    l2_pick: Point2D,
    radius: f64,
) -> Option<(EntityGeometry, EntityGeometry, Option<EntityGeometry>)> {
    let (ip, _, _) = geometry::line_line_intersection_infinite(l1_a, l1_b, l2_a, l2_b)?;

    // Keep the endpoints farthest from the intersection (or on the picked side).
    let keep1 = if l1_pick.dist(ip) > geometry::EPS {
        let dir_pick = l1_pick.sub(ip);
        if l1_a.sub(ip).dot(dir_pick) >= l1_b.sub(ip).dot(dir_pick) {
            l1_a
        } else {
            l1_b
        }
    } else if l1_a.dist(ip) >= l1_b.dist(ip) {
        l1_a
    } else {
        l1_b
    };
    let keep2 = if l2_pick.dist(ip) > geometry::EPS {
        let dir_pick = l2_pick.sub(ip);
        if l2_a.sub(ip).dot(dir_pick) >= l2_b.sub(ip).dot(dir_pick) {
            l2_a
        } else {
            l2_b
        }
    } else if l2_a.dist(ip) >= l2_b.dist(ip) {
        l2_a
    } else {
        l2_b
    };

    if radius <= geometry::EPS {
        return Some((
            EntityGeometry::Line {
                start: keep1,
                end: ip,
            },
            EntityGeometry::Line {
                start: keep2,
                end: ip,
            },
            None,
        ));
    }

    let len1 = keep1.dist(ip);
    let len2 = keep2.dist(ip);
    if len1 <= geometry::EPS || len2 <= geometry::EPS {
        return None;
    }
    let u1 = Point2D::new((keep1.x - ip.x) / len1, (keep1.y - ip.y) / len1);
    let u2 = Point2D::new((keep2.x - ip.x) / len2, (keep2.y - ip.y) / len2);
    let cos_theta = u1.dot(u2).clamp(-1.0, 1.0);
    let theta = cos_theta.acos();
    if theta <= 1e-4 || (std::f64::consts::PI - theta).abs() <= 1e-4 {
        return None;
    }
    let half = 0.5 * theta;
    let tangent_dist = radius / half.tan();
    let t1 = ip.add(u1.x * tangent_dist, u1.y * tangent_dist);
    let t2 = ip.add(u2.x * tangent_dist, u2.y * tangent_dist);

    let bis_x = u1.x + u2.x;
    let bis_y = u1.y + u2.y;
    let bis_len = bis_x.hypot(bis_y);
    if bis_len <= geometry::EPS {
        return None;
    }
    let center_dist = radius / half.sin();
    let center = ip.add(bis_x / bis_len * center_dist, bis_y / bis_len * center_dist);

    let a1 = (t1.y - center.y).atan2(t1.x - center.x);
    let a2 = (t2.y - center.y).atan2(t2.x - center.x);
    let sweep_12 = geometry::ccw_sweep(a1, a2);
    let (start_angle, end_angle) = if sweep_12 <= std::f64::consts::PI {
        (a1, a2)
    } else {
        (a2, a1)
    };

    Some((
        EntityGeometry::Line {
            start: keep1,
            end: t1,
        },
        EntityGeometry::Line {
            start: keep2,
            end: t2,
        },
        Some(EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        }),
    ))
}

fn translate_dim_cache(cache: &crate::entity::DimensionBlockCache, dx: f64, dy: f64) -> crate::entity::DimensionBlockCache {
    crate::entity::DimensionBlockCache {
        segments: cache
            .segments
            .iter()
            .map(|s| crate::entity::CachedDimSegment {
                start: s.start.add(dx, dy),
                end: s.end.add(dx, dy),
                color_override: s.color_override,
                lineweight_override: s.lineweight_override,
                linetype_override: s.linetype_override,
            })
            .collect(),
        label: cache.label.as_ref().map(|l| crate::entity::CachedDimText {
            position: l.position.add(dx, dy),
            content: l.content.clone(),
            height: l.height,
            rotation_rad: l.rotation_rad,
            h_align: l.h_align,
            v_align: l.v_align,
            wrap_width: l.wrap_width,
            color_override: l.color_override,
        }),
    }
}

fn rotate_dim_cache(
    cache: &crate::entity::DimensionBlockCache,
    center: Point2D,
    angle_rad: f64,
) -> crate::entity::DimensionBlockCache {
    crate::entity::DimensionBlockCache {
        segments: cache
            .segments
            .iter()
            .map(|s| crate::entity::CachedDimSegment {
                start: geometry::rotate_point(s.start, center, angle_rad),
                end: geometry::rotate_point(s.end, center, angle_rad),
                color_override: s.color_override,
                lineweight_override: s.lineweight_override,
                linetype_override: s.linetype_override,
            })
            .collect(),
        label: cache.label.as_ref().map(|l| {
            let mut rot = geometry::normalize_angle(l.rotation_rad + angle_rad);
            if rot > std::f64::consts::FRAC_PI_2 && rot <= 1.5 * std::f64::consts::PI {
                rot = geometry::normalize_angle(rot + std::f64::consts::PI);
            }
            crate::entity::CachedDimText {
                position: geometry::rotate_point(l.position, center, angle_rad),
                content: l.content.clone(),
                height: l.height,
                rotation_rad: rot,
                h_align: l.h_align,
                v_align: l.v_align,
                wrap_width: l.wrap_width,
                color_override: l.color_override,
            }
        }),
    }
}

fn mirror_dim_cache(
    cache: &crate::entity::DimensionBlockCache,
    a: Point2D,
    b: Point2D,
) -> crate::entity::DimensionBlockCache {
    crate::entity::DimensionBlockCache {
        segments: cache
            .segments
            .iter()
            .map(|s| crate::entity::CachedDimSegment {
                start: geometry::mirror_point(s.start, a, b),
                end: geometry::mirror_point(s.end, a, b),
                color_override: s.color_override,
                lineweight_override: s.lineweight_override,
                linetype_override: s.linetype_override,
            })
            .collect(),
        label: cache.label.as_ref().map(|l| crate::entity::CachedDimText {
            position: geometry::mirror_point(l.position, a, b),
            content: l.content.clone(),
            height: l.height,
            rotation_rad: l.rotation_rad,
            h_align: l.h_align,
            v_align: l.v_align,
            wrap_width: l.wrap_width,
            color_override: l.color_override,
        }),
    }
}
