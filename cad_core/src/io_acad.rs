use std::collections::{BTreeMap, HashMap};
use std::path::Path;

use acadrust::entities::{
    AttachmentPoint, Block as AcadBlock, BlockEnd as AcadBlockEnd, BoundaryEdge, BoundaryPath,
    Dimension as AcadDimension, DimensionAligned, DimensionAngular2Ln, DimensionAngular3Pt,
    DimensionBase, DimensionLinear,
    Ellipse as AcadEllipse, EntityCommon, Hatch as AcadHatch, HatchPattern as AcadHatchPattern,
    HatchPatternLine, HatchPatternType, HooklineDirection, Insert as AcadInsert,
    Leader as AcadLeader, LeaderCreationType, LeaderPathType, LwVertex, MText as AcadMText,
    Point as AcadPoint, PolylineEdge, Spline as AcadSpline, TextHorizontalAlignment,
    TextVerticalAlignment, XLine as AcadXLine,
};
use acadrust::tables::{BlockRecord, DimStyle as AcadDimStyle, LineType, LineTypeElement, TextStyle as AcadTextStyle};
use acadrust::{
    Arc as AcadArc, CadDocument, Circle as AcadCircle, Color, DwgReader, DwgWriter, DxfReader,
    DxfReaderConfiguration, DxfVersion, DxfWriter, EntityType, Layer as AcadLayer, Line as AcadLine,
    LineWeight, LwPolyline, Text as AcadText, Vector2, Vector3,
};

use crate::block::BlockDefinition;
use crate::entity::{
    AngularDimData, CachedDimSegment, CachedDimText, DimensionBlockCache, Entity2D, EntityGeometry,
};
use crate::geometry;
use crate::hatch::HatchPattern;
use crate::layer::{Layer, LineTypeKind};
use crate::styles::{self, CadDimStyle, CadTextStyle, DimArrowType, DimTextVertical, LeaderTextPlacement};
use crate::mtext;
use crate::types::{CadError, CadFileVersion, Point2D};

/// Active dimension style defaults extracted from an imported DXF/DWG file.
#[derive(Debug, Clone, Copy)]
pub struct ImportedDimDefaults {
    pub text_height: f64,
    pub arrow_size: f64,
    pub ext_offset: f64,
}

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
pub fn read_cad_file(
    path: &str,
) -> Result<
    (
        Vec<Layer>,
        Vec<Entity2D>,
        BTreeMap<String, BlockDefinition>,
        BTreeMap<String, CadTextStyle>,
        BTreeMap<String, CadDimStyle>,
        FileIoSummary,
        ImportedDimDefaults,
    ),
    CadError,
> {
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
            linetype: LineTypeKind::from_acad_name(&al.line_type),
            visible: al.is_visible() && !al.is_frozen(),
            locked: al.is_locked(),
            text_font: "OSIFont".to_string(),
            text_bold: false,
            text_italic: false,
            text_height: 0.0,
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
            linetype: LineTypeKind::Continuous,
            visible: true,
            locked: false,
            text_font: "OSIFont".to_string(),
            text_bold: false,
            text_italic: false,
            text_height: 0.0,
        });
        map.insert(name.to_string(), id);
        id
    };

    // Iterate only *Model_Space entities so block definitions (including anonymous *D...
    // dimension blocks) do not leak directly into model space alongside their owning entities.
    let source_entities: Vec<&EntityType> = if doc.block_records.get("*Model_Space").is_some() {
        doc.model_space_entities().collect()
    } else {
        doc.entities().collect()
    };

    let mut entities = Vec::new();
    let mut next_eid = 1u64;
    let mut skipped = 0usize;
    let identity_xf = Transform2D::identity();

    // Pre-collect annotation handles referenced by Leader entities so their companion
    // MText/Text is folded into the Leader instead of imported as a duplicate entity.
    let mut leader_ann_text: HashMap<acadrust::types::Handle, (String, f64, Point2D, u8, u8, f64)> =
        HashMap::new();
    let mut consumed_ann_handles: std::collections::HashSet<acadrust::types::Handle> =
        std::collections::HashSet::new();
    let mut assigned_ann_handles: std::collections::HashSet<acadrust::types::Handle> =
        std::collections::HashSet::new();
    for ent in &source_entities {
        if let EntityType::Leader(ld) = ent {
            if !ld.annotation_handle.is_null() {
                consumed_ann_handles.insert(ld.annotation_handle);
            }
        }
    }
    if !consumed_ann_handles.is_empty() {
        for ent in &source_entities {
            let h = ent.common().handle;
            if !consumed_ann_handles.contains(&h) {
                continue;
            }
            match ent {
                EntityType::MText(mt) => {
                    let parsed = mtext::parse_mtext(&mt.value, mt.height);
                    let (ha, va) = map_mtext_attachment(mt.attachment_point);
                    let wf = doc
                        .text_styles
                        .get(mt.style.trim())
                        .map(|ts| ts.width_factor)
                        .filter(|w| w.is_finite() && *w > 0.05)
                        .unwrap_or(1.0);
                    leader_ann_text.insert(
                        h,
                        (
                            parsed.text,
                            parsed.height_override.unwrap_or(mt.height),
                            Point2D::new(mt.insertion_point.x, mt.insertion_point.y),
                            ha,
                            va,
                            wf,
                        ),
                    );
                }
                EntityType::Text(t) => {
                    let parsed = mtext::parse_mtext(&t.value, t.height);
                    let (ha, va) = map_text_alignment(t.horizontal_alignment, t.vertical_alignment);
                    let raw_pt = if ha == 0 && va == 0 {
                        t.insertion_point
                    } else if let Some(ap) = t.alignment_point {
                        if ap.x != 0.0 || ap.y != 0.0 {
                            ap
                        } else {
                            t.insertion_point
                        }
                    } else {
                        t.insertion_point
                    };
                    let wf = if t.width_factor.is_finite() && t.width_factor > 0.05 {
                        t.width_factor
                    } else {
                        1.0
                    };
                    leader_ann_text.insert(
                        h,
                        (
                            parsed.text,
                            parsed.height_override.unwrap_or(t.height),
                            Point2D::new(raw_pt.x, raw_pt.y),
                            ha,
                            va,
                            wf,
                        ),
                    );
                }
                _ => {}
            }
        }
    }

    // Pre-compute drawing median Text/MText height so unannotated or secondary leader shafts
    // never inherit an unconfigured Standard dimstyle height (e.g. 2.5m on a 0.08m drawing).
    let mut all_text_heights: Vec<f64> = source_entities
        .iter()
        .filter_map(|ent| match ent {
            EntityType::MText(mt) => {
                let parsed = mtext::parse_mtext(&mt.value, mt.height);
                let h = parsed.height_override.unwrap_or(mt.height);
                (h.is_finite() && h > 0.0).then_some(h)
            }
            EntityType::Text(t) => (t.height.is_finite() && t.height > 0.0).then_some(t.height),
            _ => None,
        })
        .collect();
    let median_text_h = median(&mut all_text_heights);

    for ent in source_entities {
        if consumed_ann_handles.contains(&ent.common().handle) {
            continue;
        }
        if let EntityType::Leader(ld) = ent {
            let pts: Vec<Point2D> = ld
                .vertices
                .iter()
                .map(|v| Point2D::new(v.x, v.y))
                .collect();
            if pts.len() >= 2 {
                // Read-only height lookup from the original annotation_handle so secondary shafts
                // sharing one callout still derive the exact paired MText/Text height for arrow sizing.
                let paired_h = if !ld.annotation_handle.is_null() {
                    leader_ann_text
                        .get(&ld.annotation_handle)
                        .map(|v| v.1)
                        .filter(|h| h.is_finite() && *h > 0.0)
                } else {
                    None
                };
                let ref_h = paired_h
                    .or_else(|| {
                        median_text_h.map(|m| {
                            if ld.text_height.is_finite()
                                && ld.text_height > 0.0
                                && ld.text_height >= m * 0.25
                                && ld.text_height <= m * 4.0
                            {
                                ld.text_height
                            } else {
                                m
                            }
                        })
                    })
                    .or_else(|| (ld.text_height.is_finite() && ld.text_height > 0.0).then_some(ld.text_height))
                    .or_else(|| {
                        (doc.header.text_height.is_finite() && doc.header.text_height > 0.0)
                            .then_some(doc.header.text_height)
                    })
                    .unwrap_or(2.5)
                    .max(0.001);

                // Only attach companion MText/Text to the first Leader referencing a shared handle
                // so multi-shaft rebar/callout leaders never duplicate or drop the shared annotation.
                let ann_opt = if !ld.annotation_handle.is_null()
                    && assigned_ann_handles.insert(ld.annotation_handle)
                {
                    leader_ann_text.get(&ld.annotation_handle).cloned()
                } else {
                    None
                };
                let (text, text_h, anchor_opt, h_ov, v_ov, width_factor) = match ann_opt {
                    Some((t, h, pos, ha, va, wf)) => (
                        t,
                        if h.is_finite() && h > 0.0 { h } else { ref_h },
                        Some(pos),
                        Some(ha),
                        Some(va),
                        wf,
                    ),
                    None => (String::new(), ref_h, None, None, None, 1.0),
                };
                let ds_opt = if !ld.dimension_style.is_empty() {
                    doc.dim_styles.get(&ld.dimension_style)
                } else {
                    doc.dim_styles.get("Standard")
                };
                let arrow_type = ds_opt
                    .map(|d| {
                        let bl = d.dimblk_name.to_lowercase();
                        if d.dimtsz > 0.0 || bl.contains("arch") {
                            DimArrowType::ArchitecturalTick
                        } else if bl.contains("closedblank") {
                            DimArrowType::ClosedBlank
                        } else if bl.contains("open90") {
                            DimArrowType::Open90
                        } else if bl.contains("open") {
                            DimArrowType::Open30
                        } else if bl.contains("oblique") {
                            DimArrowType::Oblique
                        } else if bl.contains("dotblank") {
                            DimArrowType::DotBlank
                        } else if bl.contains("origin") {
                            DimArrowType::OriginIndicator
                        } else if bl.contains("dot") {
                            DimArrowType::Dot
                        } else if bl.contains("none") {
                            DimArrowType::None
                        } else {
                            DimArrowType::ClosedFilled
                        }
                    })
                    .unwrap_or(DimArrowType::ClosedFilled);
                let arrow_size = ds_opt
                    .map(|d| d.dimasz * d.dimscale.max(0.01))
                    .filter(|v| {
                        v.is_finite()
                            && *v > 0.0
                            && *v <= ref_h * 2.0
                            && *v >= ref_h * 0.1
                    })
                    .unwrap_or((ref_h * 0.85).max(0.001));
                let last = *pts.last().unwrap();
                let prev = pts[pts.len() - 2];
                let last_seg_len = last.dist(prev);
                let is_last_seg_horiz =
                    last_seg_len > geometry::EPS && (last.y - prev.y).abs() <= last_seg_len * 0.05;
                let derived_placement = match (anchor_opt, v_ov) {
                    (Some(pos), va) => {
                        let dy = pos.y - last.y;
                        let tol = text_h.max(0.001) * 0.05;
                        if dy > tol || (va == Some(3) && dy >= -tol) {
                            LeaderTextPlacement::Above
                        } else if dy < -tol || (va == Some(2) && dy <= tol) {
                            LeaderTextPlacement::Below
                        } else {
                            LeaderTextPlacement::AtEnd
                        }
                    }
                    _ => match ds_opt.map(|d| d.dimtad) {
                        Some(1) => LeaderTextPlacement::Above,
                        Some(4) => LeaderTextPlacement::Below,
                        _ => LeaderTextPlacement::AtEnd,
                    },
                };
                // Compute an exact text-width horizontal underline for the OWNING imported leader
                // shaft when its companion text sits Above/Below the final vertex.
                // Secondary shafts (ann_opt is None) and unannotated leaders keep landing_length = 0.0.
                let landing_len = if let Some(anchor) = anchor_opt {
                    if !text.trim().is_empty()
                        && matches!(
                            derived_placement,
                            LeaderTextPlacement::Above | LeaderTextPlacement::Below
                        )
                    {
                        let h = text_h.max(0.001);
                        let lines: Vec<&str> = text.lines().collect();
                        let num_lines = lines.len().max(1) as f64;
                        let max_y_dist = (2.5 + num_lines) * h;
                        if (anchor.y - last.y).abs() <= max_y_dist {
                            let max_line_chars =
                                lines.iter().map(|l| l.chars().count()).max().unwrap_or(0);
                            let text_w = (max_line_chars as f64) * h * 0.62 * width_factor;
                            let h_align = h_ov.unwrap_or(0);
                            let (text_min_x, text_max_x) = match h_align {
                                1 => (anchor.x - text_w * 0.5, anchor.x + text_w * 0.5),
                                2 => (anchor.x - text_w, anchor.x),
                                _ => (anchor.x, anchor.x + text_w),
                            };
                            let horiz_gap = if last.x < text_min_x {
                                text_min_x - last.x
                            } else if last.x > text_max_x {
                                last.x - text_max_x
                            } else {
                                0.0
                            };
                            if text_w > 0.0 && horiz_gap <= text_w + 4.0 * h {
                                let needed = if is_last_seg_horiz
                                    && (last.x - prev.x).abs() > geometry::EPS
                                {
                                    let seg_min_x = prev.x.min(last.x);
                                    let seg_max_x = prev.x.max(last.x);
                                    let already_covered = seg_min_x <= text_min_x + 0.01 * h
                                        && seg_max_x >= text_max_x - 0.01 * h;
                                    let stub_dir = if last.x >= prev.x { 1.0 } else { -1.0 };
                                    let behind_prev = (stub_dir > 0.0 && text_max_x < prev.x)
                                        || (stub_dir < 0.0 && text_min_x > prev.x);
                                    if already_covered || behind_prev {
                                        0.0
                                    } else {
                                        let target_end_x = if stub_dir > 0.0 {
                                            text_max_x + 0.2 * h
                                        } else {
                                            text_min_x - 0.2 * h
                                        };
                                        (target_end_x - last.x) * stub_dir
                                    }
                                } else {
                                    let text_center_x = 0.5 * (text_min_x + text_max_x);
                                    let dir = if text_center_x >= last.x { 1.0 } else { -1.0 };
                                    let target_end_x = if dir > 0.0 {
                                        text_max_x + 0.2 * h
                                    } else {
                                        text_min_x - 0.2 * h
                                    };
                                    (target_end_x - last.x) * dir
                                };
                                if needed > 0.01 * h && needed <= text_w + 1.5 * h + horiz_gap {
                                    needed
                                } else {
                                    0.0
                                }
                            } else {
                                0.0
                            }
                        } else {
                            0.0
                        }
                    } else {
                        0.0
                    }
                } else {
                    0.0
                };
                let layer_id = resolve_layer(
                    ld.common.layer.as_str(),
                    &mut layer_name_to_id,
                    &mut layers,
                    &mut next_lid,
                );
                let mut e = Entity2D::new(
                    next_eid,
                    layer_id,
                    EntityGeometry::Leader {
                        points: pts,
                        landing_length: landing_len,
                        text,
                        text_height: text_h.max(0.001),
                        arrow_type,
                        arrow_size,
                        font_name: None,
                        is_bold: None,
                        is_italic: None,
                        text_placement: derived_placement,
                        text_anchor_override: anchor_opt,
                        text_h_align_override: h_ov,
                        text_v_align_override: v_ov,
                    },
                );
                e.color_override = color_override_opt(ld.common.color);
                e.lineweight_override = lw_override_opt(ld.common.line_weight);
                e.linetype_override = linetype_override_opt(ld.common.linetype.as_str());
                next_eid += 1;
                entities.push(e);
            } else {
                skipped += 1;
            }
            continue;
        }
        if let EntityType::Dimension(dim) = ent {
            let base = dim.base();
            let parent_layer = base.common.layer.as_str();
            let parent_color = color_override_opt(base.common.color);
            let parent_lw = lw_override_opt(base.common.line_weight);
            let parent_lt = linetype_override_opt(base.common.linetype.as_str());

            // Build an optional visual cache from the dimension's anonymous *D... block
            // while keeping the dimension as ONE unified EntityGeometry::Dimension entity.
            let block_cache = if !base.block_name.is_empty() {
                let xf = Transform2D::from_dim_base(base);
                let mut cached_segs: Vec<CachedDimSegment> = Vec::new();
                let mut cached_label: Option<CachedDimText> = None;

                for child in doc.entities_in_block(&base.block_name) {
                    if let Some((_clayer, ccol, clw, clt, geom)) = convert_basic_entity(
                        &doc,
                        child,
                        &xf,
                        Some((parent_layer, parent_color, parent_lw, parent_lt)),
                    ) {
                        match geom {
                            EntityGeometry::Line { start, end } => {
                                cached_segs.push(CachedDimSegment {
                                    start,
                                    end,
                                    color_override: ccol,
                                    lineweight_override: clw,
                                    linetype_override: clt,
                                });
                            }
                            EntityGeometry::Polyline { points, closed } => {
                                for w in points.windows(2) {
                                    cached_segs.push(CachedDimSegment {
                                        start: w[0],
                                        end: w[1],
                                        color_override: ccol,
                                        lineweight_override: clw,
                                        linetype_override: clt,
                                    });
                                }
                                if closed && points.len() >= 2 {
                                    cached_segs.push(CachedDimSegment {
                                        start: *points.last().unwrap(),
                                        end: points[0],
                                        color_override: ccol,
                                        lineweight_override: clw,
                                        linetype_override: clt,
                                    });
                                }
                            }
                            EntityGeometry::Rectangle { p1, p2 } => {
                                let c = geometry::rect_corners(p1, p2);
                                for i in 0..4 {
                                    cached_segs.push(CachedDimSegment {
                                        start: c[i],
                                        end: c[(i + 1) % 4],
                                        color_override: ccol,
                                        lineweight_override: clw,
                                        linetype_override: clt,
                                    });
                                }
                            }
                            EntityGeometry::Circle { center, radius } => {
                                let mut flat = Vec::new();
                                geometry::tessellate_arc(
                                    center,
                                    radius,
                                    0.0,
                                    std::f64::consts::TAU,
                                    24,
                                    &mut flat,
                                );
                                for chunk in flat.chunks_exact(4) {
                                    cached_segs.push(CachedDimSegment {
                                        start: Point2D::new(chunk[0] as f64, chunk[1] as f64),
                                        end: Point2D::new(chunk[2] as f64, chunk[3] as f64),
                                        color_override: ccol,
                                        lineweight_override: clw,
                                        linetype_override: clt,
                                    });
                                }
                            }
                            EntityGeometry::Arc {
                                center,
                                radius,
                                start_angle,
                                end_angle,
                            } => {
                                let mut flat = Vec::new();
                                geometry::tessellate_arc(
                                    center,
                                    radius,
                                    start_angle,
                                    end_angle,
                                    16,
                                    &mut flat,
                                );
                                for chunk in flat.chunks_exact(4) {
                                    cached_segs.push(CachedDimSegment {
                                        start: Point2D::new(chunk[0] as f64, chunk[1] as f64),
                                        end: Point2D::new(chunk[2] as f64, chunk[3] as f64),
                                        color_override: ccol,
                                        lineweight_override: clw,
                                        linetype_override: clt,
                                    });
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
                                ..
                            } => {
                                // Keep strictly ONE label from the *D... block to prevent duplicates.
                                if cached_label.is_none() {
                                    cached_label = Some(CachedDimText {
                                        position,
                                        content,
                                        height,
                                        rotation_rad,
                                        h_align,
                                        v_align,
                                        wrap_width,
                                        color_override: ccol,
                                    });
                                }
                            }
                            _ => {}
                        }
                    }
                }

                if !cached_segs.is_empty() || cached_label.is_some() {
                    Some(DimensionBlockCache {
                        segments: cached_segs,
                        label: cached_label,
                    })
                } else {
                    None
                }
            } else {
                None
            };

            let geom_opt = match dim.as_ref() {
                AcadDimension::Aligned(da) => {
                    let dim_h = resolve_dim_text_height(
                        &doc,
                        &da.base.style_name,
                        da.first_point,
                        da.second_point,
                    );
                    let raw_ov = da.base.user_text.as_deref().or(if da.base.text.is_empty() {
                        None
                    } else {
                        Some(da.base.text.as_str())
                    });
                    let (ov, style_h) = clean_dim_override(raw_ov, dim_h);
                    let eff_h = block_cache
                        .as_ref()
                        .and_then(|c| c.label.as_ref())
                        .map(|l| l.height)
                        .filter(|h| h.is_finite() && *h > 0.0)
                        .unwrap_or(style_h);
                    Some(EntityGeometry::Dimension {
                        p1: Point2D::new(da.first_point.x, da.first_point.y),
                        p2: Point2D::new(da.second_point.x, da.second_point.y),
                        dim_line_point: Point2D::new(da.definition_point.x, da.definition_point.y),
                        aligned: true,
                        text_override: ov,
                        text_height: eff_h,
                        block_cache,
                        angular: None,
                        dim_style_name: if da.base.style_name.trim().is_empty() { "Standard".to_string() } else { da.base.style_name.trim().to_string() },
                        text_placement_v_override: None,
                        text_aligned_override: None,
                    })
                }
                AcadDimension::Linear(dl) => {
                    let dim_h = resolve_dim_text_height(
                        &doc,
                        &dl.base.style_name,
                        dl.first_point,
                        dl.second_point,
                    );
                    let raw_ov = dl.base.user_text.as_deref().or(if dl.base.text.is_empty() {
                        None
                    } else {
                        Some(dl.base.text.as_str())
                    });
                    let (ov, style_h) = clean_dim_override(raw_ov, dim_h);
                    let eff_h = block_cache
                        .as_ref()
                        .and_then(|c| c.label.as_ref())
                        .map(|l| l.height)
                        .filter(|h| h.is_finite() && *h > 0.0)
                        .unwrap_or(style_h);
                    Some(EntityGeometry::Dimension {
                        p1: Point2D::new(dl.first_point.x, dl.first_point.y),
                        p2: Point2D::new(dl.second_point.x, dl.second_point.y),
                        dim_line_point: Point2D::new(dl.definition_point.x, dl.definition_point.y),
                        aligned: false,
                        text_override: ov,
                        text_height: eff_h,
                        block_cache,
                        angular: None,
                        dim_style_name: if dl.base.style_name.trim().is_empty() { "Standard".to_string() } else { dl.base.style_name.trim().to_string() },
                        text_placement_v_override: None,
                        text_aligned_override: None,
                    })
                }
                AcadDimension::Angular2Ln(da2) => {
                    let a1 = Point2D::new(da2.first_point.x, da2.first_point.y);
                    let a2 = Point2D::new(da2.second_point.x, da2.second_point.y);
                    let b1 = Point2D::new(da2.angle_vertex.x, da2.angle_vertex.y);
                    let b2 = Point2D::new(da2.definition_point.x, da2.definition_point.y);
                    let arc_pt = Point2D::new(da2.dimension_arc.x, da2.dimension_arc.y);
                    let vertex = geometry::line_line_intersection_infinite(a1, a2, b1, b2)
                        .map(|(p, _, _)| p)
                        .unwrap_or(b1);
                    let arm1 = if a1.dist(vertex) >= a2.dist(vertex) { a1 } else { a2 };
                    let arm2 = if b1.dist(vertex) >= b2.dist(vertex) { b1 } else { b2 };
                    let dim_h = resolve_dim_text_height(
                        &doc,
                        &da2.base.style_name,
                        da2.first_point,
                        da2.dimension_arc,
                    );
                    let raw_ov = da2.base.user_text.as_deref().or(if da2.base.text.is_empty() {
                        None
                    } else {
                        Some(da2.base.text.as_str())
                    });
                    let (ov, style_h) = clean_dim_override(raw_ov, dim_h);
                    let eff_h = block_cache
                        .as_ref()
                        .and_then(|c| c.label.as_ref())
                        .map(|l| l.height)
                        .filter(|h| h.is_finite() && *h > 0.0)
                        .unwrap_or(style_h);
                    Some(EntityGeometry::Dimension {
                        p1: vertex,
                        p2: arm1,
                        dim_line_point: arc_pt,
                        aligned: false,
                        text_override: ov,
                        text_height: eff_h,
                        block_cache,
                        angular: Some(AngularDimData {
                            vertex,
                            arm1,
                            arm2,
                            arc_point: arc_pt,
                            two_line: true,
                        }),
                        dim_style_name: if da2.base.style_name.trim().is_empty() { "Standard".to_string() } else { da2.base.style_name.trim().to_string() },
                        text_placement_v_override: None,
                        text_aligned_override: None,
                    })
                }
                AcadDimension::Angular3Pt(da3) => {
                    let vertex = Point2D::new(da3.angle_vertex.x, da3.angle_vertex.y);
                    let arm1 = Point2D::new(da3.first_point.x, da3.first_point.y);
                    let arm2 = Point2D::new(da3.second_point.x, da3.second_point.y);
                    let arc_pt = Point2D::new(da3.definition_point.x, da3.definition_point.y);
                    let dim_h = resolve_dim_text_height(
                        &doc,
                        &da3.base.style_name,
                        da3.angle_vertex,
                        da3.definition_point,
                    );
                    let raw_ov = da3.base.user_text.as_deref().or(if da3.base.text.is_empty() {
                        None
                    } else {
                        Some(da3.base.text.as_str())
                    });
                    let (ov, style_h) = clean_dim_override(raw_ov, dim_h);
                    let eff_h = block_cache
                        .as_ref()
                        .and_then(|c| c.label.as_ref())
                        .map(|l| l.height)
                        .filter(|h| h.is_finite() && *h > 0.0)
                        .unwrap_or(style_h);
                    Some(EntityGeometry::Dimension {
                        p1: vertex,
                        p2: arm1,
                        dim_line_point: arc_pt,
                        aligned: false,
                        text_override: ov,
                        text_height: eff_h,
                        block_cache,
                        angular: Some(AngularDimData {
                            vertex,
                            arm1,
                            arm2,
                            arc_point: arc_pt,
                            two_line: false,
                        }),
                        dim_style_name: if da3.base.style_name.trim().is_empty() { "Standard".to_string() } else { da3.base.style_name.trim().to_string() },
                        text_placement_v_override: None,
                        text_aligned_override: None,
                    })
                }
                _ => {
                    if let Some(cache) = block_cache {
                        let pt = Point2D::new(base.definition_point.x, base.definition_point.y);
                        let eff_h = cache
                            .label
                            .as_ref()
                            .map(|l| l.height)
                            .filter(|h| h.is_finite() && *h > 0.0)
                            .unwrap_or_else(|| {
                                resolve_dim_text_height(
                                    &doc,
                                    &base.style_name,
                                    base.definition_point,
                                    base.text_middle_point,
                                )
                            });
                        Some(EntityGeometry::Dimension {
                            p1: pt,
                            p2: Point2D::new(base.text_middle_point.x, base.text_middle_point.y),
                            dim_line_point: pt,
                            aligned: false,
                            text_override: None,
                            text_height: eff_h,
                            block_cache: Some(cache),
                            angular: None,
                            dim_style_name: if base.style_name.trim().is_empty() { "Standard".to_string() } else { base.style_name.trim().to_string() },
                            text_placement_v_override: None,
                            text_aligned_override: None,
                        })
                    } else {
                        skipped += 1;
                        continue;
                    }
                }
            };

            if let Some(geom) = geom_opt {
                let layer_id = resolve_layer(
                    parent_layer,
                    &mut layer_name_to_id,
                    &mut layers,
                    &mut next_lid,
                );
                let mut e = Entity2D::new(next_eid, layer_id, geom);
                e.color_override = parent_color;
                e.lineweight_override = parent_lw;
                e.linetype_override = parent_lt;
                next_eid += 1;
                entities.push(e);
            }
            continue;
        }

        if let Some((layer_name, color_override, lw_override, lt_override, geom)) =
            convert_basic_entity(&doc, ent, &identity_xf, None)
        {
            let layer_id =
                resolve_layer(layer_name, &mut layer_name_to_id, &mut layers, &mut next_lid);
            let mut e = Entity2D::new(next_eid, layer_id, geom);
            e.color_override = color_override;
            e.lineweight_override = lw_override;
            e.linetype_override = lt_override;
            next_eid += 1;
            entities.push(e);
        } else {
            skipped += 1;
        }
    }

    // Import user-defined block definitions (skip *Model_Space, *Paper_Space*, *D... anonymous dim blocks).
    let mut blocks: BTreeMap<String, BlockDefinition> = BTreeMap::new();
    let block_names: Vec<String> = doc
        .block_records
        .iter()
        .filter_map(|br| {
            let n = br.name.as_str();
            if n.is_empty()
                || n.eq_ignore_ascii_case("*Model_Space")
                || n.starts_with("*Paper_Space")
                || n.starts_with("*D")
                || n.starts_with('*')
            {
                None
            } else {
                Some(n.to_string())
            }
        })
        .collect();
    for bname in block_names {
        let base_pt = doc
            .block_records
            .get(&bname)
            .map(|br| Point2D::new(br.base_point.x, br.base_point.y))
            .unwrap_or(Point2D::ZERO);
        let mut child_entities = Vec::new();
        let mut child_id = 1u64;
        for ch in doc.entities_in_block(&bname) {
            if let Some((clayer, ccol, clw, clt, geom)) =
                convert_basic_entity(&doc, ch, &identity_xf, None)
            {
                let lid =
                    resolve_layer(clayer, &mut layer_name_to_id, &mut layers, &mut next_lid);
                let mut ce = Entity2D::new(child_id, lid, geom);
                ce.color_override = ccol;
                ce.lineweight_override = clw;
                ce.linetype_override = clt;
                child_id += 1;
                child_entities.push(ce);
            }
        }
        // Normalize relative to base_pt so definition base_point is always (0, 0).
        if base_pt.x.abs() > geometry::EPS || base_pt.y.abs() > geometry::EPS {
            child_entities = child_entities
                .iter()
                .map(|ce| crate::modify::translate_entity(ce, -base_pt.x, -base_pt.y))
                .collect();
        }
        blocks.insert(
            bname.clone(),
            BlockDefinition {
                name: bname,
                base_point: Point2D::ZERO,
                entities: child_entities,
            },
        );
    }

    if skipped > 0 {
        warnings.push(format!("Skipped {skipped} non-2D or unsupported entities"));
    }

    let dim_defaults = compute_imported_dim_defaults(&doc, &entities);
    let mut text_styles = styles::seed_default_text_styles();
    for ts in doc.text_styles.iter() {
        let name = ts.name.trim();
        if name.is_empty() { continue; }
        let raw_font = if !ts.true_type_font.trim().is_empty() {
            ts.true_type_font.trim()
        } else if !ts.font_file.trim().is_empty() {
            ts.font_file.trim()
        } else {
            "OSIFont"
        };
        let is_bold = (ts.true_type_font_flags & 0x02000000) != 0;
        let is_italic = (ts.true_type_font_flags & 0x01000000) != 0;
        text_styles.insert(name.to_string(), CadTextStyle {
            name: name.to_string(),
            font_name: raw_font.to_string(),
            is_bold,
            is_italic,
            fixed_height: if ts.height.is_finite() && ts.height >= 0.0 { ts.height } else { 0.0 },
            width_factor: if ts.width_factor.is_finite() && ts.width_factor > 0.05 { ts.width_factor } else { 1.0 },
            oblique_angle_deg: if ts.oblique_angle.is_finite() { ts.oblique_angle.to_degrees() } else { 0.0 },
        });
    }
    let mut dim_styles = styles::seed_default_dim_styles();
    for ds in doc.dim_styles.iter() {
        let name = ds.name.trim();
        if name.is_empty() { continue; }
        let (prefix, suffix) = styles::parse_dimpost(&ds.dimpost);
        let blk_lower = ds.dimblk_name.trim().to_ascii_lowercase();
        let arrow_type = if ds.dimtsz > 0.0 || blk_lower.contains("arch") || blk_lower.contains("tick") {
            DimArrowType::ArchitecturalTick
        } else if blk_lower.contains("closedblank") || blk_lower.contains("blank") && blk_lower.contains("closed") {
            DimArrowType::ClosedBlank
        } else if blk_lower.contains("open90") || blk_lower.contains("rightangle") {
            DimArrowType::Open90
        } else if blk_lower.contains("open") {
            DimArrowType::Open30
        } else if blk_lower.contains("oblique") {
            DimArrowType::Oblique
        } else if blk_lower.contains("dotblank") {
            DimArrowType::DotBlank
        } else if blk_lower.contains("origin") {
            DimArrowType::OriginIndicator
        } else if blk_lower.contains("dot") {
            DimArrowType::Dot
        } else if blk_lower.contains("none") {
            DimArrowType::None
        } else {
            DimArrowType::ClosedFilled
        };
        let dim_line_color = ds.dimclrd_true_color.map(|c| acad_color_to_argb(c, 0xFFFFFFFF)).or_else(|| {
            if ds.dimclrd > 0 && ds.dimclrd < 256 { Some(acad_color_to_argb(Color::Index(ds.dimclrd as u8), 0xFFFFFFFF)) } else { None }
        });
        let ext_line_color = ds.dimclre_true_color.map(|c| acad_color_to_argb(c, 0xFFFFFFFF)).or_else(|| {
            if ds.dimclre > 0 && ds.dimclre < 256 { Some(acad_color_to_argb(Color::Index(ds.dimclre as u8), 0xFFFFFFFF)) } else { None }
        });
        let text_color = ds.dimclrt_true_color.map(|c| acad_color_to_argb(c, 0xFFFFFFFF)).or_else(|| {
            if ds.dimclrt > 0 && ds.dimclrt < 256 { Some(acad_color_to_argb(Color::Index(ds.dimclrt as u8), 0xFFFFFFFF)) } else { None }
        });
        let ts_name = if !ds.dimtxsty.trim().is_empty() && text_styles.contains_key(ds.dimtxsty.trim()) {
            ds.dimtxsty.trim().to_string()
        } else {
            "Standard".to_string()
        };
        let linked_ts = text_styles.get(&ts_name).cloned().unwrap_or_else(CadTextStyle::standard);
        dim_styles.insert(name.to_string(), CadDimStyle {
            name: name.to_string(),
            dim_line_color,
            ext_line_color,
            ext_line_extend: if ds.dimexe.is_finite() && ds.dimexe >= 0.0 { ds.dimexe } else { 0.625 },
            ext_line_offset: if ds.dimexo.is_finite() && ds.dimexo >= 0.0 { ds.dimexo } else { 0.625 },
            suppress_ext_1: ds.dimse1,
            suppress_ext_2: ds.dimse2,
            arrow_type,
            arrow_size: if ds.dimasz.is_finite() && ds.dimasz >= 0.0 { ds.dimasz } else { 1.25 },
            text_style: ts_name,
            font_name: linked_ts.font_name,
            text_bold: linked_ts.is_bold,
            text_italic: linked_ts.is_italic,
            text_color,
            text_height: if ds.dimtxt.is_finite() && ds.dimtxt > 0.0 { ds.dimtxt } else { 2.5 },
            text_placement_v: match ds.dimtad {
                0 => DimTextVertical::Centered,
                2 => DimTextVertical::Outside,
                4 => DimTextVertical::Below,
                _ => DimTextVertical::Above,
            },
            text_aligned: !ds.dimtih,
            text_gap: if ds.dimgap.is_finite() && ds.dimgap >= 0.0 { ds.dimgap } else { 0.625 },
            overall_scale: if ds.dimscale.is_finite() && ds.dimscale > 0.0001 { ds.dimscale } else { 1.0 },
            precision: ds.dimdec.clamp(0, 4) as u8,
            prefix,
            suffix,
            scale_factor: if ds.dimlfac.is_finite() && ds.dimlfac.abs() > 1e-6 { ds.dimlfac } else { 1.0 },
            suppress_trailing_zeros: (ds.dimzin & 8) != 0,
            angular_precision: ds.dimadec.clamp(0, 4) as u8,
        });
    }

    let summary = FileIoSummary {
        path: path.to_string(),
        format: if is_dwg { "DWG".into() } else { "DXF".into() },
        entities_count: entities.len() as u32,
        layers_count: layers.len() as u32,
        warnings,
    };

    Ok((layers, entities, blocks, text_styles, dim_styles, summary, dim_defaults))
}

fn median(vals: &mut Vec<f64>) -> Option<f64> {
    vals.retain(|v| v.is_finite() && *v > 0.0);
    if vals.is_empty() {
        return None;
    }
    vals.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
    let mid = vals.len() / 2;
    if vals.len() % 2 == 1 {
        Some(vals[mid])
    } else {
        Some(0.5 * (vals[mid - 1] + vals[mid]))
    }
}

fn compute_imported_dim_defaults(doc: &CadDocument, entities: &[Entity2D]) -> ImportedDimDefaults {

    let mut dim_heights: Vec<f64> = entities
        .iter()
        .filter_map(|e| match &e.geometry {
            EntityGeometry::Dimension {
                text_height,
                block_cache,
                ..
            } => block_cache
                .as_ref()
                .and_then(|c| c.label.as_ref())
                .map(|l| l.height)
                .or(Some(*text_height)),
            _ => None,
        })
        .collect();
    let mut text_heights: Vec<f64> = entities
        .iter()
        .filter_map(|e| match &e.geometry {
            EntityGeometry::Dimension { text_height, .. } => Some(*text_height),
            EntityGeometry::Text { height, .. } => Some(*height),
            _ => None,
        })
        .collect();

    let med_dim_h = median(&mut dim_heights);
    let med_any_h = median(&mut text_heights);

    let active_style = doc
        .dim_styles
        .get(&doc.header.current_dimstyle_name)
        .or_else(|| doc.dim_styles.get("Standard"));

    let scale = active_style
        .map(|s| s.dimscale)
        .filter(|s| s.is_finite() && *s > 0.0)
        .or_else(|| {
            let hs = doc.header.dim_scale;
            (hs.is_finite() && hs > 0.0).then_some(hs)
        })
        .unwrap_or(1.0);

    let style_txt = active_style
        .map(|s| s.dimtxt * scale)
        .filter(|v| v.is_finite() && *v > 0.0)
        .or_else(|| {
            let hv = doc.header.dim_text_height * scale;
            (hv.is_finite() && hv > 0.0).then_some(hv)
        });

    // Prefer active DimStyle height unless missing/zero or drastically mismatched vs existing dimension labels
    // (common in meter-scale drawings saved with unconfigured Standard dimstyle).
    let text_height = match (style_txt, med_dim_h, med_any_h) {
        (Some(st), Some(md), _) if st > md * 3.0 || st < md / 3.0 => md,
        (Some(st), _, _) => st,
        (None, Some(md), _) => md,
        (None, None, Some(ma)) => ma,
        (None, None, None) => 2.5,
    };

    let arrow_size = active_style
        .map(|s| s.dimasz * scale)
        .filter(|v| v.is_finite() && *v > 0.0 && (*v <= text_height * 3.0 && *v >= text_height * 0.1))
        .unwrap_or(text_height * 0.5);

    let ext_offset = active_style
        .map(|s| s.dimexo * scale)
        .filter(|v| v.is_finite() && *v >= 0.0 && *v <= text_height * 2.0)
        .unwrap_or(text_height * 0.25);

    ImportedDimDefaults {
        text_height: text_height.max(0.001),
        arrow_size: arrow_size.max(0.001),
        ext_offset: ext_offset.max(0.0),
    }
}

#[derive(Clone, Copy)]
struct Transform2D {
    tx: f64,
    ty: f64,
    sx: f64,
    sy: f64,
    cos_r: f64,
    sin_r: f64,
    rot: f64,
    identity: bool,
}

impl Transform2D {
    fn identity() -> Self {
        Self {
            tx: 0.0,
            ty: 0.0,
            sx: 1.0,
            sy: 1.0,
            cos_r: 1.0,
            sin_r: 0.0,
            rot: 0.0,
            identity: true,
        }
    }

    fn from_dim_base(base: &DimensionBase) -> Self {
        let tx = if base.insertion_point.x.is_finite() {
            base.insertion_point.x
        } else {
            0.0
        };
        let ty = if base.insertion_point.y.is_finite() {
            base.insertion_point.y
        } else {
            0.0
        };
        let sx = if base.insertion_scale.x.is_finite()
            && base.insertion_scale.x.abs() > geometry::EPS
        {
            base.insertion_scale.x
        } else {
            1.0
        };
        let sy = if base.insertion_scale.y.is_finite()
            && base.insertion_scale.y.abs() > geometry::EPS
        {
            base.insertion_scale.y
        } else {
            1.0
        };
        let rot = if base.insertion_rotation.is_finite() {
            base.insertion_rotation
        } else {
            0.0
        };
        let identity = tx.abs() < 1e-12
            && ty.abs() < 1e-12
            && (sx - 1.0).abs() < 1e-12
            && (sy - 1.0).abs() < 1e-12
            && rot.abs() < 1e-12;
        Self {
            tx,
            ty,
            sx,
            sy,
            cos_r: rot.cos(),
            sin_r: rot.sin(),
            rot,
            identity,
        }
    }

    fn apply_pt(&self, x: f64, y: f64) -> Point2D {
        if self.identity {
            return Point2D::new(x, y);
        }
        let vx = x * self.sx;
        let vy = y * self.sy;
        Point2D::new(
            vx * self.cos_r - vy * self.sin_r + self.tx,
            vx * self.sin_r + vy * self.cos_r + self.ty,
        )
    }

    fn apply_radius(&self, r: f64) -> f64 {
        if self.identity {
            r
        } else {
            r * self.sx.abs().max(self.sy.abs())
        }
    }

    fn apply_text_height(&self, h: f64) -> f64 {
        if self.identity {
            h
        } else {
            (h * self.sy.abs()).max(0.001)
        }
    }

    fn apply_angle(&self, a: f64) -> f64 {
        if self.identity {
            geometry::normalize_angle(a)
        } else {
            geometry::normalize_angle(a + self.rot)
        }
    }

    fn apply_arc_angles(&self, start: f64, end: f64) -> (f64, f64) {
        if self.identity {
            return (geometry::normalize_angle(start), geometry::normalize_angle(end));
        }
        let dir = |ang: f64| -> f64 {
            let x = ang.cos() * self.sx;
            let y = ang.sin() * self.sy;
            let rx = x * self.cos_r - y * self.sin_r;
            let ry = x * self.sin_r + y * self.cos_r;
            geometry::normalize_angle(ry.atan2(rx))
        };
        let s = dir(start);
        let e = dir(end);
        if self.sx * self.sy < 0.0 {
            (e, s)
        } else {
            (s, e)
        }
    }
}

fn convert_basic_entity<'a>(
    doc: &CadDocument,
    ent: &'a EntityType,
    xf: &Transform2D,
    parent_ctx: Option<(&'a str, Option<u32>, Option<f32>, Option<LineTypeKind>)>,
) -> Option<(&'a str, Option<u32>, Option<f32>, Option<LineTypeKind>, EntityGeometry)> {
    let resolve_style = |layer: &'a str, color: Color, lw: LineWeight, lt: &str| {
        let on_zero_or_empty = layer.is_empty() || layer == "0";
        let eff_layer = match parent_ctx {
            Some((pl, _, _, _)) if on_zero_or_empty => pl,
            _ => layer,
        };
        let eff_color = match (color, parent_ctx) {
            (Color::ByBlock, Some((_, pc, _, _))) => pc,
            (Color::ByLayer, Some((_, pc, _, _))) if on_zero_or_empty => pc,
            (other, _) => color_override_opt(other),
        };
        let eff_lw = lw_override_opt(lw).or_else(|| parent_ctx.and_then(|(_, _, plw, _)| plw));
        let eff_lt = if lt.eq_ignore_ascii_case("ByBlock") {
            parent_ctx.and_then(|(_, _, _, plt)| plt)
        } else if lt.is_empty() || lt.eq_ignore_ascii_case("ByLayer") {
            if on_zero_or_empty {
                parent_ctx.and_then(|(_, _, _, plt)| plt)
            } else {
                None
            }
        } else {
            linetype_override_opt(lt)
        };
        (eff_layer, eff_color, eff_lw, eff_lt)
    };

    match ent {
        EntityType::Line(l) => {
            let (layer, col, lw, lt) = resolve_style(
                l.common.layer.as_str(),
                l.common.color,
                l.common.line_weight,
                l.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Line {
                    start: xf.apply_pt(l.start.x, l.start.y),
                    end: xf.apply_pt(l.end.x, l.end.y),
                },
            ))
        }
        EntityType::Circle(c) => {
            let r = xf.apply_radius(c.radius);
            if r <= geometry::EPS {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                c.common.layer.as_str(),
                c.common.color,
                c.common.line_weight,
                c.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Circle {
                    center: xf.apply_pt(c.center.x, c.center.y),
                    radius: r,
                },
            ))
        }
        EntityType::Arc(a) => {
            let r = xf.apply_radius(a.radius);
            if r <= geometry::EPS {
                return None;
            }
            let (s_ang, e_ang) = xf.apply_arc_angles(a.start_angle, a.end_angle);
            let (layer, col, lw, lt) = resolve_style(
                a.common.layer.as_str(),
                a.common.color,
                a.common.line_weight,
                a.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Arc {
                    center: xf.apply_pt(a.center.x, a.center.y),
                    radius: r,
                    start_angle: s_ang,
                    end_angle: e_ang,
                },
            ))
        }
        EntityType::LwPolyline(pl) => {
            let pts: Vec<Point2D> = pl
                .vertices
                .iter()
                .map(|v| xf.apply_pt(v.location.x, v.location.y))
                .collect();
            if pts.len() < 2 {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                pl.common.layer.as_str(),
                pl.common.color,
                pl.common.line_weight,
                pl.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Polyline {
                    points: pts,
                    closed: pl.is_closed,
                },
            ))
        }
        EntityType::Polyline2D(pl) => {
            let pts: Vec<Point2D> = pl
                .vertices
                .iter()
                .map(|v| xf.apply_pt(v.location.x, v.location.y))
                .collect();
            if pts.len() < 2 {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                pl.common.layer.as_str(),
                pl.common.color,
                pl.common.line_weight,
                pl.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Polyline {
                    points: pts,
                    closed: pl.is_closed(),
                },
            ))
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
            let final_h = xf.apply_text_height(parsed.height_override.unwrap_or(base_h).max(0.001));
            let (h_align, v_align) = map_text_alignment(t.horizontal_alignment, t.vertical_alignment);
            let pos_vec = if (h_align != 0 || v_align != 0) && t.alignment_point.is_some() {
                t.alignment_point.unwrap()
            } else {
                t.insertion_point
            };
            if parsed.text.trim().is_empty() || !pos_vec.x.is_finite() || !pos_vec.y.is_finite() {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                t.common.layer.as_str(),
                t.common.color,
                t.common.line_weight,
                t.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Text {
                    position: xf.apply_pt(pos_vec.x, pos_vec.y),
                    content: parsed.text,
                    height: final_h,
                    rotation_rad: xf.apply_angle(t.rotation),
                    h_align,
                    v_align,
                    wrap_width: 0.0,
                    style_name: if t.style.trim().is_empty() { "Standard".to_string() } else { t.style.trim().to_string() },
                    font_name: None,
                    is_bold: None,
                    is_italic: None,
                    width_factor: if t.width_factor.is_finite() && t.width_factor > 0.05 { t.width_factor } else { 1.0 },
                    oblique_angle_deg: if t.oblique_angle.is_finite() { t.oblique_angle.to_degrees() } else { 0.0 },
                },
            ))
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
            let final_h = xf.apply_text_height(parsed.height_override.unwrap_or(base_h).max(0.001));
            let (h_align, v_align) = map_mtext_attachment(m.attachment_point);
            let wrap_w = if m.rectangle_width.is_finite() && m.rectangle_width > 0.0 {
                if xf.identity {
                    m.rectangle_width
                } else {
                    m.rectangle_width * xf.sx.abs()
                }
            } else {
                0.0
            };
            if parsed.text.trim().is_empty()
                || !m.insertion_point.x.is_finite()
                || !m.insertion_point.y.is_finite()
            {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                m.common.layer.as_str(),
                m.common.color,
                m.common.line_weight,
                m.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Text {
                    position: xf.apply_pt(m.insertion_point.x, m.insertion_point.y),
                    content: parsed.text,
                    height: final_h,
                    rotation_rad: xf.apply_angle(m.rotation),
                    h_align,
                    v_align,
                    wrap_width: wrap_w,
                    style_name: if m.style.trim().is_empty() { "Standard".to_string() } else { m.style.trim().to_string() },
                    font_name: None,
                    is_bold: None,
                    is_italic: None,
                    width_factor: 1.0,
                    oblique_angle_deg: 0.0,
                },
            ))
        }
        EntityType::XLine(xl) => {
            let origin = xf.apply_pt(xl.base_point.x, xl.base_point.y);
            let p2 = xf.apply_pt(xl.base_point.x + xl.direction.x, xl.base_point.y + xl.direction.y);
            let dir = geometry::normalize_dir(p2.sub(origin))?;
            if !origin.is_finite() {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                xl.common.layer.as_str(),
                xl.common.color,
                xl.common.line_weight,
                xl.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::XLine {
                    origin,
                    direction: dir,
                },
            ))
        }
        EntityType::Point(pt) => {
            let pos = xf.apply_pt(pt.location.x, pt.location.y);
            if !pos.is_finite() {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                pt.common.layer.as_str(),
                pt.common.color,
                pt.common.line_weight,
                pt.common.linetype.as_str(),
            );
            Some((layer, col, lw, lt, EntityGeometry::Point { position: pos }))
        }
        EntityType::Ellipse(el) => {
            let center = xf.apply_pt(el.center.x, el.center.y);
            let maj_end = xf.apply_pt(el.center.x + el.major_axis.x, el.center.y + el.major_axis.y);
            let major_axis_vec = maj_end.sub(center);
            if !center.is_finite()
                || !major_axis_vec.is_finite()
                || major_axis_vec.len() <= geometry::EPS
                || !el.minor_axis_ratio.is_finite()
                || el.minor_axis_ratio <= geometry::EPS
            {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                el.common.layer.as_str(),
                el.common.color,
                el.common.line_weight,
                el.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Ellipse {
                    center,
                    major_axis_vec,
                    minor_ratio: el.minor_axis_ratio,
                    start_angle: el.start_parameter,
                    end_angle: el.end_parameter,
                },
            ))
        }
        EntityType::Spline(sp) => {
            let raw_pts = if sp.fit_points.len() >= 2 {
                &sp.fit_points
            } else if sp.control_points.len() >= 2 {
                &sp.control_points
            } else {
                return None;
            };
            let fit_points: Vec<Point2D> = raw_pts
                .iter()
                .map(|p| xf.apply_pt(p.x, p.y))
                .filter(|p| p.is_finite())
                .collect();
            if fit_points.len() < 2 {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                sp.common.layer.as_str(),
                sp.common.color,
                sp.common.line_weight,
                sp.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Spline {
                    fit_points,
                    closed: sp.flags.closed,
                },
            ))
        }
        EntityType::Hatch(h) => {
            let mut loops: Vec<(bool, f64, Vec<Point2D>)> = Vec::new();
            for path in &h.paths {
                let pts = sample_hatch_boundary_path(path, xf);
                if pts.len() >= 3 {
                    let area = crate::hatch::signed_area(&pts).abs();
                    if area > 1e-6 {
                        loops.push((path.flags.is_external(), area, pts));
                    }
                }
            }
            if loops.is_empty() {
                return None;
            }
            // Prefer explicit external loop with largest area; otherwise largest loop overall.
            loops.sort_by(|a, b| {
                b.0.cmp(&a.0)
                    .then_with(|| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal))
            });
            let outer_loop = loops.remove(0).2;
            let islands: Vec<Vec<Point2D>> = loops.into_iter().map(|(_, _, pts)| pts).collect();
            let pattern = HatchPattern::from_acad_name(&h.pattern.name, h.is_solid);
            let scale = if h.pattern_scale.is_finite() && h.pattern_scale > 1e-5 {
                h.pattern_scale
            } else {
                1.0
            };
            let angle_deg = if h.pattern_angle.is_finite() {
                h.pattern_angle.to_degrees().rem_euclid(360.0)
            } else {
                0.0
            };
            let (layer, col, lw, lt) = resolve_style(
                h.common.layer.as_str(),
                h.common.color,
                h.common.line_weight,
                h.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::Hatch {
                    outer_loop,
                    islands,
                    pattern,
                    scale,
                    angle_deg,
                },
            ))
        }
        EntityType::RasterImage(ri) => {
            let path = if !ri.file_path.trim().is_empty() {
                ri.file_path.trim().to_string()
            } else if let Some(dh) = ri.definition_handle {
                match doc.objects.get(&dh) {
                    Some(acadrust::objects::ObjectType::ImageDefinition(def)) => {
                        def.file_name.trim().to_string()
                    }
                    _ => String::new(),
                }
            } else {
                String::new()
            };
            let w_px_f = ri.size.x.max(1.0);
            let h_px_f = ri.size.y.max(1.0);
            let ins = xf.apply_pt(ri.insertion_point.x, ri.insertion_point.y);
            let br_raw = Point2D::new(
                ri.insertion_point.x + ri.u_vector.x * w_px_f,
                ri.insertion_point.y + ri.u_vector.y * w_px_f,
            );
            let tl_raw = Point2D::new(
                ri.insertion_point.x + ri.v_vector.x * h_px_f,
                ri.insertion_point.y + ri.v_vector.y * h_px_f,
            );
            let br = xf.apply_pt(br_raw.x, br_raw.y);
            let tl = xf.apply_pt(tl_raw.x, tl_raw.y);
            let u_vec = br.sub(ins);
            let v_vec = tl.sub(ins);
            if !ins.is_finite() || !u_vec.is_finite() || !v_vec.is_finite()
                || u_vec.len() <= geometry::EPS || v_vec.len() <= geometry::EPS
            {
                return None;
            }
            let (layer, col, lw, lt) = resolve_style(
                ri.common.layer.as_str(),
                ri.common.color,
                ri.common.line_weight,
                ri.common.linetype.as_str(),
            );
            let fade = (ri.fade.min(90) as f32) / 100.0;
            let show_image = ri
                .flags
                .contains(acadrust::entities::ImageDisplayFlags::SHOW_IMAGE);
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::RasterImage {
                    image_path: path,
                    insertion: ins,
                    u_vec,
                    v_vec,
                    width_px: w_px_f.round().max(1.0) as u32,
                    height_px: h_px_f.round().max(1.0) as u32,
                    fade,
                    show_image,
                    show_border: true,
                    draw_order: -10,
                },
            ))
        }
        EntityType::Insert(ins) => {
            if ins.block_name.trim().is_empty() || ins.block_name.starts_with('*') {
                return None;
            }
            let pos = xf.apply_pt(ins.insert_point.x, ins.insert_point.y);
            if !pos.is_finite() {
                return None;
            }
            let sx = if ins.x_scale().is_finite() && ins.x_scale().abs() > 1e-6 {
                ins.x_scale() * xf.sx
            } else {
                xf.sx
            };
            let sy = if ins.y_scale().is_finite() && ins.y_scale().abs() > 1e-6 {
                ins.y_scale() * xf.sy
            } else {
                xf.sy
            };
            let rot = xf.apply_angle(ins.rotation);
            let (layer, col, lw, lt) = resolve_style(
                ins.common.layer.as_str(),
                ins.common.color,
                ins.common.line_weight,
                ins.common.linetype.as_str(),
            );
            Some((
                layer,
                col,
                lw,
                lt,
                EntityGeometry::BlockReference {
                    block_name: ins.block_name.clone(),
                    insert: pos,
                    scale_x: sx,
                    scale_y: sy,
                    rotation_rad: rot,
                },
            ))
        }
        _ => None,
    }
}

fn sample_hatch_boundary_path(path: &BoundaryPath, xf: &Transform2D) -> Vec<Point2D> {
    let mut pts: Vec<Point2D> = Vec::new();
    let push_pt = |out: &mut Vec<Point2D>, p: Point2D| {
        if p.is_finite() && out.last().is_none_or(|prev| prev.dist(p) > 1e-5) {
            out.push(p);
        }
    };
    for edge in &path.edges {
        match edge {
            BoundaryEdge::Polyline(pe) => {
                for v in &pe.vertices {
                    push_pt(&mut pts, xf.apply_pt(v.x, v.y));
                }
            }
            BoundaryEdge::Line(le) => {
                push_pt(&mut pts, xf.apply_pt(le.start.x, le.start.y));
                push_pt(&mut pts, xf.apply_pt(le.end.x, le.end.y));
            }
            BoundaryEdge::CircularArc(ae) => {
                let mut sa = ae.start_angle;
                let mut ea = ae.end_angle;
                if !ae.counter_clockwise {
                    std::mem::swap(&mut sa, &mut ea);
                    sa = -sa;
                    ea = -ea;
                }
                let sweep = geometry::ccw_sweep(sa, ea);
                let steps = ((sweep / (std::f64::consts::PI / 12.0)).ceil() as usize).clamp(4, 48);
                for i in 0..=steps {
                    let a = sa + sweep * (i as f64) / (steps as f64);
                    let x = ae.center.x + ae.radius * a.cos();
                    let y = ae.center.y + ae.radius * a.sin();
                    push_pt(&mut pts, xf.apply_pt(x, y));
                }
            }
            BoundaryEdge::EllipticArc(ee) => {
                let mut sa = ee.start_angle;
                let mut ea = ee.end_angle;
                if !ee.counter_clockwise {
                    std::mem::swap(&mut sa, &mut ea);
                    sa = -sa;
                    ea = -ea;
                }
                let sweep = geometry::ccw_sweep(sa, ea);
                let c = Point2D::new(ee.center.x, ee.center.y);
                let maj = Point2D::new(ee.major_axis_endpoint.x, ee.major_axis_endpoint.y);
                let steps = 24usize;
                for i in 0..=steps {
                    let t = sa + sweep * (i as f64) / (steps as f64);
                    let p = geometry::ellipse_point(c, maj, ee.minor_axis_ratio, t);
                    push_pt(&mut pts, xf.apply_pt(p.x, p.y));
                }
            }
            BoundaryEdge::Spline(se) => {
                let raw = if se.fit_points.len() >= 2 {
                    &se.fit_points
                } else {
                    &se.control_points
                        .iter()
                        .map(|v| Vector2::new(v.x, v.y))
                        .collect::<Vec<_>>()
                };
                for v in raw {
                    push_pt(&mut pts, xf.apply_pt(v.x, v.y));
                }
            }
        }
    }
    if pts.len() >= 2 && pts.first().unwrap().dist(*pts.last().unwrap()) <= 1e-5 {
        pts.pop();
    }
    pts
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

fn linetype_override_opt(lt: &str) -> Option<LineTypeKind> {
    let trimmed = lt.trim();
    if trimmed.is_empty()
        || trimmed.eq_ignore_ascii_case("ByLayer")
        || trimmed.eq_ignore_ascii_case("ByBlock")
    {
        None
    } else {
        Some(LineTypeKind::from_acad_name(trimmed))
    }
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
        TextVerticalAlignment::Baseline => 0,
        TextVerticalAlignment::Middle => 1,
        TextVerticalAlignment::Top => 2,
        TextVerticalAlignment::Bottom => 3,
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
        AttachmentPoint::BottomLeft => (0, 3),
        AttachmentPoint::BottomCenter => (1, 3),
        AttachmentPoint::BottomRight => (2, 3),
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

/// Write strictly-2D entities, layers, and block definitions to `.dxf` or `.dwg` (R13–2018) via `acadrust`.
pub fn write_cad_file(
    path: &str,
    layers: &[Layer],
    entities: &[Entity2D],
    blocks: &BTreeMap<String, BlockDefinition>,
    text_styles: &BTreeMap<String, CadTextStyle>,
    dim_styles: &BTreeMap<String, CadDimStyle>,
    version: CadFileVersion,
    force_dxf: bool,
) -> Result<FileIoSummary, CadError> {
    let dxf_ver = to_dxf_version(version);
    let mut doc = CadDocument::with_version(dxf_ver);

    // Ensure standard CAD linetypes exist in the document table before assigning them to layers.
    register_standard_linetypes(&mut doc);

    // Export TextStyles and record their handles so DimStyles can link via DIMTXSTY (group 340).
    let mut text_style_handles: HashMap<String, acadrust::Handle> = HashMap::new();
    for ts in text_styles.values() {
        let mut flags = 34i32;
        if ts.is_bold { flags |= 0x02000000; }
        if ts.is_italic { flags |= 0x01000000; }
        if let Some(existing) = doc.text_styles.get_mut(&ts.name) {
            existing.true_type_font = ts.font_name.clone();
            existing.font_file = ts.font_name.clone();
            existing.true_type_font_flags = flags;
            existing.height = ts.fixed_height;
            existing.width_factor = ts.width_factor;
            existing.oblique_angle = ts.oblique_angle_deg.to_radians();
            text_style_handles.insert(ts.name.clone(), existing.handle);
        } else {
            let mut ats = AcadTextStyle::new(ts.name.clone());
            ats.handle = doc.allocate_handle();
            ats.true_type_font = ts.font_name.clone();
            ats.font_file = ts.font_name.clone();
            ats.true_type_font_flags = flags;
            ats.height = ts.fixed_height;
            ats.width_factor = ts.width_factor;
            ats.oblique_angle = ts.oblique_angle_deg.to_radians();
            let h = ats.handle;
            let _ = doc.text_styles.add(ats);
            text_style_handles.insert(ts.name.clone(), h);
        }
    }

    // Export DimStyles (sync direct font/bold/italic with linked TextStyle so dimtxsty_handle stays valid)
    for ds in dim_styles.values() {
        let mut ts_name = if ds.text_style.trim().is_empty() {
            "Standard".to_string()
        } else {
            ds.text_style.trim().to_string()
        };
        let mut flags = 34i32;
        if ds.text_bold { flags |= 0x02000000; }
        if ds.text_italic { flags |= 0x01000000; }
        let want_font = if ds.font_name.trim().is_empty() {
            "OSIFont"
        } else {
            ds.font_name.trim()
        };
        // If the DimStyle's font differs from its linked TextStyle, synthesize/update a dedicated DimStyle font entry
        // so we don't clobber "Standard" for unrelated Text entities.
        let needs_dedicated = if let Some(existing_ts) = doc.text_styles.get(&ts_name) {
            existing_ts.true_type_font != want_font || existing_ts.true_type_font_flags != flags
        } else {
            true
        };
        if needs_dedicated && ts_name.eq_ignore_ascii_case("Standard") {
            let synth = format!("_DIM_{}", ds.name.trim().replace(' ', "_"));
            if let Some(existing) = doc.text_styles.get_mut(&synth) {
                existing.true_type_font = want_font.to_string();
                existing.font_file = want_font.to_string();
                existing.true_type_font_flags = flags;
                text_style_handles.insert(synth.clone(), existing.handle);
            } else {
                let mut ats = AcadTextStyle::new(synth.clone());
                ats.handle = doc.allocate_handle();
                ats.true_type_font = want_font.to_string();
                ats.font_file = want_font.to_string();
                ats.true_type_font_flags = flags;
                let h = ats.handle;
                let _ = doc.text_styles.add(ats);
                text_style_handles.insert(synth.clone(), h);
            }
            ts_name = synth;
        } else if let Some(existing) = doc.text_styles.get_mut(&ts_name) {
            existing.true_type_font = want_font.to_string();
            existing.font_file = want_font.to_string();
            existing.true_type_font_flags = flags;
            text_style_handles.insert(ts_name.clone(), existing.handle);
        }

        let ts_handle = text_style_handles
            .get(&ts_name)
            .copied()
            .or_else(|| text_style_handles.get("Standard").copied());
        let apply_ds = |ads: &mut AcadDimStyle| {
            ads.dimexe = ds.ext_line_extend;
            ads.dimexo = ds.ext_line_offset;
            ads.dimse1 = ds.suppress_ext_1;
            ads.dimse2 = ds.suppress_ext_2;
            ads.dimasz = ds.arrow_size;
            ads.dimtsz = if ds.arrow_type == DimArrowType::ArchitecturalTick { ds.arrow_size } else { 0.0 };
            ads.dimblk_name = match ds.arrow_type {
                DimArrowType::ClosedFilled => String::new(),
                DimArrowType::ClosedBlank => "_CLOSEDBLANK".to_string(),
                DimArrowType::Open30 => "_OPEN30".to_string(),
                DimArrowType::Open90 => "_OPEN90".to_string(),
                DimArrowType::ArchitecturalTick => "_ARCHTICK".to_string(),
                DimArrowType::Oblique => "_OBLIQUE".to_string(),
                DimArrowType::Dot => "_DOT".to_string(),
                DimArrowType::DotBlank => "_DOTBLANK".to_string(),
                DimArrowType::OriginIndicator => "_ORIGIN".to_string(),
                DimArrowType::None => "_NONE".to_string(),
            };
            ads.dimtxsty = ts_name.clone();
            if let Some(h) = ts_handle {
                ads.dimtxsty_handle = h;
            }
            ads.dimtxt = ds.text_height;
            ads.dimtad = match ds.text_placement_v {
                DimTextVertical::Centered => 0,
                DimTextVertical::Above => 1,
                DimTextVertical::Outside => 2,
                DimTextVertical::Below => 4,
            };
            ads.dimtih = !ds.text_aligned;
            ads.dimtoh = !ds.text_aligned;
            ads.dimgap = ds.text_gap;
            ads.dimscale = ds.overall_scale;
            ads.dimdec = ds.precision as i16;
            ads.dimpost = styles::format_dimpost(&ds.prefix, &ds.suffix);
            ads.dimlfac = ds.scale_factor;
            ads.dimzin = if ds.suppress_trailing_zeros { 8 } else { 0 };
            ads.dimadec = ds.angular_precision as i16;
            if let Some(c) = ds.dim_line_color {
                ads.dimclrd_true_color = Some(argb_to_acad_color(c));
            }
            if let Some(c) = ds.ext_line_color {
                ads.dimclre_true_color = Some(argb_to_acad_color(c));
            }
            if let Some(c) = ds.text_color {
                ads.dimclrt_true_color = Some(argb_to_acad_color(c));
            }
        };
        if let Some(existing) = doc.dim_styles.get_mut(&ds.name) {
            apply_ds(existing);
        } else {
            let mut ads = AcadDimStyle::new(ds.name.clone());
            ads.handle = doc.allocate_handle();
            apply_ds(&mut ads);
            let _ = doc.dim_styles.add(ads);
        }
    }

    let mut layer_id_to_name: HashMap<u32, String> = HashMap::new();
    for l in layers {
        layer_id_to_name.insert(l.id, l.name.clone());
        if l.name == "0" {
            if let Some(al0) = doc.layers.get_mut("0") {
                al0.color = argb_to_acad_color(l.color_argb);
                al0.line_weight = mm_to_acad_lw(l.lineweight_mm);
                al0.line_type = l.linetype.as_acad_name().to_string();
                if !l.visible {
                    al0.turn_off();
                } else {
                    al0.turn_on();
                }
                if l.locked {
                    al0.lock();
                } else {
                    al0.unlock();
                }
            }
            continue;
        }
        let mut al = AcadLayer::new(l.name.clone());
        al.color = argb_to_acad_color(l.color_argb);
        al.line_weight = mm_to_acad_lw(l.lineweight_mm);
        al.line_type = l.linetype.as_acad_name().to_string();
        if !l.visible {
            al.turn_off();
        }
        if l.locked {
            al.lock();
        }
        let _ = doc.layers.add(al);
    }

    // Export user-defined block records and their normalized child entities.
    for (bname, bdef) in blocks {
        if bname.trim().is_empty() || bname.starts_with('*') || doc.block_records.get(bname).is_some() {
            continue;
        }
        let br_handle = doc.allocate_handle();
        let blk_handle = doc.allocate_handle();
        let end_handle = doc.allocate_handle();
        let mut record = BlockRecord::new(bname.clone());
        record.handle = br_handle;
        record.block_entity_handle = blk_handle;
        record.block_end_handle = end_handle;
        record.base_point = Vector3::new(bdef.base_point.x, bdef.base_point.y, 0.0);
        let _ = doc.block_records.add(record);

        let mut blk = AcadBlock::new(bname.clone(), Vector3::new(bdef.base_point.x, bdef.base_point.y, 0.0));
        blk.common.handle = blk_handle;
        blk.common.owner_handle = br_handle;
        let _ = doc.add_entity(EntityType::Block(blk));

        for ce in &bdef.entities {
            let mut acad_child = entity_to_acad(ce, &layer_id_to_name);
            acad_child.common_mut().owner_handle = br_handle;
            let _ = doc.add_entity(acad_child);
        }

        let mut end_blk = AcadBlockEnd::new();
        end_blk.common.handle = end_handle;
        end_blk.common.owner_handle = br_handle;
        let _ = doc.add_entity(EntityType::BlockEnd(end_blk));
    }

    for e in entities {
        if let EntityGeometry::Leader {
            points,
            landing_length,
            text,
            text_height,
            text_placement,
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
            ..
        } = &e.geometry
        {
            if points.len() >= 2 {
                let apply_leader_common = |common: &mut EntityCommon, ent: &Entity2D| {
                    if let Some(name) = layer_id_to_name.get(&ent.layer_id) {
                        common.layer = name.clone();
                    }
                    if let Some(col) = ent.color_override {
                        common.color = argb_to_acad_color(col);
                    }
                    if let Some(lw) = ent.lineweight_override {
                        common.line_weight = mm_to_acad_lw(lw);
                    }
                    if let Some(lt) = ent.linetype_override {
                        common.linetype = lt.as_acad_name().to_string();
                    }
                };
                let mut ann_handle = acadrust::types::Handle::NULL;
                if !text.trim().is_empty() {
                    if let Some((_, text_pos, h_align, v_align)) =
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
                        let mut mt = AcadMText::new();
                        mt.value = text.replace('\n', "\\P");
                        mt.insertion_point = Vector3::new(text_pos.x, text_pos.y, 0.0);
                        mt.height = (*text_height).max(0.01);
                        mt.attachment_point = match (v_align, h_align) {
                            (2, 0) => AttachmentPoint::TopLeft,
                            (2, 1) => AttachmentPoint::TopCenter,
                            (2, 2) => AttachmentPoint::TopRight,
                            (3 | 0, 0) => AttachmentPoint::BottomLeft,
                            (3 | 0, 1) => AttachmentPoint::BottomCenter,
                            (3 | 0, 2) => AttachmentPoint::BottomRight,
                            (_, 0) => AttachmentPoint::MiddleLeft,
                            (_, 1) => AttachmentPoint::MiddleCenter,
                            _ => AttachmentPoint::MiddleRight,
                        };
                        apply_leader_common(&mut mt.common, e);
                        if let Ok(h) = doc.add_entity(EntityType::MText(Box::new(mt))) {
                            ann_handle = h;
                        }
                    }
                }
                let mut ld = AcadLeader::new();
                ld.arrow_enabled = true;
                ld.path_type = LeaderPathType::StraightLine;
                ld.creation_type = if ann_handle.is_null() {
                    LeaderCreationType::NoAnnotation
                } else {
                    LeaderCreationType::WithText
                };
                let mut out_pts: Vec<Vector3> =
                    points.iter().map(|p| Vector3::new(p.x, p.y, 0.0)).collect();
                if *landing_length > geometry::EPS {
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
                        if points.last().unwrap().dist(dogleg_end) > geometry::EPS {
                            out_pts.push(Vector3::new(dogleg_end.x, dogleg_end.y, 0.0));
                        }
                    }
                }
                ld.hookline_enabled = *landing_length > geometry::EPS;
                ld.hookline_direction = HooklineDirection::Same;
                ld.text_height = (*text_height).max(0.01);
                ld.vertices = out_pts;
                ld.annotation_handle = ann_handle;
                apply_leader_common(&mut ld.common, e);
                doc.add_entity(EntityType::Leader(ld)).map_err(|err| CadError::Format {
                    reason: format!("Failed to add Leader to CAD document: {err}"),
                })?;
                continue;
            }
        }
        if let EntityGeometry::RasterImage {
            image_path,
            insertion,
            u_vec,
            v_vec,
            width_px,
            height_px,
            fade,
            show_image,
            ..
        } = &e.geometry
        {
            let w_px = (*width_px).max(1);
            let h_px = (*height_px).max(1);
            let def_h = doc.allocate_handle();
            let reactor_h = doc.allocate_handle();
            let mut img_def = acadrust::objects::ImageDefinition::with_dimensions(
                image_path.clone(),
                w_px,
                h_px,
            );
            img_def.handle = def_h;
            img_def.is_loaded = true;
            img_def.pixel_size = (
                (u_vec.len() / w_px as f64).max(1e-6),
                (v_vec.len() / h_px as f64).max(1e-6),
            );
            img_def.reactors.push(reactor_h);
            let mut ri = acadrust::entities::RasterImage::new(
                image_path,
                Vector3::new(insertion.x, insertion.y, 0.0),
                w_px as f64,
                h_px as f64,
            );
            ri.u_vector = Vector3::new(u_vec.x / w_px as f64, u_vec.y / w_px as f64, 0.0);
            ri.v_vector = Vector3::new(v_vec.x / h_px as f64, v_vec.y / h_px as f64, 0.0);
            ri.fade = (fade * 100.0).round().clamp(0.0, 90.0) as u8;
            ri.flags = if *show_image {
                acadrust::entities::ImageDisplayFlags::SHOW_IMAGE
                    | acadrust::entities::ImageDisplayFlags::SHOW_NOT_ALIGNED
            } else {
                acadrust::entities::ImageDisplayFlags::SHOW_NOT_ALIGNED
            };
            ri.definition_handle = Some(def_h);
            ri.definition_reactor_handle = Some(reactor_h);
            ri.file_path = image_path.clone();
            if let Some(name) = layer_id_to_name.get(&e.layer_id) {
                ri.common.layer = name.clone();
            }
            if let Some(col) = e.color_override {
                ri.common.color = argb_to_acad_color(col);
            }
            if let Some(lw) = e.lineweight_override {
                ri.common.line_weight = mm_to_acad_lw(lw);
            }
            if let Some(lt) = e.linetype_override {
                ri.common.linetype = lt.as_acad_name().to_string();
            }
            let img_h = doc.add_entity(EntityType::RasterImage(ri)).map_err(|err| CadError::Format {
                reason: format!("Failed to add RasterImage to CAD document: {err}"),
            })?;
            let reactor = acadrust::objects::ImageDefinitionReactor {
                handle: reactor_h,
                owner: def_h,
                image_handle: img_h,
            };
            doc.objects.insert(
                def_h,
                acadrust::objects::ObjectType::ImageDefinition(img_def),
            );
            doc.objects.insert(
                reactor_h,
                acadrust::objects::ObjectType::ImageDefinitionReactor(reactor),
            );
            continue;
        }
        let acad_ent = entity_to_acad(e, &layer_id_to_name);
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

fn entity_to_acad(e: &Entity2D, layer_id_to_name: &HashMap<u32, String>) -> EntityType {
    let apply_common = |common: &mut EntityCommon, ent: &Entity2D| {
        if let Some(name) = layer_id_to_name.get(&ent.layer_id) {
            common.layer = name.clone();
        }
        if let Some(col) = ent.color_override {
            common.color = argb_to_acad_color(col);
        }
        if let Some(lw) = ent.lineweight_override {
            common.line_weight = mm_to_acad_lw(lw);
        }
        if let Some(lt) = ent.linetype_override {
            common.linetype = lt.as_acad_name().to_string();
        }
    };

    match &e.geometry {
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
            style_name,
            width_factor,
            oblique_angle_deg,
            ..
        } => {
            let mut t = AcadText::new();
            t.insertion_point = Vector3::new(position.x, position.y, 0.0);
            t.value = content.clone();
            t.height = *height;
            t.rotation = *rotation_rad;
            t.style = style_name.clone();
            t.width_factor = *width_factor;
            t.oblique_angle = oblique_angle_deg.to_radians();
            apply_common(&mut t.common, e);
            EntityType::Text(t)
        }
        EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override,
            text_height,
            angular,
            dim_style_name,
            ..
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
                let v = Vector3::new(ang.vertex.x, ang.vertex.y, 0.0);
                let a1 = Vector3::new(ang.arm1.x, ang.arm1.y, 0.0);
                let a2 = Vector3::new(ang.arm2.x, ang.arm2.y, 0.0);
                let arc_pt = Vector3::new(ang.arc_point.x, ang.arc_point.y, 0.0);
                if ang.two_line {
                    let mut d = DimensionAngular2Ln::new(v, a1, a2);
                    d.dimension_arc = arc_pt;
                    if let Some(c) = comp {
                        d.base.actual_measurement = c.sweep_angle;
                    }
                    d.base.user_text = text_override.clone();
                    d.base.style_name = dim_style_name.clone();
                    apply_common(&mut d.base.common, e);
                    EntityType::Dimension(Box::new(AcadDimension::Angular2Ln(d)))
                } else {
                    let mut d = DimensionAngular3Pt::new(v, a1, a2);
                    d.definition_point = arc_pt;
                    if let Some(c) = comp {
                        d.base.actual_measurement = c.sweep_angle;
                    }
                    d.base.user_text = text_override.clone();
                    d.base.style_name = dim_style_name.clone();
                    apply_common(&mut d.base.common, e);
                    EntityType::Dimension(Box::new(AcadDimension::Angular3Pt(d)))
                }
            } else if *aligned {
                let mut d = DimensionAligned::new(
                    Vector3::new(p1.x, p1.y, 0.0),
                    Vector3::new(p2.x, p2.y, 0.0),
                );
                d.definition_point = Vector3::new(dim_line_point.x, dim_line_point.y, 0.0);
                d.base.user_text = text_override.clone();
                    d.base.style_name = dim_style_name.clone();
                apply_common(&mut d.base.common, e);
                EntityType::Dimension(Box::new(AcadDimension::Aligned(d)))
            } else {
                let mut d = DimensionLinear::new(
                    Vector3::new(p1.x, p1.y, 0.0),
                    Vector3::new(p2.x, p2.y, 0.0),
                );
                d.definition_point = Vector3::new(dim_line_point.x, dim_line_point.y, 0.0);
                d.base.user_text = text_override.clone();
                    d.base.style_name = dim_style_name.clone();
                apply_common(&mut d.base.common, e);
                EntityType::Dimension(Box::new(AcadDimension::Linear(d)))
            }
        }
        EntityGeometry::XLine { origin, direction } => {
            let mut xl = AcadXLine::new(
                Vector3::new(origin.x, origin.y, 0.0),
                Vector3::new(direction.x, direction.y, 0.0),
            );
            apply_common(&mut xl.common, e);
            EntityType::XLine(xl)
        }
        EntityGeometry::Point { position } => {
            let mut pt = AcadPoint::from_coords(position.x, position.y, 0.0);
            apply_common(&mut pt.common, e);
            EntityType::Point(pt)
        }
        EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio,
            start_angle,
            end_angle,
        } => {
            let mut el = AcadEllipse::from_center_axes(
                Vector3::new(center.x, center.y, 0.0),
                Vector3::new(major_axis_vec.x, major_axis_vec.y, 0.0),
                *minor_ratio,
            );
            el.start_parameter = *start_angle;
            el.end_parameter = *end_angle;
            apply_common(&mut el.common, e);
            EntityType::Ellipse(el)
        }
        EntityGeometry::Spline { fit_points, closed } => {
            let mut sp = AcadSpline::new();
            sp.degree = 3;
            sp.flags.planar = true;
            sp.flags.closed = *closed;
            sp.fit_points = fit_points
                .iter()
                .map(|p| Vector3::new(p.x, p.y, 0.0))
                .collect();
            if sp.fit_points.len() >= 2 {
                let cp: Vec<Vector3> = sp.fit_points.clone();
                let n = cp.len();
                let deg = (3usize).min(n - 1);
                sp.degree = deg as i32;
                let knot_count = n + deg + 1;
                let mut knots = Vec::with_capacity(knot_count);
                let interior = knot_count - 2 * (deg + 1);
                for _ in 0..=deg {
                    knots.push(0.0);
                }
                for k in 1..=interior {
                    knots.push((k as f64) / ((interior + 1) as f64));
                }
                for _ in 0..=deg {
                    knots.push(1.0);
                }
                sp.control_points = cp;
                sp.knots = knots;
            }
            apply_common(&mut sp.common, e);
            EntityType::Spline(sp)
        }
        EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale,
            angle_deg,
        } => {
            let mut h = if *pattern == HatchPattern::Solid {
                AcadHatch::solid()
            } else {
                let mut pat = AcadHatchPattern::new(pattern.as_acad_name());
                let ang = angle_deg.to_radians();
                let s = scale.max(0.001);
                let mut pl = HatchPatternLine {
                    angle: ang + std::f64::consts::FRAC_PI_4,
                    base_point: Vector2::ZERO,
                    offset: Vector2::new(
                        -(ang + std::f64::consts::FRAC_PI_4).sin() * 3.175 * s,
                        (ang + std::f64::consts::FRAC_PI_4).cos() * 3.175 * s,
                    ),
                    dash_lengths: Vec::new(),
                };
                if *pattern == HatchPattern::Cross || *pattern == HatchPattern::Ansi37 {
                    let a2 = if *pattern == HatchPattern::Cross {
                        ang
                    } else {
                        ang + 3.0 * std::f64::consts::FRAC_PI_4
                    };
                    let sp_len = if *pattern == HatchPattern::Cross { 5.0 * s } else { 3.175 * s };
                    pl.angle = a2;
                    pl.offset = Vector2::new(-a2.sin() * sp_len, a2.cos() * sp_len);
                    pat.add_line(pl.clone());
                    let a3 = a2 + std::f64::consts::FRAC_PI_2;
                    pat.add_line(HatchPatternLine {
                        angle: a3,
                        base_point: Vector2::ZERO,
                        offset: Vector2::new(-a3.sin() * sp_len, a3.cos() * sp_len),
                        dash_lengths: Vec::new(),
                    });
                } else {
                    pat.add_line(pl);
                }
                let mut hp = AcadHatch::with_pattern(pat);
                hp.pattern_type = HatchPatternType::Predefined;
                hp.pattern_scale = s;
                hp.pattern_angle = ang;
                hp
            };
            if outer_loop.len() >= 3 {
                let mut outer_path = BoundaryPath::external();
                outer_path.add_edge(BoundaryEdge::Polyline(PolylineEdge::new(
                    outer_loop.iter().map(|p| Vector2::new(p.x, p.y)).collect(),
                    true,
                )));
                h.add_path(outer_path);
            }
            for hole in islands {
                if hole.len() >= 3 {
                    let mut hole_path = BoundaryPath::new();
                    hole_path.add_edge(BoundaryEdge::Polyline(PolylineEdge::new(
                        hole.iter().map(|p| Vector2::new(p.x, p.y)).collect(),
                        true,
                    )));
                    h.add_path(hole_path);
                }
            }
            apply_common(&mut h.common, e);
            EntityType::Hatch(Box::new(h))
        }
        EntityGeometry::BlockReference {
            block_name,
            insert,
            scale_x,
            scale_y,
            rotation_rad,
        } => {
            let mut ins = AcadInsert::new(
                block_name.clone(),
                Vector3::new(insert.x, insert.y, 0.0),
            )
            .with_scale(*scale_x, *scale_y, 1.0)
            .with_rotation(*rotation_rad);
            apply_common(&mut ins.common, e);
            EntityType::Insert(ins)
        }
        EntityGeometry::Leader {
            points,
            text_height,
            ..
        } => {
            let mut ld = AcadLeader::new();
            ld.arrow_enabled = true;
            ld.path_type = LeaderPathType::StraightLine;
            ld.creation_type = LeaderCreationType::NoAnnotation;
            ld.hookline_enabled = true;
            ld.hookline_direction = HooklineDirection::Same;
            ld.text_height = (*text_height).max(0.01);
            ld.vertices = points.iter().map(|p| Vector3::new(p.x, p.y, 0.0)).collect();
            apply_common(&mut ld.common, e);
            EntityType::Leader(ld)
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
            ..
        } => {
            let w_px = (*width_px).max(1) as f64;
            let h_px = (*height_px).max(1) as f64;
            let mut ri = acadrust::entities::RasterImage::new(
                image_path,
                Vector3::new(insertion.x, insertion.y, 0.0),
                w_px,
                h_px,
            );
            ri.u_vector = Vector3::new(u_vec.x / w_px, u_vec.y / w_px, 0.0);
            ri.v_vector = Vector3::new(v_vec.x / h_px, v_vec.y / h_px, 0.0);
            ri.fade = (fade * 100.0).round().clamp(0.0, 90.0) as u8;
            ri.flags = if *show_image {
                acadrust::entities::ImageDisplayFlags::SHOW_IMAGE
            } else {
                acadrust::entities::ImageDisplayFlags::NONE
            };
            apply_common(&mut ri.common, e);
            EntityType::RasterImage(ri)
        }
    }
}

fn register_standard_linetypes(doc: &mut CadDocument) {
    if doc.line_types.get("Dashed").is_none() {
        let _ = doc.line_types.add(LineType::dashed());
    }
    if doc.line_types.get("Center").is_none() {
        let mut lt = LineType::new("Center");
        lt.description = "Center ____ _ ____ _ ____".to_string();
        lt.add_element(LineTypeElement::dash(1.25));
        lt.add_element(LineTypeElement::space(0.25));
        lt.add_element(LineTypeElement::dash(0.25));
        lt.add_element(LineTypeElement::space(0.25));
        lt.pattern_length = 2.0;
        let _ = doc.line_types.add(lt);
    }
    if doc.line_types.get("Hidden").is_none() {
        let mut lt = LineType::new("Hidden");
        lt.description = "Hidden __ __ __ __".to_string();
        lt.add_element(LineTypeElement::dash(0.25));
        lt.add_element(LineTypeElement::space(0.125));
        lt.pattern_length = 0.375;
        let _ = doc.line_types.add(lt);
    }
    if doc.line_types.get("DashDot").is_none() {
        let mut lt = LineType::new("DashDot");
        lt.description = "Dash dot __ . __ . __".to_string();
        lt.add_element(LineTypeElement::dash(0.5));
        lt.add_element(LineTypeElement::space(0.25));
        lt.add_element(LineTypeElement::dot());
        lt.add_element(LineTypeElement::space(0.25));
        lt.pattern_length = 1.0;
        let _ = doc.line_types.add(lt);
    }
}
