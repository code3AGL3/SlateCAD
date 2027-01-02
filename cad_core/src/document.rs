use std::collections::{BTreeMap, HashMap, HashSet};

use crate::block::{self, BlockCreateMode, BlockDefinition, BlockSummary};
use crate::entity::{AngularDimData, Entity2D, EntityGeometry, EntityId, EntityProperties};
use crate::geometry;
use crate::hatch::{self, FilledPolygon, HatchBoundary, HatchPattern, HatchPreview};
use crate::io_acad::{self, FileIoSummary};
use crate::layer::{Layer, LineTypeKind};
use crate::modify;
use crate::mtext;
use crate::osnap;
use crate::spatial::SpatialIndex;
use crate::styles::{self, CadDimStyle, CadTextStyle, DimArrowType, DimTextVertical, LeaderTextPlacement};
use crate::types::{
    snap_flags, Bounds2D, CadError, CadFileVersion, Point2D, SnapResult, UnitSystem,
};
use crate::undo::{UndoCommand, UndoStack};

#[allow(clippy::too_many_arguments)]
fn push_seg(
    a: Point2D,
    b: Point2D,
    col: u32,
    w: f32,
    lt: u8,
    eid: EntityId,
    sel: u8,
    segs: &mut Vec<f32>,
    cols: &mut Vec<u32>,
    widths: &mut Vec<f32>,
    lts: &mut Vec<u8>,
    eids: &mut Vec<u64>,
    sels: &mut Vec<u8>,
) {
    segs.push(a.x as f32);
    segs.push(a.y as f32);
    segs.push(b.x as f32);
    segs.push(b.y as f32);
    cols.push(col);
    widths.push(w);
    lts.push(lt);
    eids.push(eid);
    sels.push(sel);
}

#[allow(clippy::too_many_arguments)]
fn push_dim_arrow(
    arrow_type: DimArrowType,
    tip: Point2D,
    dir_into: Point2D,
    arrow_sz: f64,
    dim_line_col: u32,
    width: f32,
    entity_id: EntityId,
    is_sel: bool,
    segs: &mut Vec<f32>,
    cols: &mut Vec<u32>,
    widths: &mut Vec<f32>,
    lts: &mut Vec<u8>,
    eids: &mut Vec<u64>,
    sels: &mut Vec<u8>,
    fills: &mut Vec<FilledPolygon>,
) {
    if arrow_sz <= geometry::EPS {
        return;
    }
    let len = dir_into.len();
    if len <= geometry::EPS {
        return;
    }
    let ux = dir_into.x / len;
    let uy = dir_into.y / len;
    let nx = -uy;
    let ny = ux;
    let sel_flag = u8::from(is_sel);
    let stroke_w = (width * 0.85).max(0.16);
    match arrow_type {
        DimArrowType::ClosedFilled => {
            let hw = arrow_sz / 6.0;
            let b1 = tip.add(ux * arrow_sz + nx * hw, uy * arrow_sz + ny * hw);
            let b2 = tip.add(ux * arrow_sz - nx * hw, uy * arrow_sz - ny * hw);
            fills.push(FilledPolygon {
                entity_id,
                color_argb: dim_line_col,
                selected: is_sel,
                outer: vec![
                    tip.x as f32, tip.y as f32,
                    b1.x as f32, b1.y as f32,
                    b2.x as f32, b2.y as f32,
                ],
                holes: Vec::new(),
            });
        }
        DimArrowType::ClosedBlank => {
            let hw = arrow_sz / 6.0;
            let b1 = tip.add(ux * arrow_sz + nx * hw, uy * arrow_sz + ny * hw);
            let b2 = tip.add(ux * arrow_sz - nx * hw, uy * arrow_sz - ny * hw);
            for (a, b) in [(tip, b1), (b1, b2), (b2, tip)] {
                push_seg(a, b, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
            }
        }
        DimArrowType::Open30 => {
            let hw = arrow_sz * 0.268;
            let b1 = tip.add(ux * arrow_sz + nx * hw, uy * arrow_sz + ny * hw);
            let b2 = tip.add(ux * arrow_sz - nx * hw, uy * arrow_sz - ny * hw);
            for bpt in [b1, b2] {
                push_seg(tip, bpt, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
            }
        }
        DimArrowType::Open90 => {
            let d = arrow_sz * 0.55;
            let b1 = tip.add(ux * d + nx * d, uy * d + ny * d);
            let b2 = tip.add(ux * d - nx * d, uy * d - ny * d);
            for bpt in [b1, b2] {
                push_seg(tip, bpt, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
            }
        }
        DimArrowType::ArchitecturalTick => {
            let half = arrow_sz * 0.55;
            let tx = (ux - uy) * 0.7071 * half;
            let ty = (ux + uy) * 0.7071 * half;
            push_seg(tip.add(-tx, -ty), tip.add(tx, ty), dim_line_col, (width * 1.15).max(0.22), LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
        }
        DimArrowType::Oblique => {
            let half = arrow_sz * 0.65;
            let tx = (ux - uy) * 0.7071 * half;
            let ty = (ux + uy) * 0.7071 * half;
            push_seg(tip.add(-tx, -ty), tip.add(tx, ty), dim_line_col, (width * 0.75).max(0.14), LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
        }
        DimArrowType::Dot => {
            let r = arrow_sz * 0.25;
            let mut outer = Vec::with_capacity(24);
            for k in 0..12 {
                let a = std::f64::consts::TAU * (k as f64) / 12.0;
                outer.push((tip.x + r * a.cos()) as f32);
                outer.push((tip.y + r * a.sin()) as f32);
            }
            fills.push(FilledPolygon {
                entity_id,
                color_argb: dim_line_col,
                selected: is_sel,
                outer,
                holes: Vec::new(),
            });
        }
        DimArrowType::DotBlank => {
            let r = arrow_sz * 0.25;
            let segs_n = 16usize;
            let mut prev = Point2D::new(tip.x + r, tip.y);
            for k in 1..=segs_n {
                let a = std::f64::consts::TAU * (k as f64) / (segs_n as f64);
                let next = Point2D::new(tip.x + r * a.cos(), tip.y + r * a.sin());
                push_seg(prev, next, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
                prev = next;
            }
        }
        DimArrowType::OriginIndicator => {
            let r = arrow_sz * 0.28;
            let segs_n = 16usize;
            let mut prev = Point2D::new(tip.x + r, tip.y);
            for k in 1..=segs_n {
                let a = std::f64::consts::TAU * (k as f64) / (segs_n as f64);
                let next = Point2D::new(tip.x + r * a.cos(), tip.y + r * a.sin());
                push_seg(prev, next, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
                prev = next;
            }
            let half = arrow_sz * 0.48;
            let tx = (ux - uy) * 0.7071 * half;
            let ty = (ux + uy) * 0.7071 * half;
            push_seg(tip.add(-tx, -ty), tip.add(tx, ty), dim_line_col, stroke_w, LineTypeKind::Continuous.code(), entity_id, sel_flag, segs, cols, widths, lts, eids, sels);
        }
        DimArrowType::None => {}
    }
}

/// Exact Rust-computed geometry for live Angular Dimension preview on Android.
#[derive(Debug, Clone, uniffi::Record)]
pub struct AngularDimPreview {
    pub vertex: Point2D,
    pub arm1: Point2D,
    pub arm2: Point2D,
    pub arc_point: Point2D,
    pub two_line: bool,
    pub radius: f64,
    pub start_angle_rad: f64,
    pub sweep_angle_rad: f64,
    pub angle_deg: f64,
    pub label: String,
    /// Flat world-space preview segments `[x1, y1, x2, y2, ...]` (extension lines + arrowheads + arc).
    pub segments: Vec<f32>,
    pub label_pos: Point2D,
    pub label_rot_rad: f32,
}

/// Flat viewport-culled text primitive for 120Hz Canvas rendering.
#[derive(Debug, Clone, uniffi::Record)]
pub struct TextPrimitive {
    pub entity_id: u64,
    pub x: f32,
    pub y: f32,
    pub height: f32,
    pub rotation_rad: f32,
    pub color_argb: u32,
    pub content: String,
    pub selected: bool,
    /// Horizontal alignment: 0 = left, 1 = center, 2 = right.
    pub h_align: u8,
    /// Vertical alignment: 0 = baseline/bottom, 1 = middle, 2 = top.
    pub v_align: u8,
    /// MTEXT reference wrap width in world units (0 = no wrap).
    pub wrap_width: f32,
    pub font_name: String,
    pub is_bold: bool,
    pub is_italic: bool,
    pub width_factor: f32,
    pub oblique_angle_deg: f32,
}

/// Attached raster image underlay/overlay primitive sent across UniFFI.
#[derive(Debug, Clone, uniffi::Record)]
pub struct RenderImage {
    pub id: u64,
    pub image_path: String,
    pub insertion: Point2D,
    pub u_vec: Point2D,
    pub v_vec: Point2D,
    pub width_px: u32,
    pub height_px: u32,
    pub fade: f32,
    pub show_image: bool,
    pub show_border: bool,
    pub draw_order: i32,
    pub is_selected: bool,
    pub is_locked: bool,
    pub frame_color_argb: u32,
}

/// Lightweight, viewport-culled primitive buffer sent across UniFFI for 120Hz rendering.
#[derive(Debug, Clone, uniffi::Record)]
pub struct RenderBuffer {
    /// Flat array of world-space line segments: `[x1, y1, x2, y2, x1, y1, x2, y2, ...]`.
    /// Circles, arcs, rectangles, polylines, ellipses, splines, XLines, hatches, and dimension lines are tessellated here in Rust.
    pub segments: Vec<f32>,
    /// One packed ARGB color per line segment (`segments.len() / 4`).
    pub segment_colors: Vec<u32>,
    /// One stroke lineweight (mm) per line segment (`segments.len() / 4`).
    pub segment_widths: Vec<f32>,
    /// One linetype code per segment: `0=Continuous`, `1=Dashed`, `2=Center`, `3=Hidden`, `4=DashDot`.
    pub segment_linetypes: Vec<u8>,
    /// One entity ID per line segment (`segments.len() / 4`).
    pub segment_entity_ids: Vec<u64>,
    /// Bit flag per segment: `1` = selected, `0` = normal.
    pub segment_selected: Vec<u8>,
    /// Flat world-space point entity markers: `[x, y, x, y, ...]`.
    pub points: Vec<f32>,
    /// One packed ARGB color per point marker (`points.len() / 2`).
    pub point_colors: Vec<u32>,
    /// One entity ID per point marker (`points.len() / 2`).
    pub point_entity_ids: Vec<u64>,
    /// Bit flag per point marker: `1` = selected, `0` = normal.
    pub point_selected: Vec<u8>,
    /// Culled solid-fill hatch polygons (outer + island contours rendered via EVEN_ODD fill).
    pub filled_polygons: Vec<FilledPolygon>,
    /// Culled text and dimension-value labels.
    pub texts: Vec<TextPrimitive>,
    /// Culled raster image underlays (`draw_order < 0`) and overlays (`draw_order >= 0`), sorted ascending by `(draw_order, id)`.
    pub images: Vec<RenderImage>,
    /// Control grip points for currently selected entities (`[x, y, x, y, ...]`).
    pub selected_grips: Vec<f32>,
    /// Total entity count in document (for HUD/status).
    pub total_entities: u32,
    /// Number of entities that survived R*-tree viewport culling.
    pub visible_entities: u32,
}

/// Snapshot of document-wide drafting state.
#[derive(Debug, Clone, uniffi::Record)]
pub struct DocumentStats {
    pub entity_count: u32,
    pub layer_count: u32,
    pub active_layer_id: u32,
    pub selected_count: u32,
    pub can_undo: bool,
    pub can_redo: bool,
    pub ortho_enabled: bool,
    pub osnap_enabled: bool,
    pub osnap_mask: u32,
    pub units: UnitSystem,
    pub dirty: bool,
    pub active_color_override: Option<u32>,
    pub active_lineweight_override: Option<f32>,
    pub active_linetype_override: Option<LineTypeKind>,
    pub dim_text_height: f64,
    pub dim_arrow_size: f64,
    pub dim_ext_offset: f64,
}

/// Headless strictly-2D CAD document state.
pub struct CadDocument2D {
    next_entity_id: EntityId,
    next_layer_id: u32,
    pub layers: HashMap<u32, Layer>,
    pub layer_order: Vec<u32>,
    pub entities: HashMap<EntityId, Entity2D>,
    pub blocks: BTreeMap<String, BlockDefinition>,
    pub text_styles: BTreeMap<String, CadTextStyle>,
    pub active_text_style: String,
    pub dim_styles: BTreeMap<String, CadDimStyle>,
    pub active_dim_style: String,
    pub spatial: SpatialIndex,
    pub undo_stack: UndoStack,
    pub selected_ids: HashSet<EntityId>,
    pub active_layer_id: u32,
    pub active_color_override: Option<u32>,
    pub active_lineweight_override: Option<f32>,
    pub active_linetype_override: Option<LineTypeKind>,
    pub dim_text_height: f64,
    pub dim_arrow_size: f64,
    pub dim_ext_offset: f64,
    pub dim_style_explicit: bool,
    pub units: UnitSystem,
    pub ortho_enabled: bool,
    pub osnap_enabled: bool,
    pub osnap_mask: u32,
    pub dirty: bool,
    pub page_setup: crate::types::PageSetup,
}

impl Default for CadDocument2D {
    fn default() -> Self {
        Self::new()
    }
}

impl CadDocument2D {
    pub fn new() -> Self {
        let layer0 = Layer::default_layer_zero();
        let mut layers = HashMap::new();
        layers.insert(0, layer0);
        Self {
            next_entity_id: 1,
            next_layer_id: 1,
            layers,
            layer_order: vec![0],
            entities: HashMap::new(),
            blocks: BTreeMap::new(),
            text_styles: styles::seed_default_text_styles(),
            active_text_style: "Standard".to_string(),
            dim_styles: styles::seed_default_dim_styles(),
            active_dim_style: "Standard".to_string(),
            spatial: SpatialIndex::new(),
            undo_stack: UndoStack::default(),
            selected_ids: HashSet::new(),
            active_layer_id: 0,
            active_color_override: None,
            active_lineweight_override: None,
            active_linetype_override: None,
            dim_text_height: 2.5,
            dim_arrow_size: 1.25,
            dim_ext_offset: 0.625,
            dim_style_explicit: false,
            units: UnitSystem::Millimeters,
            ortho_enabled: false,
            osnap_enabled: true,
            osnap_mask: snap_flags::ALL,
            dirty: false,
            page_setup: crate::types::PageSetup::default(),
        }
    }

    // ---- Page Setup & Plot ----

    pub fn get_page_setup(&self) -> crate::types::PageSetup {
        self.page_setup.clone()
    }

    pub fn set_page_setup(&mut self, mut setup: crate::types::PageSetup) {
        if !setup.scale_numerator_mm.is_finite() || setup.scale_numerator_mm <= 0.0 {
            setup.scale_numerator_mm = 1.0;
        }
        if !setup.scale_denominator_units.is_finite() || setup.scale_denominator_units <= 0.0 {
            setup.scale_denominator_units = 100.0;
        }
        if !setup.margin_mm.is_finite() || setup.margin_mm < 0.0 {
            setup.margin_mm = 10.0;
        }
        self.page_setup = setup;
    }

    // ---- Text Styles (STYLE / ST) ----

    pub fn list_text_styles(&self) -> Vec<CadTextStyle> {
        self.text_styles.values().cloned().collect()
    }

    pub fn get_active_text_style(&self) -> String {
        self.active_text_style.clone()
    }

    pub fn set_active_text_style(&mut self, name: String) -> Result<(), CadError> {
        if !self.text_styles.contains_key(&name) {
            return Err(CadError::InvalidOperation {
                reason: format!("Text style '{name}' not found"),
            });
        }
        self.active_text_style = name;
        Ok(())
    }

    pub fn upsert_text_style(&mut self, mut style: CadTextStyle) -> Result<(), CadError> {
        let name = style.name.trim().to_string();
        if name.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Text style name cannot be empty".into(),
            });
        }
        style.name = name.clone();
        if !style.fixed_height.is_finite() || style.fixed_height < 0.0 {
            style.fixed_height = 0.0;
        }
        if !style.width_factor.is_finite() || style.width_factor <= 0.05 {
            style.width_factor = 1.0;
        }
        style.width_factor = style.width_factor.clamp(0.1, 10.0);
        if !style.oblique_angle_deg.is_finite() {
            style.oblique_angle_deg = 0.0;
        }
        style.oblique_angle_deg = style.oblique_angle_deg.clamp(-85.0, 85.0);
        self.text_styles.insert(name, style);
        self.dirty = true;
        Ok(())
    }

    pub fn delete_text_style(&mut self, name: String) -> Result<u32, CadError> {
        if name.eq_ignore_ascii_case("Standard") {
            return Err(CadError::InvalidOperation {
                reason: "Cannot delete the Standard text style".into(),
            });
        }
        if self.text_styles.remove(&name).is_none() {
            return Err(CadError::InvalidOperation {
                reason: format!("Text style '{name}' not found"),
            });
        }
        let mut reassigned = 0u32;
        for e in self.entities.values_mut() {
            if let EntityGeometry::Text { style_name, .. } = &mut e.geometry {
                if *style_name == name {
                    *style_name = "Standard".to_string();
                    reassigned += 1;
                }
            }
        }
        for ds in self.dim_styles.values_mut() {
            if ds.text_style == name {
                ds.text_style = "Standard".to_string();
            }
        }
        if self.active_text_style == name {
            self.active_text_style = "Standard".to_string();
        }
        self.dirty = true;
        Ok(reassigned)
    }

    pub fn set_entity_text_style(&mut self, entity_id: EntityId, style_name: String) -> Result<(), CadError> {
        if !self.text_styles.contains_key(&style_name) {
            return Err(CadError::InvalidOperation {
                reason: format!("Text style '{style_name}' not found"),
            });
        }
        let old = self.entities.get(&entity_id).cloned().ok_or(CadError::EntityNotFound { id: entity_id })?;
        if let Some(layer) = self.layers.get(&old.layer_id) {
            if layer.locked {
                return Err(CadError::LayerLocked {
                    name: layer.name.clone(),
                });
            }
        }
        let mut new_ent = old.clone();
        if let EntityGeometry::Text { style_name: sn, .. } = &mut new_ent.geometry {
            *sn = style_name;
        } else {
            return Err(CadError::InvalidOperation {
                reason: "Entity is not Text".into(),
            });
        }
        self.entities.insert(entity_id, new_ent.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![old],
            after: vec![new_ent],
        });
        self.dirty = true;
        Ok(())
    }

    // ---- Dimension Styles (DIMSTYLE / D) ----

    pub fn list_dim_styles(&self) -> Vec<CadDimStyle> {
        self.dim_styles.values().cloned().collect()
    }

    pub fn get_active_dim_style(&self) -> String {
        self.active_dim_style.clone()
    }

    pub fn set_active_dim_style(&mut self, name: String) -> Result<(), CadError> {
        let ds = self.dim_styles.get(&name).cloned().ok_or_else(|| CadError::InvalidOperation {
            reason: format!("Dimension style '{name}' not found"),
        })?;
        self.active_dim_style = name;
        self.dim_text_height = ds.eff_text_height();
        self.dim_arrow_size = ds.eff_arrow_size();
        self.dim_ext_offset = ds.eff_ext_offset();
        self.dim_style_explicit = true;
        Ok(())
    }

    pub fn upsert_dim_style(&mut self, mut style: CadDimStyle) -> Result<(), CadError> {
        let name = style.name.trim().to_string();
        if name.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Dimension style name cannot be empty".into(),
            });
        }
        style.name = name.clone();
        style.precision = style.precision.min(4);
        style.angular_precision = style.angular_precision.min(4);
        if !style.text_height.is_finite() || style.text_height <= 0.0001 {
            style.text_height = 2.5;
        }
        if !style.overall_scale.is_finite() || style.overall_scale <= 0.0001 {
            style.overall_scale = 1.0;
        }
        if !style.scale_factor.is_finite() || style.scale_factor.abs() <= 1e-6 {
            style.scale_factor = 1.0;
        }
        if !self.text_styles.contains_key(&style.text_style) {
            style.text_style = "Standard".to_string();
        }
        if style.font_name.trim().is_empty() {
            style.font_name = "OSIFont".to_string();
        }
        if self.active_dim_style == name {
            self.dim_text_height = style.eff_text_height();
            self.dim_arrow_size = style.eff_arrow_size();
            self.dim_ext_offset = style.eff_ext_offset();
            self.dim_style_explicit = true;
        }
        self.dim_styles.insert(name, style);
        self.dirty = true;
        Ok(())
    }

    pub fn delete_dim_style(&mut self, name: String) -> Result<u32, CadError> {
        if name.eq_ignore_ascii_case("Standard") {
            return Err(CadError::InvalidOperation {
                reason: "Cannot delete the Standard dimension style".into(),
            });
        }
        if self.dim_styles.remove(&name).is_none() {
            return Err(CadError::InvalidOperation {
                reason: format!("Dimension style '{name}' not found"),
            });
        }
        let mut reassigned = 0u32;
        for e in self.entities.values_mut() {
            if let EntityGeometry::Dimension { dim_style_name, .. } = &mut e.geometry {
                if *dim_style_name == name {
                    *dim_style_name = "Standard".to_string();
                    reassigned += 1;
                }
            }
        }
        if self.active_dim_style == name {
            self.active_dim_style = "Standard".to_string();
        }
        self.dirty = true;
        Ok(reassigned)
    }

    pub fn set_entity_dim_style(&mut self, entity_id: EntityId, style_name: String) -> Result<(), CadError> {
        let ds = self.dim_styles.get(&style_name).cloned().ok_or_else(|| CadError::InvalidOperation {
            reason: format!("Dimension style '{style_name}' not found"),
        })?;
        let old = self.entities.get(&entity_id).cloned().ok_or(CadError::EntityNotFound { id: entity_id })?;
        if let Some(layer) = self.layers.get(&old.layer_id) {
            if layer.locked {
                return Err(CadError::LayerLocked {
                    name: layer.name.clone(),
                });
            }
        }
        let mut new_ent = old.clone();
        if let EntityGeometry::Dimension {
            dim_style_name,
            text_height,
            block_cache,
            ..
        } = &mut new_ent.geometry
        {
            *dim_style_name = style_name;
            *text_height = ds.eff_text_height();
            *block_cache = None;
        } else {
            return Err(CadError::InvalidOperation {
                reason: "Entity is not a Dimension".into(),
            });
        }
        if let Some(b) = self.entity_try_bounds(&new_ent) {
            self.spatial.upsert(entity_id, b);
        }
        self.entities.insert(entity_id, new_ent.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![old],
            after: vec![new_ent],
        });
        self.dirty = true;
        Ok(())
    }

    /// Update per-entity Dimension text vertical placement and/or orientation overrides (undoable).
    /// Passing `None` resets that property to inherit from the entity's `DimStyle`.
    /// Clears `block_cache` when changed so dynamic rendering immediately reflects the new layout.
    pub fn update_dimension_text_layout(
        &mut self,
        entity_id: EntityId,
        placement_v: Option<DimTextVertical>,
        text_aligned: Option<bool>,
    ) -> Result<(), CadError> {
        let old = self.entities.get(&entity_id).cloned().ok_or(CadError::EntityNotFound { id: entity_id })?;
        if let Some(layer) = self.layers.get(&old.layer_id) {
            if layer.locked {
                return Err(CadError::LayerLocked {
                    name: layer.name.clone(),
                });
            }
        }
        let mut new_ent = old.clone();
        if let EntityGeometry::Dimension {
            text_placement_v_override,
            text_aligned_override,
            block_cache,
            ..
        } = &mut new_ent.geometry
        {
            if *text_placement_v_override == placement_v && *text_aligned_override == text_aligned {
                return Ok(());
            }
            *text_placement_v_override = placement_v;
            *text_aligned_override = text_aligned;
            *block_cache = None;
        } else {
            return Err(CadError::InvalidOperation {
                reason: "Entity is not a Dimension".into(),
            });
        }
        if let Some(b) = self.entity_try_bounds(&new_ent) {
            self.spatial.upsert(entity_id, b);
        }
        self.entities.insert(entity_id, new_ent.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![old],
            after: vec![new_ent],
        });
        self.dirty = true;
        Ok(())
    }

    pub fn resolve_text_style(&self, name: &str) -> CadTextStyle {
        self.text_styles
            .get(name)
            .or_else(|| self.text_styles.get("Standard"))
            .cloned()
            .unwrap_or_else(CadTextStyle::standard)
    }

    pub fn resolve_dim_style(&self, name: &str) -> CadDimStyle {
        self.dim_styles
            .get(name)
            .or_else(|| self.dim_styles.get("Standard"))
            .cloned()
            .unwrap_or_else(CadDimStyle::standard)
    }

    pub fn stats(&self) -> DocumentStats {
        DocumentStats {
            entity_count: self.entities.len() as u32,
            layer_count: self.layers.len() as u32,
            active_layer_id: self.active_layer_id,
            selected_count: self.selected_ids.len() as u32,
            can_undo: self.undo_stack.can_undo(),
            can_redo: self.undo_stack.can_redo(),
            ortho_enabled: self.ortho_enabled,
            osnap_enabled: self.osnap_enabled,
            osnap_mask: self.osnap_mask,
            units: self.units,
            dirty: self.dirty,
            active_color_override: self.active_color_override,
            active_lineweight_override: self.active_lineweight_override,
            active_linetype_override: self.active_linetype_override,
            dim_text_height: self.dim_text_height,
            dim_arrow_size: self.dim_arrow_size,
            dim_ext_offset: self.dim_ext_offset,
        }
    }

    pub fn set_active_style_overrides(
        &mut self,
        color_override: Option<u32>,
        lineweight_override: Option<f32>,
        linetype_override: Option<LineTypeKind>,
    ) {
        self.active_color_override = color_override;
        self.active_lineweight_override = lineweight_override.map(|w| w.max(0.05));
        self.active_linetype_override = linetype_override;
    }

    pub fn set_dim_style(&mut self, text_height: f64, arrow_size: f64, ext_offset: f64) {
        if text_height.is_finite() && text_height > 0.0 {
            self.dim_text_height = text_height;
            self.dim_style_explicit = true;
        }
        if arrow_size.is_finite() && arrow_size > 0.0 {
            self.dim_arrow_size = arrow_size;
        }
        if ext_offset.is_finite() && ext_offset >= 0.0 {
            self.dim_ext_offset = ext_offset;
        }
        if let Some(ds) = self.dim_styles.get_mut(&self.active_dim_style) {
            let sc = ds.eff_scale();
            if text_height.is_finite() && text_height > 0.0 {
                ds.text_height = text_height / sc;
            }
            if arrow_size.is_finite() && arrow_size > 0.0 {
                ds.arrow_size = arrow_size / sc;
            }
            if ext_offset.is_finite() && ext_offset >= 0.0 {
                ds.ext_line_offset = ext_offset / sc;
            }
        }
    }

    fn alloc_entity_id(&mut self) -> EntityId {
        let id = self.next_entity_id;
        self.next_entity_id += 1;
        id
    }

    fn ensure_active_layer_editable(&self) -> Result<u32, CadError> {
        let layer = self
            .layers
            .get(&self.active_layer_id)
            .ok_or(CadError::LayerNotFound {
                id: self.active_layer_id,
            })?;
        if layer.locked {
            return Err(CadError::LayerLocked {
                name: layer.name.clone(),
            });
        }
        Ok(layer.id)
    }

    fn ensure_entity_editable(&self, id: EntityId) -> Result<&Entity2D, CadError> {
        let e = self.entities.get(&id).ok_or(CadError::EntityNotFound { id })?;
        if let Some(layer) = self.layers.get(&e.layer_id) {
            if layer.locked {
                return Err(CadError::LayerLocked {
                    name: layer.name.clone(),
                });
            }
        }
        Ok(e)
    }

    /// Compute finite 2D bounds for an entity, expanding BlockReferences recursively.
    pub fn entity_try_bounds(&self, entity: &Entity2D) -> Option<Bounds2D> {
        if matches!(entity.geometry, EntityGeometry::BlockReference { .. }) {
            let children = block::expand_block_reference(entity, &self.blocks);
            let mut acc: Option<Bounds2D> = None;
            for ch in &children {
                if let Some(cb) = ch.try_bounds() {
                    acc = Some(match acc {
                        None => cb,
                        Some(prev) => prev.union(&cb),
                    });
                }
            }
            if acc.is_some() {
                return acc;
            }
        }
        entity.try_bounds()
    }

    /// Distance from world point `p` to an entity, expanding BlockReferences recursively.
    pub fn entity_distance_to(&self, entity: &Entity2D, p: Point2D) -> f64 {
        if matches!(entity.geometry, EntityGeometry::BlockReference { .. }) {
            let children = block::expand_block_reference(entity, &self.blocks);
            let mut best = entity.distance_to(p);
            for ch in &children {
                best = best.min(ch.distance_to(p));
            }
            return best;
        }
        entity.distance_to(p)
    }

    fn insert_entity_raw(&mut self, entity: Entity2D) {
        let id = entity.id;
        if let Some(bounds) = self.entity_try_bounds(&entity) {
            self.spatial.upsert(id, bounds);
        } else {
            self.spatial.remove(id);
        }
        self.entities.insert(id, entity);
    }

    fn remove_entity_raw(&mut self, id: EntityId) -> Option<Entity2D> {
        self.spatial.remove(id);
        self.selected_ids.remove(&id);
        self.entities.remove(&id)
    }

    pub fn add_entity_geom(&mut self, geom: EntityGeometry) -> Result<EntityId, CadError> {
        let layer_id = self.ensure_active_layer_editable()?;
        let id = self.alloc_entity_id();
        let mut entity = Entity2D::new(id, layer_id, geom);
        entity.color_override = self.active_color_override;
        entity.lineweight_override = self.active_lineweight_override;
        entity.linetype_override = self.active_linetype_override;
        self.insert_entity_raw(entity.clone());
        self.undo_stack.push(UndoCommand::AddEntities(vec![entity]));
        self.dirty = true;
        Ok(id)
    }

    pub fn add_line(&mut self, start: Point2D, end: Point2D) -> Result<EntityId, CadError> {
        if start.dist(end) <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Line length must be greater than zero".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Line { start, end })
    }

    pub fn add_polyline(&mut self, points: Vec<Point2D>, closed: bool) -> Result<EntityId, CadError> {
        if points.len() < 2 {
            return Err(CadError::InvalidOperation {
                reason: "Polyline requires at least 2 points".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Polyline { points, closed })
    }

    pub fn add_rectangle(&mut self, p1: Point2D, p2: Point2D) -> Result<EntityId, CadError> {
        if (p2.x - p1.x).abs() <= geometry::EPS || (p2.y - p1.y).abs() <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Rectangle width and height must be non-zero".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Rectangle { p1, p2 })
    }

    pub fn add_circle(&mut self, center: Point2D, radius: f64) -> Result<EntityId, CadError> {
        if !radius.is_finite() || radius <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Circle radius must be positive".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Circle { center, radius })
    }

    pub fn add_arc(
        &mut self,
        center: Point2D,
        radius: f64,
        start_angle_rad: f64,
        end_angle_rad: f64,
    ) -> Result<EntityId, CadError> {
        if !radius.is_finite() || radius <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Arc radius must be positive".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Arc {
            center,
            radius,
            start_angle: geometry::normalize_angle(start_angle_rad),
            end_angle: geometry::normalize_angle(end_angle_rad),
        })
    }

    pub fn add_arc_three_point(
        &mut self,
        p1: Point2D,
        p2: Point2D,
        p3: Point2D,
    ) -> Result<EntityId, CadError> {
        let (center, radius, start_angle, end_angle) =
            geometry::arc_from_three_points(p1, p2, p3).ok_or_else(|| {
                CadError::InvalidOperation {
                    reason: "Arc points are collinear".into(),
                }
            })?;
        self.add_entity_geom(EntityGeometry::Arc {
            center,
            radius,
            start_angle,
            end_angle,
        })
    }

    pub fn add_text(
        &mut self,
        position: Point2D,
        content: String,
        height: f64,
        rotation_rad: f64,
    ) -> Result<EntityId, CadError> {
        self.add_text_styled(position, content, height, rotation_rad, None, None, None, 1.0, 0.0)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn add_text_styled(
        &mut self,
        position: Point2D,
        content: String,
        height: f64,
        rotation_rad: f64,
        font_name: Option<String>,
        is_bold: Option<bool>,
        is_italic: Option<bool>,
        width_factor: f64,
        oblique_angle_deg: f64,
    ) -> Result<EntityId, CadError> {
        if content.trim().is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Text content cannot be empty".into(),
            });
        }
        let layer_default_h = self
            .layers
            .get(&self.active_layer_id)
            .map(|l| l.text_height)
            .unwrap_or(0.0);
        let ts = self.resolve_text_style(&self.active_text_style);
        let base_h = if height.is_finite() && height > 0.0 {
            height
        } else if layer_default_h.is_finite() && layer_default_h > 0.0 {
            layer_default_h
        } else if ts.fixed_height > 0.0 {
            ts.fixed_height
        } else {
            2.5
        };
        let parsed = mtext::parse_mtext(&content, base_h);
        let h = parsed.height_override.unwrap_or(base_h).max(0.01);
        let clean_font = font_name
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        let wf = if width_factor.is_finite() && width_factor > 0.05 {
            width_factor.clamp(0.1, 10.0)
        } else {
            1.0
        };
        let obl = if oblique_angle_deg.is_finite() {
            oblique_angle_deg.clamp(-85.0, 85.0)
        } else {
            0.0
        };
        self.add_entity_geom(EntityGeometry::Text {
            position,
            content: parsed.text,
            height: h,
            rotation_rad,
            h_align: 0,
            v_align: 0,
            wrap_width: 0.0,
            style_name: self.active_text_style.clone(),
            font_name: clean_font,
            is_bold,
            is_italic,
            width_factor: wf,
            oblique_angle_deg: obl,
        })
    }

    pub fn add_dimension(
        &mut self,
        p1: Point2D,
        p2: Point2D,
        dim_line_point: Point2D,
        aligned: bool,
        text_height: f64,
    ) -> Result<EntityId, CadError> {
        let span = p1.dist(p2);
        if span <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Dimension points must differ".into(),
            });
        }
        let eff_h = if text_height.is_finite() && text_height > 0.0 {
            text_height
        } else if self.dim_style_explicit {
            self.dim_text_height.max(0.001)
        } else {
            (span * 0.05).clamp(0.05, 500.0)
        };
        self.add_entity_geom(EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override: None,
            text_height: eff_h,
            block_cache: None,
            angular: None,
            dim_style_name: self.active_dim_style.clone(),
            text_placement_v_override: None,
            text_aligned_override: None,
        })
    }

    pub fn add_angular_dimension(
        &mut self,
        vertex: Point2D,
        arm1: Point2D,
        arm2: Point2D,
        arc_point: Point2D,
        two_line: bool,
        text_override: String,
        text_height: f64,
    ) -> Result<EntityId, CadError> {
        let r = vertex.dist(arc_point);
        if r <= geometry::EPS || !r.is_finite() {
            return Err(CadError::InvalidOperation {
                reason: "Angular dimension arc radius must be positive".into(),
            });
        }
        let eff_h = if text_height.is_finite() && text_height > 0.0 {
            text_height
        } else if self.dim_style_explicit {
            self.dim_text_height.max(0.001)
        } else {
            (r * 0.14).clamp(0.05, 500.0)
        };
        let eff_ext = if self.dim_style_explicit {
            self.dim_ext_offset
        } else {
            eff_h * 0.25
        };
        let eff_arrow = if self.dim_style_explicit {
            self.dim_arrow_size
        } else {
            eff_h * 0.7
        };
        let ov_opt = if text_override.trim().is_empty() {
            None
        } else {
            Some(text_override.trim().to_string())
        };
        if geometry::compute_angular_dim(
            vertex,
            arm1,
            arm2,
            arc_point,
            two_line,
            eff_ext,
            eff_arrow,
            eff_h,
            ov_opt.as_deref(),
        )
        .is_none()
        {
            return Err(CadError::InvalidOperation {
                reason: "Lines/points do not define a valid angle".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Dimension {
            p1: vertex,
            p2: arm1,
            dim_line_point: arc_point,
            aligned: false,
            text_override: ov_opt,
            text_height: eff_h,
            block_cache: None,
            angular: Some(AngularDimData {
                vertex,
                arm1,
                arm2,
                arc_point,
                two_line,
            }),
            dim_style_name: self.active_dim_style.clone(),
            text_placement_v_override: None,
            text_aligned_override: None,
        })
    }

    pub fn preview_angular_dimension(
        &self,
        vertex: Point2D,
        arm1: Point2D,
        arm2: Point2D,
        arc_point: Point2D,
        two_line: bool,
    ) -> Option<AngularDimPreview> {
        let r = vertex.dist(arc_point);
        if r <= geometry::EPS || !r.is_finite() {
            return None;
        }
        let eff_h = if self.dim_style_explicit {
            self.dim_text_height.max(0.001)
        } else {
            (r * 0.14).clamp(0.05, 500.0)
        };
        let eff_ext = if self.dim_style_explicit {
            self.dim_ext_offset
        } else {
            eff_h * 0.25
        };
        let eff_arrow = if self.dim_style_explicit {
            self.dim_arrow_size
        } else {
            eff_h * 0.7
        };
        let comp = geometry::compute_angular_dim(
            vertex,
            arm1,
            arm2,
            arc_point,
            two_line,
            eff_ext,
            eff_arrow,
            eff_h,
            None,
        )?;
        let mut segments = Vec::with_capacity(200);
        segments.extend_from_slice(&[
            comp.ext1.0.x as f32,
            comp.ext1.0.y as f32,
            comp.ext1.1.x as f32,
            comp.ext1.1.y as f32,
        ]);
        segments.extend_from_slice(&[
            comp.ext2.0.x as f32,
            comp.ext2.0.y as f32,
            comp.ext2.1.x as f32,
            comp.ext2.1.y as f32,
        ]);
        for (a, b) in &comp.arrow_segments {
            segments.extend_from_slice(&[a.x as f32, a.y as f32, b.x as f32, b.y as f32]);
        }
        let steps = ((comp.sweep_angle / 0.08).ceil() as usize).clamp(16, 96);
        geometry::tessellate_arc(
            comp.vertex,
            comp.radius,
            comp.start_angle,
            comp.start_angle + comp.sweep_angle,
            steps,
            &mut segments,
        );
        Some(AngularDimPreview {
            vertex: comp.vertex,
            arm1: comp.arm1,
            arm2: comp.arm2,
            arc_point: comp.arc_point,
            two_line,
            radius: comp.radius,
            start_angle_rad: comp.start_angle,
            sweep_angle_rad: comp.sweep_angle,
            angle_deg: comp.angle_deg,
            label: comp.label,
            segments,
            label_pos: comp.label_pos,
            label_rot_rad: comp.label_rot_rad as f32,
        })
    }

    /// Resolve Angular Dimension geometry from either:
    /// - A single `Arc` entity (`id2 == 0`), or
    /// - Two non-parallel `Line` / `XLine` / `Polyline` (closest segment near `arc_point`) entities.
    pub fn resolve_angular_dim_from_entities(
        &self,
        id1: EntityId,
        id2: EntityId,
        arc_point: Point2D,
    ) -> Option<AngularDimPreview> {
        let e1 = self.entities.get(&id1)?;
        if id2 == 0 {
            if let EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } = e1.geometry
            {
                let arm1 = Point2D::new(
                    center.x + radius * start_angle.cos(),
                    center.y + radius * start_angle.sin(),
                );
                let arm2 = Point2D::new(
                    center.x + radius * end_angle.cos(),
                    center.y + radius * end_angle.sin(),
                );
                let sweep = geometry::ccw_sweep(start_angle, end_angle);
                let mid_a = start_angle + 0.5 * sweep;
                let r = center.dist(arc_point).max(radius * 0.25);
                let eff_arc_pt = Point2D::new(
                    center.x + r * mid_a.cos(),
                    center.y + r * mid_a.sin(),
                );
                return self.preview_angular_dimension(center, arm1, arm2, eff_arc_pt, false);
            }
            return None;
        }
        let e2 = self.entities.get(&id2)?;
        let extract_line = |ent: &Entity2D| -> Option<(Point2D, Point2D)> {
            match &ent.geometry {
                EntityGeometry::Line { start, end } => Some((*start, *end)),
                EntityGeometry::XLine { origin, direction } => {
                    Some((*origin, origin.add(direction.x, direction.y)))
                }
                EntityGeometry::Polyline { points, closed } if points.len() >= 2 => {
                    let mut best_seg = (points[0], points[1]);
                    let mut best_d = f64::INFINITY;
                    let count = if *closed { points.len() } else { points.len() - 1 };
                    for i in 0..count {
                        let a = points[i];
                        let b = points[(i + 1) % points.len()];
                        let d = geometry::dist_point_to_segment(arc_point, a, b);
                        if d < best_d {
                            best_d = d;
                            best_seg = (a, b);
                        }
                    }
                    Some(best_seg)
                }
                _ => None,
            }
        };
        let (a1, a2) = extract_line(e1)?;
        let (b1, b2) = extract_line(e2)?;
        let (vertex, _, _) = geometry::line_line_intersection_infinite(a1, a2, b1, b2)?;
        let arm1 = if a1.dist(vertex) >= a2.dist(vertex) { a1 } else { a2 };
        let arm2 = if b1.dist(vertex) >= b2.dist(vertex) { b1 } else { b2 };
        self.preview_angular_dimension(vertex, arm1, arm2, arc_point, true)
    }

    pub fn add_xline(&mut self, origin: Point2D, direction: Point2D) -> Result<EntityId, CadError> {
        if !origin.is_finite() {
            return Err(CadError::InvalidOperation {
                reason: "Construction line origin must be finite".into(),
            });
        }
        let dir = geometry::normalize_dir(direction).ok_or_else(|| CadError::InvalidOperation {
            reason: "Construction line direction must be non-zero".into(),
        })?;
        self.add_entity_geom(EntityGeometry::XLine {
            origin,
            direction: dir,
        })
    }

    pub fn add_point(&mut self, position: Point2D) -> Result<EntityId, CadError> {
        if !position.is_finite() {
            return Err(CadError::InvalidOperation {
                reason: "Point coordinates must be finite".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Point { position })
    }

    pub fn add_ellipse(
        &mut self,
        center: Point2D,
        major_axis_vec: Point2D,
        minor_ratio: f64,
        start_angle_rad: f64,
        end_angle_rad: f64,
    ) -> Result<EntityId, CadError> {
        if !center.is_finite() || !major_axis_vec.is_finite() || major_axis_vec.len() <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Ellipse major axis must be non-zero".into(),
            });
        }
        if !minor_ratio.is_finite() || minor_ratio <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Ellipse minor ratio must be positive".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Ellipse {
            center,
            major_axis_vec,
            minor_ratio: minor_ratio.clamp(1e-4, 100.0),
            start_angle: start_angle_rad,
            end_angle: end_angle_rad,
        })
    }

    pub fn add_spline(
        &mut self,
        fit_points: Vec<Point2D>,
        closed: bool,
    ) -> Result<EntityId, CadError> {
        if fit_points.len() < 2 || fit_points.iter().any(|p| !p.is_finite()) {
            return Err(CadError::InvalidOperation {
                reason: "Spline requires at least 2 finite fit points".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Spline { fit_points, closed })
    }

    pub fn add_hatch(
        &mut self,
        outer_loop: Vec<Point2D>,
        islands: Vec<Vec<Point2D>>,
        pattern: HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> Result<EntityId, CadError> {
        if outer_loop.len() < 3 || outer_loop.iter().any(|p| !p.is_finite()) {
            return Err(CadError::InvalidOperation {
                reason: "Hatch outer boundary requires at least 3 finite points".into(),
            });
        }
        let s = if scale.is_finite() && scale > 1e-4 { scale } else { 1.0 };
        let a = if angle_deg.is_finite() {
            angle_deg.rem_euclid(360.0)
        } else {
            0.0
        };
        self.add_entity_geom(EntityGeometry::Hatch {
            outer_loop,
            islands,
            pattern,
            scale: s,
            angle_deg: a,
        })
    }

    pub fn find_hatch_boundary_at(&self, pick_point: Point2D) -> Option<HatchBoundary> {
        hatch::find_hatch_boundary_at(pick_point, &self.entities, &self.layers)
    }

    pub fn find_hatch_boundary_from_ids(&self, ids: &[EntityId]) -> Option<HatchBoundary> {
        let ents: Vec<&Entity2D> = ids
            .iter()
            .filter_map(|id| self.entities.get(id))
            .filter(|e| self.layers.get(&e.layer_id).is_some_and(|l| l.visible))
            .collect();
        hatch::boundary_from_selected_entities(&ents)
    }

    pub fn find_hatch_boundary_from_selected(&self) -> Option<HatchBoundary> {
        let ids: Vec<EntityId> = self.selected_ids.iter().copied().collect();
        self.find_hatch_boundary_from_ids(&ids)
    }

    pub fn update_hatch_properties(
        &mut self,
        entity_id: EntityId,
        pattern: HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> Result<(), CadError> {
        let before = self.ensure_entity_editable(entity_id)?.clone();
        let mut after = before.clone();
        if let EntityGeometry::Hatch {
            pattern: p,
            scale: s,
            angle_deg: a,
            ..
        } = &mut after.geometry
        {
            *p = pattern;
            if scale.is_finite() && scale > 1e-4 {
                *s = scale;
            }
            if angle_deg.is_finite() {
                *a = angle_deg.rem_euclid(360.0);
            }
        } else {
            return Err(CadError::InvalidOperation {
                reason: "Selected entity is not a Hatch".into(),
            });
        }
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(())
    }

    pub fn preview_hatch_boundaries(
        &self,
        boundaries: &[HatchBoundary],
        pattern: HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> HatchPreview {
        hatch::preview_hatch_boundaries(boundaries, pattern, scale, angle_deg)
    }

    /// Commit multiple picked hatch regions atomically as a single undoable operation.
    pub fn add_hatches_batch(
        &mut self,
        boundaries: Vec<HatchBoundary>,
        pattern: HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> Result<Vec<EntityId>, CadError> {
        let layer_id = self.ensure_active_layer_editable()?;
        let s = if scale.is_finite() && scale > 1e-4 { scale } else { 1.0 };
        let a = if angle_deg.is_finite() {
            angle_deg.rem_euclid(360.0)
        } else {
            0.0
        };
        let mut added = Vec::with_capacity(boundaries.len());
        let mut ids = Vec::with_capacity(boundaries.len());
        for b in boundaries {
            if b.outer_loop.len() < 3 || b.outer_loop.iter().any(|p| !p.is_finite()) {
                continue;
            }
            let id = self.alloc_entity_id();
            let mut entity = Entity2D::new(
                id,
                layer_id,
                EntityGeometry::Hatch {
                    outer_loop: b.outer_loop,
                    islands: b.islands,
                    pattern,
                    scale: s,
                    angle_deg: a,
                },
            );
            entity.color_override = self.active_color_override;
            entity.lineweight_override = self.active_lineweight_override;
            entity.linetype_override = self.active_linetype_override;
            self.insert_entity_raw(entity.clone());
            ids.push(id);
            added.push(entity);
        }
        if added.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "No valid hatch boundaries to create".into(),
            });
        }
        self.undo_stack.push(UndoCommand::AddEntities(added));
        self.dirty = true;
        Ok(ids)
    }

    // ---- Blocks ----

    pub fn list_blocks(&self) -> Vec<BlockSummary> {
        self.blocks
            .values()
            .map(|b| BlockSummary {
                name: b.name.clone(),
                entity_count: b.entities.len() as u32,
            })
            .collect()
    }

    pub fn create_block(
        &mut self,
        name: String,
        base_point: Point2D,
        entity_ids: &[EntityId],
        mode: BlockCreateMode,
    ) -> Result<Option<EntityId>, CadError> {
        let trimmed = name.trim().to_string();
        if trimmed.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Block name cannot be empty".into(),
            });
        }
        if trimmed.starts_with('*') {
            return Err(CadError::InvalidOperation {
                reason: "Block name cannot start with '*'".into(),
            });
        }
        if self.blocks.contains_key(&trimmed) {
            return Err(CadError::InvalidOperation {
                reason: format!("Block '{trimmed}' already exists"),
            });
        }
        if !base_point.is_finite() {
            return Err(CadError::InvalidOperation {
                reason: "Block base point must be finite".into(),
            });
        }
        if entity_ids.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Select at least one entity to create a block".into(),
            });
        }
        let layer_id = self.ensure_active_layer_editable()?;

        let mut source_entities: Vec<Entity2D> = Vec::with_capacity(entity_ids.len());
        let mut seen = HashSet::new();
        for &id in entity_ids {
            if !seen.insert(id) {
                continue;
            }
            let e = match mode {
                BlockCreateMode::Retain => self
                    .entities
                    .get(&id)
                    .ok_or(CadError::EntityNotFound { id })?
                    .clone(),
                BlockCreateMode::ConvertToBlock | BlockCreateMode::Delete => {
                    self.ensure_entity_editable(id)?.clone()
                }
            };
            source_entities.push(e);
        }
        if source_entities.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "No valid entities selected for block".into(),
            });
        }

        // Normalize child entities so definition base_point is always (0, 0).
        let normalized: Vec<Entity2D> = source_entities
            .iter()
            .map(|e| modify::translate_entity(e, -base_point.x, -base_point.y))
            .collect();
        let def = BlockDefinition {
            name: trimmed.clone(),
            base_point: Point2D::ZERO,
            entities: normalized,
        };
        self.blocks.insert(trimmed.clone(), def.clone());

        let mut removed_sources = Vec::new();
        let mut added_ref = None;
        let mut ref_id = None;

        if matches!(mode, BlockCreateMode::ConvertToBlock | BlockCreateMode::Delete) {
            for e in &source_entities {
                if let Some(rem) = self.remove_entity_raw(e.id) {
                    removed_sources.push(rem);
                }
            }
        }
        if mode == BlockCreateMode::ConvertToBlock {
            let id = self.alloc_entity_id();
            let mut br = Entity2D::new(
                id,
                layer_id,
                EntityGeometry::BlockReference {
                    block_name: trimmed,
                    insert: base_point,
                    scale_x: 1.0,
                    scale_y: 1.0,
                    rotation_rad: 0.0,
                },
            );
            br.color_override = self.active_color_override;
            br.lineweight_override = self.active_lineweight_override;
            br.linetype_override = self.active_linetype_override;
            self.insert_entity_raw(br.clone());
            self.selected_ids.clear();
            self.selected_ids.insert(id);
            added_ref = Some(br);
            ref_id = Some(id);
        }

        self.undo_stack.push(UndoCommand::CreateBlock {
            def,
            removed_sources,
            added_ref,
        });
        self.dirty = true;
        Ok(ref_id)
    }

    pub fn insert_block(
        &mut self,
        block_name: String,
        insert_point: Point2D,
        scale_x: f64,
        scale_y: f64,
        rotation_rad: f64,
    ) -> Result<EntityId, CadError> {
        let trimmed = block_name.trim();
        if !self.blocks.contains_key(trimmed) {
            return Err(CadError::InvalidOperation {
                reason: format!("Block '{trimmed}' not found"),
            });
        }
        if !insert_point.is_finite() {
            return Err(CadError::InvalidOperation {
                reason: "Insertion point must be finite".into(),
            });
        }
        let sx = if scale_x.is_finite() && scale_x.abs() > 1e-5 { scale_x } else { 1.0 };
        let sy = if scale_y.is_finite() && scale_y.abs() > 1e-5 { scale_y } else { 1.0 };
        let rot = if rotation_rad.is_finite() {
            geometry::normalize_angle(rotation_rad)
        } else {
            0.0
        };
        self.add_entity_geom(EntityGeometry::BlockReference {
            block_name: trimmed.to_string(),
            insert: insert_point,
            scale_x: sx,
            scale_y: sy,
            rotation_rad: rot,
        })
    }

    /// Add an AutoCAD-style Leader / MultiLeader entity (undoable).
    /// When `text_height <= 0.0`, `arrow_size <= 0.0`, or `landing_length <= 0.0`,
    /// defaults are inherited from the active `CadDimStyle`.
    #[allow(clippy::too_many_arguments)]
    pub fn add_leader(
        &mut self,
        points: Vec<Point2D>,
        landing_length: f64,
        text: String,
        text_height: f64,
        arrow_type: Option<DimArrowType>,
        arrow_size: f64,
        font_name: Option<String>,
        is_bold: Option<bool>,
        is_italic: Option<bool>,
        text_placement: LeaderTextPlacement,
    ) -> Result<EntityId, CadError> {
        if points.len() < 2 {
            return Err(CadError::InvalidOperation {
                reason: "Leader requires at least 2 points".into(),
            });
        }
        let ds = self.resolve_dim_style(&self.active_dim_style);
        let eff_h = if text_height.is_finite() && text_height > 0.0 {
            text_height
        } else {
            let ds_h = ds.eff_text_height();
            if self.dim_text_height > 0.0
                && (ds_h > self.dim_text_height * 3.0 || ds_h < self.dim_text_height / 3.0)
            {
                self.dim_text_height
            } else {
                ds_h.max(0.01)
            }
        };
        let eff_arrow_sz = if arrow_size.is_finite() && arrow_size > 0.0 {
            arrow_size
        } else {
            let ds_a = ds.eff_arrow_size();
            if ds_a > eff_h * 3.0 || ds_a < eff_h * 0.05 {
                if self.dim_arrow_size > 0.0 && self.dim_arrow_size <= eff_h * 3.0 {
                    self.dim_arrow_size
                } else {
                    eff_h * 0.5
                }
            } else {
                ds_a.max(0.01)
            }
        };
        let eff_landing = if landing_length.is_finite() && landing_length > 0.0 {
            landing_length
        } else {
            eff_h * 1.5
        };
        let eff_arrow_type = arrow_type.unwrap_or(ds.arrow_type);
        let clean_font = font_name
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());

        self.add_entity_geom(EntityGeometry::Leader {
            points,
            landing_length: eff_landing,
            text,
            text_height: eff_h,
            arrow_type: eff_arrow_type,
            arrow_size: eff_arrow_sz,
            font_name: clean_font,
            is_bold,
            is_italic,
            text_placement,
            text_anchor_override: None,
            text_h_align_override: None,
            text_v_align_override: None,
        })
    }

    /// Update an existing Leader entity's text, height, arrow style/size, landing length, font overrides, and text placement (undoable).
    /// Clears any imported `text_anchor_override` when `text_placement` changes so dynamic layout takes over.
    #[allow(clippy::too_many_arguments)]
    pub fn update_leader_properties(
        &mut self,
        id: EntityId,
        text: String,
        text_height: f64,
        arrow_type: DimArrowType,
        arrow_size: f64,
        landing_length: f64,
        font_name: Option<String>,
        is_bold: Option<bool>,
        is_italic: Option<bool>,
        text_placement: LeaderTextPlacement,
    ) -> Result<(), CadError> {
        let before = self.ensure_entity_editable(id)?.clone();
        let mut after = before.clone();
        match &mut after.geometry {
            EntityGeometry::Leader {
                text: t,
                text_height: th,
                arrow_type: at,
                arrow_size: asz,
                landing_length: ll,
                font_name: fn_opt,
                is_bold: b_opt,
                is_italic: i_opt,
                text_placement: tp,
                text_anchor_override: anchor_ov,
                text_h_align_override: h_ov,
                text_v_align_override: v_ov,
                ..
            } => {
                let placement_changed = *tp != text_placement;
                *t = text;
                if text_height.is_finite() && text_height > 0.0 {
                    *th = text_height;
                }
                *at = arrow_type;
                if arrow_size.is_finite() && arrow_size > 0.0 {
                    *asz = arrow_size;
                }
                if landing_length.is_finite() && landing_length >= 0.0 {
                    *ll = landing_length;
                }
                *fn_opt = font_name
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty());
                *b_opt = is_bold;
                *i_opt = is_italic;
                *tp = text_placement;
                if placement_changed {
                    *anchor_ov = None;
                    *h_ov = None;
                    *v_ov = None;
                }
            }
            _ => {
                return Err(CadError::InvalidOperation {
                    reason: format!("Entity {id} is not a Leader"),
                });
            }
        }
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(())
    }

    #[allow(clippy::too_many_arguments)]
    pub fn add_raster_image(
        &mut self,
        image_path: String,
        insertion: Point2D,
        width: f64,
        height: f64,
        rotation_rad: f64,
        width_px: u32,
        height_px: u32,
        fade: f32,
        show_border: bool,
        draw_order: i32,
    ) -> Result<EntityId, CadError> {
        let w = width.abs().max(1e-4);
        let h = height.abs().max(1e-4);
        let cos_r = rotation_rad.cos();
        let sin_r = rotation_rad.sin();
        let u_vec = Point2D::new(w * cos_r, w * sin_r);
        let v_vec = Point2D::new(-h * sin_r, h * cos_r);
        self.add_entity_geom(EntityGeometry::RasterImage {
            image_path,
            insertion,
            u_vec,
            v_vec,
            width_px: width_px.max(1),
            height_px: height_px.max(1),
            fade: fade.clamp(0.0, 0.9),
            show_image: true,
            show_border,
            draw_order,
        })
    }

    #[allow(clippy::too_many_arguments)]
    pub fn update_raster_image_properties(
        &mut self,
        id: EntityId,
        insertion: Point2D,
        width: f64,
        height: f64,
        rotation_rad: f64,
        fade: f32,
        show_image: bool,
        show_border: bool,
        draw_order: i32,
        image_path: String,
    ) -> Result<bool, CadError> {
        let Some(before) = self.entities.get(&id).cloned() else {
            return Ok(false);
        };
        self.ensure_entity_editable(id)?;
        let mut after = before.clone();
        match &mut after.geometry {
            EntityGeometry::RasterImage {
                image_path: ip,
                insertion: ins,
                u_vec,
                v_vec,
                fade: f,
                show_image: si,
                show_border: sb,
                draw_order: dord,
                ..
            } => {
                let w = width.abs().max(1e-4);
                let h = height.abs().max(1e-4);
                let cos_r = rotation_rad.cos();
                let sin_r = rotation_rad.sin();
                *ins = insertion;
                *u_vec = Point2D::new(w * cos_r, w * sin_r);
                *v_vec = Point2D::new(-h * sin_r, h * cos_r);
                *f = fade.clamp(0.0, 0.9);
                *si = show_image;
                *sb = show_border;
                *dord = draw_order;
                if !image_path.trim().is_empty() {
                    *ip = image_path;
                }
            }
            _ => return Ok(false),
        }
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(true)
    }

    pub fn set_entity_draw_order(&mut self, ids: &[EntityId], draw_order: i32) -> Result<u32, CadError> {
        let mut before_list = Vec::new();
        let mut after_list = Vec::new();
        for &id in ids {
            let Some(before) = self.entities.get(&id).cloned() else {
                continue;
            };
            if self.layers.get(&before.layer_id).is_some_and(|l| l.locked) {
                continue;
            }
            let mut after = before.clone();
            if let EntityGeometry::RasterImage { draw_order: dord, .. } = &mut after.geometry {
                if *dord != draw_order {
                    *dord = draw_order;
                    self.insert_entity_raw(after.clone());
                    before_list.push(before);
                    after_list.push(after);
                }
            }
        }
        let count = after_list.len() as u32;
        if count > 0 {
            self.undo_stack.push(UndoCommand::ReplaceEntities {
                before: before_list,
                after: after_list,
            });
            self.dirty = true;
        }
        Ok(count)
    }

    /// Generate a lightweight RenderBuffer preview for an uncommitted Leader.
    #[allow(clippy::too_many_arguments)]
    pub fn preview_leader(
        &self,
        points: Vec<Point2D>,
        landing_length: f64,
        text: String,
        text_height: f64,
        arrow_type: Option<DimArrowType>,
        arrow_size: f64,
        text_placement: LeaderTextPlacement,
    ) -> RenderBuffer {
        let mut segments = Vec::new();
        let mut segment_colors = Vec::new();
        let mut segment_widths = Vec::new();
        let mut segment_linetypes = Vec::new();
        let mut segment_entity_ids = Vec::new();
        let mut segment_selected = Vec::new();
        let mut filled_polygons = Vec::new();
        let mut texts = Vec::new();

        if points.len() >= 2 {
            let ds = self.resolve_dim_style(&self.active_dim_style);
            let eff_h = if text_height.is_finite() && text_height > 0.0 {
                text_height
            } else {
                let ds_h = ds.eff_text_height();
                if self.dim_text_height > 0.0
                    && (ds_h > self.dim_text_height * 3.0 || ds_h < self.dim_text_height / 3.0)
                {
                    self.dim_text_height
                } else {
                    ds_h.max(0.01)
                }
            };
            let eff_arrow_sz = if arrow_size.is_finite() && arrow_size > 0.0 {
                arrow_size
            } else {
                let ds_a = ds.eff_arrow_size();
                if ds_a > eff_h * 3.0 || ds_a < eff_h * 0.05 {
                    if self.dim_arrow_size > 0.0 && self.dim_arrow_size <= eff_h * 3.0 {
                        self.dim_arrow_size
                    } else {
                        eff_h * 0.5
                    }
                } else {
                    ds_a.max(0.01)
                }
            };
            let eff_landing = if landing_length.is_finite() && landing_length > 0.0 {
                landing_length
            } else {
                eff_h * 1.5
            };
            let eff_arrow_type = arrow_type.unwrap_or(ds.arrow_type);
            let col = 0xFF00D4FFu32;
            let lw = 0.25f32;
            let lt = LineTypeKind::Continuous.code();

            for w in points.windows(2) {
                push_seg(
                    w[0],
                    w[1],
                    col,
                    lw,
                    lt,
                    0,
                    0,
                    &mut segments,
                    &mut segment_colors,
                    &mut segment_widths,
                    &mut segment_linetypes,
                    &mut segment_entity_ids,
                    &mut segment_selected,
                );
            }
            let tip = points[0];
            let dir_into = points[1].sub(tip);
            push_dim_arrow(
                eff_arrow_type,
                tip,
                dir_into,
                eff_arrow_sz,
                col,
                lw,
                0,
                false,
                &mut segments,
                &mut segment_colors,
                &mut segment_widths,
                &mut segment_linetypes,
                &mut segment_entity_ids,
                &mut segment_selected,
                &mut filled_polygons,
            );
            if let Some((dogleg_end, text_pos, h_align, v_align)) =
                crate::entity::leader_layout(&points, eff_landing, &text, eff_h, text_placement)
            {
                let last = *points.last().unwrap();
                if last.dist(dogleg_end) > geometry::EPS {
                    push_seg(
                        last,
                        dogleg_end,
                        col,
                        lw,
                        lt,
                        0,
                        0,
                        &mut segments,
                        &mut segment_colors,
                        &mut segment_widths,
                        &mut segment_linetypes,
                        &mut segment_entity_ids,
                        &mut segment_selected,
                    );
                }
                if !text.trim().is_empty() {
                    texts.push(TextPrimitive {
                        entity_id: 0,
                        x: text_pos.x as f32,
                        y: text_pos.y as f32,
                        height: eff_h as f32,
                        rotation_rad: 0.0,
                        color_argb: col,
                        content: text,
                        selected: false,
                        h_align,
                        v_align,
                        wrap_width: 0.0,
                        font_name: ds.font_name.clone(),
                        is_bold: ds.text_bold,
                        is_italic: ds.text_italic,
                        width_factor: 1.0,
                        oblique_angle_deg: 0.0,
                    });
                }
            }
        }

        RenderBuffer {
            segments,
            segment_colors,
            segment_widths,
            segment_linetypes,
            segment_entity_ids,
            segment_selected,
            points: Vec::new(),
            point_colors: Vec::new(),
            point_entity_ids: Vec::new(),
            point_selected: Vec::new(),
            filled_polygons,
            texts,
            images: Vec::new(),
            selected_grips: Vec::new(),
            visible_entities: 0,
            total_entities: 0,
        }
    }

    pub fn delete_block_definition(&mut self, name: String) -> Result<(), CadError> {
        let trimmed = name.trim();
        let in_use = self.entities.values().any(|e| {
            matches!(&e.geometry, EntityGeometry::BlockReference { block_name, .. } if block_name == trimmed)
        });
        if in_use {
            return Err(CadError::InvalidOperation {
                reason: format!("Block '{trimmed}' is currently in use by drawing entities"),
            });
        }
        let nested_in_use = self.blocks.values().any(|b| {
            b.name != trimmed
                && b.entities.iter().any(|e| {
                    matches!(&e.geometry, EntityGeometry::BlockReference { block_name, .. } if block_name == trimmed)
                })
        });
        if nested_in_use {
            return Err(CadError::InvalidOperation {
                reason: format!("Block '{trimmed}' is nested inside another block definition"),
            });
        }
        let def = self.blocks.remove(trimmed).ok_or_else(|| CadError::InvalidOperation {
            reason: format!("Block '{trimmed}' not found"),
        })?;
        self.undo_stack.push(UndoCommand::DeleteBlock { def });
        self.dirty = true;
        Ok(())
    }

    pub fn update_block_reference(
        &mut self,
        entity_id: EntityId,
        insert: Point2D,
        scale_x: f64,
        scale_y: f64,
        rotation_rad: f64,
    ) -> Result<(), CadError> {
        let before = self.ensure_entity_editable(entity_id)?.clone();
        let mut after = before.clone();
        if let EntityGeometry::BlockReference {
            insert: ins,
            scale_x: sx,
            scale_y: sy,
            rotation_rad: rot,
            ..
        } = &mut after.geometry
        {
            if insert.is_finite() {
                *ins = insert;
            }
            if scale_x.is_finite() && scale_x.abs() > 1e-5 {
                *sx = scale_x;
            }
            if scale_y.is_finite() && scale_y.abs() > 1e-5 {
                *sy = scale_y;
            }
            if rotation_rad.is_finite() {
                *rot = geometry::normalize_angle(rotation_rad);
            }
        } else {
            return Err(CadError::InvalidOperation {
                reason: "Selected entity is not a Block Reference".into(),
            });
        }
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(())
    }

    /// Generate flat world-space segment preview `[x1, y1, x2, y2, ...]` for placing a block reference.
    pub fn preview_block_insert(
        &self,
        block_name: &str,
        insert_point: Point2D,
        scale_x: f64,
        scale_y: f64,
        rotation_rad: f64,
    ) -> Vec<f32> {
        if !self.blocks.contains_key(block_name) {
            return Vec::new();
        }
        let dummy = Entity2D::new(
            0,
            self.active_layer_id,
            EntityGeometry::BlockReference {
                block_name: block_name.to_string(),
                insert: insert_point,
                scale_x: if scale_x.is_finite() && scale_x.abs() > 1e-5 { scale_x } else { 1.0 },
                scale_y: if scale_y.is_finite() && scale_y.abs() > 1e-5 { scale_y } else { 1.0 },
                rotation_rad,
            },
        );
        let children = block::expand_block_reference(&dummy, &self.blocks);
        let mut out = Vec::new();
        for ch in &children {
            match &ch.geometry {
                EntityGeometry::Line { start, end } => {
                    out.extend_from_slice(&[start.x as f32, start.y as f32, end.x as f32, end.y as f32]);
                }
                EntityGeometry::Polyline { points, closed } => {
                    for w in points.windows(2) {
                        out.extend_from_slice(&[w[0].x as f32, w[0].y as f32, w[1].x as f32, w[1].y as f32]);
                    }
                    if *closed && points.len() >= 2 {
                        let last = points.last().unwrap();
                        out.extend_from_slice(&[last.x as f32, last.y as f32, points[0].x as f32, points[0].y as f32]);
                    }
                }
                EntityGeometry::Rectangle { p1, p2 } => {
                    let c = geometry::rect_corners(*p1, *p2);
                    for i in 0..4 {
                        let n = (i + 1) % 4;
                        out.extend_from_slice(&[c[i].x as f32, c[i].y as f32, c[n].x as f32, c[n].y as f32]);
                    }
                }
                EntityGeometry::Circle { center, radius } => {
                    geometry::tessellate_arc(*center, *radius, 0.0, std::f64::consts::TAU, 24, &mut out);
                }
                EntityGeometry::Arc {
                    center,
                    radius,
                    start_angle,
                    end_angle,
                } => {
                    geometry::tessellate_arc(*center, *radius, *start_angle, *end_angle, 16, &mut out);
                }
                EntityGeometry::Ellipse {
                    center,
                    major_axis_vec,
                    minor_ratio,
                    start_angle,
                    end_angle,
                } => {
                    geometry::tessellate_ellipse(
                        *center,
                        *major_axis_vec,
                        *minor_ratio,
                        *start_angle,
                        *end_angle,
                        0.0,
                        &mut out,
                    );
                }
                EntityGeometry::Spline { fit_points, closed } => {
                    let pts = geometry::tessellate_catmull_rom_spline(fit_points, *closed, 8);
                    for w in pts.windows(2) {
                        out.extend_from_slice(&[w[0].x as f32, w[0].y as f32, w[1].x as f32, w[1].y as f32]);
                    }
                }
                EntityGeometry::Hatch { outer_loop, .. } => {
                    for i in 0..outer_loop.len() {
                        let a = outer_loop[i];
                        let b = outer_loop[(i + 1) % outer_loop.len()];
                        out.extend_from_slice(&[a.x as f32, a.y as f32, b.x as f32, b.y as f32]);
                    }
                }
                EntityGeometry::Dimension { p1, p2, dim_line_point, aligned, text_height, block_cache, angular, .. } => {
                    if let Some(c) = block_cache {
                        for s in &c.segments {
                            out.extend_from_slice(&[s.start.x as f32, s.start.y as f32, s.end.x as f32, s.end.y as f32]);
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
                            None,
                        ) {
                            out.extend_from_slice(&[comp.ext1.0.x as f32, comp.ext1.0.y as f32, comp.ext1.1.x as f32, comp.ext1.1.y as f32]);
                            out.extend_from_slice(&[comp.ext2.0.x as f32, comp.ext2.0.y as f32, comp.ext2.1.x as f32, comp.ext2.1.y as f32]);
                            for (a, b) in &comp.arrow_segments {
                                out.extend_from_slice(&[a.x as f32, a.y as f32, b.x as f32, b.y as f32]);
                            }
                            geometry::tessellate_arc(
                                comp.vertex,
                                comp.radius,
                                comp.start_angle,
                                comp.start_angle + comp.sweep_angle,
                                24,
                                &mut out,
                            );
                        }
                    } else {
                        let (d1, d2) = geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                        out.extend_from_slice(&[p1.x as f32, p1.y as f32, d1.x as f32, d1.y as f32]);
                        out.extend_from_slice(&[p2.x as f32, p2.y as f32, d2.x as f32, d2.y as f32]);
                        out.extend_from_slice(&[d1.x as f32, d1.y as f32, d2.x as f32, d2.y as f32]);
                    }
                }
                _ => {}
            }
        }
        out
    }

    // ---- Layers ----

    pub fn list_layers(&self) -> Vec<Layer> {
        self.layer_order
            .iter()
            .filter_map(|id| self.layers.get(id).cloned())
            .collect()
    }

    pub fn count_entities_on_layer(&self, layer_id: u32) -> u32 {
        self.entities
            .values()
            .filter(|e| e.layer_id == layer_id)
            .count() as u32
    }

    fn find_layer_id_by_name(&self, name: &str) -> Option<u32> {
        let target = name.trim();
        self.layers
            .values()
            .find(|l| l.name.eq_ignore_ascii_case(target))
            .map(|l| l.id)
    }

    pub fn add_layer(
        &mut self,
        name: String,
        color_argb: u32,
        lineweight_mm: f32,
        linetype: LineTypeKind,
    ) -> Result<Layer, CadError> {
        self.add_layer_with_text_style(name, color_argb, lineweight_mm, linetype, "OSIFont".into(), false, false, 0.0)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn add_layer_with_text_style(
        &mut self,
        name: String,
        color_argb: u32,
        lineweight_mm: f32,
        linetype: LineTypeKind,
        text_font: String,
        text_bold: bool,
        text_italic: bool,
        text_height: f64,
    ) -> Result<Layer, CadError> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Layer name cannot be empty".into(),
            });
        }
        if self.find_layer_id_by_name(trimmed).is_some() {
            return Err(CadError::InvalidOperation {
                reason: format!("Layer '{trimmed}' already exists"),
            });
        }
        let id = self.next_layer_id;
        self.next_layer_id += 1;
        let clean_font = if text_font.trim().is_empty() {
            "OSIFont".to_string()
        } else {
            text_font.trim().to_string()
        };
        let layer = Layer {
            id,
            name: trimmed.to_string(),
            color_argb,
            lineweight_mm: lineweight_mm.max(0.05),
            linetype,
            visible: true,
            locked: false,
            text_font: clean_font,
            text_bold,
            text_italic,
            text_height: if text_height.is_finite() && text_height >= 0.0 { text_height } else { 0.0 },
        };
        self.layers.insert(id, layer.clone());
        self.layer_order.push(id);
        self.undo_stack.push(UndoCommand::AddLayer(layer.clone()));
        self.dirty = true;
        Ok(layer)
    }

    pub fn update_layer(&mut self, mut updated: Layer) -> Result<(), CadError> {
        let before = self
            .layers
            .get(&updated.id)
            .cloned()
            .ok_or(CadError::LayerNotFound { id: updated.id })?;
        let trimmed = updated.name.trim().to_string();
        if trimmed.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Layer name cannot be empty".into(),
            });
        }
        if updated.id == 0 && trimmed != "0" {
            return Err(CadError::InvalidOperation {
                reason: "Layer 0 cannot be renamed".into(),
            });
        }
        if let Some(existing_id) = self.find_layer_id_by_name(&trimmed) {
            if existing_id != updated.id {
                return Err(CadError::InvalidOperation {
                    reason: format!("Layer '{trimmed}' already exists"),
                });
            }
        }
        updated.name = trimmed;
        updated.lineweight_mm = updated.lineweight_mm.max(0.05);
        if updated.text_font.trim().is_empty() {
            updated.text_font = "OSIFont".to_string();
        }
        if !updated.text_height.is_finite() || updated.text_height < 0.0 {
            updated.text_height = 0.0;
        }
        if before == updated {
            return Ok(());
        }
        self.layers.insert(updated.id, updated.clone());
        if !updated.visible || updated.locked {
            self.selected_ids.retain(|eid| {
                self.entities
                    .get(eid)
                    .is_some_and(|e| e.layer_id != updated.id)
            });
        }
        self.undo_stack.push(UndoCommand::UpdateLayer {
            before,
            after: updated,
        });
        self.dirty = true;
        Ok(())
    }

    #[allow(clippy::too_many_arguments)]
    pub fn update_layer_by_name(
        &mut self,
        old_name: String,
        new_name: String,
        color_argb: u32,
        lineweight_mm: f32,
        linetype: LineTypeKind,
        visible: bool,
        locked: bool,
        text_font: String,
        text_bold: bool,
        text_italic: bool,
        text_height: f64,
    ) -> Result<Layer, CadError> {
        let id = self
            .find_layer_id_by_name(&old_name)
            .ok_or_else(|| CadError::InvalidOperation {
                reason: format!("Layer '{}' not found", old_name.trim()),
            })?;
        let updated = Layer {
            id,
            name: new_name,
            color_argb,
            lineweight_mm,
            linetype,
            visible,
            locked,
            text_font: if text_font.trim().is_empty() { "OSIFont".to_string() } else { text_font.trim().to_string() },
            text_bold,
            text_italic,
            text_height: if text_height.is_finite() && text_height >= 0.0 { text_height } else { 0.0 },
        };
        self.update_layer(updated.clone())?;
        Ok(self.layers.get(&id).cloned().unwrap_or(updated))
    }

    /// Delete a layer by name, rejecting `"0"`, switching active layer to `"0"` if needed,
    /// and reassigning any entities on the deleted layer to layer `"0"`. Returns reassigned count.
    pub fn delete_layer_by_name(&mut self, name: String) -> Result<u32, CadError> {
        let trimmed = name.trim();
        let id = self
            .find_layer_id_by_name(trimmed)
            .ok_or_else(|| CadError::InvalidOperation {
                reason: format!("Layer '{trimmed}' not found"),
            })?;
        self.remove_layer_reassign(id)
    }

    pub fn remove_layer(&mut self, layer_id: u32) -> Result<u32, CadError> {
        self.remove_layer_reassign(layer_id)
    }

    fn remove_layer_reassign(&mut self, layer_id: u32) -> Result<u32, CadError> {
        if layer_id == 0 {
            return Err(CadError::InvalidOperation {
                reason: "Layer 0 cannot be deleted".into(),
            });
        }
        let layer = self
            .layers
            .remove(&layer_id)
            .ok_or(CadError::LayerNotFound { id: layer_id })?;
        self.layer_order.retain(|id| *id != layer_id);
        let mut reassigned_entity_ids = Vec::new();
        for e in self.entities.values_mut() {
            if e.layer_id == layer_id {
                e.layer_id = 0;
                reassigned_entity_ids.push(e.id);
            }
        }
        let prev_active_layer_id = self.active_layer_id;
        if self.active_layer_id == layer_id {
            self.active_layer_id = 0;
        }
        let count = reassigned_entity_ids.len() as u32;
        self.undo_stack.push(UndoCommand::RemoveLayer {
            layer,
            reassigned_entity_ids,
            prev_active_layer_id,
        });
        self.dirty = true;
        Ok(count)
    }

    pub fn set_active_layer(&mut self, layer_id: u32) -> Result<(), CadError> {
        if !self.layers.contains_key(&layer_id) {
            return Err(CadError::LayerNotFound { id: layer_id });
        }
        self.active_layer_id = layer_id;
        Ok(())
    }

    // ---- Selection & Hit-testing ----

    pub fn hit_test(&self, world_pt: Point2D, tolerance_world: f64) -> Option<EntityId> {
        let box_q = Bounds2D::new(
            world_pt.x - tolerance_world,
            world_pt.y - tolerance_world,
            world_pt.x + tolerance_world,
            world_pt.y + tolerance_world,
        );
        let mut best: Option<(f64, EntityId)> = None;
        for id in self.spatial.query_bounds(box_q) {
            let Some(e) = self.entities.get(&id) else {
                continue;
            };
            if !self.layers.get(&e.layer_id).is_some_and(|l| l.visible) {
                continue;
            }
            let d = self.entity_distance_to(e, world_pt);
            if d <= tolerance_world && best.is_none_or(|(bd, _)| d < bd) {
                best = Some((d, id));
            }
        }
        // Check infinite XLines directly since they are excluded from the R-tree.
        for e in self.entities.values() {
            if !matches!(e.geometry, EntityGeometry::XLine { .. }) {
                continue;
            }
            if !self.layers.get(&e.layer_id).is_some_and(|l| l.visible) {
                continue;
            }
            let d = e.distance_to(world_pt);
            if d <= tolerance_world && best.is_none_or(|(bd, _)| d < bd) {
                best = Some((d, e.id));
            }
        }
        best.map(|(_, id)| id)
    }

    /// Exact geometric test for whether an entity lies inside or crosses `rect`.
    /// Does NOT rely solely on AABB overlap so diagonal lines missing `rect` are rejected.
    fn entity_intersects_rect(&self, entity: &Entity2D, rect: Bounds2D, depth: usize) -> bool {
        if depth >= block::MAX_BLOCK_DEPTH {
            return false;
        }
        match &entity.geometry {
            EntityGeometry::Line { start, end } => geometry::segment_intersects_rect(*start, *end, rect),
            EntityGeometry::Polyline { points, closed } => {
                geometry::polyline_intersects_rect(points, *closed, rect)
            }
            EntityGeometry::Rectangle { p1, p2 } => {
                let c = geometry::rect_corners(*p1, *p2);
                geometry::polyline_intersects_rect(&c, true, rect)
            }
            EntityGeometry::Circle { center, radius } => {
                geometry::circle_intersects_rect(*center, *radius, rect)
            }
            EntityGeometry::Arc {
                center,
                radius,
                start_angle,
                end_angle,
            } => geometry::arc_intersects_rect(*center, *radius, *start_angle, *end_angle, rect),
            EntityGeometry::Text { .. } => entity
                .try_bounds()
                .is_some_and(|b| b.intersects(&rect)),
            EntityGeometry::Dimension {
                p1,
                p2,
                dim_line_point,
                aligned,
                text_height,
                block_cache,
                angular,
                ..
            } => {
                if let Some(cache) = block_cache {
                    if cache
                        .segments
                        .iter()
                        .any(|s| geometry::segment_intersects_rect(s.start, s.end, rect))
                    {
                        return true;
                    }
                    if let Some(lbl) = &cache.label {
                        if geometry::point_in_rect(lbl.position, rect) {
                            return true;
                        }
                    }
                    false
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
                        None,
                    ) {
                        geometry::segment_intersects_rect(comp.ext1.0, comp.ext1.1, rect)
                            || geometry::segment_intersects_rect(comp.ext2.0, comp.ext2.1, rect)
                            || geometry::arc_intersects_rect(
                                comp.vertex,
                                comp.radius,
                                comp.start_angle,
                                comp.start_angle + comp.sweep_angle,
                                rect,
                            )
                            || geometry::point_in_rect(comp.label_pos, rect)
                    } else {
                        false
                    }
                } else {
                    let (d1, d2) =
                        geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                    geometry::segment_intersects_rect(*p1, d1, rect)
                        || geometry::segment_intersects_rect(*p2, d2, rect)
                        || geometry::segment_intersects_rect(d1, d2, rect)
                }
            }
            EntityGeometry::XLine { origin, direction } => {
                geometry::clip_infinite_line_to_bounds(*origin, *direction, rect).is_some()
            }
            EntityGeometry::Point { position } => geometry::point_in_rect(*position, rect),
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
                flat.chunks_exact(4).any(|c| {
                    geometry::segment_intersects_rect(
                        Point2D::new(c[0] as f64, c[1] as f64),
                        Point2D::new(c[2] as f64, c[3] as f64),
                        rect,
                    )
                })
            }
            EntityGeometry::Spline { fit_points, closed } => {
                let pts = geometry::tessellate_catmull_rom_spline(fit_points, *closed, 10);
                geometry::polyline_intersects_rect(&pts, false, rect)
            }
            EntityGeometry::Hatch {
                outer_loop,
                islands,
                ..
            } => {
                if geometry::polyline_intersects_rect(outer_loop, true, rect) {
                    return true;
                }
                if islands
                    .iter()
                    .any(|hole| geometry::polyline_intersects_rect(hole, true, rect))
                {
                    return true;
                }
                // Also match if the crossing box lies completely inside the hatched area.
                let rc = Point2D::new(
                    0.5 * (rect.min_x + rect.max_x),
                    0.5 * (rect.min_y + rect.max_y),
                );
                hatch::point_in_hatch(rc, outer_loop, islands)
            }
            EntityGeometry::BlockReference { insert, .. } => {
                if geometry::point_in_rect(*insert, rect) {
                    return true;
                }
                let children = block::expand_block_reference(entity, &self.blocks);
                children
                    .iter()
                    .any(|ch| self.entity_intersects_rect(ch, rect, depth + 1))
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
                if geometry::polyline_intersects_rect(points, false, rect) {
                    return true;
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
                        return geometry::segment_intersects_rect(last, dogleg_end, rect);
                    }
                }
                false
            }
            EntityGeometry::RasterImage {
                insertion,
                u_vec,
                v_vec,
                ..
            } => {
                let c = crate::entity::raster_image_corners(*insertion, *u_vec, *v_vec);
                geometry::polyline_intersects_rect(&c, true, rect)
            }
        }
    }

    /// AutoCAD Blue Window (`crossing == false`) / Green Crossing (`crossing == true`) box selection.
    /// Skips entities on hidden or locked layers.
    pub fn select_in_rect(
        &mut self,
        corner1: Point2D,
        corner2: Point2D,
        crossing: bool,
        additive: bool,
    ) -> Vec<EntityId> {
        let rect = Bounds2D::new(corner1.x, corner1.y, corner2.x, corner2.y);
        if !additive {
            self.selected_ids.clear();
        }
        let mut matched = Vec::new();
        for e in self.entities.values() {
            let Some(layer) = self.layers.get(&e.layer_id) else {
                continue;
            };
            if !layer.visible || layer.locked {
                continue;
            }
            let hit = if crossing {
                self.entity_intersects_rect(e, rect, 0)
            } else {
                // Window selection strictly requires finite bounds completely enclosed in `rect`.
                if matches!(e.geometry, EntityGeometry::XLine { .. }) {
                    false
                } else {
                    self.entity_try_bounds(e)
                        .is_some_and(|b| geometry::bounds_contains_bounds(rect, b))
                }
            };
            if hit {
                matched.push(e.id);
                self.selected_ids.insert(e.id);
            }
        }
        matched.sort();
        matched
    }

    pub fn select_at(
        &mut self,
        world_pt: Point2D,
        tolerance_world: f64,
        additive: bool,
    ) -> Option<EntityId> {
        let hit = self.hit_test(world_pt, tolerance_world);
        if !additive {
            self.selected_ids.clear();
        }
        if let Some(id) = hit {
            // Locked layers cannot be selected on the canvas.
            if let Some(e) = self.entities.get(&id) {
                if self.layers.get(&e.layer_id).is_some_and(|l| l.locked) {
                    return None;
                }
            }
            if additive && self.selected_ids.contains(&id) {
                self.selected_ids.remove(&id);
            } else {
                self.selected_ids.insert(id);
            }
        }
        hit
    }

    pub fn clear_selection(&mut self) {
        self.selected_ids.clear();
    }

    pub fn get_selected_properties(&self) -> Option<EntityProperties> {
        let id = self.selected_ids.iter().copied().min()?;
        self.entities.get(&id).map(Entity2D::to_properties)
    }

    pub fn get_entity_properties(&self, entity_id: EntityId) -> Option<EntityProperties> {
        self.entities.get(&entity_id).map(Entity2D::to_properties)
    }

    pub fn update_entity_style(
        &mut self,
        entity_id: EntityId,
        layer_id: u32,
        color_override: Option<u32>,
        lineweight_override: Option<f32>,
        linetype_override: Option<LineTypeKind>,
    ) -> Result<(), CadError> {
        if !self.layers.contains_key(&layer_id) {
            return Err(CadError::LayerNotFound { id: layer_id });
        }
        let before = self.ensure_entity_editable(entity_id)?.clone();
        let mut after = before.clone();
        after.layer_id = layer_id;
        after.color_override = color_override;
        after.lineweight_override = lineweight_override.map(|w| w.max(0.05));
        after.linetype_override = linetype_override;
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(())
    }

    /// Update per-entity font/bold/italic/width_factor/oblique_angle_deg overrides on a Text entity.
    #[allow(clippy::too_many_arguments)]
    pub fn set_entity_text_props(
        &mut self,
        entity_id: EntityId,
        font_name: Option<String>,
        is_bold: Option<bool>,
        is_italic: Option<bool>,
        width_factor: f64,
        oblique_angle_deg: f64,
    ) -> Result<(), CadError> {
        let before = self.ensure_entity_editable(entity_id)?.clone();
        let mut after = before.clone();
        if let EntityGeometry::Text {
            font_name: fn_slot,
            is_bold: b_slot,
            is_italic: i_slot,
            width_factor: wf_slot,
            oblique_angle_deg: ob_slot,
            ..
        } = &mut after.geometry
        {
            *fn_slot = font_name
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty());
            *b_slot = is_bold;
            *i_slot = is_italic;
            if width_factor.is_finite() && width_factor > 0.05 {
                *wf_slot = width_factor.clamp(0.1, 10.0);
            }
            if oblique_angle_deg.is_finite() {
                *ob_slot = oblique_angle_deg.clamp(-85.0, 85.0);
            }
        } else {
            return Err(CadError::InvalidOperation {
                reason: "Entity is not a Text object".into(),
            });
        }
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(())
    }

    /// AutoCAD-style Match Properties (`MATCHPROP` / `MA`): copies enabled general & same-type
    /// properties from `source_id` onto each unlocked target entity in one undoable batch.
    pub fn match_properties(
        &mut self,
        source_id: EntityId,
        target_ids: &[EntityId],
        flags: crate::types::MatchPropFlags,
    ) -> Result<u32, CadError> {
        let src = self
            .entities
            .get(&source_id)
            .cloned()
            .ok_or(CadError::EntityNotFound { id: source_id })?;

        let mut before_list: Vec<Entity2D> = Vec::new();
        let mut after_list: Vec<Entity2D> = Vec::new();
        let mut seen = std::collections::HashSet::new();

        for &tid in target_ids {
            if tid == source_id || !seen.insert(tid) {
                continue;
            }
            let Some(orig) = self.entities.get(&tid).cloned() else {
                continue;
            };
            // Skip entities on locked layers.
            if self
                .layers
                .get(&orig.layer_id)
                .is_some_and(|l| l.locked)
            {
                continue;
            }
            let mut next = orig.clone();
            if flags.layer {
                next.layer_id = src.layer_id;
            }
            if flags.color {
                next.color_override = src.color_override;
            }
            if flags.linetype {
                next.linetype_override = src.linetype_override;
            }
            if flags.lineweight {
                next.lineweight_override = src.lineweight_override;
            }

            // Copy type-specific properties when source and destination share the same entity type.
            match (&src.geometry, &mut next.geometry) {
                (
                    EntityGeometry::Text {
                        height: sh,
                        style_name: ss,
                        font_name: sfn,
                        is_bold: sb,
                        is_italic: si,
                        width_factor: swf,
                        oblique_angle_deg: sob,
                        ..
                    },
                    EntityGeometry::Text {
                        height: th,
                        style_name: ts,
                        font_name: tfn,
                        is_bold: tb,
                        is_italic: ti,
                        width_factor: twf,
                        oblique_angle_deg: tob,
                        ..
                    },
                ) if flags.text_style => {
                    *th = *sh;
                    *ts = ss.clone();
                    *tfn = sfn.clone();
                    *tb = *sb;
                    *ti = *si;
                    *twf = *swf;
                    *tob = *sob;
                }
                (
                    EntityGeometry::Dimension {
                        dim_style_name: sds,
                        text_height: sth,
                        text_placement_v_override: spv,
                        text_aligned_override: sta,
                        ..
                    },
                    EntityGeometry::Dimension {
                        dim_style_name: tds,
                        text_height: tth,
                        block_cache: tbc,
                        text_placement_v_override: tpv,
                        text_aligned_override: tta,
                        ..
                    },
                ) if flags.dim_style => {
                    *tds = sds.clone();
                    *tth = *sth;
                    *tpv = *spv;
                    *tta = *sta;
                    *tbc = None; // Clear block_cache so matched DimStyle renders cleanly.
                }
                (
                    EntityGeometry::Hatch {
                        pattern: sp,
                        scale: ss,
                        angle_deg: sa,
                        ..
                    },
                    EntityGeometry::Hatch {
                        pattern: tp,
                        scale: ts,
                        angle_deg: ta,
                        ..
                    },
                ) if flags.hatch => {
                    *tp = *sp;
                    *ts = *ss;
                    *ta = *sa;
                }
                (
                    EntityGeometry::Leader {
                        landing_length: sll,
                        text_height: sth,
                        arrow_type: sat,
                        arrow_size: sas,
                        font_name: sf,
                        is_bold: sb,
                        is_italic: si,
                        text_placement: stp,
                        ..
                    },
                    EntityGeometry::Leader {
                        landing_length: tll,
                        text_height: tth,
                        arrow_type: tat,
                        arrow_size: tas,
                        font_name: tf,
                        is_bold: tb,
                        is_italic: ti,
                        text_placement: ttp,
                        text_anchor_override: tanc,
                        text_h_align_override: thov,
                        text_v_align_override: tvov,
                        ..
                    },
                ) => {
                    if flags.dim_style {
                        *tat = *sat;
                        *tas = *sas;
                        *tll = *sll;
                        if *ttp != *stp {
                            *ttp = *stp;
                            *tanc = None;
                            *thov = None;
                            *tvov = None;
                        }
                    }
                    if flags.text_style {
                        *tth = *sth;
                        *tf = sf.clone();
                        *tb = *sb;
                        *ti = *si;
                    }
                }
                (
                    EntityGeometry::RasterImage {
                        fade: sf,
                        show_image: ssi,
                        show_border: ssb,
                        ..
                    },
                    EntityGeometry::RasterImage {
                        fade: tf,
                        show_image: tsi,
                        show_border: tsb,
                        ..
                    },
                ) => {
                    *tf = *sf;
                    *tsi = *ssi;
                    *tsb = *ssb;
                }
                _ => {}
            }

            if next != orig {
                before_list.push(orig);
                after_list.push(next);
            }
        }

        let count = after_list.len() as u32;
        if count > 0 {
            for ent in &after_list {
                self.insert_entity_raw(ent.clone());
            }
            self.undo_stack.push(UndoCommand::ReplaceEntities {
                before: before_list,
                after: after_list,
            });
            self.dirty = true;
        }
        Ok(count)
    }

    /// Update a subset of style properties on all currently selected entities in one undo step.
    #[allow(clippy::too_many_arguments)]
    pub fn update_selected_style(
        &mut self,
        layer_id: Option<u32>,
        set_color: bool,
        color_override: Option<u32>,
        set_lineweight: bool,
        lineweight_override: Option<f32>,
        set_linetype: bool,
        linetype_override: Option<LineTypeKind>,
    ) -> Result<u32, CadError> {
        if let Some(lid) = layer_id {
            if !self.layers.contains_key(&lid) {
                return Err(CadError::LayerNotFound { id: lid });
            }
        }
        let ids: Vec<EntityId> = self.selected_ids.iter().copied().collect();
        if ids.is_empty() {
            return Ok(0);
        }
        let mut before = Vec::with_capacity(ids.len());
        let mut after = Vec::with_capacity(ids.len());
        for id in ids {
            let e = self.ensure_entity_editable(id)?.clone();
            let mut next = e.clone();
            if let Some(lid) = layer_id {
                next.layer_id = lid;
            }
            if set_color {
                next.color_override = color_override;
            }
            if set_lineweight {
                next.lineweight_override = lineweight_override.map(|w| w.max(0.05));
            }
            if set_linetype {
                next.linetype_override = linetype_override;
            }
            if next != e {
                before.push(e);
                after.push(next);
            }
        }
        let count = after.len() as u32;
        if count > 0 {
            for e in &after {
                self.insert_entity_raw(e.clone());
            }
            self.undo_stack
                .push(UndoCommand::ReplaceEntities { before, after });
            self.dirty = true;
        }
        Ok(count)
    }

    pub fn update_entity_geometry_simple(
        &mut self,
        entity_id: EntityId,
        p1: Point2D,
        p2: Option<Point2D>,
        radius: Option<f64>,
        text_content: Option<String>,
        text_height: Option<f64>,
    ) -> Result<(), CadError> {
        let before = self.ensure_entity_editable(entity_id)?.clone();
        let mut after = before.clone();
        match &mut after.geometry {
            EntityGeometry::Line { start, end } => {
                *start = p1;
                if let Some(np2) = p2 {
                    *end = np2;
                }
            }
            EntityGeometry::Rectangle {
                p1: rp1,
                p2: rp2,
            } => {
                *rp1 = p1;
                if let Some(np2) = p2 {
                    *rp2 = np2;
                }
            }
            EntityGeometry::Circle { center, radius: r } => {
                *center = p1;
                if let Some(nr) = radius {
                    if nr > geometry::EPS {
                        *r = nr;
                    }
                }
            }
            EntityGeometry::Arc { center, radius: r, .. } => {
                *center = p1;
                if let Some(nr) = radius {
                    if nr > geometry::EPS {
                        *r = nr;
                    }
                }
            }
            EntityGeometry::Text {
                position,
                content,
                height,
                ..
            } => {
                *position = p1;
                if let Some(txt) = text_content {
                    *content = txt;
                }
                if let Some(nh) = text_height {
                    if nh.is_finite() && nh > 0.0 {
                        *height = nh.max(0.001);
                    }
                }
            }
            EntityGeometry::Polyline { points, .. } => {
                if let Some(first) = points.first().copied() {
                    let dx = p1.x - first.x;
                    let dy = p1.y - first.y;
                    for pt in points.iter_mut() {
                        *pt = pt.add(dx, dy);
                    }
                }
            }
            EntityGeometry::Dimension {
                p1: dp1,
                p2: dp2,
                text_override,
                text_height: dh,
                block_cache,
                angular,
                ..
            } => {
                let mut changed = false;
                if let Some(ang) = angular {
                    if ang.vertex.dist(p1) > 1e-9 {
                        ang.vertex = p1;
                        *dp1 = p1;
                        changed = true;
                    }
                    if let Some(np2) = p2 {
                        if ang.arm1.dist(np2) > 1e-9 {
                            ang.arm1 = np2;
                            *dp2 = np2;
                            changed = true;
                        }
                    }
                } else {
                    if dp1.dist(p1) > 1e-9 {
                        *dp1 = p1;
                        changed = true;
                    }
                    if let Some(np2) = p2 {
                        if dp2.dist(np2) > 1e-9 {
                            *dp2 = np2;
                            changed = true;
                        }
                    }
                }
                if let Some(txt) = text_content {
                    let trimmed = txt.trim().to_string();
                    let next_ov = if trimmed.is_empty() { None } else { Some(trimmed) };
                    if *text_override != next_ov {
                        *text_override = next_ov;
                        changed = true;
                    }
                }
                if let Some(nh) = text_height {
                    if nh.is_finite() && nh > 0.0 && (*dh - nh).abs() > 1e-9 {
                        *dh = nh.max(0.001);
                        changed = true;
                    }
                }
                // Clear cached *D... block representation on edit so dynamic rendering takes over.
                if changed {
                    *block_cache = None;
                }
            }
            EntityGeometry::XLine { origin, direction } => {
                *origin = p1;
                if let Some(np2) = p2 {
                    if let Some(d) = geometry::normalize_dir(np2.sub(p1)) {
                        *direction = d;
                    }
                }
            }
            EntityGeometry::Point { position } => {
                *position = p1;
            }
            EntityGeometry::Ellipse {
                center,
                major_axis_vec,
                ..
            } => {
                *center = p1;
                if let Some(r) = radius {
                    if r.is_finite() && r > geometry::EPS {
                        if let Some(d) = geometry::normalize_dir(*major_axis_vec) {
                            *major_axis_vec = Point2D::new(d.x * r, d.y * r);
                        }
                    }
                }
            }
            EntityGeometry::Spline { fit_points, .. } => {
                if let Some(first) = fit_points.first().copied() {
                    let dx = p1.x - first.x;
                    let dy = p1.y - first.y;
                    for pt in fit_points.iter_mut() {
                        *pt = pt.add(dx, dy);
                    }
                }
            }
            EntityGeometry::Hatch {
                outer_loop,
                islands,
                ..
            } => {
                if let Some(first) = outer_loop.first().copied() {
                    let dx = p1.x - first.x;
                    let dy = p1.y - first.y;
                    for pt in outer_loop.iter_mut() {
                        *pt = pt.add(dx, dy);
                    }
                    for hole in islands.iter_mut() {
                        for pt in hole.iter_mut() {
                            *pt = pt.add(dx, dy);
                        }
                    }
                }
            }
            EntityGeometry::BlockReference { insert, .. } => {
                *insert = p1;
            }
            EntityGeometry::Leader {
                points,
                landing_length,
                text_anchor_override,
                ..
            } => {
                if let Some(first) = points.first().copied() {
                    let dx = p1.x - first.x;
                    let dy = p1.y - first.y;
                    for pt in points.iter_mut() {
                        *pt = pt.add(dx, dy);
                    }
                    if let Some(anc) = text_anchor_override {
                        *anc = anc.add(dx, dy);
                    }
                    let _ = landing_length;
                }
            }
            EntityGeometry::RasterImage {
                insertion,
                u_vec,
                v_vec,
                ..
            } => {
                *insertion = p1;
                if let Some(br) = p2 {
                    let new_w = br.dist(p1);
                    let old_w = u_vec.len();
                    if new_w > 1e-4 && old_w > 1e-6 {
                        let scale = new_w / old_w;
                        *u_vec = Point2D::new(u_vec.x * scale, u_vec.y * scale);
                        *v_vec = Point2D::new(v_vec.x * scale, v_vec.y * scale);
                    }
                }
            }
        }
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(())
    }

    // ---- OSNAP ----

    pub fn query_snap(
        &self,
        cursor: Point2D,
        tolerance_world: f64,
        base_point: Option<Point2D>,
    ) -> Option<SnapResult> {
        if !self.osnap_enabled {
            return None;
        }
        osnap::find_snap(
            cursor,
            tolerance_world,
            self.osnap_mask,
            base_point,
            &self.entities,
            &self.layers,
            &self.spatial,
            &self.blocks,
        )
    }

    pub fn query_track_ray_intersection(
        &self,
        cursor: Point2D,
        tolerance_world: f64,
        rays: &[crate::types::TrackRay],
    ) -> Option<crate::types::TrackRayHit> {
        osnap::find_track_ray_entity_intersection(
            cursor,
            tolerance_world,
            rays,
            &self.entities,
            &self.layers,
            &self.spatial,
            &self.blocks,
        )
    }

    // ---- Modify Operations ----

    pub fn erase_selected(&mut self) -> Result<u32, CadError> {
        let ids: Vec<EntityId> = self.selected_ids.iter().copied().collect();
        if ids.is_empty() {
            return Ok(0);
        }
        self.erase_entities(&ids)
    }

    pub fn erase_entities(&mut self, ids: &[EntityId]) -> Result<u32, CadError> {
        for id in ids {
            self.ensure_entity_editable(*id)?;
        }
        let mut removed = Vec::with_capacity(ids.len());
        for id in ids {
            if let Some(e) = self.remove_entity_raw(*id) {
                removed.push(e);
            }
        }
        let count = removed.len() as u32;
        if !removed.is_empty() {
            self.undo_stack.push(UndoCommand::RemoveEntities(removed));
            self.dirty = true;
        }
        Ok(count)
    }

    pub fn move_entities(&mut self, ids: &[EntityId], dx: f64, dy: f64) -> Result<(), CadError> {
        if ids.is_empty() {
            return Ok(());
        }
        let mut before = Vec::with_capacity(ids.len());
        let mut after = Vec::with_capacity(ids.len());
        for id in ids {
            let e = self.ensure_entity_editable(*id)?.clone();
            after.push(modify::translate_entity(&e, dx, dy));
            before.push(e);
        }
        for e in &after {
            self.insert_entity_raw(e.clone());
        }
        self.undo_stack
            .push(UndoCommand::ReplaceEntities { before, after });
        self.dirty = true;
        Ok(())
    }

    pub fn copy_entities(
        &mut self,
        ids: &[EntityId],
        dx: f64,
        dy: f64,
    ) -> Result<Vec<EntityId>, CadError> {
        if ids.is_empty() {
            return Ok(Vec::new());
        }
        let mut added = Vec::with_capacity(ids.len());
        let mut new_ids = Vec::with_capacity(ids.len());
        for id in ids {
            let Some(e) = self.entities.get(id).cloned() else {
                continue;
            };
            let mut copy = modify::translate_entity(&e, dx, dy);
            copy.id = self.alloc_entity_id();
            new_ids.push(copy.id);
            added.push(copy);
        }
        for e in &added {
            self.insert_entity_raw(e.clone());
        }
        if !added.is_empty() {
            self.undo_stack.push(UndoCommand::AddEntities(added));
            self.dirty = true;
        }
        Ok(new_ids)
    }

    pub fn rotate_entities(
        &mut self,
        ids: &[EntityId],
        center: Point2D,
        angle_rad: f64,
    ) -> Result<(), CadError> {
        if ids.is_empty() {
            return Ok(());
        }
        let mut before = Vec::with_capacity(ids.len());
        let mut after = Vec::with_capacity(ids.len());
        for id in ids {
            let e = self.ensure_entity_editable(*id)?.clone();
            after.push(modify::rotate_entity(&e, center, angle_rad));
            before.push(e);
        }
        for e in &after {
            self.insert_entity_raw(e.clone());
        }
        self.undo_stack
            .push(UndoCommand::ReplaceEntities { before, after });
        self.dirty = true;
        Ok(())
    }

    pub fn mirror_entities(
        &mut self,
        ids: &[EntityId],
        axis_a: Point2D,
        axis_b: Point2D,
        erase_source: bool,
    ) -> Result<Vec<EntityId>, CadError> {
        if ids.is_empty() {
            return Ok(Vec::new());
        }
        if axis_a.dist(axis_b) <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Mirror axis points must differ".into(),
            });
        }
        if erase_source {
            let mut before = Vec::new();
            let mut after = Vec::new();
            let mut out_ids = Vec::new();
            for id in ids {
                let e = self.ensure_entity_editable(*id)?.clone();
                let m = modify::mirror_entity(&e, axis_a, axis_b);
                out_ids.push(m.id);
                before.push(e);
                after.push(m);
            }
            for e in &after {
                self.insert_entity_raw(e.clone());
            }
            self.undo_stack
                .push(UndoCommand::ReplaceEntities { before, after });
            self.dirty = true;
            Ok(out_ids)
        } else {
            let mut added = Vec::new();
            let mut out_ids = Vec::new();
            for id in ids {
                let Some(e) = self.entities.get(id).cloned() else {
                    continue;
                };
                let mut m = modify::mirror_entity(&e, axis_a, axis_b);
                m.id = self.alloc_entity_id();
                out_ids.push(m.id);
                added.push(m);
            }
            for e in &added {
                self.insert_entity_raw(e.clone());
            }
            if !added.is_empty() {
                self.undo_stack.push(UndoCommand::AddEntities(added));
                self.dirty = true;
            }
            Ok(out_ids)
        }
    }

    pub fn offset_entity(
        &mut self,
        entity_id: EntityId,
        distance: f64,
        side_point: Point2D,
    ) -> Result<EntityId, CadError> {
        let src = self
            .entities
            .get(&entity_id)
            .ok_or(CadError::EntityNotFound { id: entity_id })?
            .clone();
        let new_geom = modify::offset_geometry(&src.geometry, distance, side_point).ok_or_else(
            || CadError::InvalidOperation {
                reason: "Cannot offset this entity with the specified distance".into(),
            },
        )?;
        let id = self.alloc_entity_id();
        let mut created = Entity2D::new(id, src.layer_id, new_geom);
        created.color_override = src.color_override;
        created.lineweight_override = src.lineweight_override;
        created.linetype_override = src.linetype_override;
        self.insert_entity_raw(created.clone());
        self.undo_stack.push(UndoCommand::AddEntities(vec![created]));
        self.dirty = true;
        Ok(id)
    }

    pub fn trim_at(&mut self, pick_point: Point2D, tolerance_world: f64) -> Result<bool, CadError> {
        let target_id = match self.hit_test(pick_point, tolerance_world) {
            Some(id) => id,
            None => return Ok(false),
        };
        let target = self.ensure_entity_editable(target_id)?.clone();
        let (start, end) = match target.geometry {
            EntityGeometry::Line { start, end } => (start, end),
            _ => {
                return Err(CadError::InvalidOperation {
                    reason: "Trim currently supports Line entities".into(),
                });
            }
        };
        let cutters: Vec<&Entity2D> = self
            .entities
            .values()
            .filter(|e| e.id != target_id && self.layers.get(&e.layer_id).is_some_and(|l| l.visible))
            .collect();
        let Some(remaining) = modify::trim_line_at_pick(start, end, pick_point, &cutters) else {
            return Ok(false);
        };
        let removed = self.remove_entity_raw(target_id).unwrap();
        let mut added = Vec::new();
        for geom in remaining {
            let id = self.alloc_entity_id();
            let mut e = Entity2D::new(id, target.layer_id, geom);
            e.color_override = target.color_override;
            e.lineweight_override = target.lineweight_override;
            e.linetype_override = target.linetype_override;
            self.insert_entity_raw(e.clone());
            added.push(e);
        }
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![removed],
            after: added,
        });
        self.dirty = true;
        Ok(true)
    }

    pub fn extend_at(&mut self, pick_point: Point2D, tolerance_world: f64) -> Result<bool, CadError> {
        let target_id = match self.hit_test(pick_point, tolerance_world) {
            Some(id) => id,
            None => return Ok(false),
        };
        let target = self.ensure_entity_editable(target_id)?.clone();
        let (start, end) = match target.geometry {
            EntityGeometry::Line { start, end } => (start, end),
            _ => {
                return Err(CadError::InvalidOperation {
                    reason: "Extend currently supports Line entities".into(),
                });
            }
        };
        let boundaries: Vec<&Entity2D> = self
            .entities
            .values()
            .filter(|e| e.id != target_id && self.layers.get(&e.layer_id).is_some_and(|l| l.visible))
            .collect();
        let Some(new_geom) = modify::extend_line_at_pick(start, end, pick_point, &boundaries)
        else {
            return Ok(false);
        };
        let mut after = target.clone();
        after.geometry = new_geom;
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![target],
            after: vec![after],
        });
        self.dirty = true;
        Ok(true)
    }

    pub fn fillet_lines(
        &mut self,
        id1: EntityId,
        pick1: Point2D,
        id2: EntityId,
        pick2: Point2D,
        radius: f64,
    ) -> Result<bool, CadError> {
        if id1 == id2 {
            return Ok(false);
        }
        let e1 = self.ensure_entity_editable(id1)?.clone();
        let e2 = self.ensure_entity_editable(id2)?.clone();
        let (a1, b1) = match e1.geometry {
            EntityGeometry::Line { start, end } => (start, end),
            _ => {
                return Err(CadError::InvalidOperation {
                    reason: "Fillet requires two Line entities".into(),
                });
            }
        };
        let (a2, b2) = match e2.geometry {
            EntityGeometry::Line { start, end } => (start, end),
            _ => {
                return Err(CadError::InvalidOperation {
                    reason: "Fillet requires two Line entities".into(),
                });
            }
        };
        let Some((ng1, ng2, arc_opt)) =
            modify::fillet_two_lines(a1, b1, pick1, a2, b2, pick2, radius.max(0.0))
        else {
            return Ok(false);
        };
        let mut after1 = e1.clone();
        after1.geometry = ng1;
        let mut after2 = e2.clone();
        after2.geometry = ng2;
        self.insert_entity_raw(after1.clone());
        self.insert_entity_raw(after2.clone());
        let mut after = vec![after1, after2];
        if let Some(arc_geom) = arc_opt {
            let arc_id = self.alloc_entity_id();
            let arc_entity = Entity2D::new(arc_id, e1.layer_id, arc_geom);
            self.insert_entity_raw(arc_entity.clone());
            after.push(arc_entity);
        }
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![e1, e2],
            after,
        });
        self.dirty = true;
        Ok(true)
    }

    pub fn scale_entities(
        &mut self,
        ids: &[EntityId],
        base: Point2D,
        factor: f64,
    ) -> Result<(), CadError> {
        if ids.is_empty() {
            return Ok(());
        }
        if !factor.is_finite() || factor <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Scale factor must be greater than zero".into(),
            });
        }
        let mut before = Vec::with_capacity(ids.len());
        let mut after = Vec::with_capacity(ids.len());
        for id in ids {
            let e = self.ensure_entity_editable(*id)?.clone();
            after.push(modify::scale_entity(&e, base, factor));
            before.push(e);
        }
        for e in &after {
            self.insert_entity_raw(e.clone());
        }
        self.undo_stack
            .push(UndoCommand::ReplaceEntities { before, after });
        self.dirty = true;
        Ok(())
    }

    pub fn stretch_in_window(
        &mut self,
        crossing: Bounds2D,
        dx: f64,
        dy: f64,
    ) -> Result<u32, CadError> {
        if !dx.is_finite() || !dy.is_finite() || (dx.abs() <= 1e-12 && dy.abs() <= 1e-12) {
            return Ok(0);
        }
        let ids: Vec<EntityId> = self.entities.keys().copied().collect();
        let mut before = Vec::new();
        let mut after = Vec::new();
        for id in ids {
            let Some(e) = self.entities.get(&id).cloned() else {
                continue;
            };
            let Some(layer) = self.layers.get(&e.layer_id) else {
                continue;
            };
            if !layer.visible || layer.locked {
                continue;
            }
            if let Some(stretched) = modify::stretch_entity(&e, crossing, dx, dy) {
                before.push(e);
                after.push(stretched);
            }
        }
        let count = after.len() as u32;
        if count > 0 {
            for e in &after {
                self.insert_entity_raw(e.clone());
            }
            self.undo_stack
                .push(UndoCommand::ReplaceEntities { before, after });
            self.dirty = true;
        }
        Ok(count)
    }

    pub fn array_rectangular(
        &mut self,
        ids: &[EntityId],
        rows: u32,
        cols: u32,
        row_spacing: f64,
        col_spacing: f64,
    ) -> Result<Vec<EntityId>, CadError> {
        if ids.is_empty() {
            return Ok(Vec::new());
        }
        let r_cnt = rows.clamp(1, 50);
        let c_cnt = cols.clamp(1, 50);
        let sources: Vec<Entity2D> = ids
            .iter()
            .filter_map(|id| self.entities.get(id).cloned())
            .collect();
        if sources.is_empty() {
            return Ok(Vec::new());
        }
        let mut added = Vec::new();
        let mut new_ids = Vec::new();
        for r in 0..r_cnt {
            for c in 0..c_cnt {
                if r == 0 && c == 0 {
                    continue;
                }
                let dx = (c as f64) * col_spacing;
                let dy = (r as f64) * row_spacing;
                for src in &sources {
                    let mut copy = modify::translate_entity(src, dx, dy);
                    copy.id = self.alloc_entity_id();
                    new_ids.push(copy.id);
                    added.push(copy);
                }
            }
        }
        for e in &added {
            self.insert_entity_raw(e.clone());
        }
        if !added.is_empty() {
            self.undo_stack.push(UndoCommand::AddEntities(added));
            self.dirty = true;
        }
        Ok(new_ids)
    }

    pub fn array_polar(
        &mut self,
        ids: &[EntityId],
        center: Point2D,
        item_count: u32,
        fill_angle_deg: f64,
        rotate_items: bool,
    ) -> Result<Vec<EntityId>, CadError> {
        if ids.is_empty() {
            return Ok(Vec::new());
        }
        let count = item_count.clamp(2, 120);
        let sources: Vec<Entity2D> = ids
            .iter()
            .filter_map(|id| self.entities.get(id).cloned())
            .collect();
        if sources.is_empty() {
            return Ok(Vec::new());
        }
        let fill_rad = fill_angle_deg.to_radians();
        let full_circle = (fill_angle_deg.abs() - 360.0).abs() < 1e-3;
        let step = if full_circle {
            fill_rad / (count as f64)
        } else {
            fill_rad / ((count - 1).max(1) as f64)
        };
        let mut added = Vec::new();
        let mut new_ids = Vec::new();
        for i in 1..count {
            let ang = (i as f64) * step;
            for src in &sources {
                let mut copy = if rotate_items {
                    modify::rotate_entity(src, center, ang)
                } else {
                    let g0 = src.grips().first().copied().unwrap_or(center);
                    let g1 = geometry::rotate_point(g0, center, ang);
                    modify::translate_entity(src, g1.x - g0.x, g1.y - g0.y)
                };
                copy.id = self.alloc_entity_id();
                new_ids.push(copy.id);
                added.push(copy);
            }
        }
        for e in &added {
            self.insert_entity_raw(e.clone());
        }
        if !added.is_empty() {
            self.undo_stack.push(UndoCommand::AddEntities(added));
            self.dirty = true;
        }
        Ok(new_ids)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn chamfer_lines(
        &mut self,
        id1: EntityId,
        pick1: Point2D,
        id2: EntityId,
        pick2: Point2D,
        dist1: f64,
        dist2: f64,
    ) -> Result<bool, CadError> {
        if id1 == id2 {
            return Ok(false);
        }
        let e1 = self.ensure_entity_editable(id1)?.clone();
        let e2 = self.ensure_entity_editable(id2)?.clone();
        let (a1, b1) = match e1.geometry {
            EntityGeometry::Line { start, end } => (start, end),
            _ => {
                return Err(CadError::InvalidOperation {
                    reason: "Chamfer requires two Line entities".into(),
                });
            }
        };
        let (a2, b2) = match e2.geometry {
            EntityGeometry::Line { start, end } => (start, end),
            _ => {
                return Err(CadError::InvalidOperation {
                    reason: "Chamfer requires two Line entities".into(),
                });
            }
        };
        let Some((ng1, ng2, bevel_opt)) =
            modify::chamfer_two_lines(a1, b1, pick1, a2, b2, pick2, dist1, dist2)
        else {
            return Ok(false);
        };
        let mut after1 = e1.clone();
        after1.geometry = ng1;
        let mut after2 = e2.clone();
        after2.geometry = ng2;
        self.insert_entity_raw(after1.clone());
        self.insert_entity_raw(after2.clone());
        let mut after = vec![after1, after2];
        if let Some(bevel_geom) = bevel_opt {
            let bevel_id = self.alloc_entity_id();
            let mut bevel_ent = Entity2D::new(bevel_id, e1.layer_id, bevel_geom);
            bevel_ent.color_override = e1.color_override;
            bevel_ent.lineweight_override = e1.lineweight_override;
            bevel_ent.linetype_override = e1.linetype_override;
            self.insert_entity_raw(bevel_ent.clone());
            after.push(bevel_ent);
        }
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![e1, e2],
            after,
        });
        self.dirty = true;
        Ok(true)
    }

    pub fn break_entity_at(
        &mut self,
        entity_id: EntityId,
        p1: Point2D,
        p2: Option<Point2D>,
    ) -> Result<Vec<EntityId>, CadError> {
        let target = self.ensure_entity_editable(entity_id)?.clone();
        let Some(parts) = modify::break_entity(&target.geometry, p1, p2) else {
            return Err(CadError::InvalidOperation {
                reason: "Cannot break this entity at the specified point(s)".into(),
            });
        };
        let removed = self.remove_entity_raw(entity_id).unwrap();
        let mut added = Vec::with_capacity(parts.len());
        let mut out_ids = Vec::with_capacity(parts.len());
        for geom in parts {
            let id = self.alloc_entity_id();
            let mut e = Entity2D::new(id, target.layer_id, geom);
            e.color_override = target.color_override;
            e.lineweight_override = target.lineweight_override;
            e.linetype_override = target.linetype_override;
            out_ids.push(id);
            self.insert_entity_raw(e.clone());
            added.push(e);
        }
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![removed],
            after: added,
        });
        self.dirty = true;
        Ok(out_ids)
    }

    pub fn join_entities_by_ids(
        &mut self,
        ids: &[EntityId],
        tolerance: f64,
    ) -> Result<EntityId, CadError> {
        if ids.len() < 2 {
            return Err(CadError::InvalidOperation {
                reason: "Select at least 2 entities to join".into(),
            });
        }
        let mut before = Vec::with_capacity(ids.len());
        for id in ids {
            before.push(self.ensure_entity_editable(*id)?.clone());
        }
        let Some(joined_geom) = modify::join_entities(&before, tolerance) else {
            return Err(CadError::InvalidOperation {
                reason: "Selected entities are not collinear or connected within tolerance".into(),
            });
        };
        let first = before[0].clone();
        for e in &before {
            self.remove_entity_raw(e.id);
        }
        let new_id = self.alloc_entity_id();
        let mut joined = Entity2D::new(new_id, first.layer_id, joined_geom);
        joined.color_override = first.color_override;
        joined.lineweight_override = first.lineweight_override;
        joined.linetype_override = first.linetype_override;
        self.insert_entity_raw(joined.clone());
        self.selected_ids.clear();
        self.selected_ids.insert(new_id);
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before,
            after: vec![joined],
        });
        self.dirty = true;
        Ok(new_id)
    }

    pub fn explode_entities(&mut self, ids: &[EntityId]) -> Result<Vec<EntityId>, CadError> {
        if ids.is_empty() {
            return Ok(Vec::new());
        }
        let mut before = Vec::new();
        let mut after = Vec::new();
        let mut new_ids = Vec::new();
        for id in ids {
            let e = self.ensure_entity_editable(*id)?.clone();
            if matches!(e.geometry, EntityGeometry::BlockReference { .. }) {
                let children = block::expand_block_reference(&e, &self.blocks);
                if !children.is_empty() {
                    before.push(e);
                    for mut child in children {
                        child.id = self.alloc_entity_id();
                        new_ids.push(child.id);
                        after.push(child);
                    }
                }
            } else if let Some(parts) = modify::explode_entity(&e) {
                before.push(e.clone());
                for geom in parts {
                    let nid = self.alloc_entity_id();
                    let mut child = Entity2D::new(nid, e.layer_id, geom);
                    child.color_override = e.color_override;
                    child.lineweight_override = e.lineweight_override;
                    child.linetype_override = e.linetype_override;
                    new_ids.push(nid);
                    after.push(child);
                }
            }
        }
        if before.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "No explodable entities selected (Polyline, Rectangle, Dimension, Hatch, Block)".into(),
            });
        }
        for e in &before {
            self.remove_entity_raw(e.id);
        }
        for e in &after {
            self.insert_entity_raw(e.clone());
        }
        self.undo_stack
            .push(UndoCommand::ReplaceEntities { before, after });
        self.dirty = true;
        Ok(new_ids)
    }

    // ---- Undo / Redo ----

    pub fn undo(&mut self) -> bool {
        let Some(cmd) = self.undo_stack.pop_undo() else {
            return false;
        };
        match &cmd {
            UndoCommand::AddEntities(added) => {
                for e in added {
                    self.remove_entity_raw(e.id);
                }
            }
            UndoCommand::RemoveEntities(removed) => {
                for e in removed {
                    self.insert_entity_raw(e.clone());
                }
            }
            UndoCommand::ReplaceEntities { before, after } => {
                let before_ids: HashSet<EntityId> = before.iter().map(|e| e.id).collect();
                for e in after {
                    if !before_ids.contains(&e.id) {
                        self.remove_entity_raw(e.id);
                    }
                }
                for e in before {
                    self.insert_entity_raw(e.clone());
                }
            }
            UndoCommand::AddLayer(layer) => {
                self.layers.remove(&layer.id);
                self.layer_order.retain(|id| *id != layer.id);
                if self.active_layer_id == layer.id {
                    self.active_layer_id = *self.layer_order.first().unwrap_or(&0);
                }
            }
            UndoCommand::UpdateLayer { before, .. } => {
                self.layers.insert(before.id, before.clone());
            }
            UndoCommand::RemoveLayer {
                layer,
                reassigned_entity_ids,
                prev_active_layer_id,
            } => {
                self.layers.insert(layer.id, layer.clone());
                if !self.layer_order.contains(&layer.id) {
                    self.layer_order.push(layer.id);
                }
                for eid in reassigned_entity_ids {
                    if let Some(e) = self.entities.get_mut(eid) {
                        e.layer_id = layer.id;
                    }
                }
                self.active_layer_id = *prev_active_layer_id;
            }
            UndoCommand::CreateBlock {
                def,
                removed_sources,
                added_ref,
            } => {
                if let Some(br) = added_ref {
                    self.remove_entity_raw(br.id);
                }
                for src in removed_sources {
                    self.insert_entity_raw(src.clone());
                }
                self.blocks.remove(&def.name);
            }
            UndoCommand::DeleteBlock { def } => {
                self.blocks.insert(def.name.clone(), def.clone());
            }
        }
        self.undo_stack.push_redo(cmd);
        self.dirty = true;
        true
    }

    pub fn redo(&mut self) -> bool {
        let Some(cmd) = self.undo_stack.pop_redo() else {
            return false;
        };
        match &cmd {
            UndoCommand::AddEntities(added) => {
                for e in added {
                    self.insert_entity_raw(e.clone());
                }
            }
            UndoCommand::RemoveEntities(removed) => {
                for e in removed {
                    self.remove_entity_raw(e.id);
                }
            }
            UndoCommand::ReplaceEntities { before, after } => {
                let after_ids: HashSet<EntityId> = after.iter().map(|e| e.id).collect();
                for e in before {
                    if !after_ids.contains(&e.id) {
                        self.remove_entity_raw(e.id);
                    }
                }
                for e in after {
                    self.insert_entity_raw(e.clone());
                }
            }
            UndoCommand::AddLayer(layer) => {
                self.layers.insert(layer.id, layer.clone());
                if !self.layer_order.contains(&layer.id) {
                    self.layer_order.push(layer.id);
                }
            }
            UndoCommand::UpdateLayer { after, .. } => {
                self.layers.insert(after.id, after.clone());
            }
            UndoCommand::RemoveLayer {
                layer,
                reassigned_entity_ids,
                ..
            } => {
                self.layers.remove(&layer.id);
                self.layer_order.retain(|id| *id != layer.id);
                for eid in reassigned_entity_ids {
                    if let Some(e) = self.entities.get_mut(eid) {
                        e.layer_id = 0;
                    }
                }
                if self.active_layer_id == layer.id {
                    self.active_layer_id = 0;
                }
            }
            UndoCommand::CreateBlock {
                def,
                removed_sources,
                added_ref,
            } => {
                self.blocks.insert(def.name.clone(), def.clone());
                for src in removed_sources {
                    self.remove_entity_raw(src.id);
                }
                if let Some(br) = added_ref {
                    self.insert_entity_raw(br.clone());
                }
            }
            UndoCommand::DeleteBlock { def } => {
                self.blocks.remove(&def.name);
            }
        }
        self.undo_stack.push_undo_only(cmd);
        self.dirty = true;
        true
    }

    // ---- Bounds & Viewport-Culled Render Buffer ----

    pub fn document_bounds(&self) -> Option<Bounds2D> {
        let mut acc: Option<Bounds2D> = None;
        for e in self.entities.values() {
            if !self.layers.get(&e.layer_id).is_some_and(|l| l.visible) {
                continue;
            }
            let Some(b) = self.entity_try_bounds(e) else {
                continue;
            };
            acc = Some(match acc {
                None => b,
                Some(prev) => prev.union(&b),
            });
        }
        acc
    }

    pub fn build_render_buffer(&self, viewport: Bounds2D, world_per_px: f64) -> RenderBuffer {
        self.build_render_buffer_impl(viewport, world_per_px, false)
    }

    /// Build a print-quality vector buffer for PDF export or system printing:
    /// - Ignores `selected_ids` completely (no cyan highlight or grips)
    /// - Skips hidden layers and infinite `XLine` construction lines
    /// - Uses smooth print-grade curve tessellation (`<= 0.08 mm` chord error on paper)
    pub fn build_plot_buffer(&self, plot_bounds: Bounds2D, world_units_per_mm: f64) -> RenderBuffer {
        self.build_render_buffer_impl(plot_bounds, world_units_per_mm.max(1e-6), true)
    }

    fn build_render_buffer_impl(
        &self,
        viewport: Bounds2D,
        world_per_px: f64,
        is_plot: bool,
    ) -> RenderBuffer {
        let mut ids = self.spatial.query_bounds(viewport);
        if !is_plot {
            // Append all XLines since they are infinite and excluded from the R-tree.
            for e in self.entities.values() {
                if matches!(e.geometry, EntityGeometry::XLine { .. }) {
                    ids.push(e.id);
                }
            }
        }

        let mut seen = HashSet::with_capacity(ids.len());
        let mut segments: Vec<f32> = Vec::with_capacity(ids.len() * 8);
        let mut segment_colors: Vec<u32> = Vec::with_capacity(ids.len() * 2);
        let mut segment_widths: Vec<f32> = Vec::with_capacity(ids.len() * 2);
        let mut segment_linetypes: Vec<u8> = Vec::with_capacity(ids.len() * 2);
        let mut segment_entity_ids: Vec<u64> = Vec::with_capacity(ids.len() * 2);
        let mut segment_selected: Vec<u8> = Vec::with_capacity(ids.len() * 2);
        let mut points: Vec<f32> = Vec::new();
        let mut point_colors: Vec<u32> = Vec::new();
        let mut point_entity_ids: Vec<u64> = Vec::new();
        let mut point_selected: Vec<u8> = Vec::new();
        let mut filled_polygons: Vec<FilledPolygon> = Vec::new();
        let mut texts: Vec<TextPrimitive> = Vec::new();
        let mut images: Vec<RenderImage> = Vec::new();
        let mut selected_grips: Vec<f32> = Vec::new();
        let mut visible_entities = 0u32;

        #[allow(clippy::too_many_arguments)]
        let push_seg = |a: Point2D,
                        b: Point2D,
                        color: u32,
                        width: f32,
                        lt: u8,
                        eid: u64,
                        sel: u8,
                        segs: &mut Vec<f32>,
                        cols: &mut Vec<u32>,
                        wids: &mut Vec<f32>,
                        lts: &mut Vec<u8>,
                        eids: &mut Vec<u64>,
                        sels: &mut Vec<u8>| {
            segs.push(a.x as f32);
            segs.push(a.y as f32);
            segs.push(b.x as f32);
            segs.push(b.y as f32);
            cols.push(color);
            wids.push(width);
            lts.push(lt);
            eids.push(eid);
            sels.push(sel);
        };

        for id in ids {
            if !seen.insert(id) {
                continue;
            }
            let Some(e) = self.entities.get(&id) else {
                continue;
            };
            let Some(layer) = self.layers.get(&e.layer_id) else {
                continue;
            };
            if !layer.visible {
                continue;
            }
            let color = e.color_override.unwrap_or(layer.color_argb);
            let width = e.lineweight_override.unwrap_or(layer.lineweight_mm);
            let eff_lt = e.linetype_override.unwrap_or(layer.linetype);
            let lt_code = eff_lt.code();
            let is_sel = !is_plot && self.selected_ids.contains(&e.id);
            let sel_flag = if is_sel { 1u8 } else { 0u8 };

            if is_sel && !matches!(e.geometry, EntityGeometry::XLine { .. }) {
                for g in e.grips() {
                    selected_grips.push(g.x as f32);
                    selected_grips.push(g.y as f32);
                }
            }

            match &e.geometry {
                EntityGeometry::Line { start, end } => {
                    visible_entities += 1;
                    push_seg(
                        *start,
                        *end,
                        color,
                        width,
                        lt_code,
                        e.id,
                        sel_flag,
                        &mut segments,
                        &mut segment_colors,
                        &mut segment_widths,
                        &mut segment_linetypes,
                        &mut segment_entity_ids,
                        &mut segment_selected,
                    );
                }
                EntityGeometry::Polyline {
                    points: pts,
                    closed,
                } => {
                    visible_entities += 1;
                    for w in pts.windows(2) {
                        push_seg(
                            w[0],
                            w[1],
                            color,
                            width,
                            lt_code,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_linetypes,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                    }
                    if *closed && pts.len() >= 2 {
                        push_seg(
                            *pts.last().unwrap(),
                            pts[0],
                            color,
                            width,
                            lt_code,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_linetypes,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                    }
                }
                EntityGeometry::Rectangle { p1, p2 } => {
                    visible_entities += 1;
                    let c = geometry::rect_corners(*p1, *p2);
                    for i in 0..4 {
                        push_seg(
                            c[i],
                            c[(i + 1) % 4],
                            color,
                            width,
                            lt_code,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_linetypes,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                    }
                }
                EntityGeometry::Circle { center, radius } => {
                    visible_entities += 1;
                    let n = if is_plot {
                        geometry::plot_arc_segments(*radius, std::f64::consts::TAU, world_per_px)
                    } else {
                        geometry::adaptive_arc_segments(*radius, std::f64::consts::TAU, world_per_px)
                    };
                    let start_len = segments.len();
                    geometry::tessellate_arc(*center, *radius, 0.0, std::f64::consts::TAU, n, &mut segments);
                    let added = (segments.len() - start_len) / 4;
                    segment_colors.resize(segment_colors.len() + added, color);
                    segment_widths.resize(segment_widths.len() + added, width);
                    segment_linetypes.resize(segment_linetypes.len() + added, lt_code);
                    segment_entity_ids.resize(segment_entity_ids.len() + added, e.id);
                    segment_selected.resize(segment_selected.len() + added, sel_flag);
                }
                EntityGeometry::Arc {
                    center,
                    radius,
                    start_angle,
                    end_angle,
                } => {
                    visible_entities += 1;
                    let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
                    let n = if is_plot {
                        geometry::plot_arc_segments(*radius, sweep, world_per_px)
                    } else {
                        geometry::adaptive_arc_segments(*radius, sweep, world_per_px)
                    };
                    let start_len = segments.len();
                    geometry::tessellate_arc(*center, *radius, *start_angle, *end_angle, n, &mut segments);
                    let added = (segments.len() - start_len) / 4;
                    segment_colors.resize(segment_colors.len() + added, color);
                    segment_widths.resize(segment_widths.len() + added, width);
                    segment_linetypes.resize(segment_linetypes.len() + added, lt_code);
                    segment_entity_ids.resize(segment_entity_ids.len() + added, e.id);
                    segment_selected.resize(segment_selected.len() + added, sel_flag);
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
                    visible_entities += 1;
                    let ts = self.resolve_text_style(style_name);
                    let is_custom_style = !style_name.eq_ignore_ascii_case("Standard");
                    let use_style_font = is_custom_style
                        && layer.text_font.eq_ignore_ascii_case("OSIFont")
                        && !layer.text_bold
                        && !layer.text_italic;
                    let base_font = if use_style_font {
                        ts.font_name.clone()
                    } else {
                        layer.text_font.clone()
                    };
                    let base_bold = if use_style_font { ts.is_bold } else { layer.text_bold };
                    let base_italic = if use_style_font { ts.is_italic } else { layer.text_italic };
                    let res_font = font_name
                        .as_deref()
                        .filter(|s| !s.trim().is_empty())
                        .map(|s| s.to_string())
                        .unwrap_or(base_font);
                    let res_bold = is_bold.unwrap_or(base_bold);
                    let res_italic = is_italic.unwrap_or(base_italic);
                    let res_wf = if width_factor.is_finite() && *width_factor > 0.05 && (*width_factor - 1.0).abs() > 1e-4 {
                        *width_factor
                    } else if is_custom_style {
                        ts.width_factor
                    } else {
                        *width_factor
                    };
                    let res_obl = if oblique_angle_deg.is_finite() && oblique_angle_deg.abs() > 1e-4 {
                        *oblique_angle_deg
                    } else if is_custom_style {
                        ts.oblique_angle_deg
                    } else {
                        *oblique_angle_deg
                    };
                    texts.push(TextPrimitive {
                        entity_id: e.id,
                        x: position.x as f32,
                        y: position.y as f32,
                        height: *height as f32,
                        rotation_rad: *rotation_rad as f32,
                        color_argb: color,
                        content: content.clone(),
                        selected: is_sel,
                        h_align: *h_align,
                        v_align: *v_align,
                        wrap_width: *wrap_width as f32,
                        font_name: res_font,
                        is_bold: res_bold,
                        is_italic: res_italic,
                        width_factor: res_wf as f32,
                        oblique_angle_deg: res_obl as f32,
                    });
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
                    visible_entities += 1;
                    let ds = self.resolve_dim_style(dim_style_name);
                    let eff_placement_v = text_placement_v_override.unwrap_or(ds.text_placement_v);
                    let eff_aligned = text_aligned_override.unwrap_or(ds.text_aligned);
                    let dts = self.resolve_text_style(&ds.text_style);
                    let dim_font_name = if !ds.font_name.trim().is_empty() {
                        ds.font_name.clone()
                    } else {
                        dts.font_name.clone()
                    };
                    let dim_font_bold = ds.text_bold;
                    let dim_font_italic = ds.text_italic;
                    let dim_line_col = ds.dim_line_color.unwrap_or(color);
                    let ext_line_col = ds.ext_line_color.unwrap_or(color);
                    let dim_text_col = ds.text_color.unwrap_or(color);

                    let emit_arrow = |tip: Point2D,
                                      dir_into: Point2D,
                                      arrow_sz: f64,
                                      segs: &mut Vec<f32>,
                                      cols: &mut Vec<u32>,
                                      widths: &mut Vec<f32>,
                                      lts: &mut Vec<u8>,
                                      eids: &mut Vec<u64>,
                                      sels: &mut Vec<u8>,
                                      fills: &mut Vec<FilledPolygon>| {
                        if arrow_sz <= geometry::EPS {
                            return;
                        }
                        let len = dir_into.len();
                        if len <= geometry::EPS {
                            return;
                        }
                        let ux = dir_into.x / len;
                        let uy = dir_into.y / len;
                        let nx = -uy;
                        let ny = ux;
                        let stroke_w = (width * 0.85).max(0.16);
                        match ds.arrow_type {
                            DimArrowType::ClosedFilled => {
                                let hw = arrow_sz * 0.22;
                                let b1 = tip.add(ux * arrow_sz + nx * hw, uy * arrow_sz + ny * hw);
                                let b2 = tip.add(ux * arrow_sz - nx * hw, uy * arrow_sz - ny * hw);
                                fills.push(FilledPolygon {
                                    entity_id: e.id,
                                    color_argb: dim_line_col,
                                    selected: is_sel,
                                    outer: vec![
                                        tip.x as f32, tip.y as f32,
                                        b1.x as f32, b1.y as f32,
                                        b2.x as f32, b2.y as f32,
                                    ],
                                    holes: Vec::new(),
                                });
                            }
                            DimArrowType::ClosedBlank => {
                                let hw = arrow_sz * 0.22;
                                let b1 = tip.add(ux * arrow_sz + nx * hw, uy * arrow_sz + ny * hw);
                                let b2 = tip.add(ux * arrow_sz - nx * hw, uy * arrow_sz - ny * hw);
                                for (a, b) in [(tip, b1), (b1, b2), (b2, tip)] {
                                    push_seg(a, b, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), e.id, sel_flag, segs, cols, widths, lts, eids, sels);
                                }
                            }
                            DimArrowType::Open30 => {
                                let hw = arrow_sz * 0.268; // tan(15°)
                                let b1 = tip.add(ux * arrow_sz + nx * hw, uy * arrow_sz + ny * hw);
                                let b2 = tip.add(ux * arrow_sz - nx * hw, uy * arrow_sz - ny * hw);
                                for bpt in [b1, b2] {
                                    push_seg(tip, bpt, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), e.id, sel_flag, segs, cols, widths, lts, eids, sels);
                                }
                            }
                            DimArrowType::Open90 => {
                                let d = arrow_sz * 0.55;
                                let b1 = tip.add(ux * d + nx * d, uy * d + ny * d);
                                let b2 = tip.add(ux * d - nx * d, uy * d - ny * d);
                                for bpt in [b1, b2] {
                                    push_seg(tip, bpt, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), e.id, sel_flag, segs, cols, widths, lts, eids, sels);
                                }
                            }
                            DimArrowType::ArchitecturalTick => {
                                let half = arrow_sz * 0.55;
                                let tx = (ux - uy) * 0.7071 * half;
                                let ty = (ux + uy) * 0.7071 * half;
                                push_seg(
                                    tip.add(-tx, -ty),
                                    tip.add(tx, ty),
                                    dim_line_col,
                                    (width * 1.15).max(0.22),
                                    LineTypeKind::Continuous.code(),
                                    e.id,
                                    sel_flag,
                                    segs,
                                    cols,
                                    widths,
                                    lts,
                                    eids,
                                    sels,
                                );
                            }
                            DimArrowType::Oblique => {
                                let half = arrow_sz * 0.65;
                                let tx = (ux - uy) * 0.7071 * half;
                                let ty = (ux + uy) * 0.7071 * half;
                                push_seg(
                                    tip.add(-tx, -ty),
                                    tip.add(tx, ty),
                                    dim_line_col,
                                    (width * 0.75).max(0.14),
                                    LineTypeKind::Continuous.code(),
                                    e.id,
                                    sel_flag,
                                    segs,
                                    cols,
                                    widths,
                                    lts,
                                    eids,
                                    sels,
                                );
                            }
                            DimArrowType::Dot => {
                                let r = arrow_sz * 0.25;
                                let mut outer = Vec::with_capacity(24);
                                for k in 0..12 {
                                    let a = std::f64::consts::TAU * (k as f64) / 12.0;
                                    outer.push((tip.x + r * a.cos()) as f32);
                                    outer.push((tip.y + r * a.sin()) as f32);
                                }
                                fills.push(FilledPolygon {
                                    entity_id: e.id,
                                    color_argb: dim_line_col,
                                    selected: is_sel,
                                    outer,
                                    holes: Vec::new(),
                                });
                            }
                            DimArrowType::DotBlank => {
                                let r = arrow_sz * 0.25;
                                let segs_n = 16usize;
                                let mut prev = Point2D::new(tip.x + r, tip.y);
                                for k in 1..=segs_n {
                                    let a = std::f64::consts::TAU * (k as f64) / (segs_n as f64);
                                    let next = Point2D::new(tip.x + r * a.cos(), tip.y + r * a.sin());
                                    push_seg(prev, next, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), e.id, sel_flag, segs, cols, widths, lts, eids, sels);
                                    prev = next;
                                }
                            }
                            DimArrowType::OriginIndicator => {
                                let r = arrow_sz * 0.28;
                                let segs_n = 16usize;
                                let mut prev = Point2D::new(tip.x + r, tip.y);
                                for k in 1..=segs_n {
                                    let a = std::f64::consts::TAU * (k as f64) / (segs_n as f64);
                                    let next = Point2D::new(tip.x + r * a.cos(), tip.y + r * a.sin());
                                    push_seg(prev, next, dim_line_col, stroke_w, LineTypeKind::Continuous.code(), e.id, sel_flag, segs, cols, widths, lts, eids, sels);
                                    prev = next;
                                }
                                let half = arrow_sz * 0.48;
                                let tx = (ux - uy) * 0.7071 * half;
                                let ty = (ux + uy) * 0.7071 * half;
                                push_seg(tip.add(-tx, -ty), tip.add(tx, ty), dim_line_col, stroke_w, LineTypeKind::Continuous.code(), e.id, sel_flag, segs, cols, widths, lts, eids, sels);
                            }
                            DimArrowType::None => {}
                        }
                    };

                    if let Some(cache) = block_cache {
                        // Emit the imported *D... block visual cache tagged with the parent Dimension's ID
                        // so selecting any part selects the entire dimension and never duplicates labels.
                        for seg in &cache.segments {
                            let seg_col = seg.color_override.unwrap_or(color);
                            let seg_w = seg
                                .lineweight_override
                                .unwrap_or((width * 0.7).max(0.13));
                            let seg_lt = seg.linetype_override.map(|l| l.code()).unwrap_or(lt_code);
                            push_seg(
                                seg.start,
                                seg.end,
                                seg_col,
                                seg_w,
                                seg_lt,
                                e.id,
                                sel_flag,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                            );
                        }
                        if let Some(lbl) = &cache.label {
                            texts.push(TextPrimitive {
                                entity_id: e.id,
                                x: lbl.position.x as f32,
                                y: lbl.position.y as f32,
                                height: lbl.height as f32,
                                rotation_rad: lbl.rotation_rad as f32,
                                color_argb: lbl.color_override.unwrap_or(dim_text_col),
                                content: lbl.content.clone(),
                                selected: is_sel,
                                h_align: lbl.h_align,
                                v_align: lbl.v_align,
                                wrap_width: lbl.wrap_width as f32,
                                font_name: dim_font_name.clone(),
                                is_bold: dim_font_bold,
                                is_italic: dim_font_italic,
                                width_factor: dts.width_factor as f32,
                                oblique_angle_deg: dts.oblique_angle_deg as f32,
                            });
                        }
                    } else if let Some(ang) = angular {
                        let eff_h = ds.eff_text_height().max(0.001);
                        let ext_off = ds.eff_ext_offset();
                        let ext_exe = ds.eff_ext_extend();
                        let arrow_sz = ds.eff_arrow_size();
                        let gap = ds.eff_text_gap();
                        // Compute angle once for exact formatted label width (honoring angular_precision)
                        let prelim = geometry::compute_angular_dim_styled(
                            ang.vertex,
                            ang.arm1,
                            ang.arm2,
                            ang.arc_point,
                            ang.two_line,
                            ext_off,
                            ext_exe,
                            arrow_sz,
                            eff_h,
                            gap,
                            eff_placement_v,
                            eff_aligned,
                            None,
                        );
                        let formatted_override = prelim.as_ref().map(|p| {
                            let formatted_ang = styles::format_dim_angular(p.angle_deg, &ds);
                            match text_override {
                                Some(ov) if !ov.trim().is_empty() => {
                                    let replaced = ov.replace("<>", &formatted_ang);
                                    mtext::parse_mtext(&replaced, eff_h).text
                                }
                                _ => formatted_ang,
                            }
                        });
                        if let Some(comp) = geometry::compute_angular_dim_styled(
                            ang.vertex,
                            ang.arm1,
                            ang.arm2,
                            ang.arc_point,
                            ang.two_line,
                            ext_off,
                            ext_exe,
                            arrow_sz,
                            eff_h,
                            gap,
                            eff_placement_v,
                            eff_aligned,
                            formatted_override.as_deref(),
                        ) {
                            let dim_w = (width * 0.7).max(0.13);
                            if !ds.suppress_ext_1 {
                                push_seg(
                                    comp.ext1.0,
                                    comp.ext1.1,
                                    ext_line_col,
                                    dim_w,
                                    LineTypeKind::Continuous.code(),
                                    e.id,
                                    sel_flag,
                                    &mut segments,
                                    &mut segment_colors,
                                    &mut segment_widths,
                                    &mut segment_linetypes,
                                    &mut segment_entity_ids,
                                    &mut segment_selected,
                                );
                            }
                            if !ds.suppress_ext_2 {
                                push_seg(
                                    comp.ext2.0,
                                    comp.ext2.1,
                                    ext_line_col,
                                    dim_w,
                                    LineTypeKind::Continuous.code(),
                                    e.id,
                                    sel_flag,
                                    &mut segments,
                                    &mut segment_colors,
                                    &mut segment_widths,
                                    &mut segment_linetypes,
                                    &mut segment_entity_ids,
                                    &mut segment_selected,
                                );
                            }
                            // Emit all arc sub-spans (split cleanly for Centered, or interior + exterior tails for narrow).
                            for &(sa, ea) in &comp.arc_spans {
                                let sw = ea - sa;
                                if sw <= 1e-5 {
                                    continue;
                                }
                                let steps = if is_plot {
                                    geometry::plot_arc_segments(comp.radius, sw, world_per_px)
                                } else {
                                    geometry::adaptive_arc_segments(
                                        comp.radius,
                                        sw,
                                        world_per_px,
                                    )
                                };
                                let mut arc_flat = Vec::with_capacity(steps * 4);
                                geometry::tessellate_arc(
                                    comp.vertex,
                                    comp.radius,
                                    sa,
                                    ea,
                                    steps,
                                    &mut arc_flat,
                                );
                                for chunk in arc_flat.chunks_exact(4) {
                                    push_seg(
                                        Point2D::new(chunk[0] as f64, chunk[1] as f64),
                                        Point2D::new(chunk[2] as f64, chunk[3] as f64),
                                        dim_line_col,
                                        dim_w,
                                        LineTypeKind::Continuous.code(),
                                        e.id,
                                        sel_flag,
                                        &mut segments,
                                        &mut segment_colors,
                                        &mut segment_widths,
                                        &mut segment_linetypes,
                                        &mut segment_entity_ids,
                                        &mut segment_selected,
                                    );
                                }
                            }
                            let eff_arrow = if comp.is_narrow {
                                arrow_sz
                            } else {
                                arrow_sz.min((comp.radius * comp.sweep_angle * 0.35).max(0.0))
                            };
                            emit_arrow(
                                comp.arrow_start.0,
                                comp.arrow_start.1,
                                eff_arrow,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                                &mut filled_polygons,
                            );
                            emit_arrow(
                                comp.arrow_end.0,
                                comp.arrow_end.1,
                                eff_arrow,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                                &mut filled_polygons,
                            );
                            texts.push(TextPrimitive {
                                entity_id: e.id,
                                x: comp.label_pos.x as f32,
                                y: comp.label_pos.y as f32,
                                height: eff_h as f32,
                                rotation_rad: comp.label_rot_rad as f32,
                                color_argb: dim_text_col,
                                content: comp.label,
                                selected: is_sel,
                                h_align: 1,
                                v_align: 1,
                                wrap_width: 0.0,
                                font_name: dim_font_name.clone(),
                                is_bold: dim_font_bold,
                                is_italic: dim_font_italic,
                                width_factor: dts.width_factor as f32,
                                oblique_angle_deg: dts.oblique_angle_deg as f32,
                            });
                        }
                    } else {
                        let eff_h = if self.dim_styles.contains_key(dim_style_name) {
                            ds.eff_text_height()
                        } else {
                            *text_height
                        };
                        let (d1, d2) =
                            geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                        let ext_off = ds.eff_ext_offset();
                        let ext_exe = ds.eff_ext_extend();
                        let offset_ext = |base: Point2D, target: Point2D| -> (Point2D, Point2D) {
                            let v = target.sub(base);
                            let l = v.len();
                            if l <= geometry::EPS {
                                return (base, target);
                            }
                            let ux = v.x / l;
                            let uy = v.y / l;
                            let s = if ext_off > 0.0 && l > ext_off * 1.2 {
                                base.add(ux * ext_off, uy * ext_off)
                            } else {
                                base
                            };
                            let end = target.add(ux * ext_exe, uy * ext_exe);
                            (s, end)
                        };
                        let (e1s, e1e) = offset_ext(*p1, d1);
                        let (e2s, e2e) = offset_ext(*p2, d2);
                        let dim_w = (width * 0.7).max(0.13);
                        if !ds.suppress_ext_1 {
                            push_seg(
                                e1s,
                                e1e,
                                ext_line_col,
                                dim_w,
                                LineTypeKind::Continuous.code(),
                                e.id,
                                sel_flag,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                            );
                        }
                        if !ds.suppress_ext_2 {
                            push_seg(
                                e2s,
                                e2e,
                                ext_line_col,
                                dim_w,
                                LineTypeKind::Continuous.code(),
                                e.id,
                                sel_flag,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                            );
                        }
                        let dir = d2.sub(d1);
                        let len = dir.len();
                        if len > geometry::EPS {
                            let arrow_sz = ds.eff_arrow_size().min(len * 0.35);
                            let ux = dir.x / len;
                            let uy = dir.y / len;
                            let mut rot = uy.atan2(ux);
                            if rot > std::f64::consts::FRAC_PI_2 {
                                rot -= std::f64::consts::PI;
                            } else if rot <= -std::f64::consts::FRAC_PI_2 {
                                rot += std::f64::consts::PI;
                            }
                            let text_rot = if eff_aligned { rot } else { 0.0 };
                            let nx = -rot.sin();
                            let ny = rot.cos();
                            let gap = ds.eff_text_gap();
                            let formatted_len = styles::format_dim_linear(len, &ds);
                            let label = match text_override {
                                Some(ov) if !ov.trim().is_empty() => {
                                    let replaced = ov.replace("<>", &formatted_len);
                                    mtext::parse_mtext(&replaced, eff_h).text
                                }
                                _ => formatted_len,
                            };
                            // Oriented bounding-box half-extents projected onto dim-line & perpendicular axes.
                            let text_w = (label.chars().count().max(1) as f64) * eff_h * 0.65;
                            let text_h = eff_h;
                            let u_dim = Point2D::new(ux, uy);
                            let u_n = Point2D::new(nx, ny);
                            let u_t = Point2D::new(text_rot.cos(), text_rot.sin());
                            let u_tn = Point2D::new(-text_rot.sin(), text_rot.cos());
                            let half_along = 0.5 * text_w * u_t.dot(u_dim).abs()
                                + 0.5 * text_h * u_tn.dot(u_dim).abs();
                            let half_perp = 0.5 * text_w * u_t.dot(u_n).abs()
                                + 0.5 * text_h * u_tn.dot(u_n).abs();

                            let mid = match eff_placement_v {
                                DimTextVertical::Above => {
                                    push_seg(
                                        d1, d2, dim_line_col, dim_w, LineTypeKind::Continuous.code(),
                                        e.id, sel_flag, &mut segments, &mut segment_colors,
                                        &mut segment_widths, &mut segment_linetypes,
                                        &mut segment_entity_ids, &mut segment_selected,
                                    );
                                    d1.midpoint(d2)
                                        .add(nx * (gap + half_perp), ny * (gap + half_perp))
                                }
                                DimTextVertical::Below => {
                                    push_seg(
                                        d1, d2, dim_line_col, dim_w, LineTypeKind::Continuous.code(),
                                        e.id, sel_flag, &mut segments, &mut segment_colors,
                                        &mut segment_widths, &mut segment_linetypes,
                                        &mut segment_entity_ids, &mut segment_selected,
                                    );
                                    d1.midpoint(d2)
                                        .add(-nx * (gap + half_perp), -ny * (gap + half_perp))
                                }
                                DimTextVertical::Centered => {
                                    // Split the dimension line cleanly around the text box so no line crosses through digits.
                                    let center = d1.midpoint(d2);
                                    let gap_half = half_along + gap;
                                    if len > 2.0 * gap_half + geometry::EPS {
                                        let g1 = center.add(-ux * gap_half, -uy * gap_half);
                                        let g2 = center.add(ux * gap_half, uy * gap_half);
                                        push_seg(
                                            d1, g1, dim_line_col, dim_w, LineTypeKind::Continuous.code(),
                                            e.id, sel_flag, &mut segments, &mut segment_colors,
                                            &mut segment_widths, &mut segment_linetypes,
                                            &mut segment_entity_ids, &mut segment_selected,
                                        );
                                        push_seg(
                                            g2, d2, dim_line_col, dim_w, LineTypeKind::Continuous.code(),
                                            e.id, sel_flag, &mut segments, &mut segment_colors,
                                            &mut segment_widths, &mut segment_linetypes,
                                            &mut segment_entity_ids, &mut segment_selected,
                                        );
                                    }
                                    center
                                }
                                DimTextVertical::Outside => {
                                    push_seg(
                                        d1, d2, dim_line_col, dim_w, LineTypeKind::Continuous.code(),
                                        e.id, sel_flag, &mut segments, &mut segment_colors,
                                        &mut segment_widths, &mut segment_linetypes,
                                        &mut segment_entity_ids, &mut segment_selected,
                                    );
                                    // Place cleanly past the exterior endpoint with a short extension stub.
                                    let stub_len = (arrow_sz.max(eff_h * 0.5)) * 1.1;
                                    let stub_end = d2.add(ux * stub_len, uy * stub_len);
                                    push_seg(
                                        d2, stub_end, dim_line_col, dim_w, LineTypeKind::Continuous.code(),
                                        e.id, sel_flag, &mut segments, &mut segment_colors,
                                        &mut segment_widths, &mut segment_linetypes,
                                        &mut segment_entity_ids, &mut segment_selected,
                                    );
                                    stub_end.add(
                                        ux * (gap + half_along + eff_h * 0.15),
                                        uy * (gap + half_along + eff_h * 0.15),
                                    )
                                }
                            };
                            emit_arrow(
                                d1,
                                Point2D::new(ux, uy),
                                arrow_sz,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                                &mut filled_polygons,
                            );
                            emit_arrow(
                                d2,
                                Point2D::new(-ux, -uy),
                                arrow_sz,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                                &mut filled_polygons,
                            );
                            texts.push(TextPrimitive {
                                entity_id: e.id,
                                x: mid.x as f32,
                                y: mid.y as f32,
                                height: eff_h as f32,
                                rotation_rad: text_rot as f32,
                                color_argb: dim_text_col,
                                content: label,
                                selected: is_sel,
                                h_align: 1,
                                v_align: 1,
                                wrap_width: 0.0,
                                font_name: dim_font_name.clone(),
                                is_bold: dim_font_bold,
                                is_italic: dim_font_italic,
                                width_factor: dts.width_factor as f32,
                                oblique_angle_deg: dts.oblique_angle_deg as f32,
                            });
                        }
                    }
                }
                EntityGeometry::XLine { origin, direction } => {
                    if !is_plot {
                        if let Some((a, b)) =
                            geometry::clip_infinite_line_to_bounds(*origin, *direction, viewport)
                        {
                        visible_entities += 1;
                        if is_sel {
                            for g in e.grips() {
                                selected_grips.push(g.x as f32);
                                selected_grips.push(g.y as f32);
                            }
                        }
                        // Use subtle dashed construction linetype when effective linetype is Continuous.
                        let xline_lt = if eff_lt == LineTypeKind::Continuous {
                            LineTypeKind::Dashed.code()
                        } else {
                            lt_code
                        };
                        push_seg(
                            a,
                            b,
                            color,
                            (width * 0.7).max(0.13),
                            xline_lt,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_linetypes,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                        }
                    }
                }
                EntityGeometry::Point { position } => {
                    visible_entities += 1;
                    points.push(position.x as f32);
                    points.push(position.y as f32);
                    point_colors.push(color);
                    point_entity_ids.push(e.id);
                    point_selected.push(sel_flag);
                }
                EntityGeometry::Ellipse {
                    center,
                    major_axis_vec,
                    minor_ratio,
                    start_angle,
                    end_angle,
                } => {
                    visible_entities += 1;
                    let start_len = segments.len();
                    if is_plot {
                        geometry::tessellate_ellipse_plot(
                            *center,
                            *major_axis_vec,
                            *minor_ratio,
                            *start_angle,
                            *end_angle,
                            world_per_px,
                            &mut segments,
                        );
                    } else {
                        geometry::tessellate_ellipse(
                            *center,
                            *major_axis_vec,
                            *minor_ratio,
                            *start_angle,
                            *end_angle,
                            world_per_px,
                            &mut segments,
                        );
                    }
                    let added = (segments.len() - start_len) / 4;
                    segment_colors.resize(segment_colors.len() + added, color);
                    segment_widths.resize(segment_widths.len() + added, width);
                    segment_linetypes.resize(segment_linetypes.len() + added, lt_code);
                    segment_entity_ids.resize(segment_entity_ids.len() + added, e.id);
                    segment_selected.resize(segment_selected.len() + added, sel_flag);
                }
                EntityGeometry::Spline { fit_points, closed } => {
                    visible_entities += 1;
                    let sampled = geometry::tessellate_catmull_rom_spline(fit_points, *closed, if is_plot { 24 } else { 12 });
                    for w in sampled.windows(2) {
                        push_seg(
                            w[0],
                            w[1],
                            color,
                            width,
                            lt_code,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_linetypes,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                    }
                }
                EntityGeometry::Hatch {
                    outer_loop,
                    islands,
                    pattern,
                    scale,
                    angle_deg,
                } => {
                    visible_entities += 1;
                    if *pattern == HatchPattern::Solid {
                        let outer_flat: Vec<f32> = outer_loop
                            .iter()
                            .flat_map(|p| [p.x as f32, p.y as f32])
                            .collect();
                        let hole_flats: Vec<Vec<f32>> = islands
                            .iter()
                            .map(|h| h.iter().flat_map(|p| [p.x as f32, p.y as f32]).collect())
                            .collect();
                        filled_polygons.push(FilledPolygon {
                            entity_id: e.id,
                            color_argb: color,
                            selected: is_sel,
                            outer: outer_flat,
                            holes: hole_flats,
                        });
                    } else {
                        let h_segs = hatch::generate_hatch_segments(
                            outer_loop,
                            islands,
                            *pattern,
                            *scale,
                            *angle_deg,
                        );
                        let h_w = (width * 0.55).max(0.11);
                        for (a, b) in h_segs {
                            push_seg(
                                a,
                                b,
                                color,
                                h_w,
                                LineTypeKind::Continuous.code(),
                                e.id,
                                sel_flag,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                            );
                        }
                    }
                }
                EntityGeometry::Leader {
                    points: lpts,
                    landing_length,
                    text: ltext,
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
                    if lpts.len() >= 2 {
                        visible_entities += 1;
                        let shaft_w = (width * 0.8).max(0.16);
                        for w in lpts.windows(2) {
                            push_seg(
                                w[0],
                                w[1],
                                color,
                                shaft_w,
                                LineTypeKind::Continuous.code(),
                                e.id,
                                sel_flag,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                            );
                        }
                        let tip = lpts[0];
                        let dir_into = lpts[1].sub(tip);
                        push_dim_arrow(
                            *arrow_type,
                            tip,
                            dir_into,
                            *arrow_size,
                            color,
                            width,
                            e.id,
                            is_sel,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_linetypes,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                            &mut filled_polygons,
                        );
                        if let Some((dogleg_end, text_pos, h_align, v_align)) =
                            crate::entity::leader_resolved_layout(
                                lpts,
                                *landing_length,
                                ltext,
                                *text_height,
                                *text_placement,
                                *text_anchor_override,
                                *text_h_align_override,
                                *text_v_align_override,
                            )
                        {
                            let last = *lpts.last().unwrap();
                            if last.dist(dogleg_end) > geometry::EPS {
                                push_seg(
                                    last,
                                    dogleg_end,
                                    color,
                                    shaft_w,
                                    LineTypeKind::Continuous.code(),
                                    e.id,
                                    sel_flag,
                                    &mut segments,
                                    &mut segment_colors,
                                    &mut segment_widths,
                                    &mut segment_linetypes,
                                    &mut segment_entity_ids,
                                    &mut segment_selected,
                                );
                            }
                            if !ltext.trim().is_empty() {
                                let eff_font = font_name
                                    .as_deref()
                                    .filter(|s| !s.trim().is_empty())
                                    .unwrap_or(&layer.text_font)
                                    .to_string();
                                texts.push(TextPrimitive {
                                    entity_id: e.id,
                                    x: text_pos.x as f32,
                                    y: text_pos.y as f32,
                                    height: (*text_height).max(0.01) as f32,
                                    rotation_rad: 0.0,
                                    color_argb: color,
                                    content: ltext.clone(),
                                    selected: is_sel,
                                    h_align,
                                    v_align,
                                    wrap_width: 0.0,
                                    font_name: eff_font,
                                    is_bold: is_bold.unwrap_or(layer.text_bold),
                                    is_italic: is_italic.unwrap_or(layer.text_italic),
                                    width_factor: 1.0,
                                    oblique_angle_deg: 0.0,
                                });
                            }
                        }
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
                    visible_entities += 1;
                    images.push(RenderImage {
                        id: e.id,
                        image_path: image_path.clone(),
                        insertion: *insertion,
                        u_vec: *u_vec,
                        v_vec: *v_vec,
                        width_px: *width_px,
                        height_px: *height_px,
                        fade: *fade,
                        show_image: *show_image,
                        show_border: *show_border,
                        draw_order: *draw_order,
                        is_selected: is_sel,
                        is_locked: layer.locked,
                        frame_color_argb: color,
                    });
                    if *show_border || (is_sel && !is_plot) {
                        let c = crate::entity::raster_image_corners(*insertion, *u_vec, *v_vec);
                        let fw = if is_sel && !is_plot { width.max(0.35) } else { (width * 0.7).max(0.16) };
                        for i in 0..4 {
                            push_seg(
                                c[i],
                                c[(i + 1) % 4],
                                color,
                                fw,
                                LineTypeKind::Continuous.code(),
                                e.id,
                                sel_flag,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_linetypes,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                            );
                        }
                    }
                }
                EntityGeometry::BlockReference { .. } => {
                    visible_entities += 1;
                    let children = block::expand_block_reference(e, &self.blocks);
                    for ch in &children {
                        let ch_layer = self.layers.get(&ch.layer_id).unwrap_or(layer);
                        if !ch_layer.visible {
                            continue;
                        }
                        let c_col = ch.color_override.unwrap_or(ch_layer.color_argb);
                        let c_w = ch.lineweight_override.unwrap_or(ch_layer.lineweight_mm);
                        let c_lt_kind = ch.linetype_override.unwrap_or(ch_layer.linetype);
                        let c_lt = c_lt_kind.code();
                        match &ch.geometry {
                            EntityGeometry::Line { start, end } => {
                                push_seg(
                                    *start,
                                    *end,
                                    c_col,
                                    c_w,
                                    c_lt,
                                    e.id,
                                    sel_flag,
                                    &mut segments,
                                    &mut segment_colors,
                                    &mut segment_widths,
                                    &mut segment_linetypes,
                                    &mut segment_entity_ids,
                                    &mut segment_selected,
                                );
                            }
                            EntityGeometry::Polyline { points: pts, closed } => {
                                for w in pts.windows(2) {
                                    push_seg(
                                        w[0],
                                        w[1],
                                        c_col,
                                        c_w,
                                        c_lt,
                                        e.id,
                                        sel_flag,
                                        &mut segments,
                                        &mut segment_colors,
                                        &mut segment_widths,
                                        &mut segment_linetypes,
                                        &mut segment_entity_ids,
                                        &mut segment_selected,
                                    );
                                }
                                if *closed && pts.len() >= 2 {
                                    push_seg(
                                        *pts.last().unwrap(),
                                        pts[0],
                                        c_col,
                                        c_w,
                                        c_lt,
                                        e.id,
                                        sel_flag,
                                        &mut segments,
                                        &mut segment_colors,
                                        &mut segment_widths,
                                        &mut segment_linetypes,
                                        &mut segment_entity_ids,
                                        &mut segment_selected,
                                    );
                                }
                            }
                            EntityGeometry::Rectangle { p1, p2 } => {
                                let c = geometry::rect_corners(*p1, *p2);
                                for i in 0..4 {
                                    push_seg(
                                        c[i],
                                        c[(i + 1) % 4],
                                        c_col,
                                        c_w,
                                        c_lt,
                                        e.id,
                                        sel_flag,
                                        &mut segments,
                                        &mut segment_colors,
                                        &mut segment_widths,
                                        &mut segment_linetypes,
                                        &mut segment_entity_ids,
                                        &mut segment_selected,
                                    );
                                }
                            }
                            EntityGeometry::Circle { center, radius } => {
                                let n = if is_plot {
                        geometry::plot_arc_segments(*radius, std::f64::consts::TAU, world_per_px)
                    } else {
                        geometry::adaptive_arc_segments(*radius, std::f64::consts::TAU, world_per_px)
                    };
                                let start_len = segments.len();
                                geometry::tessellate_arc(*center, *radius, 0.0, std::f64::consts::TAU, n, &mut segments);
                                let added = (segments.len() - start_len) / 4;
                                segment_colors.resize(segment_colors.len() + added, c_col);
                                segment_widths.resize(segment_widths.len() + added, c_w);
                                segment_linetypes.resize(segment_linetypes.len() + added, c_lt);
                                segment_entity_ids.resize(segment_entity_ids.len() + added, e.id);
                                segment_selected.resize(segment_selected.len() + added, sel_flag);
                            }
                            EntityGeometry::Arc {
                                center,
                                radius,
                                start_angle,
                                end_angle,
                            } => {
                                let sweep = geometry::ccw_sweep(*start_angle, *end_angle);
                                let n = if is_plot {
                        geometry::plot_arc_segments(*radius, sweep, world_per_px)
                    } else {
                        geometry::adaptive_arc_segments(*radius, sweep, world_per_px)
                    };
                                let start_len = segments.len();
                                geometry::tessellate_arc(*center, *radius, *start_angle, *end_angle, n, &mut segments);
                                let added = (segments.len() - start_len) / 4;
                                segment_colors.resize(segment_colors.len() + added, c_col);
                                segment_widths.resize(segment_widths.len() + added, c_w);
                                segment_linetypes.resize(segment_linetypes.len() + added, c_lt);
                                segment_entity_ids.resize(segment_entity_ids.len() + added, e.id);
                                segment_selected.resize(segment_selected.len() + added, sel_flag);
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
                                let ts = self.resolve_text_style(style_name);
                                let is_custom_style = !style_name.eq_ignore_ascii_case("Standard");
                                let use_style_font = is_custom_style
                                    && layer.text_font.eq_ignore_ascii_case("OSIFont")
                                    && !layer.text_bold
                                    && !layer.text_italic;
                                let base_font = if use_style_font {
                                    ts.font_name.clone()
                                } else {
                                    layer.text_font.clone()
                                };
                                let base_bold = if use_style_font { ts.is_bold } else { layer.text_bold };
                                let base_italic = if use_style_font { ts.is_italic } else { layer.text_italic };
                                let res_font = font_name
                                    .as_deref()
                                    .filter(|s| !s.trim().is_empty())
                                    .map(|s| s.to_string())
                                    .unwrap_or(base_font);
                                texts.push(TextPrimitive {
                                    entity_id: e.id,
                                    x: position.x as f32,
                                    y: position.y as f32,
                                    height: *height as f32,
                                    rotation_rad: *rotation_rad as f32,
                                    color_argb: c_col,
                                    content: content.clone(),
                                    selected: is_sel,
                                    h_align: *h_align,
                                    v_align: *v_align,
                                    wrap_width: *wrap_width as f32,
                                    font_name: res_font,
                                    is_bold: is_bold.unwrap_or(base_bold),
                                    is_italic: is_italic.unwrap_or(base_italic),
                                    width_factor: if width_factor.is_finite() && *width_factor > 0.05 { *width_factor as f32 } else { ts.width_factor as f32 },
                                    oblique_angle_deg: if oblique_angle_deg.is_finite() && oblique_angle_deg.abs() > 1e-4 { *oblique_angle_deg as f32 } else { ts.oblique_angle_deg as f32 },
                                });
                            }
                            EntityGeometry::Point { position } => {
                                points.push(position.x as f32);
                                points.push(position.y as f32);
                                point_colors.push(c_col);
                                point_entity_ids.push(e.id);
                                point_selected.push(sel_flag);
                            }
                            EntityGeometry::Ellipse {
                                center,
                                major_axis_vec,
                                minor_ratio,
                                start_angle,
                                end_angle,
                            } => {
                                let start_len = segments.len();
                                if is_plot {
                                    geometry::tessellate_ellipse_plot(
                                        *center,
                                        *major_axis_vec,
                                        *minor_ratio,
                                        *start_angle,
                                        *end_angle,
                                        world_per_px,
                                        &mut segments,
                                    );
                                } else {
                                    geometry::tessellate_ellipse(
                                        *center,
                                        *major_axis_vec,
                                        *minor_ratio,
                                        *start_angle,
                                        *end_angle,
                                        world_per_px,
                                        &mut segments,
                                    );
                                }
                                let added = (segments.len() - start_len) / 4;
                                segment_colors.resize(segment_colors.len() + added, c_col);
                                segment_widths.resize(segment_widths.len() + added, c_w);
                                segment_linetypes.resize(segment_linetypes.len() + added, c_lt);
                                segment_entity_ids.resize(segment_entity_ids.len() + added, e.id);
                                segment_selected.resize(segment_selected.len() + added, sel_flag);
                            }
                            EntityGeometry::Spline { fit_points, closed } => {
                                let sampled = geometry::tessellate_catmull_rom_spline(fit_points, *closed, if is_plot { 24 } else { 12 });
                                for w in sampled.windows(2) {
                                    push_seg(
                                        w[0],
                                        w[1],
                                        c_col,
                                        c_w,
                                        c_lt,
                                        e.id,
                                        sel_flag,
                                        &mut segments,
                                        &mut segment_colors,
                                        &mut segment_widths,
                                        &mut segment_linetypes,
                                        &mut segment_entity_ids,
                                        &mut segment_selected,
                                    );
                                }
                            }
                            EntityGeometry::Hatch {
                                outer_loop,
                                islands,
                                pattern,
                                scale,
                                angle_deg,
                            } => {
                                if *pattern == HatchPattern::Solid {
                                    filled_polygons.push(FilledPolygon {
                                        entity_id: e.id,
                                        color_argb: c_col,
                                        selected: is_sel,
                                        outer: outer_loop.iter().flat_map(|p| [p.x as f32, p.y as f32]).collect(),
                                        holes: islands
                                            .iter()
                                            .map(|h| h.iter().flat_map(|p| [p.x as f32, p.y as f32]).collect())
                                            .collect(),
                                    });
                                } else {
                                    let h_w = (c_w * 0.55).max(0.11);
                                    for (a, b) in hatch::generate_hatch_segments(outer_loop, islands, *pattern, *scale, *angle_deg) {
                                        push_seg(
                                            a,
                                            b,
                                            c_col,
                                            h_w,
                                            LineTypeKind::Continuous.code(),
                                            e.id,
                                            sel_flag,
                                            &mut segments,
                                            &mut segment_colors,
                                            &mut segment_widths,
                                            &mut segment_linetypes,
                                            &mut segment_entity_ids,
                                            &mut segment_selected,
                                        );
                                    }
                                }
                            }
                            EntityGeometry::Dimension { p1, p2, dim_line_point, aligned, text_override, text_height, block_cache, angular, dim_style_name, .. } => {
                                let ds = self.resolve_dim_style(dim_style_name);
                                let dts = self.resolve_text_style(&ds.text_style);
                                if let Some(cache) = block_cache {
                                    for seg in &cache.segments {
                                        push_seg(
                                            seg.start,
                                            seg.end,
                                            seg.color_override.unwrap_or(c_col),
                                            seg.lineweight_override.unwrap_or((c_w * 0.7).max(0.13)),
                                            seg.linetype_override.map(|l| l.code()).unwrap_or(c_lt),
                                            e.id,
                                            sel_flag,
                                            &mut segments,
                                            &mut segment_colors,
                                            &mut segment_widths,
                                            &mut segment_linetypes,
                                            &mut segment_entity_ids,
                                            &mut segment_selected,
                                        );
                                    }
                                    if let Some(lbl) = &cache.label {
                                        texts.push(TextPrimitive {
                                            entity_id: e.id,
                                            x: lbl.position.x as f32,
                                            y: lbl.position.y as f32,
                                            height: lbl.height as f32,
                                            rotation_rad: lbl.rotation_rad as f32,
                                            color_argb: lbl.color_override.unwrap_or(c_col),
                                            content: lbl.content.clone(),
                                            selected: is_sel,
                                            h_align: lbl.h_align,
                                            v_align: lbl.v_align,
                                            wrap_width: lbl.wrap_width as f32,
                                            font_name: dts.font_name.clone(),
                                            is_bold: dts.is_bold,
                                            is_italic: dts.is_italic,
                                            width_factor: dts.width_factor as f32,
                                            oblique_angle_deg: dts.oblique_angle_deg as f32,
                                        });
                                    }
                                } else if let Some(ang) = angular {
                                    if let Some(comp) = geometry::compute_angular_dim(
                                        ang.vertex,
                                        ang.arm1,
                                        ang.arm2,
                                        ang.arc_point,
                                        ang.two_line,
                                        ds.eff_ext_offset(),
                                        ds.eff_arrow_size(),
                                        ds.eff_text_height(),
                                        text_override.as_deref(),
                                    ) {
                                        let dim_w = (c_w * 0.7).max(0.13);
                                        for (a, b) in [comp.ext1, comp.ext2] {
                                            push_seg(a, b, c_col, dim_w, LineTypeKind::Continuous.code(), e.id, sel_flag, &mut segments, &mut segment_colors, &mut segment_widths, &mut segment_linetypes, &mut segment_entity_ids, &mut segment_selected);
                                        }
                                        let steps = if is_plot {
                                            geometry::plot_arc_segments(comp.radius, comp.sweep_angle, world_per_px)
                                        } else {
                                            geometry::adaptive_arc_segments(comp.radius, comp.sweep_angle, world_per_px)
                                        };
                                        let mut arc_flat = Vec::with_capacity(steps * 4);
                                        geometry::tessellate_arc(comp.vertex, comp.radius, comp.start_angle, comp.start_angle + comp.sweep_angle, steps, &mut arc_flat);
                                        for chunk in arc_flat.chunks_exact(4) {
                                            push_seg(Point2D::new(chunk[0] as f64, chunk[1] as f64), Point2D::new(chunk[2] as f64, chunk[3] as f64), c_col, dim_w, LineTypeKind::Continuous.code(), e.id, sel_flag, &mut segments, &mut segment_colors, &mut segment_widths, &mut segment_linetypes, &mut segment_entity_ids, &mut segment_selected);
                                        }
                                        for (a, b) in comp.arrow_segments {
                                            push_seg(a, b, c_col, (c_w * 0.85).max(0.16), LineTypeKind::Continuous.code(), e.id, sel_flag, &mut segments, &mut segment_colors, &mut segment_widths, &mut segment_linetypes, &mut segment_entity_ids, &mut segment_selected);
                                        }
                                        texts.push(TextPrimitive {
                                            entity_id: e.id,
                                            x: comp.label_pos.x as f32,
                                            y: comp.label_pos.y as f32,
                                            height: *text_height as f32,
                                            rotation_rad: comp.label_rot_rad as f32,
                                            color_argb: c_col,
                                            content: comp.label,
                                            selected: is_sel,
                                            h_align: 1,
                                            v_align: 0,
                                            wrap_width: 0.0,
                                            font_name: dts.font_name.clone(),
                                            is_bold: dts.is_bold,
                                            is_italic: dts.is_italic,
                                            width_factor: dts.width_factor as f32,
                                            oblique_angle_deg: dts.oblique_angle_deg as f32,
                                        });
                                    }
                                } else {
                                    let (d1, d2) = geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                                    for (a, b) in [(*p1, d1), (*p2, d2), (d1, d2)] {
                                        push_seg(
                                            a,
                                            b,
                                            c_col,
                                            (c_w * 0.7).max(0.13),
                                            LineTypeKind::Continuous.code(),
                                            e.id,
                                            sel_flag,
                                            &mut segments,
                                            &mut segment_colors,
                                            &mut segment_widths,
                                            &mut segment_linetypes,
                                            &mut segment_entity_ids,
                                            &mut segment_selected,
                                        );
                                    }
                                    let len = d1.dist(d2);
                                    if len > geometry::EPS {
                                        let label = text_override.clone().unwrap_or_else(|| styles::format_dim_linear(len, &ds));
                                        texts.push(TextPrimitive {
                                            entity_id: e.id,
                                            x: d1.midpoint(d2).x as f32,
                                            y: d1.midpoint(d2).y as f32,
                                            height: *text_height as f32,
                                            rotation_rad: 0.0,
                                            color_argb: c_col,
                                            content: label,
                                            selected: is_sel,
                                            h_align: 1,
                                            v_align: 0,
                                            wrap_width: 0.0,
                                            font_name: dts.font_name.clone(),
                                            is_bold: dts.is_bold,
                                            is_italic: dts.is_italic,
                                            width_factor: dts.width_factor as f32,
                                            oblique_angle_deg: dts.oblique_angle_deg as f32,
                                        });
                                    }
                                }
                            }
                            EntityGeometry::XLine { origin, direction } => {
                                if !is_plot {
                                    if let Some((a, b)) = geometry::clip_infinite_line_to_bounds(*origin, *direction, viewport) {
                                        push_seg(
                                            a,
                                            b,
                                            c_col,
                                            (c_w * 0.7).max(0.13),
                                            LineTypeKind::Dashed.code(),
                                            e.id,
                                            sel_flag,
                                            &mut segments,
                                            &mut segment_colors,
                                            &mut segment_widths,
                                            &mut segment_linetypes,
                                            &mut segment_entity_ids,
                                            &mut segment_selected,
                                        );
                                    }
                                }
                            }
                            EntityGeometry::Leader {
                                points: lpts,
                                landing_length,
                                text: ltext,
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
                                if lpts.len() >= 2 {
                                    let shaft_w = (c_w * 0.8).max(0.16);
                                    for w in lpts.windows(2) {
                                        push_seg(w[0], w[1], c_col, shaft_w, LineTypeKind::Continuous.code(), e.id, sel_flag, &mut segments, &mut segment_colors, &mut segment_widths, &mut segment_linetypes, &mut segment_entity_ids, &mut segment_selected);
                                    }
                                    push_dim_arrow(*arrow_type, lpts[0], lpts[1].sub(lpts[0]), *arrow_size, c_col, c_w, e.id, is_sel, &mut segments, &mut segment_colors, &mut segment_widths, &mut segment_linetypes, &mut segment_entity_ids, &mut segment_selected, &mut filled_polygons);
                                    if let Some((dogleg_end, text_pos, h_align, v_align)) = crate::entity::leader_resolved_layout(
                                        lpts,
                                        *landing_length,
                                        ltext,
                                        *text_height,
                                        *text_placement,
                                        *text_anchor_override,
                                        *text_h_align_override,
                                        *text_v_align_override,
                                    ) {
                                        let last = *lpts.last().unwrap();
                                        if last.dist(dogleg_end) > geometry::EPS {
                                            push_seg(last, dogleg_end, c_col, shaft_w, LineTypeKind::Continuous.code(), e.id, sel_flag, &mut segments, &mut segment_colors, &mut segment_widths, &mut segment_linetypes, &mut segment_entity_ids, &mut segment_selected);
                                        }
                                        if !ltext.trim().is_empty() {
                                            let eff_font = font_name.as_deref().filter(|s| !s.trim().is_empty()).unwrap_or(&ch_layer.text_font).to_string();
                                            texts.push(TextPrimitive {
                                                entity_id: e.id,
                                                x: text_pos.x as f32,
                                                y: text_pos.y as f32,
                                                height: (*text_height).max(0.01) as f32,
                                                rotation_rad: 0.0,
                                                color_argb: c_col,
                                                content: ltext.clone(),
                                                selected: is_sel,
                                                h_align,
                                                v_align,
                                                wrap_width: 0.0,
                                                font_name: eff_font,
                                                is_bold: is_bold.unwrap_or(ch_layer.text_bold),
                                                is_italic: is_italic.unwrap_or(ch_layer.text_italic),
                                                width_factor: 1.0,
                                                oblique_angle_deg: 0.0,
                                            });
                                        }
                                    }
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
                                images.push(RenderImage {
                                    id: e.id,
                                    image_path: image_path.clone(),
                                    insertion: *insertion,
                                    u_vec: *u_vec,
                                    v_vec: *v_vec,
                                    width_px: *width_px,
                                    height_px: *height_px,
                                    fade: *fade,
                                    show_image: *show_image,
                                    show_border: *show_border,
                                    draw_order: *draw_order,
                                    is_selected: is_sel,
                                    is_locked: layer.locked,
                                    frame_color_argb: c_col,
                                });
                                if *show_border || (is_sel && !is_plot) {
                                    let c = crate::entity::raster_image_corners(*insertion, *u_vec, *v_vec);
                                    for i in 0..4 {
                                        push_seg(
                                            c[i],
                                            c[(i + 1) % 4],
                                            c_col,
                                            (c_w * 0.7).max(0.16),
                                            LineTypeKind::Continuous.code(),
                                            e.id,
                                            sel_flag,
                                            &mut segments,
                                            &mut segment_colors,
                                            &mut segment_widths,
                                            &mut segment_linetypes,
                                            &mut segment_entity_ids,
                                            &mut segment_selected,
                                        );
                                    }
                                }
                            }
                            EntityGeometry::BlockReference { .. } => {}
                        }
                    }
                }
            }
        }

        images.sort_by_key(|im| (im.draw_order, im.id));

        RenderBuffer {
            segments,
            segment_colors,
            segment_widths,
            segment_linetypes,
            segment_entity_ids,
            segment_selected,
            points,
            point_colors,
            point_entity_ids,
            point_selected,
            filled_polygons,
            texts,
            images,
            selected_grips,
            total_entities: self.entities.len() as u32,
            visible_entities,
        }
    }

    // ---- File I/O ----

    pub fn load_file(&mut self, path: &str) -> Result<FileIoSummary, CadError> {
        let (layers, entities, blocks, text_styles, dim_styles, summary, dim_defaults) =
            io_acad::read_cad_file(path)?;
        self.layers.clear();
        self.layer_order.clear();
        self.entities.clear();
        self.blocks = blocks;
        self.text_styles = if text_styles.is_empty() {
            styles::seed_default_text_styles()
        } else {
            let mut m = text_styles;
            m.entry("Standard".to_string()).or_insert_with(CadTextStyle::standard);
            m
        };
        self.active_text_style = "Standard".to_string();
        self.dim_styles = if dim_styles.is_empty() {
            styles::seed_default_dim_styles()
        } else {
            let mut m = dim_styles;
            m.entry("Standard".to_string()).or_insert_with(CadDimStyle::standard);
            m
        };
        self.active_dim_style = "Standard".to_string();
        self.selected_ids.clear();
        self.undo_stack.clear();

        let mut max_lid = 0u32;
        for l in layers {
            max_lid = max_lid.max(l.id);
            self.layer_order.push(l.id);
            self.layers.insert(l.id, l);
        }
        if !self.layers.contains_key(&0) {
            self.layers.insert(0, Layer::default_layer_zero());
            self.layer_order.insert(0, 0);
        }
        self.next_layer_id = max_lid + 1;
        self.active_layer_id = 0;
        self.active_color_override = None;
        self.active_lineweight_override = None;
        self.active_linetype_override = None;
        self.dim_text_height = dim_defaults.text_height;
        self.dim_arrow_size = dim_defaults.arrow_size;
        self.dim_ext_offset = dim_defaults.ext_offset;
        self.dim_style_explicit = true;
        if let Some(ds) = self.dim_styles.get_mut(&self.active_dim_style) {
            let sc = ds.eff_scale();
            if dim_defaults.text_height.is_finite() && dim_defaults.text_height > 0.0 {
                ds.text_height = dim_defaults.text_height / sc;
            }
            if dim_defaults.arrow_size.is_finite() && dim_defaults.arrow_size > 0.0 {
                ds.arrow_size = dim_defaults.arrow_size / sc;
            }
            if dim_defaults.ext_offset.is_finite() && dim_defaults.ext_offset >= 0.0 {
                ds.ext_line_offset = dim_defaults.ext_offset / sc;
            }
        }

        let mut max_eid = 0u64;
        let mut spatial_items = Vec::with_capacity(entities.len());
        for e in &entities {
            max_eid = max_eid.max(e.id);
            if let Some(b) = self.entity_try_bounds(e) {
                spatial_items.push((e.id, b));
            }
        }
        for e in entities {
            self.entities.insert(e.id, e);
        }
        self.next_entity_id = max_eid + 1;
        self.spatial.bulk_load(spatial_items);
        self.dirty = false;
        Ok(summary)
    }

    pub fn save_file(
        &mut self,
        path: &str,
        version: CadFileVersion,
        force_dxf: bool,
    ) -> Result<FileIoSummary, CadError> {
        let layers = self.list_layers();
        let mut entities: Vec<Entity2D> = self.entities.values().cloned().collect();
        entities.sort_by_key(|e| e.id);
        let summary = io_acad::write_cad_file(
            path,
            &layers,
            &entities,
            &self.blocks,
            &self.text_styles,
            &self.dim_styles,
            version,
            force_dxf,
        )?;
        self.dirty = false;
        Ok(summary)
    }

    pub fn clear_document(&mut self) {
        *self = Self::new();
    }
}
