use std::collections::{HashMap, HashSet};

use crate::entity::{Entity2D, EntityGeometry, EntityId, EntityProperties};
use crate::geometry;
use crate::io_acad::{self, FileIoSummary};
use crate::layer::Layer;
use crate::modify;
use crate::mtext;
use crate::osnap;
use crate::spatial::SpatialIndex;
use crate::types::{
    snap_flags, Bounds2D, CadError, CadFileVersion, Point2D, SnapResult, UnitSystem,
};
use crate::undo::{UndoCommand, UndoStack};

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
}

/// Lightweight, viewport-culled primitive buffer sent across UniFFI for 120Hz rendering.
#[derive(Debug, Clone, uniffi::Record)]
pub struct RenderBuffer {
    /// Flat array of world-space line segments: `[x1, y1, x2, y2, x1, y1, x2, y2, ...]`.
    /// Circles, arcs, rectangles, polylines, and dimension lines are tessellated here in Rust.
    pub segments: Vec<f32>,
    /// One packed ARGB color per line segment (`segments.len() / 4`).
    pub segment_colors: Vec<u32>,
    /// One stroke lineweight (mm) per line segment (`segments.len() / 4`).
    pub segment_widths: Vec<f32>,
    /// One entity ID per line segment (`segments.len() / 4`).
    pub segment_entity_ids: Vec<u64>,
    /// Bit flag per segment: `1` = selected, `0` = normal.
    pub segment_selected: Vec<u8>,
    /// Culled text and dimension-value labels.
    pub texts: Vec<TextPrimitive>,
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
}

/// Headless strictly-2D CAD document state.
pub struct CadDocument2D {
    next_entity_id: EntityId,
    next_layer_id: u32,
    pub layers: HashMap<u32, Layer>,
    pub layer_order: Vec<u32>,
    pub entities: HashMap<EntityId, Entity2D>,
    pub spatial: SpatialIndex,
    pub undo_stack: UndoStack,
    pub selected_ids: HashSet<EntityId>,
    pub active_layer_id: u32,
    pub units: UnitSystem,
    pub ortho_enabled: bool,
    pub osnap_enabled: bool,
    pub osnap_mask: u32,
    pub dirty: bool,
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
            spatial: SpatialIndex::new(),
            undo_stack: UndoStack::default(),
            selected_ids: HashSet::new(),
            active_layer_id: 0,
            units: UnitSystem::Millimeters,
            ortho_enabled: false,
            osnap_enabled: true,
            osnap_mask: snap_flags::ALL,
            dirty: false,
        }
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

    fn insert_entity_raw(&mut self, entity: Entity2D) {
        let bounds = entity.bounds();
        let id = entity.id;
        self.spatial.upsert(id, bounds);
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
        let entity = Entity2D::new(id, layer_id, geom);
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
        if content.trim().is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Text content cannot be empty".into(),
            });
        }
        let base_h = if height.is_finite() && height > 0.0 { height } else { 2.5 };
        let parsed = mtext::parse_mtext(&content, base_h);
        let h = parsed.height_override.unwrap_or(base_h).max(0.01);
        self.add_entity_geom(EntityGeometry::Text {
            position,
            content: parsed.text,
            height: h,
            rotation_rad,
            h_align: 0,
            v_align: 0,
            wrap_width: 0.0,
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
        if p1.dist(p2) <= geometry::EPS {
            return Err(CadError::InvalidOperation {
                reason: "Dimension points must differ".into(),
            });
        }
        self.add_entity_geom(EntityGeometry::Dimension {
            p1,
            p2,
            dim_line_point,
            aligned,
            text_override: None,
            text_height: text_height.max(1.0),
        })
    }

    // ---- Layers ----

    pub fn list_layers(&self) -> Vec<Layer> {
        self.layer_order
            .iter()
            .filter_map(|id| self.layers.get(id).cloned())
            .collect()
    }

    pub fn add_layer(
        &mut self,
        name: String,
        color_argb: u32,
        lineweight_mm: f32,
    ) -> Result<Layer, CadError> {
        let trimmed = name.trim();
        if trimmed.is_empty() {
            return Err(CadError::InvalidOperation {
                reason: "Layer name cannot be empty".into(),
            });
        }
        let id = self.next_layer_id;
        self.next_layer_id += 1;
        let layer = Layer {
            id,
            name: trimmed.to_string(),
            color_argb,
            lineweight_mm: lineweight_mm.max(0.05),
            visible: true,
            locked: false,
        };
        self.layers.insert(id, layer.clone());
        self.layer_order.push(id);
        self.undo_stack.push(UndoCommand::AddLayer(layer.clone()));
        self.dirty = true;
        Ok(layer)
    }

    pub fn update_layer(&mut self, updated: Layer) -> Result<(), CadError> {
        let before = self
            .layers
            .get(&updated.id)
            .cloned()
            .ok_or(CadError::LayerNotFound { id: updated.id })?;
        if before == updated {
            return Ok(());
        }
        self.layers.insert(updated.id, updated.clone());
        if !updated.visible {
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

    pub fn remove_layer(&mut self, layer_id: u32) -> Result<(), CadError> {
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
        let to_remove: Vec<EntityId> = self
            .entities
            .values()
            .filter(|e| e.layer_id == layer_id)
            .map(|e| e.id)
            .collect();
        let mut removed_entities = Vec::with_capacity(to_remove.len());
        for eid in to_remove {
            if let Some(e) = self.remove_entity_raw(eid) {
                removed_entities.push(e);
            }
        }
        if self.active_layer_id == layer_id {
            self.active_layer_id = *self.layer_order.first().unwrap_or(&0);
        }
        self.undo_stack.push(UndoCommand::RemoveLayer {
            layer,
            removed_entities,
        });
        self.dirty = true;
        Ok(())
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
            let d = e.distance_to(world_pt);
            if d <= tolerance_world {
                if best.is_none_or(|(bd, _)| d < bd) {
                    best = Some((d, id));
                }
            }
        }
        best.map(|(_, id)| id)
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
    ) -> Result<(), CadError> {
        if !self.layers.contains_key(&layer_id) {
            return Err(CadError::LayerNotFound { id: layer_id });
        }
        let before = self.ensure_entity_editable(entity_id)?.clone();
        let mut after = before.clone();
        after.layer_id = layer_id;
        after.color_override = color_override;
        after.lineweight_override = lineweight_override.map(|w| w.max(0.05));
        self.insert_entity_raw(after.clone());
        self.undo_stack.push(UndoCommand::ReplaceEntities {
            before: vec![before],
            after: vec![after],
        });
        self.dirty = true;
        Ok(())
    }

    pub fn update_entity_geometry_simple(
        &mut self,
        entity_id: EntityId,
        p1: Point2D,
        p2: Option<Point2D>,
        radius: Option<f64>,
        text_content: Option<String>,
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
                position, content, ..
            } => {
                *position = p1;
                if let Some(txt) = text_content {
                    *content = txt;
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
                ..
            } => {
                *dp1 = p1;
                if let Some(np2) = p2 {
                    *dp2 = np2;
                }
                if text_content.is_some() {
                    *text_override = text_content;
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
                removed_entities,
            } => {
                self.layers.insert(layer.id, layer.clone());
                if !self.layer_order.contains(&layer.id) {
                    self.layer_order.push(layer.id);
                }
                for e in removed_entities {
                    self.insert_entity_raw(e.clone());
                }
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
                removed_entities,
            } => {
                self.layers.remove(&layer.id);
                self.layer_order.retain(|id| *id != layer.id);
                for e in removed_entities {
                    self.remove_entity_raw(e.id);
                }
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
            let Some(b) = e.try_bounds() else {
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
        let ids = self.spatial.query_bounds(viewport);
        let mut seen = HashSet::with_capacity(ids.len());
        let mut segments: Vec<f32> = Vec::with_capacity(ids.len() * 8);
        let mut segment_colors: Vec<u32> = Vec::with_capacity(ids.len() * 2);
        let mut segment_widths: Vec<f32> = Vec::with_capacity(ids.len() * 2);
        let mut segment_entity_ids: Vec<u64> = Vec::with_capacity(ids.len() * 2);
        let mut segment_selected: Vec<u8> = Vec::with_capacity(ids.len() * 2);
        let mut texts: Vec<TextPrimitive> = Vec::new();
        let mut selected_grips: Vec<f32> = Vec::new();
        let mut visible_entities = 0u32;

        let push_seg = |a: Point2D,
                        b: Point2D,
                        color: u32,
                        width: f32,
                        eid: u64,
                        sel: u8,
                        segs: &mut Vec<f32>,
                        cols: &mut Vec<u32>,
                        wids: &mut Vec<f32>,
                        eids: &mut Vec<u64>,
                        sels: &mut Vec<u8>| {
            segs.push(a.x as f32);
            segs.push(a.y as f32);
            segs.push(b.x as f32);
            segs.push(b.y as f32);
            cols.push(color);
            wids.push(width);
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
            visible_entities += 1;
            let color = e.color_override.unwrap_or(layer.color_argb);
            let width = e.lineweight_override.unwrap_or(layer.lineweight_mm);
            let is_sel = self.selected_ids.contains(&e.id);
            let sel_flag = if is_sel { 1u8 } else { 0u8 };

            if is_sel {
                for g in e.grips() {
                    selected_grips.push(g.x as f32);
                    selected_grips.push(g.y as f32);
                }
            }

            match &e.geometry {
                EntityGeometry::Line { start, end } => {
                    push_seg(
                        *start,
                        *end,
                        color,
                        width,
                        e.id,
                        sel_flag,
                        &mut segments,
                        &mut segment_colors,
                        &mut segment_widths,
                        &mut segment_entity_ids,
                        &mut segment_selected,
                    );
                }
                EntityGeometry::Polyline { points, closed } => {
                    for w in points.windows(2) {
                        push_seg(
                            w[0],
                            w[1],
                            color,
                            width,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                    }
                    if *closed && points.len() >= 2 {
                        push_seg(
                            *points.last().unwrap(),
                            points[0],
                            color,
                            width,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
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
                            color,
                            width,
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                    }
                }
                EntityGeometry::Circle { center, radius } => {
                    let n = geometry::adaptive_arc_segments(*radius, std::f64::consts::TAU, world_per_px);
                    let start_len = segments.len();
                    geometry::tessellate_arc(*center, *radius, 0.0, std::f64::consts::TAU, n, &mut segments);
                    let added = (segments.len() - start_len) / 4;
                    segment_colors.resize(segment_colors.len() + added, color);
                    segment_widths.resize(segment_widths.len() + added, width);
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
                    let n = geometry::adaptive_arc_segments(*radius, sweep, world_per_px);
                    let start_len = segments.len();
                    geometry::tessellate_arc(*center, *radius, *start_angle, *end_angle, n, &mut segments);
                    let added = (segments.len() - start_len) / 4;
                    segment_colors.resize(segment_colors.len() + added, color);
                    segment_widths.resize(segment_widths.len() + added, width);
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
                } => {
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
                    });
                }
                EntityGeometry::Dimension {
                    p1,
                    p2,
                    dim_line_point,
                    aligned,
                    text_override,
                    text_height,
                } => {
                    let (d1, d2) = geometry::dimension_line_endpoints(*p1, *p2, *dim_line_point, *aligned);
                    // Extension lines + dimension line
                    for (a, b) in [(*p1, d1), (*p2, d2), (d1, d2)] {
                        push_seg(
                            a,
                            b,
                            color,
                            (width * 0.7).max(0.13),
                            e.id,
                            sel_flag,
                            &mut segments,
                            &mut segment_colors,
                            &mut segment_widths,
                            &mut segment_entity_ids,
                            &mut segment_selected,
                        );
                    }
                    // Architectural tick marks at d1 and d2
                    let dir = d2.sub(d1);
                    let len = dir.len();
                    if len > geometry::EPS {
                        let tick = (*text_height * 0.35).max(world_per_px * 3.0);
                        let ux = dir.x / len;
                        let uy = dir.y / len;
                        let tx = (ux - uy) * 0.7071 * tick;
                        let ty = (ux + uy) * 0.7071 * tick;
                        for d in [d1, d2] {
                            push_seg(
                                d.add(-tx, -ty),
                                d.add(tx, ty),
                                color,
                                (width * 0.9).max(0.18),
                                e.id,
                                sel_flag,
                                &mut segments,
                                &mut segment_colors,
                                &mut segment_widths,
                                &mut segment_entity_ids,
                                &mut segment_selected,
                            );
                        }
                        // Flip text rotation into (-PI/2, PI/2] so labels stay readable (never upside down).
                        let mut rot = uy.atan2(ux);
                        if rot > std::f64::consts::FRAC_PI_2 {
                            rot -= std::f64::consts::PI;
                        } else if rot <= -std::f64::consts::FRAC_PI_2 {
                            rot += std::f64::consts::PI;
                        }
                        // Upward normal perpendicular to readable label baseline.
                        let nx = -rot.sin();
                        let ny = rot.cos();
                        let mid = d1.midpoint(d2).add(nx * (*text_height * 0.35), ny * (*text_height * 0.35));
                        let formatted_len = mtext::format_dimension_value(len);
                        let label = match text_override {
                            Some(ov) if !ov.trim().is_empty() => {
                                let replaced = ov.replace("<>", &formatted_len);
                                mtext::parse_mtext(&replaced, *text_height).text
                            }
                            _ => formatted_len,
                        };
                        texts.push(TextPrimitive {
                            entity_id: e.id,
                            x: mid.x as f32,
                            y: mid.y as f32,
                            height: *text_height as f32,
                            rotation_rad: rot as f32,
                            color_argb: color,
                            content: label,
                            selected: is_sel,
                            h_align: 1, // Center along dimension line
                            v_align: 0, // Baseline just above line
                            wrap_width: 0.0,
                        });
                    }
                }
            }
        }

        RenderBuffer {
            segments,
            segment_colors,
            segment_widths,
            segment_entity_ids,
            segment_selected,
            texts,
            selected_grips,
            total_entities: self.entities.len() as u32,
            visible_entities,
        }
    }

    // ---- File I/O ----

    pub fn load_file(&mut self, path: &str) -> Result<FileIoSummary, CadError> {
        let (layers, entities, summary) = io_acad::read_cad_file(path)?;
        self.layers.clear();
        self.layer_order.clear();
        self.entities.clear();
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

        let mut max_eid = 0u64;
        let mut spatial_items = Vec::with_capacity(entities.len());
        for e in entities {
            max_eid = max_eid.max(e.id);
            if let Some(b) = e.try_bounds() {
                spatial_items.push((e.id, b));
            }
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
        let summary = io_acad::write_cad_file(path, &layers, &entities, version, force_dxf)?;
        self.dirty = false;
        Ok(summary)
    }

    pub fn clear_document(&mut self) {
        *self = Self::new();
    }
}
