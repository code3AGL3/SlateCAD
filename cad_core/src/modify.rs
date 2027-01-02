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
            style_name,
            font_name,
            is_bold,
            is_italic,
            width_factor,
            oblique_angle_deg,
        } => EntityGeometry::Text {
            position: position.add(dx, dy),
            content: content.clone(),
            height: *height,
            rotation_rad: *rotation_rad,
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width,
            style_name: style_name.clone(),
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            width_factor: *width_factor,
            oblique_angle_deg: *oblique_angle_deg,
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
        } => EntityGeometry::Dimension {
            p1: p1.add(dx, dy),
            p2: p2.add(dx, dy),
            dim_line_point: dim_line_point.add(dx, dy),
            aligned: *aligned,
            text_override: text_override.clone(),
            text_height: *text_height,
            block_cache: block_cache.as_ref().map(|c| translate_dim_cache(c, dx, dy)),
            angular: angular.as_ref().map(|a| crate::entity::AngularDimData {
                vertex: a.vertex.add(dx, dy),
                arm1: a.arm1.add(dx, dy),
                arm2: a.arm2.add(dx, dy),
                arc_point: a.arc_point.add(dx, dy),
                two_line: a.two_line,
            }),
            dim_style_name: dim_style_name.clone(),
            text_placement_v_override: *text_placement_v_override,
            text_aligned_override: *text_aligned_override,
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
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => EntityGeometry::Hatch {
            outer_loop: outer_loop.iter().map(|p| p.add(dx, dy)).collect(),
            islands: islands
                .iter()
                .map(|hole| hole.iter().map(|p| p.add(dx, dy)).collect())
                .collect(),
            pattern: *pattern,
            scale: *scale,
            angle_deg: *angle_deg,
        },
        EntityGeometry::BlockReference {
            block_name,
            insert,
            scale_x,
            scale_y,
            rotation_rad,
        } => EntityGeometry::BlockReference {
            block_name: block_name.clone(),
            insert: insert.add(dx, dy),
            scale_x: *scale_x,
            scale_y: *scale_y,
            rotation_rad: *rotation_rad,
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
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
        } => EntityGeometry::Leader {
            points: points.iter().map(|p| p.add(dx, dy)).collect(),
            landing_length: *landing_length,
            text: text.clone(),
            text_height: *text_height,
            arrow_type: *arrow_type,
            arrow_size: *arrow_size,
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            text_placement: *text_placement,
            text_anchor_override: text_anchor_override.map(|a| a.add(dx, dy)),
            text_h_align_override: *text_h_align_override,
            text_v_align_override: *text_v_align_override,
        },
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
        } => EntityGeometry::RasterImage {
            image_path: image_path.clone(),
            insertion: insertion.add(dx, dy),
            u_vec: *u_vec,
            v_vec: *v_vec,
            width_px: *width_px,
            height_px: *height_px,
            fade: *fade,
            show_image: *show_image,
            show_border: *show_border,
            draw_order: *draw_order,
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
            style_name,
            font_name,
            is_bold,
            is_italic,
            width_factor,
            oblique_angle_deg,
        } => EntityGeometry::Text {
            position: geometry::rotate_point(*position, center, angle_rad),
            content: content.clone(),
            height: *height,
            rotation_rad: geometry::normalize_angle(rotation_rad + angle_rad),
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width,
            style_name: style_name.clone(),
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            width_factor: *width_factor,
            oblique_angle_deg: *oblique_angle_deg,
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
            angular: angular.as_ref().map(|a| crate::entity::AngularDimData {
                vertex: geometry::rotate_point(a.vertex, center, angle_rad),
                arm1: geometry::rotate_point(a.arm1, center, angle_rad),
                arm2: geometry::rotate_point(a.arm2, center, angle_rad),
                arc_point: geometry::rotate_point(a.arc_point, center, angle_rad),
                two_line: a.two_line,
            }),
            dim_style_name: dim_style_name.clone(),
            text_placement_v_override: *text_placement_v_override,
            text_aligned_override: *text_aligned_override,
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
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => EntityGeometry::Hatch {
            outer_loop: outer_loop
                .iter()
                .map(|p| geometry::rotate_point(*p, center, angle_rad))
                .collect(),
            islands: islands
                .iter()
                .map(|hole| {
                    hole.iter()
                        .map(|p| geometry::rotate_point(*p, center, angle_rad))
                        .collect()
                })
                .collect(),
            pattern: *pattern,
            scale: *scale,
            angle_deg: (*angle_deg + angle_rad.to_degrees()).rem_euclid(360.0),
        },
        EntityGeometry::BlockReference {
            block_name,
            insert,
            scale_x,
            scale_y,
            rotation_rad,
        } => EntityGeometry::BlockReference {
            block_name: block_name.clone(),
            insert: geometry::rotate_point(*insert, center, angle_rad),
            scale_x: *scale_x,
            scale_y: *scale_y,
            rotation_rad: geometry::normalize_angle(rotation_rad + angle_rad),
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
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
        } => EntityGeometry::Leader {
            points: points
                .iter()
                .map(|p| geometry::rotate_point(*p, center, angle_rad))
                .collect(),
            landing_length: *landing_length,
            text: text.clone(),
            text_height: *text_height,
            arrow_type: *arrow_type,
            arrow_size: *arrow_size,
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            text_placement: *text_placement,
            text_anchor_override: text_anchor_override
                .map(|a| geometry::rotate_point(a, center, angle_rad)),
            text_h_align_override: *text_h_align_override,
            text_v_align_override: *text_v_align_override,
        },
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
            let new_ins = geometry::rotate_point(*insertion, center, angle_rad);
            let new_u = geometry::rotate_point(*u_vec, Point2D::ZERO, angle_rad);
            let new_v = geometry::rotate_point(*v_vec, Point2D::ZERO, angle_rad);
            EntityGeometry::RasterImage {
                image_path: image_path.clone(),
                insertion: new_ins,
                u_vec: new_u,
                v_vec: new_v,
                width_px: *width_px,
                height_px: *height_px,
                fade: *fade,
                show_image: *show_image,
                show_border: *show_border,
                draw_order: *draw_order,
            }
        }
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
            style_name,
            font_name,
            is_bold,
            is_italic,
            width_factor,
            oblique_angle_deg,
        } => EntityGeometry::Text {
            position: geometry::mirror_point(*position, a, b),
            content: content.clone(),
            height: *height,
            rotation_rad: *rotation_rad,
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width,
            style_name: style_name.clone(),
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            width_factor: *width_factor,
            oblique_angle_deg: *oblique_angle_deg,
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
        } => EntityGeometry::Dimension {
            p1: geometry::mirror_point(*p1, a, b),
            p2: geometry::mirror_point(*p2, a, b),
            dim_line_point: geometry::mirror_point(*dim_line_point, a, b),
            aligned: *aligned,
            text_override: text_override.clone(),
            text_height: *text_height,
            block_cache: block_cache.as_ref().map(|c| mirror_dim_cache(c, a, b)),
            angular: angular.as_ref().map(|ang| crate::entity::AngularDimData {
                vertex: geometry::mirror_point(ang.vertex, a, b),
                arm1: geometry::mirror_point(ang.arm1, a, b),
                arm2: geometry::mirror_point(ang.arm2, a, b),
                arc_point: geometry::mirror_point(ang.arc_point, a, b),
                two_line: ang.two_line,
            }),
            dim_style_name: dim_style_name.clone(),
            text_placement_v_override: *text_placement_v_override,
            text_aligned_override: *text_aligned_override,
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
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => EntityGeometry::Hatch {
            outer_loop: outer_loop
                .iter()
                .map(|p| geometry::mirror_point(*p, a, b))
                .collect(),
            islands: islands
                .iter()
                .map(|hole| {
                    hole.iter()
                        .map(|p| geometry::mirror_point(*p, a, b))
                        .collect()
                })
                .collect(),
            pattern: *pattern,
            scale: *scale,
            angle_deg: (2.0 * axis_angle.to_degrees() - angle_deg).rem_euclid(360.0),
        },
        EntityGeometry::BlockReference {
            block_name,
            insert,
            scale_x,
            scale_y,
            rotation_rad,
        } => {
            let new_insert = geometry::mirror_point(*insert, a, b);
            let new_rot = geometry::normalize_angle(2.0 * axis_angle - rotation_rad);
            EntityGeometry::BlockReference {
                block_name: block_name.clone(),
                insert: new_insert,
                scale_x: *scale_x,
                scale_y: -*scale_y,
                rotation_rad: new_rot,
            }
        }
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
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
        } => EntityGeometry::Leader {
            points: points
                .iter()
                .map(|p| geometry::mirror_point(*p, a, b))
                .collect(),
            landing_length: *landing_length,
            text: text.clone(),
            text_height: *text_height,
            arrow_type: *arrow_type,
            arrow_size: *arrow_size,
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            text_placement: *text_placement,
            text_anchor_override: text_anchor_override.map(|p| geometry::mirror_point(p, a, b)),
            text_h_align_override: text_h_align_override.map(|h| match h {
                0 => 2,
                2 => 0,
                other => other,
            }),
            text_v_align_override: *text_v_align_override,
        },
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
            let m_ins = geometry::mirror_point(*insertion, a, b);
            let m_br = geometry::mirror_point(insertion.add(u_vec.x, u_vec.y), a, b);
            let m_tl = geometry::mirror_point(insertion.add(v_vec.x, v_vec.y), a, b);
            EntityGeometry::RasterImage {
                image_path: image_path.clone(),
                insertion: m_ins,
                u_vec: m_br.sub(m_ins),
                v_vec: m_tl.sub(m_ins),
                width_px: *width_px,
                height_px: *height_px,
                fade: *fade,
                show_image: *show_image,
                show_border: *show_border,
                draw_order: *draw_order,
            }
        }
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

#[inline]
fn scale_point(p: Point2D, base: Point2D, factor: f64) -> Point2D {
    Point2D::new(
        base.x + (p.x - base.x) * factor,
        base.y + (p.y - base.y) * factor,
    )
}

/// Uniformly scale an entity about `base` by `factor > 0`.
pub fn scale_entity(entity: &Entity2D, base: Point2D, factor: f64) -> Entity2D {
    let f = if factor.is_finite() && factor > geometry::EPS {
        factor
    } else {
        1.0
    };
    let mut out = entity.clone();
    out.geometry = match &entity.geometry {
        EntityGeometry::Line { start, end } => EntityGeometry::Line {
            start: scale_point(*start, base, f),
            end: scale_point(*end, base, f),
        },
        EntityGeometry::Polyline { points, closed } => EntityGeometry::Polyline {
            points: points.iter().map(|p| scale_point(*p, base, f)).collect(),
            closed: *closed,
        },
        EntityGeometry::Rectangle { p1, p2 } => EntityGeometry::Rectangle {
            p1: scale_point(*p1, base, f),
            p2: scale_point(*p2, base, f),
        },
        EntityGeometry::Circle { center, radius } => EntityGeometry::Circle {
            center: scale_point(*center, base, f),
            radius: (*radius * f).max(geometry::EPS),
        },
        EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        } => EntityGeometry::Arc {
            center: scale_point(*center, base, f),
            radius: (*radius * f).max(geometry::EPS),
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
            style_name,
            font_name,
            is_bold,
            is_italic,
            width_factor,
            oblique_angle_deg,
        } => EntityGeometry::Text {
            position: scale_point(*position, base, f),
            content: content.clone(),
            height: (*height * f).max(0.001),
            rotation_rad: *rotation_rad,
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width * f,
            style_name: style_name.clone(),
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            width_factor: *width_factor,
            oblique_angle_deg: *oblique_angle_deg,
        },
        EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override,
            text_height,
            angular,
            dim_style_name,
            text_placement_v_override,
            text_aligned_override,
            ..
        } => EntityGeometry::Dimension {
            p1: scale_point(*p1, base, f),
            p2: scale_point(*p2, base, f),
            dim_line_point: scale_point(*dim_line_point, base, f),
            aligned: *aligned,
            text_override: text_override.clone(),
            text_height: (*text_height * f).max(0.001),
            block_cache: None,
            angular: angular.as_ref().map(|a| crate::entity::AngularDimData {
                vertex: scale_point(a.vertex, base, f),
                arm1: scale_point(a.arm1, base, f),
                arm2: scale_point(a.arm2, base, f),
                arc_point: scale_point(a.arc_point, base, f),
                two_line: a.two_line,
            }),
            dim_style_name: dim_style_name.clone(),
            text_placement_v_override: *text_placement_v_override,
            text_aligned_override: *text_aligned_override,
        },
        EntityGeometry::XLine { origin, direction } => EntityGeometry::XLine {
            origin: scale_point(*origin, base, f),
            direction: *direction,
        },
        EntityGeometry::Point { position } => EntityGeometry::Point {
            position: scale_point(*position, base, f),
        },
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => EntityGeometry::Ellipse {
            center: scale_point(*center, base, f),
            major_axis_vec: Point2D::new(major_axis_vec.x * f, major_axis_vec.y * f),
            minor_ratio: *minor_ratio,
            start_angle: *start_angle,
            end_angle: *end_angle,
        },
        EntityGeometry::Spline { fit_points, closed } => EntityGeometry::Spline {
            fit_points: fit_points.iter().map(|p| scale_point(*p, base, f)).collect(),
            closed: *closed,
        },
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => EntityGeometry::Hatch {
            outer_loop: outer_loop.iter().map(|p| scale_point(*p, base, f)).collect(),
            islands: islands
                .iter()
                .map(|hole| hole.iter().map(|p| scale_point(*p, base, f)).collect())
                .collect(),
            pattern: *pattern,
            scale: (*scale * f).max(0.001),
            angle_deg: *angle_deg,
        },
        EntityGeometry::BlockReference {
            block_name,
            insert,
            scale_x,
            scale_y,
            rotation_rad,
        } => EntityGeometry::BlockReference {
            block_name: block_name.clone(),
            insert: scale_point(*insert, base, f),
            scale_x: scale_x * f,
            scale_y: scale_y * f,
            rotation_rad: *rotation_rad,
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
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
        } => EntityGeometry::Leader {
            points: points.iter().map(|p| scale_point(*p, base, f)).collect(),
            landing_length: (landing_length * f).max(0.0),
            text: text.clone(),
            text_height: (text_height * f).max(0.01),
            arrow_type: *arrow_type,
            arrow_size: (arrow_size * f).max(0.01),
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            text_placement: *text_placement,
            text_anchor_override: text_anchor_override.map(|p| scale_point(p, base, f)),
            text_h_align_override: *text_h_align_override,
            text_v_align_override: *text_v_align_override,
        },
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
        } => EntityGeometry::RasterImage {
            image_path: image_path.clone(),
            insertion: scale_point(*insertion, base, f),
            u_vec: Point2D::new(u_vec.x * f, u_vec.y * f),
            v_vec: Point2D::new(v_vec.x * f, v_vec.y * f),
            width_px: *width_px,
            height_px: *height_px,
            fade: *fade,
            show_image: *show_image,
            show_border: *show_border,
            draw_order: *draw_order,
        },
    };
    out
}

#[inline]
fn stretch_pt(p: Point2D, crossing: crate::types::Bounds2D, dx: f64, dy: f64) -> (Point2D, bool) {
    if p.x >= crossing.min_x
        && p.x <= crossing.max_x
        && p.y >= crossing.min_y
        && p.y <= crossing.max_y
    {
        (p.add(dx, dy), true)
    } else {
        (p, false)
    }
}

/// True CAD Stretch: vertices/endpoints inside `crossing` translate by `(dx, dy)` while others stay anchored.
/// Returns `None` if no vertex of the entity fell inside the crossing window.
pub fn stretch_entity(
    entity: &Entity2D,
    crossing: crate::types::Bounds2D,
    dx: f64,
    dy: f64,
) -> Option<Entity2D> {
    let mut out = entity.clone();
    let mut moved_any = false;
    out.geometry = match &entity.geometry {
        EntityGeometry::Line { start, end } => {
            let (s, ms) = stretch_pt(*start, crossing, dx, dy);
            let (e, me) = stretch_pt(*end, crossing, dx, dy);
            moved_any = ms || me;
            EntityGeometry::Line { start: s, end: e }
        }
        EntityGeometry::Polyline { points, closed } => {
            let pts: Vec<Point2D> = points
                .iter()
                .map(|p| {
                    let (np, m) = stretch_pt(*p, crossing, dx, dy);
                    if m {
                        moved_any = true;
                    }
                    np
                })
                .collect();
            EntityGeometry::Polyline {
                points: pts,
                closed: *closed,
            }
        }
        EntityGeometry::Rectangle { p1, p2 } => {
            let corners = geometry::rect_corners(*p1, *p2);
            let pts: Vec<Point2D> = corners
                .iter()
                .map(|p| {
                    let (np, m) = stretch_pt(*p, crossing, dx, dy);
                    if m {
                        moved_any = true;
                    }
                    np
                })
                .collect();
            if moved_any {
                let all_inside = corners.iter().all(|c| stretch_pt(*c, crossing, 0.0, 0.0).1);
                if all_inside {
                    EntityGeometry::Rectangle {
                        p1: p1.add(dx, dy),
                        p2: p2.add(dx, dy),
                    }
                } else {
                    EntityGeometry::Polyline {
                        points: pts,
                        closed: true,
                    }
                }
            } else {
                entity.geometry.clone()
            }
        }
        EntityGeometry::Circle { center, radius } => {
            let (c, m) = stretch_pt(*center, crossing, dx, dy);
            moved_any = m;
            EntityGeometry::Circle {
                center: c,
                radius: *radius,
            }
        }
        EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        } => {
            let (c, m) = stretch_pt(*center, crossing, dx, dy);
            let sp = Point2D::new(
                center.x + radius * start_angle.cos(),
                center.y + radius * start_angle.sin(),
            );
            let ep = Point2D::new(
                center.x + radius * end_angle.cos(),
                center.y + radius * end_angle.sin(),
            );
            let (_, ms) = stretch_pt(sp, crossing, dx, dy);
            let (_, me) = stretch_pt(ep, crossing, dx, dy);
            moved_any = m || (ms && me);
            if moved_any {
                EntityGeometry::Arc {
                    center: if m { c } else { center.add(dx, dy) },
                    radius: *radius,
                    start_angle: *start_angle,
                    end_angle: *end_angle,
                }
            } else {
                entity.geometry.clone()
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
            style_name,
            font_name,
            is_bold,
            is_italic,
            width_factor,
            oblique_angle_deg,
        } => {
            let (np, m) = stretch_pt(*position, crossing, dx, dy);
            moved_any = m;
            EntityGeometry::Text {
                position: np,
                content: content.clone(),
                height: *height,
                rotation_rad: *rotation_rad,
                h_align: *h_align,
                v_align: *v_align,
                wrap_width: *wrap_width,
                style_name: style_name.clone(),
            font_name: font_name.clone(),
            is_bold: *is_bold,
            is_italic: *is_italic,
            width_factor: *width_factor,
            oblique_angle_deg: *oblique_angle_deg,
            }
        }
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
                let (nv, mv) = stretch_pt(ang.vertex, crossing, dx, dy);
                let (na1, m1) = stretch_pt(ang.arm1, crossing, dx, dy);
                let (na2, m2) = stretch_pt(ang.arm2, crossing, dx, dy);
                let (narc, ma) = stretch_pt(ang.arc_point, crossing, dx, dy);
                moved_any = mv || m1 || m2 || ma;
                let all_moved = mv && m1 && m2 && ma;
                let new_cache = if all_moved {
                    block_cache.as_ref().map(|c| translate_dim_cache(c, dx, dy))
                } else if moved_any {
                    None
                } else {
                    block_cache.clone()
                };
                EntityGeometry::Dimension {
                    p1: nv,
                    p2: na1,
                    dim_line_point: narc,
                    aligned: *aligned,
                    text_override: text_override.clone(),
                    text_height: *text_height,
                    block_cache: new_cache,
                    angular: Some(crate::entity::AngularDimData {
                        vertex: nv,
                        arm1: na1,
                        arm2: na2,
                        arc_point: narc,
                        two_line: ang.two_line,
                    }),
                    dim_style_name: dim_style_name.clone(),
                    text_placement_v_override: *text_placement_v_override,
                    text_aligned_override: *text_aligned_override,
                }
            } else {
                let (np1, m1) = stretch_pt(*p1, crossing, dx, dy);
                let (np2, m2) = stretch_pt(*p2, crossing, dx, dy);
                let (nd, md) = stretch_pt(*dim_line_point, crossing, dx, dy);
                moved_any = m1 || m2 || md;
                let new_cache = if m1 && m2 && md {
                    block_cache.as_ref().map(|c| translate_dim_cache(c, dx, dy))
                } else if moved_any {
                    None
                } else {
                    block_cache.clone()
                };
                EntityGeometry::Dimension {
                    p1: np1,
                    p2: np2,
                    dim_line_point: nd,
                    aligned: *aligned,
                    text_override: text_override.clone(),
                    text_height: *text_height,
                    block_cache: new_cache,
                    angular: None,
                    dim_style_name: dim_style_name.clone(),
                    text_placement_v_override: *text_placement_v_override,
                    text_aligned_override: *text_aligned_override,
                }
            }
        }
        EntityGeometry::XLine { origin, direction } => {
            let (no, m) = stretch_pt(*origin, crossing, dx, dy);
            moved_any = m;
            EntityGeometry::XLine {
                origin: no,
                direction: *direction,
            }
        }
        EntityGeometry::Point { position } => {
            let (np, m) = stretch_pt(*position, crossing, dx, dy);
            moved_any = m;
            EntityGeometry::Point { position: np }
        }
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => {
            let (nc, m) = stretch_pt(*center, crossing, dx, dy);
            moved_any = m;
            EntityGeometry::Ellipse {
                center: nc,
                major_axis_vec: *major_axis_vec,
                minor_ratio: *minor_ratio,
                start_angle: *start_angle,
                end_angle: *end_angle,
            }
        }
        EntityGeometry::Spline { fit_points, closed } => {
            let pts: Vec<Point2D> = fit_points
                .iter()
                .map(|p| {
                    let (np, m) = stretch_pt(*p, crossing, dx, dy);
                    if m {
                        moved_any = true;
                    }
                    np
                })
                .collect();
            EntityGeometry::Spline {
                fit_points: pts,
                closed: *closed,
            }
        }
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => {
            let no: Vec<Point2D> = outer_loop
                .iter()
                .map(|p| {
                    let (np, m) = stretch_pt(*p, crossing, dx, dy);
                    if m {
                        moved_any = true;
                    }
                    np
                })
                .collect();
            let ni: Vec<Vec<Point2D>> = islands
                .iter()
                .map(|hole| {
                    hole.iter()
                        .map(|p| {
                            let (np, m) = stretch_pt(*p, crossing, dx, dy);
                            if m {
                                moved_any = true;
                            }
                            np
                        })
                        .collect()
                })
                .collect();
            EntityGeometry::Hatch {
                outer_loop: no,
                islands: ni,
                pattern: *pattern,
                scale: *scale,
                angle_deg: *angle_deg,
            }
        }
        EntityGeometry::BlockReference {
            block_name,
            insert,
            scale_x,
            scale_y,
            rotation_rad,
        } => {
            let (ni, m) = stretch_pt(*insert, crossing, dx, dy);
            moved_any = m;
            EntityGeometry::BlockReference {
                block_name: block_name.clone(),
                insert: ni,
                scale_x: *scale_x,
                scale_y: *scale_y,
                rotation_rad: *rotation_rad,
            }
        }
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
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
        } => {
            let mut np = Vec::with_capacity(points.len());
            let mut last_moved = false;
            for (idx, pt) in points.iter().enumerate() {
                let (p2, m) = stretch_pt(*pt, crossing, dx, dy);
                moved_any |= m;
                if idx + 1 == points.len() {
                    last_moved = m;
                }
                np.push(p2);
            }
            let new_anchor = if last_moved {
                text_anchor_override.map(|a| a.add(dx, dy))
            } else {
                *text_anchor_override
            };
            EntityGeometry::Leader {
                points: np,
                landing_length: *landing_length,
                text: text.clone(),
                text_height: *text_height,
                arrow_type: *arrow_type,
                arrow_size: *arrow_size,
                font_name: font_name.clone(),
                is_bold: *is_bold,
                is_italic: *is_italic,
                text_placement: *text_placement,
                text_anchor_override: new_anchor,
                text_h_align_override: *text_h_align_override,
                text_v_align_override: *text_v_align_override,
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
            let corners = crate::entity::raster_image_corners(*insertion, *u_vec, *v_vec);
            let all_inside = corners.iter().all(|c| {
                c.x >= crossing.min_x && c.x <= crossing.max_x && c.y >= crossing.min_y && c.y <= crossing.max_y
            });
            if all_inside {
                moved_any = true;
                EntityGeometry::RasterImage {
                    image_path: image_path.clone(),
                    insertion: insertion.add(dx, dy),
                    u_vec: *u_vec,
                    v_vec: *v_vec,
                    width_px: *width_px,
                    height_px: *height_px,
                    fade: *fade,
                    show_image: *show_image,
                    show_border: *show_border,
                    draw_order: *draw_order,
                }
            } else {
                return None;
            }
        }
    };
    moved_any.then_some(out)
}

/// Chamfer two lines with setback distances `dist1` (along line 1) and `dist2` (along line 2).
/// When both distances are 0, trims/extends both lines to their sharp intersection corner.
#[allow(clippy::too_many_arguments)]
pub fn chamfer_two_lines(
    a1: Point2D,
    b1: Point2D,
    pick1: Point2D,
    a2: Point2D,
    b2: Point2D,
    pick2: Point2D,
    dist1: f64,
    dist2: f64,
) -> Option<(EntityGeometry, EntityGeometry, Option<EntityGeometry>)> {
    let (ip, _, _) = geometry::line_line_intersection_infinite(a1, b1, a2, b2)?;
    let d1_keep = if pick1.dist(a1) <= pick1.dist(b1) { a1 } else { b1 };
    let d2_keep = if pick2.dist(a2) <= pick2.dist(b2) { a2 } else { b2 };

    let dir1 = geometry::normalize_dir(d1_keep.sub(ip))?;
    let dir2 = geometry::normalize_dir(d2_keep.sub(ip))?;

    let s1 = dist1.max(0.0);
    let s2 = dist2.max(0.0);

    let c1 = ip.add(dir1.x * s1, dir1.y * s1);
    let c2 = ip.add(dir2.x * s2, dir2.y * s2);

    let new_l1 = EntityGeometry::Line {
        start: d1_keep,
        end: c1,
    };
    let new_l2 = EntityGeometry::Line {
        start: d2_keep,
        end: c2,
    };
    let bevel = (c1.dist(c2) > geometry::EPS).then_some(EntityGeometry::Line {
        start: c1,
        end: c2,
    });
    Some((new_l1, new_l2, bevel))
}

/// Break a `Line`, `Polyline`, `Circle`, or `Arc` at `p1` (and optionally remove span to `p2`).
/// When `p2_opt` is `None`, performs Break-at-Point splitting into 2 touching entities at `p1`.
pub fn break_entity(
    geom: &EntityGeometry,
    p1: Point2D,
    p2_opt: Option<Point2D>,
) -> Option<Vec<EntityGeometry>> {
    match geom {
        EntityGeometry::Line { start, end } => {
            let (_, t1) = geometry::project_point_onto_line(p1, *start, *end)?;
            let t1 = t1.clamp(0.0, 1.0);
            let dir = end.sub(*start);
            let pt_at = |t: f64| Point2D::new(start.x + dir.x * t, start.y + dir.y * t);

            match p2_opt {
                None => {
                    if t1 <= 1e-4 || t1 >= 1.0 - 1e-4 {
                        return None;
                    }
                    let mid = pt_at(t1);
                    Some(vec![
                        EntityGeometry::Line {
                            start: *start,
                            end: mid,
                        },
                        EntityGeometry::Line {
                            start: mid,
                            end: *end,
                        },
                    ])
                }
                Some(p2) => {
                    let (_, t2) = geometry::project_point_onto_line(p2, *start, *end)?;
                    let t2 = t2.clamp(0.0, 1.0);
                    let (lo, hi) = (t1.min(t2), t1.max(t2));
                    if hi - lo <= 1e-4 {
                        return break_entity(geom, p1, None);
                    }
                    let mut out = Vec::new();
                    if lo > 1e-4 {
                        out.push(EntityGeometry::Line {
                            start: *start,
                            end: pt_at(lo),
                        });
                    }
                    if hi < 1.0 - 1e-4 {
                        out.push(EntityGeometry::Line {
                            start: pt_at(hi),
                            end: *end,
                        });
                    }
                    (!out.is_empty()).then_some(out)
                }
            }
        }
        EntityGeometry::Circle { center, radius } => {
            let a1 = geometry::normalize_angle((p1.y - center.y).atan2(p1.x - center.x));
            let a2 = match p2_opt {
                Some(p2) => geometry::normalize_angle((p2.y - center.y).atan2(p2.x - center.x)),
                None => geometry::normalize_angle(a1 + 0.001),
            };
            if (a1 - a2).abs() <= 1e-5 {
                return None;
            }
            // Remove CCW span from a1 to a2, keeping CCW arc from a2 to a1.
            Some(vec![EntityGeometry::Arc {
                center: *center,
                radius: *radius,
                start_angle: a2,
                end_angle: a1,
            }])
        }
        EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        } => {
            let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
            let rel_angle = |pt: Point2D| -> f64 {
                let a = (pt.y - center.y).atan2(pt.x - center.x);
                geometry::ccw_sweep(*start_angle, a)
            };
            let s1 = rel_angle(p1);
            if s1 <= 1e-4 || s1 >= sweep - 1e-4 {
                return None;
            }
            match p2_opt {
                None => {
                    let mid = geometry::normalize_angle(start_angle + s1);
                    Some(vec![
                        EntityGeometry::Arc {
                            center: *center,
                            radius: *radius,
                            start_angle: *start_angle,
                            end_angle: mid,
                        },
                        EntityGeometry::Arc {
                            center: *center,
                            radius: *radius,
                            start_angle: mid,
                            end_angle: *end_angle,
                        },
                    ])
                }
                Some(p2) => {
                    let s2 = rel_angle(p2).min(sweep);
                    let (lo, hi) = (s1.min(s2), s1.max(s2));
                    let mut out = Vec::new();
                    if lo > 1e-4 {
                        out.push(EntityGeometry::Arc {
                            center: *center,
                            radius: *radius,
                            start_angle: *start_angle,
                            end_angle: geometry::normalize_angle(start_angle + lo),
                        });
                    }
                    if hi < sweep - 1e-4 {
                        out.push(EntityGeometry::Arc {
                            center: *center,
                            radius: *radius,
                            start_angle: geometry::normalize_angle(start_angle + hi),
                            end_angle: *end_angle,
                        });
                    }
                    (!out.is_empty()).then_some(out)
                }
            }
        }
        EntityGeometry::Polyline { points, closed } => {
            if points.len() < 2 {
                return None;
            }
            let seg_count = if *closed && points.len() >= 3 {
                points.len()
            } else {
                points.len() - 1
            };
            let nearest_seg = |pt: Point2D| -> (usize, f64, Point2D) {
                let mut best = (0usize, 0.0f64, points[0], f64::INFINITY);
                for i in 0..seg_count {
                    let a = points[i];
                    let b = points[(i + 1) % points.len()];
                    if let Some((proj, t)) = geometry::project_point_onto_line(pt, a, b) {
                        let tc = t.clamp(0.0, 1.0);
                        let cp = Point2D::new(a.x + (b.x - a.x) * tc, a.y + (b.y - a.y) * tc);
                        let d = pt.dist(cp);
                        if d < best.3 {
                            best = (i, tc, proj, d);
                        }
                    }
                }
                (best.0, best.1, best.2)
            };

            let (i1, t1, proj1) = nearest_seg(p1);
            let mut work = points.clone();
            if *closed && work.len() >= 3 {
                // Open closed polyline at break point p1
                let a = work[i1];
                let b = work[(i1 + 1) % work.len()];
                let bp = if t1 > 1e-4 && t1 < 1.0 - 1e-4 {
                    Point2D::new(a.x + (b.x - a.x) * t1, a.y + (b.y - a.y) * t1)
                } else {
                    proj1
                };
                let mut opened = vec![bp];
                for k in 1..=work.len() {
                    let idx = (i1 + k) % work.len();
                    opened.push(work[idx]);
                }
                opened.push(bp);
                return Some(vec![EntityGeometry::Polyline {
                    points: opened,
                    closed: false,
                }]);
            }

            // Open polyline: split at (i1, t1) and optional (i2, t2)
            let split_at = |pts: &[Point2D], seg: usize, t: f64| -> (Vec<Point2D>, Vec<Point2D>) {
                let a = pts[seg];
                let b = pts[seg + 1];
                let bp = Point2D::new(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t);
                let mut left = pts[..=seg].to_vec();
                if left.last().is_none_or(|p| p.dist(bp) > 1e-5) {
                    left.push(bp);
                }
                let mut right = vec![bp];
                for p in &pts[(seg + 1)..] {
                    if right.last().is_none_or(|lp| lp.dist(*p) > 1e-5) {
                        right.push(*p);
                    }
                }
                (left, right)
            };

            match p2_opt {
                None => {
                    let (left, right) = split_at(&work, i1, t1);
                    let mut out = Vec::new();
                    if left.len() >= 2 {
                        out.push(EntityGeometry::Polyline {
                            points: left,
                            closed: false,
                        });
                    }
                    if right.len() >= 2 {
                        out.push(EntityGeometry::Polyline {
                            points: right,
                            closed: false,
                        });
                    }
                    (!out.is_empty()).then_some(out)
                }
                Some(p2) => {
                    let (i2, t2, _) = nearest_seg(p2);
                    let ((lo_i, lo_t), (hi_i, hi_t)) =
                        if i1 < i2 || (i1 == i2 && t1 <= t2) {
                            ((i1, t1), (i2, t2))
                        } else {
                            ((i2, t2), (i1, t1))
                        };
                    let (left, _) = split_at(&work, lo_i, lo_t);
                    let (_, right) = split_at(&work, hi_i, hi_t);
                    work.clear();
                    let mut out = Vec::new();
                    if left.len() >= 2 {
                        out.push(EntityGeometry::Polyline {
                            points: left,
                            closed: false,
                        });
                    }
                    if right.len() >= 2 {
                        out.push(EntityGeometry::Polyline {
                            points: right,
                            closed: false,
                        });
                    }
                    (!out.is_empty()).then_some(out)
                }
            }
        }
        _ => None,
    }
}

/// Join 2+ touching/collinear `Line`, `Arc`, or open `Polyline` entities into a single `Line` or `Polyline`.
pub fn join_entities(entities: &[Entity2D], tol: f64) -> Option<EntityGeometry> {
    if entities.len() < 2 {
        return None;
    }
    let eps = tol.max(1e-4);

    // Special case: all Lines and collinear -> merge into one single Line spanning extremes.
    if entities
        .iter()
        .all(|e| matches!(e.geometry, EntityGeometry::Line { .. }))
    {
        let mut pts = Vec::new();
        for e in entities {
            if let EntityGeometry::Line { start, end } = e.geometry {
                pts.push((start, end));
            }
        }
        let (a0, b0) = pts[0];
        if let Some(dir) = geometry::normalize_dir(b0.sub(a0)) {
            let all_collinear = pts.iter().all(|(a, b)| {
                let da = a.sub(a0).cross(dir).abs();
                let db = b.sub(a0).cross(dir).abs();
                da <= eps && db <= eps
            });
            if all_collinear {
                let mut proj: Vec<(f64, Point2D)> = Vec::new();
                for (a, b) in pts {
                    proj.push((a.sub(a0).dot(dir), a));
                    proj.push((b.sub(a0).dot(dir), b));
                }
                proj.sort_by(|x, y| x.0.partial_cmp(&y.0).unwrap_or(std::cmp::Ordering::Equal));
                let p_min = proj.first().unwrap().1;
                let p_max = proj.last().unwrap().1;
                if p_min.dist(p_max) > geometry::EPS {
                    return Some(EntityGeometry::Line {
                        start: p_min,
                        end: p_max,
                    });
                }
            }
        }
    }

    // General chain joining into a Polyline
    let mut chains: Vec<Vec<Point2D>> = Vec::new();
    for e in entities {
        match &e.geometry {
            EntityGeometry::Line { start, end } => chains.push(vec![*start, *end]),
            EntityGeometry::Polyline { points, closed } if !closed && points.len() >= 2 => {
                chains.push(points.clone());
            }
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
                let n = 16usize;
                let pts: Vec<Point2D> = (0..=n)
                    .map(|i| {
                        let a = start_angle + sweep * (i as f64) / (n as f64);
                        Point2D::new(center.x + radius * a.cos(), center.y + radius * a.sin())
                    })
                    .collect();
                chains.push(pts);
            }
            _ => {}
        }
    }
    if chains.len() < 2 {
        return None;
    }

    let mut current = chains.remove(0);
    let mut joined_any = false;
    loop {
        let mut found_idx = None;
        let head = *current.first().unwrap();
        let tail = *current.last().unwrap();
        for (i, ch) in chains.iter().enumerate() {
            let cs = *ch.first().unwrap();
            let ce = *ch.last().unwrap();
            if tail.dist(cs) <= eps {
                found_idx = Some((i, true, false));
                break;
            } else if tail.dist(ce) <= eps {
                found_idx = Some((i, true, true));
                break;
            } else if head.dist(ce) <= eps {
                found_idx = Some((i, false, false));
                break;
            } else if head.dist(cs) <= eps {
                found_idx = Some((i, false, true));
                break;
            }
        }
        let Some((idx, append, reverse)) = found_idx else {
            break;
        };
        let mut next = chains.remove(idx);
        if reverse {
            next.reverse();
        }
        if append {
            current.extend_from_slice(&next[1..]);
        } else {
            next.extend_from_slice(&current[1..]);
            current = next;
        }
        joined_any = true;
    }

    if !joined_any || current.len() < 2 {
        return None;
    }
    let mut closed = false;
    if current.len() >= 4 && current.first().unwrap().dist(*current.last().unwrap()) <= eps {
        current.pop();
        closed = true;
    }
    Some(EntityGeometry::Polyline {
        points: current,
        closed,
    })
}

/// Explode a composite entity (`Polyline`, `Rectangle`, `Dimension`, `Hatch`) into primitive geometries.
pub fn explode_entity(entity: &Entity2D) -> Option<Vec<EntityGeometry>> {
    match &entity.geometry {
        EntityGeometry::Polyline { points, closed } => {
            if points.len() < 2 {
                return None;
            }
            let mut out = Vec::new();
            for w in points.windows(2) {
                if w[0].dist(w[1]) > geometry::EPS {
                    out.push(EntityGeometry::Line {
                        start: w[0],
                        end: w[1],
                    });
                }
            }
            if *closed && points.len() >= 3 && points.last().unwrap().dist(points[0]) > geometry::EPS {
                out.push(EntityGeometry::Line {
                    start: *points.last().unwrap(),
                    end: points[0],
                });
            }
            (!out.is_empty()).then_some(out)
        }
        EntityGeometry::Rectangle { p1, p2 } => {
            let c = geometry::rect_corners(*p1, *p2);
            Some(
                (0..4)
                    .map(|i| EntityGeometry::Line {
                        start: c[i],
                        end: c[(i + 1) % 4],
                    })
                    .collect(),
            )
        }
        EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override,
            text_height,
            block_cache,
            angular,
            ..
        } => {
            let mut out = Vec::new();
            if let Some(cache) = block_cache {
                for s in &cache.segments {
                    out.push(EntityGeometry::Line {
                        start: s.start,
                        end: s.end,
                    });
                }
                if let Some(lbl) = &cache.label {
                    out.push(EntityGeometry::Text {
                        position: lbl.position,
                        content: lbl.content.clone(),
                        height: lbl.height,
                        rotation_rad: lbl.rotation_rad,
                        h_align: lbl.h_align,
                        v_align: lbl.v_align,
                        wrap_width: lbl.wrap_width,
                        style_name: "Standard".to_string(),
                        font_name: None,
                        is_bold: None,
                        is_italic: None,
                        width_factor: 1.0,
                        oblique_angle_deg: 0.0,
                    });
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
                    text_override.as_deref(),
                ) {
                    out.push(EntityGeometry::Line {
                        start: comp.ext1.0,
                        end: comp.ext1.1,
                    });
                    out.push(EntityGeometry::Line {
                        start: comp.ext2.0,
                        end: comp.ext2.1,
                    });
                    out.push(EntityGeometry::Arc {
                        center: comp.vertex,
                        radius: comp.radius,
                        start_angle: comp.start_angle,
                        end_angle: geometry::normalize_angle(comp.start_angle + comp.sweep_angle),
                    });
                    for (a, b) in comp.arrow_segments {
                        out.push(EntityGeometry::Line { start: a, end: b });
                    }
                    out.push(EntityGeometry::Text {
                        position: comp.label_pos,
                        content: comp.label,
                        height: *text_height,
                        rotation_rad: comp.label_rot_rad,
                        h_align: 1,
                        v_align: 0,
                        wrap_width: 0.0,
                        style_name: "Standard".to_string(),
                        font_name: None,
                        is_bold: None,
                        is_italic: None,
                        width_factor: 1.0,
                        oblique_angle_deg: 0.0,
                    });
                }
            } else {
                let (d1, d2) =
                    geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                out.push(EntityGeometry::Line { start: *p1, end: d1 });
                out.push(EntityGeometry::Line { start: *p2, end: d2 });
                out.push(EntityGeometry::Line { start: d1, end: d2 });
                let dir = d2.sub(d1);
                let len = dir.len();
                if len > geometry::EPS {
                    let ux = dir.x / len;
                    let uy = dir.y / len;
                    let mut rot = uy.atan2(ux);
                    if rot > std::f64::consts::FRAC_PI_2 {
                        rot -= std::f64::consts::PI;
                    } else if rot <= -std::f64::consts::FRAC_PI_2 {
                        rot += std::f64::consts::PI;
                    }
                    let nx = -rot.sin();
                    let ny = rot.cos();
                    let mid = d1
                        .midpoint(d2)
                        .add(nx * (*text_height * 0.35), ny * (*text_height * 0.35));
                    let formatted = crate::mtext::format_dimension_value(len);
                    let content = match text_override {
                        Some(ov) if !ov.trim().is_empty() => ov.replace("<>", &formatted),
                        _ => formatted,
                    };
                    out.push(EntityGeometry::Text {
                        position: mid,
                        content,
                        height: *text_height,
                        rotation_rad: rot,
                        h_align: 1,
                        v_align: 0,
                        wrap_width: 0.0,
                        style_name: "Standard".to_string(),
                        font_name: None,
                        is_bold: None,
                        is_italic: None,
                        width_factor: 1.0,
                        oblique_angle_deg: 0.0,
                    });
                }
            }
            (!out.is_empty()).then_some(out)
        }
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => {
            let mut out = Vec::new();
            if outer_loop.len() >= 3 {
                out.push(EntityGeometry::Polyline {
                    points: outer_loop.clone(),
                    closed: true,
                });
            }
            for hole in islands {
                if hole.len() >= 3 {
                    out.push(EntityGeometry::Polyline {
                        points: hole.clone(),
                        closed: true,
                    });
                }
            }
            if *pattern != crate::hatch::HatchPattern::Solid {
                for (a, b) in crate::hatch::generate_hatch_segments(
                    outer_loop,
                    islands,
                    *pattern,
                    *scale,
                    *angle_deg,
                ) {
                    out.push(EntityGeometry::Line { start: a, end: b });
                }
            }
            (!out.is_empty()).then_some(out)
        }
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
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
        } => {
            if points.len() < 2 {
                return None;
            }
            let mut out = Vec::new();
            out.push(EntityGeometry::Polyline {
                points: points.clone(),
                closed: false,
            });
            // Arrowhead primitive segments for exploded leader
            let tip = points[0];
            let dir_into = points[1].sub(tip);
            let len = dir_into.len();
            if len > geometry::EPS && *arrow_size > geometry::EPS
                && *arrow_type != crate::styles::DimArrowType::None
            {
                let ux = dir_into.x / len;
                let uy = dir_into.y / len;
                let nx = -uy;
                let ny = ux;
                let hw = arrow_size * 0.25;
                let b1 = tip.add(ux * arrow_size + nx * hw, uy * arrow_size + ny * hw);
                let b2 = tip.add(ux * arrow_size - nx * hw, uy * arrow_size - ny * hw);
                match arrow_type {
                    crate::styles::DimArrowType::ArchitecturalTick
                    | crate::styles::DimArrowType::Oblique => {
                        let half = arrow_size * 0.55;
                        let tx = (ux - uy) * 0.7071 * half;
                        let ty = (ux + uy) * 0.7071 * half;
                        out.push(EntityGeometry::Line {
                            start: tip.add(-tx, -ty),
                            end: tip.add(tx, ty),
                        });
                    }
                    _ => {
                        out.push(EntityGeometry::Line { start: tip, end: b1 });
                        out.push(EntityGeometry::Line { start: tip, end: b2 });
                    }
                }
            }
            if let Some((dogleg_end, text_pos, h_align, v_align)) =
                crate::entity::leader_resolved_layout(
                    points,
                    *landing_length,
                    text,
                    *text_height,
                    *text_placement,
                    *text_anchor_override,
                    *text_h_align_override,
                    *text_v_align_override,
                )
            {
                let last = *points.last().unwrap();
                if last.dist(dogleg_end) > geometry::EPS {
                    out.push(EntityGeometry::Line {
                        start: last,
                        end: dogleg_end,
                    });
                }
                if !text.trim().is_empty() {
                    out.push(EntityGeometry::Text {
                        position: text_pos,
                        content: text.clone(),
                        height: (*text_height).max(0.01),
                        rotation_rad: 0.0,
                        h_align,
                        v_align,
                        wrap_width: 0.0,
                        style_name: "Standard".to_string(),
                        font_name: font_name.clone(),
                        is_bold: *is_bold,
                        is_italic: *is_italic,
                        width_factor: 1.0,
                        oblique_angle_deg: 0.0,
                    });
                }
            }
            (!out.is_empty()).then_some(out)
        }
        EntityGeometry::RasterImage {
            insertion,
            u_vec,
            v_vec,
            ..
        } => {
            let c = crate::entity::raster_image_corners(*insertion, *u_vec, *v_vec);
            Some(
                (0..4)
                    .map(|i| EntityGeometry::Line {
                        start: c[i],
                        end: c[(i + 1) % 4],
                    })
                    .collect(),
            )
        }
        _ => None,
    }
}

