use std::collections::HashMap;
use std::path::Path;

use acadrust::entities::{
    AttachmentPoint, Dimension as AcadDimension, DimensionAligned, DimensionLinear, EntityCommon,
    LwVertex, TextHorizontalAlignment, TextVerticalAlignment,
};
use acadrust::{
    Arc as AcadArc, CadDocument, Circle as AcadCircle, Color, DwgReader, DwgWriter, DxfReader,
    DxfReaderConfiguration, DxfVersion, DxfWriter, EntityType, Layer as AcadLayer, Line as AcadLine,
    LineWeight, LwPolyline, Text as AcadText, Vector2, Vector3,
};

use crate::entity::{Entity2D, EntityGeometry};
use crate::geometry;
use crate::layer::Layer;
use crate::mtext;
use crate::types::{CadError, CadFileVersion, Point2D};

/// Summary returned after reading or writing a CAD file.
#[derive(Debug, Clone, uniffi::Record)]
pub struct FileIoSummary {
    pub path: String,
    pub format: String,
    pub entities_count: u32,
    pub layers_count: u32,
    pub warnings: Vec<String>,
}

fn to_dxf_version(v: CadFileVersion) -> DxfVersion {
    match v {
        CadFileVersion::R13 => DxfVersion::AC1012,
        CadFileVersion::R14 => DxfVersion::AC1014,
        CadFileVersion::R2000 => DxfVersion::AC1015,
        CadFileVersion::R2004 => DxfVersion::AC1018,
        CadFileVersion::R2007 => DxfVersion::AC1021,
        CadFileVersion::R2010 => DxfVersion::AC1024,
        CadFileVersion::R2013 => DxfVersion::AC1027,
        CadFileVersion::R2018 => DxfVersion::AC1032,
    }
}

fn acad_color_to_argb(color: Color, default_argb: u32) -> u32 {
    match color {
        Color::Rgb { r, g, b } => 0xFF000000 | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32),
        Color::Index(idx) => {
            if let Some((r, g, b)) = color.rgb() {
                // On AMOLED dark canvas, map ACI 7 (pure white/black) to crisp drafting off-white.
                if idx == 7 && r == 0 && g == 0 && b == 0 {
                    0xFFEAEFF5
                } else {
                    0xFF000000 | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32)
                }
            } else {
                default_argb
            }
        }
        Color::ByLayer | Color::ByBlock | Color::None => default_argb,
    }
}

fn argb_to_acad_color(argb: u32) -> Color {
    let r = ((argb >> 16) & 0xFF) as u8;
    let g = ((argb >> 8) & 0xFF) as u8;
    let b = (argb & 0xFF) as u8;
    Color::from_rgb(r, g, b)
}

fn acad_lw_to_mm(lw: LineWeight) -> f32 {
    lw.millimeters().map(|m| m as f32).unwrap_or(0.25).max(0.05)
}

fn mm_to_acad_lw(mm: f32) -> LineWeight {
    let hundredths = (mm.max(0.0) * 100.0).round() as i16;
    LineWeight::from_value(hundredths)
}

fn is_dwg_path(path: &str) -> bool {
    Path::new(path)
        .extension()
        .and_then(|e| e.to_str())
        .is_some_and(|e| e.eq_ignore_ascii_case("dwg"))
}

/// Read a `.dxf` (ASCII or binary) or `.dwg` (R13–2018+) file via `acadrust`.
/// Internal geometry is strictly projected to 2D (all Z coordinates dropped to 0).
pub fn read_cad_file(path: &str) -> Result<(Vec<Layer>, Vec<Entity2D>, FileIoSummary), CadError> {
    let is_dwg = is_dwg_path(path);
    let mut warnings = Vec::new();

    let doc = if is_dwg {
        let mut reader = DwgReader::from_file(path).map_err(|e| CadError::Io {
            reason: format!("Failed to open DWG: {e}"),
        })?;
        reader.read().map_err(|e| CadError::Format {
            reason: format!("Failed to parse DWG: {e}"),
        })?
    } else {
        let cfg = DxfReaderConfiguration {
            failsafe: true,
            ..Default::default()
        };
        let outcome = DxfReader::from_file(path)
            .map_err(|e| CadError::Io {
                reason: format!("Failed to open DXF: {e}"),
            })?
            .with_configuration(cfg)
            .read_with_stats()
            .map_err(|e| CadError::Format {
                reason: format!("Failed to parse DXF: {e}"),
            })?;
        for diag in outcome.stats.diagnostics.iter().take(10) {
            warnings.push(format!("[{}] {}", diag.code, diag.message));
        }
        outcome.document
    };

    // Import layers
    let mut layers = Vec::new();
    let mut layer_name_to_id: HashMap<String, u32> = HashMap::new();
    let mut next_lid = 1u32;

    layers.push(Layer::default_layer_zero());
    layer_name_to_id.insert("0".to_string(), 0);

    for al in doc.layers.iter() {
        let is_zero = al.name == "0";
        let id = if is_zero {
            0
        } else {
            let id = next_lid;
            next_lid += 1;
            id
        };
        let layer = Layer {
            id,
            name: al.name.clone(),
            color_argb: acad_color_to_argb(al.color, 0xFFEAEFF5),
            lineweight_mm: acad_lw_to_mm(al.line_weight),
            visible: al.is_visible() && !al.is_frozen(),
            locked: al.is_locked(),
        };
        if is_zero {
            layers[0] = layer;
        } else {
            layer_name_to_id.insert(al.name.clone(), id);
            layers.push(layer);
        }
    }

    // Helper to resolve layer id from entity common data.
    let resolve_layer = |name: &str, map: &mut HashMap<String, u32>, ls: &mut Vec<Layer>, nlid: &mut u32| -> u32 {
        if let Some(&id) = map.get(name) {
            return id;
        }
        if name.is_empty() {
            return 0;
        }
        let id = *nlid;
        *nlid += 1;
        ls.push(Layer {
            id,
            name: name.to_string(),
            color_argb: 0xFFEAEFF5,
            lineweight_mm: 0.25,
            visible: true,
            locked: false,
        });
        map.insert(name.to_string(), id);
        id
    };

    let mut entities = Vec::new();
    let mut next_eid = 1u64;
    let mut skipped = 0usize;

    for ent in doc.entities() {
        let (layer_name, color_override, lw_override, geom_opt) = match ent {
            EntityType::Line(l) => (
                l.common.layer.as_str(),
                color_override_opt(l.common.color),
                lw_override_opt(l.common.line_weight),
                Some(EntityGeometry::Line {
                    start: Point2D::new(l.start.x, l.start.y),
                    end: Point2D::new(l.end.x, l.end.y),
                }),
            ),
            EntityType::Circle(c) => (
                c.common.layer.as_str(),
                color_override_opt(c.common.color),
                lw_override_opt(c.common.line_weight),
                if c.radius > geometry::EPS {
                    Some(EntityGeometry::Circle {
                        center: Point2D::new(c.center.x, c.center.y),
                        radius: c.radius,
                    })
                } else {
                    None
                },
            ),
            EntityType::Arc(a) => (
                a.common.layer.as_str(),
                color_override_opt(a.common.color),
                lw_override_opt(a.common.line_weight),
                if a.radius > geometry::EPS {
                    Some(EntityGeometry::Arc {
                        center: Point2D::new(a.center.x, a.center.y),
                        radius: a.radius,
                        start_angle: geometry::normalize_angle(a.start_angle),
                        end_angle: geometry::normalize_angle(a.end_angle),
                    })
                } else {
                    None
                },
            ),
            EntityType::LwPolyline(pl) => {
                let pts: Vec<Point2D> = pl
                    .vertices
                    .iter()
                    .map(|v| Point2D::new(v.location.x, v.location.y))
                    .collect();
                (
                    pl.common.layer.as_str(),
                    color_override_opt(pl.common.color),
                    lw_override_opt(pl.common.line_weight),
                    if pts.len() >= 2 {
                        Some(EntityGeometry::Polyline {
                            points: pts,
                            closed: pl.is_closed,
                        })
                    } else {
                        None
                    },
                )
            }
            EntityType::Polyline2D(pl) => {
                let pts: Vec<Point2D> = pl
                    .vertices
                    .iter()
                    .map(|v| Point2D::new(v.location.x, v.location.y))
                    .collect();
                (
                    pl.common.layer.as_str(),
                    color_override_opt(pl.common.color),
                    lw_override_opt(pl.common.line_weight),
                    if pts.len() >= 2 {
                        Some(EntityGeometry::Polyline {
                            points: pts,
                            closed: pl.is_closed(),
                        })
                    } else {
                        None
                    },
                )
            }
            EntityType::Text(t) => {
                let style_h = doc
                    .text_styles
                    .get(&t.style)
                    .map(|s| s.height)
                    .filter(|h| h.is_finite() && *h > 0.0);
                let header_h = Some(doc.header.text_height).filter(|h| h.is_finite() && *h > 0.0);
                let base_h = if t.height.is_finite() && t.height > 0.0 {
                    t.height
                } else {
                    style_h.or(header_h).unwrap_or(2.5)
                };
                let parsed = mtext::parse_mtext(&t.value, base_h);
                let final_h = parsed.height_override.unwrap_or(base_h).max(0.001);
                let (h_align, v_align) = map_text_alignment(t.horizontal_alignment, t.vertical_alignment);
                let pos_vec = if (h_align != 0 || v_align != 0) && t.alignment_point.is_some() {
                    t.alignment_point.unwrap()
                } else {
                    t.insertion_point
                };
                (
                    t.common.layer.as_str(),
                    color_override_opt(t.common.color),
                    lw_override_opt(t.common.line_weight),
                    if !parsed.text.trim().is_empty() && pos_vec.x.is_finite() && pos_vec.y.is_finite() {
                        Some(EntityGeometry::Text {
                            position: Point2D::new(pos_vec.x, pos_vec.y),
                            content: parsed.text,
                            height: final_h,
                            rotation_rad: t.rotation,
                            h_align,
                            v_align,
                            wrap_width: 0.0,
                        })
                    } else {
                        None
                    },
                )
            }
            EntityType::MText(m) => {
                let style_h = doc
                    .text_styles
                    .get(&m.style)
                    .map(|s| s.height)
                    .filter(|h| h.is_finite() && *h > 0.0);
                let header_h = Some(doc.header.text_height).filter(|h| h.is_finite() && *h > 0.0);
                let base_h = if m.height.is_finite() && m.height > 0.0 {
                    m.height
                } else {
                    style_h.or(header_h).unwrap_or(2.5)
                };
                let parsed = mtext::parse_mtext(&m.value, base_h);
                let final_h = parsed.height_override.unwrap_or(base_h).max(0.001);
                let (h_align, v_align) = map_mtext_attachment(m.attachment_point);
                let wrap_w = if m.rectangle_width.is_finite() && m.rectangle_width > 0.0 {
                    m.rectangle_width
                } else {
                    0.0
                };
                (
                    m.common.layer.as_str(),
                    color_override_opt(m.common.color),
                    lw_override_opt(m.common.line_weight),
                    if !parsed.text.trim().is_empty()
                        && m.insertion_point.x.is_finite()
                        && m.insertion_point.y.is_finite()
                    {
                        Some(EntityGeometry::Text {
                            position: Point2D::new(m.insertion_point.x, m.insertion_point.y),
                            content: parsed.text,
                            height: final_h,
                            rotation_rad: m.rotation,
                            h_align,
                            v_align,
                            wrap_width: wrap_w,
                        })
                    } else {
                        None
                    },
                )
            }
            EntityType::Dimension(dim) => match dim.as_ref() {
                AcadDimension::Aligned(da) => {
                    let dim_h = resolve_dim_text_height(&doc, &da.base.style_name, da.first_point, da.second_point);
                    let raw_ov = da.base.user_text.as_deref().or(if da.base.text.is_empty() { None } else { Some(da.base.text.as_str()) });
                    let (ov, eff_h) = clean_dim_override(raw_ov, dim_h);
                    (
                        da.base.common.layer.as_str(),
                        color_override_opt(da.base.common.color),
                        lw_override_opt(da.base.common.line_weight),
                        Some(EntityGeometry::Dimension {
                            p1: Point2D::new(da.first_point.x, da.first_point.y),
                            p2: Point2D::new(da.second_point.x, da.second_point.y),
                            dim_line_point: Point2D::new(da.definition_point.x, da.definition_point.y),
                            aligned: true,
                            text_override: ov,
                            text_height: eff_h,
                        }),
                    )
                }
                AcadDimension::Linear(dl) => {
                    let dim_h = resolve_dim_text_height(&doc, &dl.base.style_name, dl.first_point, dl.second_point);
                    let raw_ov = dl.base.user_text.as_deref().or(if dl.base.text.is_empty() { None } else { Some(dl.base.text.as_str()) });
                    let (ov, eff_h) = clean_dim_override(raw_ov, dim_h);
                    (
                        dl.base.common.layer.as_str(),
                        color_override_opt(dl.base.common.color),
                        lw_override_opt(dl.base.common.line_weight),
                        Some(EntityGeometry::Dimension {
                            p1: Point2D::new(dl.first_point.x, dl.first_point.y),
                            p2: Point2D::new(dl.second_point.x, dl.second_point.y),
                            dim_line_point: Point2D::new(dl.definition_point.x, dl.definition_point.y),
                            aligned: false,
                            text_override: ov,
                            text_height: eff_h,
                        }),
                    )
                }
                _ => {
                    skipped += 1;
                    continue;
                }
            },
            _ => {
                skipped += 1;
                continue;
            }
        };

        if let Some(geom) = geom_opt {
            let layer_id = resolve_layer(layer_name, &mut layer_name_to_id, &mut layers, &mut next_lid);
            let mut e = Entity2D::new(next_eid, layer_id, geom);
            e.color_override = color_override;
            e.lineweight_override = lw_override;
            next_eid += 1;
            entities.push(e);
        }
    }

    if skipped > 0 {
        warnings.push(format!("Skipped {skipped} non-2D or unsupported entities"));
    }

    let summary = FileIoSummary {
        path: path.to_string(),
        format: if is_dwg { "DWG".into() } else { "DXF".into() },
        entities_count: entities.len() as u32,
        layers_count: layers.len() as u32,
        warnings,
    };

    Ok((layers, entities, summary))
}

fn color_override_opt(c: Color) -> Option<u32> {
    match c {
        Color::ByLayer | Color::ByBlock | Color::None => None,
        other => Some(acad_color_to_argb(other, 0xFFEAEFF5)),
    }
}

fn lw_override_opt(lw: LineWeight) -> Option<f32> {
    lw.millimeters().map(|m| (m as f32).max(0.05))
}

fn map_text_alignment(h: TextHorizontalAlignment, v: TextVerticalAlignment) -> (u8, u8) {
    let ha = match h {
        TextHorizontalAlignment::Left => 0,
        TextHorizontalAlignment::Center
        | TextHorizontalAlignment::Middle
        | TextHorizontalAlignment::Aligned
        | TextHorizontalAlignment::Fit => 1,
        TextHorizontalAlignment::Right => 2,
    };
    let va = match v {
        TextVerticalAlignment::Baseline | TextVerticalAlignment::Bottom => 0,
        TextVerticalAlignment::Middle => 1,
        TextVerticalAlignment::Top => 2,
    };
    if h == TextHorizontalAlignment::Middle {
        (1, 1)
    } else {
        (ha, va)
    }
}

fn map_mtext_attachment(ap: AttachmentPoint) -> (u8, u8) {
    match ap {
        AttachmentPoint::TopLeft => (0, 2),
        AttachmentPoint::TopCenter => (1, 2),
        AttachmentPoint::TopRight => (2, 2),
        AttachmentPoint::MiddleLeft => (0, 1),
        AttachmentPoint::MiddleCenter => (1, 1),
        AttachmentPoint::MiddleRight => (2, 1),
        AttachmentPoint::BottomLeft => (0, 0),
        AttachmentPoint::BottomCenter => (1, 0),
        AttachmentPoint::BottomRight => (2, 0),
    }
}

fn resolve_dim_text_height(
    doc: &CadDocument,
    style_name: &str,
    p1: Vector3,
    p2: Vector3,
) -> f64 {
    if let Some(ds) = doc.dim_styles.get(style_name) {
        let base = if ds.dimtxt.is_finite() && ds.dimtxt > 0.0 {
            ds.dimtxt
        } else {
            doc.header.text_height
        };
        let scale = if ds.dimscale.is_finite() && ds.dimscale > 0.0 {
            ds.dimscale
        } else if doc.header.dim_scale.is_finite() && doc.header.dim_scale > 0.0 {
            doc.header.dim_scale
        } else {
            1.0
        };
        let h = base * scale;
        if h.is_finite() && h > 0.0 {
            return h;
        }
    }
    if doc.header.text_height.is_finite() && doc.header.text_height > 0.0 {
        let scale = if doc.header.dim_scale.is_finite() && doc.header.dim_scale > 0.0 {
            doc.header.dim_scale
        } else {
            1.0
        };
        return doc.header.text_height * scale;
    }
    let span = (p2.x - p1.x).hypot(p2.y - p1.y);
    if span.is_finite() && span > 0.0 {
        (span * 0.035).clamp(0.18, 250.0)
    } else {
        2.5
    }
}

fn clean_dim_override(raw: Option<&str>, base_h: f64) -> (Option<String>, f64) {
    let Some(s) = raw else {
        return (None, base_h);
    };
    if s.trim().is_empty() {
        return (None, base_h);
    }
    let parsed = mtext::parse_mtext(s, base_h);
    let h = parsed.height_override.unwrap_or(base_h).max(0.001);
    let text = if parsed.text.trim().is_empty() {
        None
    } else {
        Some(parsed.text)
    };
    (text, h)
}

/// Write strictly-2D entities and layers to `.dxf` (safe fallback) or `.dwg` (R13–2018) via `acadrust`.
pub fn write_cad_file(
    path: &str,
    layers: &[Layer],
    entities: &[Entity2D],
    version: CadFileVersion,
    force_dxf: bool,
) -> Result<FileIoSummary, CadError> {
    let dxf_ver = to_dxf_version(version);
    let mut doc = CadDocument::with_version(dxf_ver);

    let mut layer_id_to_name: HashMap<u32, String> = HashMap::new();
    for l in layers {
        layer_id_to_name.insert(l.id, l.name.clone());
        if l.name == "0" {
            continue;
        }
        let mut al = AcadLayer::new(l.name.clone());
        al.color = argb_to_acad_color(l.color_argb);
        al.line_weight = mm_to_acad_lw(l.lineweight_mm);
        if !l.visible {
            al.turn_off();
        }
        if l.locked {
            al.lock();
        }
        let _ = doc.layers.add(al);
    }

    let apply_common = |common: &mut EntityCommon, e: &Entity2D| {
        if let Some(name) = layer_id_to_name.get(&e.layer_id) {
            common.layer = name.clone();
        }
        if let Some(col) = e.color_override {
            common.color = argb_to_acad_color(col);
        }
        if let Some(lw) = e.lineweight_override {
            common.line_weight = mm_to_acad_lw(lw);
        }
    };

    for e in entities {
        let acad_ent = match &e.geometry {
            EntityGeometry::Line { start, end } => {
                let mut l = AcadLine::new();
                l.start = Vector3::new(start.x, start.y, 0.0);
                l.end = Vector3::new(end.x, end.y, 0.0);
                apply_common(&mut l.common, e);
                EntityType::Line(l)
            }
            EntityGeometry::Polyline { points, closed } => {
                let mut pl = LwPolyline::new();
                pl.is_closed = *closed;
                pl.vertices = points
                    .iter()
                    .map(|p| LwVertex::new(Vector2::new(p.x, p.y)))
                    .collect();
                apply_common(&mut pl.common, e);
                EntityType::LwPolyline(pl)
            }
            EntityGeometry::Rectangle { p1, p2 } => {
                let mut pl = LwPolyline::new();
                pl.is_closed = true;
                pl.vertices = geometry::rect_corners(*p1, *p2)
                    .iter()
                    .map(|p| LwVertex::new(Vector2::new(p.x, p.y)))
                    .collect();
                apply_common(&mut pl.common, e);
                EntityType::LwPolyline(pl)
            }
            EntityGeometry::Circle { center, radius } => {
                let mut c = AcadCircle::new();
                c.center = Vector3::new(center.x, center.y, 0.0);
                c.radius = *radius;
                apply_common(&mut c.common, e);
                EntityType::Circle(c)
            }
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => {
                let mut a = AcadArc::new();
                a.center = Vector3::new(center.x, center.y, 0.0);
                a.radius = *radius;
                a.start_angle = *start_angle;
                a.end_angle = *end_angle;
                apply_common(&mut a.common, e);
                EntityType::Arc(a)
            }
            EntityGeometry::Text {
                position,
                content,
                height,
                rotation_rad,
                ..
            } => {
                let mut t = AcadText::new();
                t.insertion_point = Vector3::new(position.x, position.y, 0.0);
                t.value = content.clone();
                t.height = *height;
                t.rotation = *rotation_rad;
                apply_common(&mut t.common, e);
                EntityType::Text(t)
            }
            EntityGeometry::Dimension {
                p1,
                p2,
                dim_line_point,
                aligned,
                text_override,
                ..
            } => {
                if *aligned {
                    let mut d = DimensionAligned::new(
                        Vector3::new(p1.x, p1.y, 0.0),
                        Vector3::new(p2.x, p2.y, 0.0),
                    );
                    d.definition_point = Vector3::new(dim_line_point.x, dim_line_point.y, 0.0);
                    d.base.user_text = text_override.clone();
                    apply_common(&mut d.base.common, e);
                    EntityType::Dimension(Box::new(AcadDimension::Aligned(d)))
                } else {
                    let mut d = DimensionLinear::new(
                        Vector3::new(p1.x, p1.y, 0.0),
                        Vector3::new(p2.x, p2.y, 0.0),
                    );
                    d.definition_point = Vector3::new(dim_line_point.x, dim_line_point.y, 0.0);
                    d.base.user_text = text_override.clone();
                    apply_common(&mut d.base.common, e);
                    EntityType::Dimension(Box::new(AcadDimension::Linear(d)))
                }
            }
        };
        doc.add_entity(acad_ent).map_err(|err| CadError::Format {
            reason: format!("Failed to add entity to CAD document: {err}"),
        })?;
    }

    let write_dxf = force_dxf || !is_dwg_path(path);
    if write_dxf {
        DxfWriter::new(&doc)
            .with_version(dxf_ver)
            .write_to_file(path)
            .map_err(|e| CadError::Io {
                reason: format!("Failed to write DXF: {e}"),
            })?;
    } else {
        DwgWriter::write_to_file(path, &doc).map_err(|e| CadError::Io {
            reason: format!("Failed to write DWG: {e}"),
        })?;
    }

    Ok(FileIoSummary {
        path: path.to_string(),
        format: if write_dxf {
            format!("DXF ({version:?})")
        } else {
            format!("DWG ({version:?})")
        },
        entities_count: entities.len() as u32,
        layers_count: layers.len() as u32,
        warnings: Vec::new(),
    })
}
