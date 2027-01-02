use std::collections::BTreeMap;

use crate::entity::{Entity2D, EntityGeometry};
use crate::geometry;
use crate::types::Point2D;

/// Maximum recursive expansion depth for nested BlockReferences.
pub const MAX_BLOCK_DEPTH: usize = 8;

/// Reusable named block definition storing child entities normalized relative to `base_point`.
#[derive(Debug, Clone, PartialEq)]
pub struct BlockDefinition {
    pub name: String,
    pub base_point: Point2D,
    pub entities: Vec<Entity2D>,
}

/// Summary exposed to Kotlin for the Insert Block list and management UI.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct BlockSummary {
    pub name: String,
    pub entity_count: u32,
}

/// Action taken on source entities when creating a new block definition.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum BlockCreateMode {
    ConvertToBlock,
    Retain,
    Delete,
}

/// Transform a 2D point from block local coordinates (relative to `base`) into world space.
#[inline]
pub fn transform_block_point(
    p: Point2D,
    base: Point2D,
    insert: Point2D,
    scale_x: f64,
    scale_y: f64,
    rotation_rad: f64,
) -> Point2D {
    let lx = (p.x - base.x) * scale_x;
    let ly = (p.y - base.y) * scale_y;
    let (s, c) = rotation_rad.sin_cos();
    Point2D::new(insert.x + lx * c - ly * s, insert.y + lx * s + ly * c)
}

/// Transform a 2D vector (no translation) by `(scale_x, scale_y, rotation_rad)`.
#[inline]
fn transform_block_vec(
    v: Point2D,
    scale_x: f64,
    scale_y: f64,
    rotation_rad: f64,
) -> Point2D {
    let lx = v.x * scale_x;
    let ly = v.y * scale_y;
    let (s, c) = rotation_rad.sin_cos();
    Point2D::new(lx * c - ly * s, lx * s + ly * c)
}

/// Transform a single child entity by a BlockReference's placement transform.
pub fn transform_block_child(
    child: &Entity2D,
    base: Point2D,
    insert: Point2D,
    scale_x: f64,
    scale_y: f64,
    rotation_rad: f64,
) -> Entity2D {
    let sx = if scale_x.is_finite() && scale_x.abs() > 1e-6 { scale_x } else { 1.0 };
    let sy = if scale_y.is_finite() && scale_y.abs() > 1e-6 { scale_y } else { 1.0 };
    let uniform = (sx.abs() - sy.abs()).abs() <= 1e-6;
    let flipped = sx * sy < 0.0;
    let pt = |p: Point2D| transform_block_point(p, base, insert, sx, sy, rotation_rad);
    let mut out = child.clone();

    out.geometry = match &child.geometry {
        EntityGeometry::Line { start, end } => EntityGeometry::Line {
            start: pt(*start),
            end: pt(*end),
        },
        EntityGeometry::Polyline { points, closed } => EntityGeometry::Polyline {
            points: points.iter().map(|p| pt(*p)).collect(),
            closed: *closed,
        },
        EntityGeometry::Rectangle { p1, p2 } => {
            let corners = geometry::rect_corners(*p1, *p2);
            EntityGeometry::Polyline {
                points: corners.iter().map(|p| pt(*p)).collect(),
                closed: true,
            }
        }
        EntityGeometry::Circle { center, radius } => {
            if uniform {
                EntityGeometry::Circle {
                    center: pt(*center),
                    radius: (*radius * sx.abs()).max(geometry::EPS),
                }
            } else {
                let maj = transform_block_vec(Point2D::new(*radius, 0.0), sx, sy, rotation_rad);
                let min_v = transform_block_vec(Point2D::new(0.0, *radius), sx, sy, rotation_rad);
                let maj_len = maj.len().max(geometry::EPS);
                let min_len = min_v.len().max(geometry::EPS);
                if maj_len >= min_len {
                    EntityGeometry::Ellipse {
                        center: pt(*center),
                        major_axis_vec: maj,
                        minor_ratio: (min_len / maj_len).clamp(1e-4, 1.0),
                        start_angle: 0.0,
                        end_angle: std::f64::consts::TAU,
                    }
                } else {
                    EntityGeometry::Ellipse {
                        center: pt(*center),
                        major_axis_vec: min_v,
                        minor_ratio: (maj_len / min_len).clamp(1e-4, 1.0),
                        start_angle: 0.0,
                        end_angle: std::f64::consts::TAU,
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
            if uniform {
                let dir_angle = |a: f64| {
                    let v = transform_block_vec(Point2D::new(a.cos(), a.sin()), sx, sy, rotation_rad);
                    geometry::normalize_angle(v.y.atan2(v.x))
                };
                let sa = dir_angle(*start_angle);
                let ea = dir_angle(*end_angle);
                let (s_out, e_out) = if flipped { (ea, sa) } else { (sa, ea) };
                EntityGeometry::Arc {
                    center: pt(*center),
                    radius: (*radius * sx.abs()).max(geometry::EPS),
                    start_angle: s_out,
                    end_angle: e_out,
                }
            } else {
                let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
                let steps = 20usize;
                let pts = (0..=steps)
                    .map(|i| {
                        let a = start_angle + sweep * (i as f64) / (steps as f64);
                        pt(Point2D::new(center.x + radius * a.cos(), center.y + radius * a.sin()))
                    })
                    .collect();
                EntityGeometry::Polyline {
                    points: pts,
                    closed: false,
                }
            }
        }
        EntityGeometry::Text {
            position,
            content,
            height,
            rotation_rad: tr,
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
            position: pt(*position),
            content: content.clone(),
            height: (*height * sy.abs()).max(0.001),
            rotation_rad: geometry::normalize_angle(tr + rotation_rad),
            h_align: *h_align,
            v_align: *v_align,
            wrap_width: *wrap_width * sx.abs(),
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
            p1: pt(*p1),
            p2: pt(*p2),
            dim_line_point: pt(*dim_line_point),
            aligned: *aligned,
            text_override: text_override.clone(),
            text_height: (*text_height * sy.abs()).max(0.001),
            block_cache: None,
            angular: angular.as_ref().map(|a| crate::entity::AngularDimData {
                vertex: pt(a.vertex),
                arm1: pt(a.arm1),
                arm2: pt(a.arm2),
                arc_point: pt(a.arc_point),
                two_line: a.two_line,
            }),
            dim_style_name: dim_style_name.clone(),
            text_placement_v_override: *text_placement_v_override,
            text_aligned_override: *text_aligned_override,
        },
        EntityGeometry::XLine { origin, direction } => {
            let dir = geometry::normalize_dir(transform_block_vec(*direction, sx, sy, rotation_rad))
                .unwrap_or(*direction);
            EntityGeometry::XLine {
                origin: pt(*origin),
                direction: dir,
            }
        }
        EntityGeometry::Point { position } => EntityGeometry::Point { position: pt(*position) },
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => {
            let nmaj = transform_block_vec(*major_axis_vec, sx, sy, rotation_rad);
            let (ms, me) = if flipped && !geometry::is_full_ellipse(*start_angle, *end_angle) {
                (-*end_angle, -*start_angle)
            } else {
                (*start_angle, *end_angle)
            };
            EntityGeometry::Ellipse {
                center: pt(*center),
                major_axis_vec: nmaj,
                minor_ratio: *minor_ratio,
                start_angle: ms,
                end_angle: me,
            }
        }
        EntityGeometry::Spline { fit_points, closed } => EntityGeometry::Spline {
            fit_points: fit_points.iter().map(|p| pt(*p)).collect(),
            closed: *closed,
        },
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => EntityGeometry::Hatch {
            outer_loop: outer_loop.iter().map(|p| pt(*p)).collect(),
            islands: islands
                .iter()
                .map(|hole| hole.iter().map(|p| pt(*p)).collect())
                .collect(),
            pattern: *pattern,
            scale: (*scale * sx.abs().max(sy.abs())).max(0.001),
            angle_deg: (*angle_deg + rotation_rad.to_degrees()).rem_euclid(360.0),
        },
        EntityGeometry::BlockReference {
            block_name,
            insert: ci,
            scale_x: csx,
            scale_y: csy,
            rotation_rad: cr,
        } => EntityGeometry::BlockReference {
            block_name: block_name.clone(),
            insert: pt(*ci),
            scale_x: csx * sx,
            scale_y: csy * sy,
            rotation_rad: geometry::normalize_angle(cr + rotation_rad),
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
        } => {
            let scale_avg = sx.abs().max(sy.abs()).max(1e-4);
            EntityGeometry::Leader {
                points: points.iter().map(|p| pt(*p)).collect(),
                landing_length: landing_length * scale_avg,
                text: text.clone(),
                text_height: (text_height * scale_avg).max(0.01),
                arrow_type: *arrow_type,
                arrow_size: (arrow_size * scale_avg).max(0.01),
                font_name: font_name.clone(),
                is_bold: *is_bold,
                is_italic: *is_italic,
                text_placement: *text_placement,
                text_anchor_override: text_anchor_override.map(pt),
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
            let new_ins = pt(*insertion);
            let new_br = pt(insertion.add(u_vec.x, u_vec.y));
            let new_tl = pt(insertion.add(v_vec.x, v_vec.y));
            EntityGeometry::RasterImage {
                image_path: image_path.clone(),
                insertion: new_ins,
                u_vec: new_br.sub(new_ins),
                v_vec: new_tl.sub(new_ins),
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

/// Recursively expand a `BlockReference` into world-space leaf entities with `MAX_BLOCK_DEPTH` guard.
/// Child entities on layer `"0"` inherit `parent.layer_id` and `parent` style overrides.
pub fn expand_block_reference(
    parent: &Entity2D,
    blocks: &BTreeMap<String, BlockDefinition>,
) -> Vec<Entity2D> {
    let mut out = Vec::new();
    expand_recursive(parent, blocks, 0, &mut out);
    out
}

fn expand_recursive(
    parent: &Entity2D,
    blocks: &BTreeMap<String, BlockDefinition>,
    depth: usize,
    out: &mut Vec<Entity2D>,
) {
    if depth >= MAX_BLOCK_DEPTH {
        return;
    }
    let EntityGeometry::BlockReference {
        block_name,
        insert,
        scale_x,
        scale_y,
        rotation_rad,
    } = &parent.geometry
    else {
        return;
    };
    let Some(def) = blocks.get(block_name) else {
        return;
    };
    for child in &def.entities {
        let mut xf = transform_block_child(
            child,
            def.base_point,
            *insert,
            *scale_x,
            *scale_y,
            *rotation_rad,
        );
        // Layer "0" inherits parent BlockReference's layer and unset style overrides.
        if xf.layer_id == 0 {
            xf.layer_id = parent.layer_id;
        }
        if xf.color_override.is_none() {
            xf.color_override = parent.color_override;
        }
        if xf.lineweight_override.is_none() {
            xf.lineweight_override = parent.lineweight_override;
        }
        if xf.linetype_override.is_none() {
            xf.linetype_override = parent.linetype_override;
        }
        if matches!(xf.geometry, EntityGeometry::BlockReference { .. }) {
            expand_recursive(&xf, blocks, depth + 1, out);
        } else {
            out.push(xf);
        }
    }
}
