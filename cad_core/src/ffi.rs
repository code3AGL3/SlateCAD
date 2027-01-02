use std::sync::Mutex;

use crate::document::{CadDocument2D, DocumentStats, RenderBuffer};
use crate::entity::EntityProperties;
use crate::geometry;
use crate::io_acad::FileIoSummary;
use crate::layer::Layer;
use crate::styles::{DimArrowType, DimTextVertical, LeaderTextPlacement};
use crate::types::{Bounds2D, CadError, CadFileVersion, Point2D, SnapResult, UnitSystem};

/// Thread-safe UniFFI facade around the strictly-2D Rust CAD engine.
#[derive(uniffi::Object)]
pub struct CadEngine {
    doc: Mutex<CadDocument2D>,
}

#[uniffi::export]
impl CadEngine {
    #[uniffi::constructor]
    pub fn new() -> Self {
        Self {
            doc: Mutex::new(CadDocument2D::new()),
        }
    }

    pub fn version(&self) -> String {
        env!("CARGO_PKG_VERSION").to_string()
    }

    pub fn reset_document(&self) {
        self.doc.lock().unwrap().clear_document();
    }

    pub fn get_stats(&self) -> DocumentStats {
        self.doc.lock().unwrap().stats()
    }

    pub fn set_units(&self, units: UnitSystem) {
        self.doc.lock().unwrap().units = units;
    }

    pub fn set_ortho(&self, enabled: bool) {
        self.doc.lock().unwrap().ortho_enabled = enabled;
    }

    pub fn set_osnap_enabled(&self, enabled: bool) {
        self.doc.lock().unwrap().osnap_enabled = enabled;
    }

    pub fn set_osnap_mask(&self, mask: u32) {
        self.doc.lock().unwrap().osnap_mask = mask;
    }

    pub fn set_active_style_overrides(
        &self,
        color_override: Option<u32>,
        lineweight_override: Option<f32>,
        linetype_override: Option<crate::layer::LineTypeKind>,
    ) {
        self.doc.lock().unwrap().set_active_style_overrides(
            color_override,
            lineweight_override,
            linetype_override,
        );
    }

    pub fn set_dim_style(&self, text_height: f64, arrow_size: f64, ext_offset: f64) {
        self.doc
            .lock()
            .unwrap()
            .set_dim_style(text_height, arrow_size, ext_offset);
    }

    pub fn get_dim_text_height(&self) -> f64 {
        self.doc.lock().unwrap().dim_text_height
    }

    pub fn get_dim_arrow_size(&self) -> f64 {
        self.doc.lock().unwrap().dim_arrow_size
    }

    pub fn get_dim_ext_offset(&self) -> f64 {
        self.doc.lock().unwrap().dim_ext_offset
    }

    // ---- Text Styles (STYLE / ST) ----

    pub fn list_text_styles(&self) -> Vec<crate::styles::CadTextStyle> {
        self.doc.lock().unwrap().list_text_styles()
    }

    pub fn get_active_text_style(&self) -> String {
        self.doc.lock().unwrap().get_active_text_style()
    }

    pub fn set_active_text_style(&self, name: String) -> Result<(), CadError> {
        self.doc.lock().unwrap().set_active_text_style(name)
    }

    pub fn upsert_text_style(&self, style: crate::styles::CadTextStyle) -> Result<(), CadError> {
        self.doc.lock().unwrap().upsert_text_style(style)
    }

    pub fn delete_text_style(&self, name: String) -> Result<u32, CadError> {
        self.doc.lock().unwrap().delete_text_style(name)
    }

    pub fn set_entity_text_style(&self, entity_id: u64, style_name: String) -> Result<(), CadError> {
        self.doc.lock().unwrap().set_entity_text_style(entity_id, style_name)
    }

    // ---- Dimension Styles (DIMSTYLE / D) ----

    pub fn list_dim_styles(&self) -> Vec<crate::styles::CadDimStyle> {
        self.doc.lock().unwrap().list_dim_styles()
    }

    pub fn get_active_dim_style(&self) -> String {
        self.doc.lock().unwrap().get_active_dim_style()
    }

    pub fn set_active_dim_style(&self, name: String) -> Result<(), CadError> {
        self.doc.lock().unwrap().set_active_dim_style(name)
    }

    pub fn upsert_dim_style(&self, style: crate::styles::CadDimStyle) -> Result<(), CadError> {
        self.doc.lock().unwrap().upsert_dim_style(style)
    }

    pub fn delete_dim_style(&self, name: String) -> Result<u32, CadError> {
        self.doc.lock().unwrap().delete_dim_style(name)
    }

    pub fn set_entity_dim_style(&self, entity_id: u64, style_name: String) -> Result<(), CadError> {
        self.doc.lock().unwrap().set_entity_dim_style(entity_id, style_name)
    }

    pub fn apply_ortho_point(&self, base: Point2D, cursor: Point2D) -> Point2D {
        if self.doc.lock().unwrap().ortho_enabled {
            geometry::apply_ortho(base, cursor)
        } else {
            cursor
        }
    }

    // ---- Rendering ----

    pub fn get_render_buffer(
        &self,
        min_x: f64,
        min_y: f64,
        max_x: f64,
        max_y: f64,
        world_per_px: f64,
    ) -> RenderBuffer {
        let vp = Bounds2D::new(min_x, min_y, max_x, max_y);
        self.doc.lock().unwrap().build_render_buffer(vp, world_per_px)
    }

    pub fn get_document_bounds(&self) -> Option<Bounds2D> {
        self.doc.lock().unwrap().document_bounds()
    }

    pub fn get_page_setup(&self) -> crate::types::PageSetup {
        self.doc.lock().unwrap().get_page_setup()
    }

    pub fn set_page_setup(&self, setup: crate::types::PageSetup) {
        self.doc.lock().unwrap().set_page_setup(setup);
    }

    pub fn build_plot_buffer(
        &self,
        min_x: f64,
        min_y: f64,
        max_x: f64,
        max_y: f64,
        world_units_per_mm: f64,
    ) -> RenderBuffer {
        let bounds = Bounds2D::new(min_x, min_y, max_x, max_y);
        self.doc
            .lock()
            .unwrap()
            .build_plot_buffer(bounds, world_units_per_mm)
    }

    // ---- OSNAP & Selection ----

    pub fn query_snap(
        &self,
        cursor: Point2D,
        tolerance_world: f64,
        base_point: Option<Point2D>,
    ) -> Option<SnapResult> {
        self.doc
            .lock()
            .unwrap()
            .query_snap(cursor, tolerance_world, base_point)
    }

    pub fn query_track_ray_intersection(
        &self,
        cursor: Point2D,
        tolerance_world: f64,
        rays: Vec<crate::types::TrackRay>,
    ) -> Option<crate::types::TrackRayHit> {
        self.doc
            .lock()
            .unwrap()
            .query_track_ray_intersection(cursor, tolerance_world, &rays)
    }

    pub fn select_at(
        &self,
        world_pt: Point2D,
        tolerance_world: f64,
        additive: bool,
    ) -> Option<u64> {
        self.doc
            .lock()
            .unwrap()
            .select_at(world_pt, tolerance_world, additive)
    }

    pub fn select_in_rect(
        &self,
        corner1: Point2D,
        corner2: Point2D,
        crossing: bool,
        additive: bool,
    ) -> Vec<u64> {
        self.doc
            .lock()
            .unwrap()
            .select_in_rect(corner1, corner2, crossing, additive)
    }

    pub fn hit_test(&self, world_pt: Point2D, tolerance_world: f64) -> Option<u64> {
        self.doc.lock().unwrap().hit_test(world_pt, tolerance_world)
    }

    pub fn clear_selection(&self) {
        self.doc.lock().unwrap().clear_selection();
    }

    pub fn get_selected_ids(&self) -> Vec<u64> {
        let mut ids: Vec<u64> = self
            .doc
            .lock()
            .unwrap()
            .selected_ids
            .iter()
            .copied()
            .collect();
        ids.sort();
        ids
    }

    pub fn get_selected_properties(&self) -> Option<EntityProperties> {
        self.doc.lock().unwrap().get_selected_properties()
    }

    pub fn update_entity_style(
        &self,
        entity_id: u64,
        layer_id: u32,
        color_override: Option<u32>,
        lineweight_override: Option<f32>,
        linetype_override: Option<crate::layer::LineTypeKind>,
    ) -> Result<(), CadError> {
        self.doc.lock().unwrap().update_entity_style(
            entity_id,
            layer_id,
            color_override,
            lineweight_override,
            linetype_override,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn update_selected_style(
        &self,
        layer_id: Option<u32>,
        set_color: bool,
        color_override: Option<u32>,
        set_lineweight: bool,
        lineweight_override: Option<f32>,
        set_linetype: bool,
        linetype_override: Option<crate::layer::LineTypeKind>,
    ) -> Result<u32, CadError> {
        self.doc.lock().unwrap().update_selected_style(
            layer_id,
            set_color,
            color_override,
            set_lineweight,
            lineweight_override,
            set_linetype,
            linetype_override,
        )
    }

    pub fn update_entity_geometry(
        &self,
        entity_id: u64,
        p1: Point2D,
        p2: Option<Point2D>,
        radius: Option<f64>,
        text_content: Option<String>,
        text_height: Option<f64>,
    ) -> Result<(), CadError> {
        self.doc.lock().unwrap().update_entity_geometry_simple(
            entity_id,
            p1,
            p2,
            radius,
            text_content,
            text_height,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn set_entity_text_props(
        &self,
        entity_id: u64,
        font_name: Option<String>,
        is_bold: Option<bool>,
        is_italic: Option<bool>,
        width_factor: f64,
        oblique_angle_deg: f64,
    ) -> Result<(), CadError> {
        self.doc.lock().unwrap().set_entity_text_props(
            entity_id,
            font_name,
            is_bold,
            is_italic,
            width_factor,
            oblique_angle_deg,
        )
    }

    pub fn match_properties(
        &self,
        source_id: u64,
        target_ids: Vec<u64>,
        flags: crate::types::MatchPropFlags,
    ) -> Result<u32, CadError> {
        self.doc
            .lock()
            .unwrap()
            .match_properties(source_id, &target_ids, flags)
    }

    // ---- Drawing ----

    pub fn add_line(&self, start: Point2D, end: Point2D) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_line(start, end)
    }

    pub fn add_polyline(&self, points: Vec<Point2D>, closed: bool) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_polyline(points, closed)
    }

    pub fn add_rectangle(&self, p1: Point2D, p2: Point2D) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_rectangle(p1, p2)
    }

    pub fn add_circle(&self, center: Point2D, radius: f64) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_circle(center, radius)
    }

    pub fn add_arc(
        &self,
        center: Point2D,
        radius: f64,
        start_angle_rad: f64,
        end_angle_rad: f64,
    ) -> Result<u64, CadError> {
        self.doc
            .lock()
            .unwrap()
            .add_arc(center, radius, start_angle_rad, end_angle_rad)
    }

    pub fn add_arc_three_point(
        &self,
        p1: Point2D,
        p2: Point2D,
        p3: Point2D,
    ) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_arc_three_point(p1, p2, p3)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn add_text(
        &self,
        position: Point2D,
        content: String,
        height: f64,
        rotation_rad: f64,
        font_name: Option<String>,
        is_bold: Option<bool>,
        is_italic: Option<bool>,
        width_factor: f64,
        oblique_angle_deg: f64,
    ) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_text_styled(
            position,
            content,
            height,
            rotation_rad,
            font_name,
            is_bold,
            is_italic,
            width_factor,
            oblique_angle_deg,
        )
    }

    pub fn add_dimension(
        &self,
        p1: Point2D,
        p2: Point2D,
        dim_line_point: Point2D,
        aligned: bool,
        text_height: f64,
    ) -> Result<u64, CadError> {
        self.doc
            .lock()
            .unwrap()
            .add_dimension(p1, p2, dim_line_point, aligned, text_height)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn add_leader(
        &self,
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
    ) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_leader(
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
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn update_leader_properties(
        &self,
        id: u64,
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
        self.doc.lock().unwrap().update_leader_properties(
            id,
            text,
            text_height,
            arrow_type,
            arrow_size,
            landing_length,
            font_name,
            is_bold,
            is_italic,
            text_placement,
        )
    }

    pub fn update_dimension_text_layout(
        &self,
        id: u64,
        placement_v: Option<DimTextVertical>,
        text_aligned: Option<bool>,
    ) -> Result<(), CadError> {
        self.doc
            .lock()
            .unwrap()
            .update_dimension_text_layout(id, placement_v, text_aligned)
    }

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
        self.doc.lock().unwrap().preview_leader(
            points,
            landing_length,
            text,
            text_height,
            arrow_type,
            arrow_size,
            text_placement,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn add_raster_image(
        &self,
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
    ) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_raster_image(
            image_path,
            insertion,
            width,
            height,
            rotation_rad,
            width_px,
            height_px,
            fade,
            show_border,
            draw_order,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn update_raster_image_properties(
        &self,
        id: u64,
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
        self.doc.lock().unwrap().update_raster_image_properties(
            id,
            insertion,
            width,
            height,
            rotation_rad,
            fade,
            show_image,
            show_border,
            draw_order,
            image_path,
        )
    }

    pub fn set_entity_draw_order(&self, ids: Vec<u64>, draw_order: i32) -> Result<u32, CadError> {
        self.doc.lock().unwrap().set_entity_draw_order(&ids, draw_order)
    }

    pub fn add_angular_dimension(
        &self,
        vertex: Point2D,
        arm1: Point2D,
        arm2: Point2D,
        arc_point: Point2D,
        two_line: bool,
        text_override: String,
        text_height: f64,
    ) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_angular_dimension(
            vertex,
            arm1,
            arm2,
            arc_point,
            two_line,
            text_override,
            text_height,
        )
    }

    pub fn preview_angular_dimension(
        &self,
        vertex: Point2D,
        arm1: Point2D,
        arm2: Point2D,
        arc_point: Point2D,
        two_line: bool,
    ) -> Option<crate::document::AngularDimPreview> {
        self.doc.lock().unwrap().preview_angular_dimension(
            vertex,
            arm1,
            arm2,
            arc_point,
            two_line,
        )
    }

    pub fn resolve_angular_dim_from_entities(
        &self,
        id1: u64,
        id2: u64,
        arc_point: Point2D,
    ) -> Option<crate::document::AngularDimPreview> {
        self.doc
            .lock()
            .unwrap()
            .resolve_angular_dim_from_entities(id1, id2, arc_point)
    }

    pub fn add_xline(&self, origin: Point2D, direction: Point2D) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_xline(origin, direction)
    }

    pub fn add_point(&self, position: Point2D) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_point(position)
    }

    pub fn add_ellipse(
        &self,
        center: Point2D,
        major_axis_vec: Point2D,
        minor_ratio: f64,
        start_angle_rad: f64,
        end_angle_rad: f64,
    ) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_ellipse(
            center,
            major_axis_vec,
            minor_ratio,
            start_angle_rad,
            end_angle_rad,
        )
    }

    pub fn add_spline(&self, fit_points: Vec<Point2D>, closed: bool) -> Result<u64, CadError> {
        self.doc.lock().unwrap().add_spline(fit_points, closed)
    }

    pub fn add_hatch(
        &self,
        outer_loop: Vec<Point2D>,
        islands: Vec<Vec<Point2D>>,
        pattern: crate::hatch::HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> Result<u64, CadError> {
        self.doc
            .lock()
            .unwrap()
            .add_hatch(outer_loop, islands, pattern, scale, angle_deg)
    }

    pub fn find_hatch_boundary_at(&self, pick_point: Point2D) -> Option<crate::hatch::HatchBoundary> {
        self.doc.lock().unwrap().find_hatch_boundary_at(pick_point)
    }

    pub fn find_hatch_boundary_from_selected(&self) -> Option<crate::hatch::HatchBoundary> {
        self.doc.lock().unwrap().find_hatch_boundary_from_selected()
    }

    pub fn find_hatch_boundary_from_ids(&self, ids: Vec<u64>) -> Option<crate::hatch::HatchBoundary> {
        self.doc.lock().unwrap().find_hatch_boundary_from_ids(&ids)
    }

    pub fn update_hatch_properties(
        &self,
        entity_id: u64,
        pattern: crate::hatch::HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> Result<(), CadError> {
        self.doc
            .lock()
            .unwrap()
            .update_hatch_properties(entity_id, pattern, scale, angle_deg)
    }

    pub fn preview_hatch_boundaries(
        &self,
        boundaries: Vec<crate::hatch::HatchBoundary>,
        pattern: crate::hatch::HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> crate::hatch::HatchPreview {
        self.doc
            .lock()
            .unwrap()
            .preview_hatch_boundaries(&boundaries, pattern, scale, angle_deg)
    }

    pub fn add_hatches_batch(
        &self,
        boundaries: Vec<crate::hatch::HatchBoundary>,
        pattern: crate::hatch::HatchPattern,
        scale: f64,
        angle_deg: f64,
    ) -> Result<Vec<u64>, CadError> {
        self.doc
            .lock()
            .unwrap()
            .add_hatches_batch(boundaries, pattern, scale, angle_deg)
    }

    // ---- Blocks ----

    pub fn list_blocks(&self) -> Vec<crate::block::BlockSummary> {
        self.doc.lock().unwrap().list_blocks()
    }

    pub fn create_block(
        &self,
        name: String,
        base_point: Point2D,
        entity_ids: Vec<u64>,
        mode: crate::block::BlockCreateMode,
    ) -> Result<Option<u64>, CadError> {
        self.doc
            .lock()
            .unwrap()
            .create_block(name, base_point, &entity_ids, mode)
    }

    pub fn insert_block(
        &self,
        block_name: String,
        insert_point: Point2D,
        scale_x: f64,
        scale_y: f64,
        rotation_rad: f64,
    ) -> Result<u64, CadError> {
        self.doc
            .lock()
            .unwrap()
            .insert_block(block_name, insert_point, scale_x, scale_y, rotation_rad)
    }

    pub fn delete_block_definition(&self, name: String) -> Result<(), CadError> {
        self.doc.lock().unwrap().delete_block_definition(name)
    }

    pub fn update_block_reference(
        &self,
        entity_id: u64,
        insert: Point2D,
        scale_x: f64,
        scale_y: f64,
        rotation_rad: f64,
    ) -> Result<(), CadError> {
        self.doc
            .lock()
            .unwrap()
            .update_block_reference(entity_id, insert, scale_x, scale_y, rotation_rad)
    }

    pub fn preview_block_insert(
        &self,
        block_name: String,
        insert_point: Point2D,
        scale_x: f64,
        scale_y: f64,
        rotation_rad: f64,
    ) -> Vec<f32> {
        self.doc
            .lock()
            .unwrap()
            .preview_block_insert(&block_name, insert_point, scale_x, scale_y, rotation_rad)
    }

    // ---- Modify ----

    pub fn erase_selected(&self) -> Result<u32, CadError> {
        self.doc.lock().unwrap().erase_selected()
    }

    pub fn erase_entity(&self, entity_id: u64) -> Result<u32, CadError> {
        self.doc.lock().unwrap().erase_entities(&[entity_id])
    }

    pub fn move_entities(&self, ids: Vec<u64>, dx: f64, dy: f64) -> Result<(), CadError> {
        self.doc.lock().unwrap().move_entities(&ids, dx, dy)
    }

    pub fn copy_entities(
        &self,
        ids: Vec<u64>,
        dx: f64,
        dy: f64,
    ) -> Result<Vec<u64>, CadError> {
        self.doc.lock().unwrap().copy_entities(&ids, dx, dy)
    }

    pub fn rotate_entities(
        &self,
        ids: Vec<u64>,
        center: Point2D,
        angle_rad: f64,
    ) -> Result<(), CadError> {
        self.doc
            .lock()
            .unwrap()
            .rotate_entities(&ids, center, angle_rad)
    }

    pub fn mirror_entities(
        &self,
        ids: Vec<u64>,
        axis_a: Point2D,
        axis_b: Point2D,
        erase_source: bool,
    ) -> Result<Vec<u64>, CadError> {
        self.doc
            .lock()
            .unwrap()
            .mirror_entities(&ids, axis_a, axis_b, erase_source)
    }

    pub fn offset_entity(
        &self,
        entity_id: u64,
        distance: f64,
        side_point: Point2D,
    ) -> Result<u64, CadError> {
        self.doc
            .lock()
            .unwrap()
            .offset_entity(entity_id, distance, side_point)
    }

    pub fn trim_at(&self, pick_point: Point2D, tolerance_world: f64) -> Result<bool, CadError> {
        self.doc.lock().unwrap().trim_at(pick_point, tolerance_world)
    }

    pub fn extend_at(&self, pick_point: Point2D, tolerance_world: f64) -> Result<bool, CadError> {
        self.doc
            .lock()
            .unwrap()
            .extend_at(pick_point, tolerance_world)
    }

    pub fn fillet_lines(
        &self,
        id1: u64,
        pick1: Point2D,
        id2: u64,
        pick2: Point2D,
        radius: f64,
    ) -> Result<bool, CadError> {
        self.doc
            .lock()
            .unwrap()
            .fillet_lines(id1, pick1, id2, pick2, radius)
    }

    pub fn scale_entities(&self, ids: Vec<u64>, base: Point2D, factor: f64) -> Result<(), CadError> {
        self.doc.lock().unwrap().scale_entities(&ids, base, factor)
    }

    pub fn stretch_in_window(
        &self,
        min_x: f64,
        min_y: f64,
        max_x: f64,
        max_y: f64,
        dx: f64,
        dy: f64,
    ) -> Result<u32, CadError> {
        let crossing = Bounds2D::new(min_x, min_y, max_x, max_y);
        self.doc.lock().unwrap().stretch_in_window(crossing, dx, dy)
    }

    pub fn array_rectangular(
        &self,
        ids: Vec<u64>,
        rows: u32,
        cols: u32,
        row_spacing: f64,
        col_spacing: f64,
    ) -> Result<Vec<u64>, CadError> {
        self.doc
            .lock()
            .unwrap()
            .array_rectangular(&ids, rows, cols, row_spacing, col_spacing)
    }

    pub fn array_polar(
        &self,
        ids: Vec<u64>,
        center: Point2D,
        item_count: u32,
        fill_angle_deg: f64,
        rotate_items: bool,
    ) -> Result<Vec<u64>, CadError> {
        self.doc
            .lock()
            .unwrap()
            .array_polar(&ids, center, item_count, fill_angle_deg, rotate_items)
    }

    pub fn chamfer_lines(
        &self,
        id1: u64,
        pick1: Point2D,
        id2: u64,
        pick2: Point2D,
        dist1: f64,
        dist2: f64,
    ) -> Result<bool, CadError> {
        self.doc
            .lock()
            .unwrap()
            .chamfer_lines(id1, pick1, id2, pick2, dist1, dist2)
    }

    pub fn break_entity_at(
        &self,
        entity_id: u64,
        p1: Point2D,
        p2: Option<Point2D>,
    ) -> Result<Vec<u64>, CadError> {
        self.doc.lock().unwrap().break_entity_at(entity_id, p1, p2)
    }

    pub fn join_entities(&self, ids: Vec<u64>, tolerance: f64) -> Result<u64, CadError> {
        self.doc
            .lock()
            .unwrap()
            .join_entities_by_ids(&ids, tolerance)
    }

    pub fn explode_entities(&self, ids: Vec<u64>) -> Result<Vec<u64>, CadError> {
        self.doc.lock().unwrap().explode_entities(&ids)
    }

    // ---- Layers ----

    pub fn list_layers(&self) -> Vec<Layer> {
        self.doc.lock().unwrap().list_layers()
    }

    pub fn count_entities_on_layer(&self, layer_id: u32) -> u32 {
        self.doc.lock().unwrap().count_entities_on_layer(layer_id)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn add_layer(
        &self,
        name: String,
        color_argb: u32,
        lineweight_mm: f32,
        linetype: crate::layer::LineTypeKind,
        text_font: String,
        text_bold: bool,
        text_italic: bool,
        text_height: f64,
    ) -> Result<Layer, CadError> {
        self.doc.lock().unwrap().add_layer_with_text_style(
            name,
            color_argb,
            lineweight_mm,
            linetype,
            text_font,
            text_bold,
            text_italic,
            text_height,
        )
    }

    pub fn update_layer(&self, layer: Layer) -> Result<(), CadError> {
        self.doc.lock().unwrap().update_layer(layer)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn update_layer_by_name(
        &self,
        old_name: String,
        new_name: String,
        color_argb: u32,
        lineweight_mm: f32,
        linetype: crate::layer::LineTypeKind,
        visible: bool,
        locked: bool,
        text_font: String,
        text_bold: bool,
        text_italic: bool,
        text_height: f64,
    ) -> Result<Layer, CadError> {
        self.doc.lock().unwrap().update_layer_by_name(
            old_name,
            new_name,
            color_argb,
            lineweight_mm,
            linetype,
            visible,
            locked,
            text_font,
            text_bold,
            text_italic,
            text_height,
        )
    }

    pub fn delete_layer_by_name(&self, name: String) -> Result<u32, CadError> {
        self.doc.lock().unwrap().delete_layer_by_name(name)
    }

    pub fn remove_layer(&self, layer_id: u32) -> Result<u32, CadError> {
        self.doc.lock().unwrap().remove_layer(layer_id)
    }

    pub fn set_active_layer(&self, layer_id: u32) -> Result<(), CadError> {
        self.doc.lock().unwrap().set_active_layer(layer_id)
    }

    // ---- Undo / Redo ----

    pub fn undo(&self) -> bool {
        self.doc.lock().unwrap().undo()
    }

    pub fn redo(&self) -> bool {
        self.doc.lock().unwrap().redo()
    }

    // ---- File I/O (acadrust DXF/DWG) ----

    pub fn load_file(&self, path: String) -> Result<FileIoSummary, CadError> {
        self.doc.lock().unwrap().load_file(&path)
    }

    pub fn save_file(
        &self,
        path: String,
        version: CadFileVersion,
        force_dxf: bool,
    ) -> Result<FileIoSummary, CadError> {
        self.doc
            .lock()
            .unwrap()
            .save_file(&path, version, force_dxf)
    }
}
