use cad_core::{Bounds2D, CadDocument2D, CadFileVersion, LineTypeKind, Point2D, SnapKind};

#[test]
fn draw_spatial_culling_and_osnap() {
    let mut doc = CadDocument2D::new();
    let l1 = doc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 0.0))
        .unwrap();
    let l2 = doc
        .add_line(Point2D::new(50.0, -50.0), Point2D::new(50.0, 50.0))
        .unwrap();
    let c1 = doc.add_circle(Point2D::new(200.0, 200.0), 25.0).unwrap();

    // Spatial culling sees only the two lines near origin, not the far circle.
    let buf = doc.build_render_buffer(Bounds2D::new(-10.0, -60.0, 110.0, 60.0), 0.5);
    assert_eq!(buf.total_entities, 3);
    assert_eq!(buf.visible_entities, 2);
    assert_eq!(buf.segment_colors.len(), 2);

    // Endpoint snap
    let s_end = doc.query_snap(Point2D::new(2.0, 1.5), 5.0, None).unwrap();
    assert_eq!(s_end.kind, SnapKind::Endpoint);
    assert_eq!(s_end.entity_id, l1);

    // Intersection / Midpoint near (50, 0)
    let s_mid = doc.query_snap(Point2D::new(50.5, 0.5), 5.0, None).unwrap();
    assert!(matches!(s_mid.kind, SnapKind::Intersection | SnapKind::Midpoint));
    assert!((s_mid.point.x - 50.0).abs() < 1e-6);
    assert!((s_mid.point.y - 0.0).abs() < 1e-6);

    // Circle center snap
    let s_cen = doc.query_snap(Point2D::new(201.0, 199.0), 5.0, None).unwrap();
    assert_eq!(s_cen.kind, SnapKind::Center);
    assert_eq!(s_cen.entity_id, c1);

    // Erase l2 via undo/redo
    assert_eq!(doc.erase_entities(&[l2]).unwrap(), 1);
    assert_eq!(doc.entities.len(), 2);
    assert!(doc.undo());
    assert_eq!(doc.entities.len(), 3);
    assert!(doc.redo());
    assert_eq!(doc.entities.len(), 2);
}

#[test]
fn modify_offset_trim_extend_fillet_and_layers() {
    let mut doc = CadDocument2D::new();
    let walls = doc
        .add_layer("Walls".into(), 0xFF38BDF8, 0.35, LineTypeKind::Continuous)
        .unwrap();
    doc.set_active_layer(walls.id).unwrap();

    let h = doc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 0.0))
        .unwrap();
    let _v = doc
        .add_line(Point2D::new(40.0, -20.0), Point2D::new(40.0, 20.0))
        .unwrap();

    // Offset line upward by 10
    let off_id = doc.offset_entity(h, 10.0, Point2D::new(50.0, 25.0)).unwrap();
    let off_props = doc.get_entity_properties(off_id).unwrap();
    assert!((off_props.p1.y - 10.0).abs() < 1e-6);

    // Trim right half of horizontal line at x=80
    assert!(doc.trim_at(Point2D::new(80.0, 0.0), 2.0).unwrap());
    assert!(doc.entities.len() >= 3);

    // Extend vertical line to hit the offset line? Actually test fillet between two perpendicular lines
    let mut doc2 = CadDocument2D::new();
    let f1 = doc2
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 0.0))
        .unwrap();
    let f2 = doc2
        .add_line(Point2D::new(100.0, 0.0), Point2D::new(100.0, 80.0))
        .unwrap();
    assert!(doc2
        .fillet_lines(
            f1,
            Point2D::new(10.0, 0.0),
            f2,
            Point2D::new(100.0, 70.0),
            10.0
        )
        .unwrap());
    // Original 2 lines + 1 fillet arc
    assert_eq!(doc2.entities.len(), 3);
}

#[test]
fn dxf_and_dwg_round_trip() {
    let mut doc = CadDocument2D::new();
    let layer = doc
        .add_layer("PLAN".into(), 0xFF22C55E, 0.35, LineTypeKind::Dashed)
        .unwrap();
    doc.set_active_layer(layer.id).unwrap();
    doc.add_line(Point2D::new(0.0, 0.0), Point2D::new(120.0, 45.0))
        .unwrap();
    doc.add_circle(Point2D::new(60.0, 20.0), 15.0).unwrap();
    doc.add_rectangle(Point2D::new(10.0, 10.0), Point2D::new(50.0, 40.0))
        .unwrap();
    doc.add_arc(Point2D::new(0.0, 0.0), 30.0, 0.0, std::f64::consts::FRAC_PI_2)
        .unwrap();
    doc.add_text(Point2D::new(5.0, 5.0), "S25 CAD".into(), 6.0, 0.0)
        .unwrap();
    doc.add_dimension(
        Point2D::new(0.0, 0.0),
        Point2D::new(120.0, 0.0),
        Point2D::new(60.0, -15.0),
        true,
        5.0,
    )
    .unwrap();

    let tmp_dxf = "/tmp/s25cad_roundtrip.dxf";
    let tmp_dwg = "/tmp/s25cad_roundtrip.dwg";

    let sum_dxf_w = doc.save_file(tmp_dxf, CadFileVersion::R2018, true).unwrap();
    assert_eq!(sum_dxf_w.entities_count, 6);

    let mut loaded_dxf = CadDocument2D::new();
    let sum_dxf_r = loaded_dxf.load_file(tmp_dxf).unwrap();
    assert_eq!(sum_dxf_r.entities_count, 6);

    let sum_dwg_w = doc.save_file(tmp_dwg, CadFileVersion::R2018, false).unwrap();
    assert_eq!(sum_dwg_w.entities_count, 6);

    let mut loaded_dwg = CadDocument2D::new();
    let sum_dwg_r = loaded_dwg.load_file(tmp_dwg).unwrap();
    assert_eq!(sum_dwg_r.entities_count, 6);

    let _ = std::fs::remove_file(tmp_dxf);
    let _ = std::fs::remove_file(tmp_dwg);
}

#[test]
fn mtext_parsing_and_tight_bounds() {
    use cad_core::mtext::{format_dimension_value, parse_mtext};

    let p1 = parse_mtext("{\\fArial|b1|i0;\\C1;\\H2.5x;DIA %%c50 %%p0.2\\P45%%d \\S3/4;\\~IN\\LNOTE\\l}", 10.0);
    assert_eq!(p1.text, "DIA Ø50 ±0.2\n45° 3/4 INNOTE");
    assert_eq!(p1.height_override, Some(25.0));

    let p2 = parse_mtext("\\pxqc;\\H12;LINE1\\P\\S+0.1^-0.1; \\{brace\\} \\\\", 5.0);
    assert_eq!(p2.text, "LINE1\n+0.1/-0.1 {brace} \\");
    assert_eq!(p2.height_override, Some(12.0));

    assert_eq!(format_dimension_value(1300.0), "1300");
    assert_eq!(format_dimension_value(1000.004), "1000");
    assert_eq!(format_dimension_value(125.50), "125.5");

    // Empty / NaN entities must never pull document_bounds() to (0, 0).
    let mut doc = CadDocument2D::new();
    doc.add_line(Point2D::new(1000.0, 2000.0), Point2D::new(1500.0, 2400.0))
        .unwrap();
    let bad = cad_core::Entity2D::new(
        999,
        0,
        cad_core::EntityGeometry::Polyline {
            points: vec![],
            closed: false,
        },
    );
    assert!(bad.try_bounds().is_none());
    doc.entities.insert(bad.id, bad);

    let b = doc.document_bounds().unwrap();
    assert!((b.min_x - 1000.0).abs() < 1e-6);
    assert!((b.min_y - 2000.0).abs() < 1e-6);
    assert!((b.max_x - 1500.0).abs() < 1e-6);
    assert!((b.max_y - 2400.0).abs() < 1e-6);
}

#[test]
fn imported_dimension_with_d_block_has_single_label() {
    use acadrust::entities::{
        Dimension as AcadDimension, DimensionLinear, Line as AcadLine, MText as AcadMText,
    };
    use acadrust::tables::BlockRecord;
    use acadrust::{CadDocument, DwgWriter, DxfVersion, DxfWriter, EntityType, TableEntry, Vector3};

    let mut acad_doc = CadDocument::with_version(DxfVersion::AC1032);

    // Create anonymous *D1 block containing dimension line + pre-placed MText "1.85".
    let mut record = BlockRecord::new("*D1");
    let block_handle = acad_doc.allocate_handle();
    record.set_handle(block_handle);
    record.block_entity_handle = acad_doc.allocate_handle();
    record.block_end_handle = acad_doc.allocate_handle();
    record.flags.anonymous = true;
    acad_doc.block_records.add(record).unwrap();

    let mut dim_line = AcadLine::from_coords(0.0, 5.0, 0.0, 1.85, 5.0, 0.0);
    dim_line.common.owner_handle = block_handle;
    acad_doc.add_entity(EntityType::Line(dim_line)).unwrap();

    let mut dim_text = AcadMText::with_value("\\A1;1.85", Vector3::new(0.925, 5.4, 0.0));
    dim_text.height = 0.25;
    dim_text.common.owner_handle = block_handle;
    acad_doc
        .add_entity(EntityType::MText(Box::new(dim_text)))
        .unwrap();

    // Dimension referencing *D1 — must render *D1 once, NOT duplicate with synthesized label.
    let mut dim_with_block =
        DimensionLinear::horizontal(Vector3::new(0.0, 0.0, 0.0), Vector3::new(1.85, 0.0, 0.0));
    dim_with_block.definition_point = Vector3::new(0.0, 5.0, 0.0);
    dim_with_block.base.block_name = "*D1".to_string();
    acad_doc
        .add_entity(EntityType::Dimension(Box::new(AcadDimension::Linear(
            dim_with_block,
        ))))
        .unwrap();

    // Dimension WITHOUT a *D block — must fall back to synthesized dimension rendering (1 label).
    let mut dim_no_block =
        DimensionLinear::horizontal(Vector3::new(10.0, 0.0, 0.0), Vector3::new(30.0, 0.0, 0.0));
    dim_no_block.definition_point = Vector3::new(10.0, 5.0, 0.0);
    acad_doc
        .add_entity(EntityType::Dimension(Box::new(AcadDimension::Linear(
            dim_no_block,
        ))))
        .unwrap();

    let tmp_dxf = "/tmp/s25cad_dim_block_test.dxf";
    let tmp_dwg = "/tmp/s25cad_dim_block_test.dwg";

    DxfWriter::new(&acad_doc)
        .with_version(DxfVersion::AC1032)
        .write_to_file(tmp_dxf)
        .unwrap();
    DwgWriter::write_to_file(tmp_dwg, &acad_doc).unwrap();

    for path in [tmp_dxf, tmp_dwg] {
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        assert_eq!(
            loaded.entities.len(),
            2,
            "expected exactly 2 unified Dimension entities in {path}, got {}",
            loaded.entities.len()
        );
        assert!(
            loaded
                .entities
                .values()
                .all(|e| matches!(e.geometry, cad_core::EntityGeometry::Dimension { .. })),
            "expected NO standalone Line/Text entities for imported dimensions in {path}"
        );

        // Hit-testing on the *D1 dimension line must return the parent Dimension ID.
        let hit_id = loaded
            .hit_test(Point2D::new(0.9, 5.0), 0.5)
            .expect("expected hit on *D1 dimension line");
        let hit_ent = loaded.entities.get(&hit_id).unwrap();
        assert!(matches!(
            hit_ent.geometry,
            cad_core::EntityGeometry::Dimension {
                block_cache: Some(_),
                ..
            }
        ));

        let buf = loaded.build_render_buffer(Bounds2D::new(-10.0, -10.0, 50.0, 20.0), 0.1);
        let labels: Vec<&str> = buf.texts.iter().map(|t| t.content.as_str()).collect();
        let count_185 = labels.iter().filter(|&&l| l == "1.85").count();
        let count_20 = labels.iter().filter(|&&l| l == "20" || l == "20.0000").count();
        assert_eq!(
            count_185, 1,
            "expected exactly one '1.85' label from *D1 in {path}, got labels={labels:?}"
        );
        assert_eq!(
            count_20, 1,
            "expected exactly one '20' fallback label in {path}, got labels={labels:?}"
        );
        assert_eq!(
            buf.texts.len(),
            2,
            "expected 2 total labels in {path}, got labels={labels:?}"
        );
        // The *D1 label must be tagged with the parent Dimension entity ID.
        let t185 = buf.texts.iter().find(|t| t.content == "1.85").unwrap();
        assert_eq!(t185.entity_id, hit_id);
        let orig_x = t185.x;

        // Moving the unified dimension must shift both its semantic geometry and block_cache.
        loaded.move_entities(&[hit_id], 5.0, 2.0).unwrap();
        let buf_after = loaded.build_render_buffer(Bounds2D::new(-10.0, -10.0, 50.0, 25.0), 0.1);
        let t185_after = buf_after.texts.iter().find(|t| t.content == "1.85").unwrap();
        assert!(
            (t185_after.x - (orig_x + 5.0)).abs() < 1e-3,
            "expected moved *D1 label x to shift by +5.0 in {path}"
        );
        assert!(
            loaded.hit_test(Point2D::new(5.9, 7.0), 0.5) == Some(hit_id),
            "expected hit-test on moved *D1 dimension line in {path}"
        );

        let _ = std::fs::remove_file(path);
    }
}

#[test]
fn layer_crud_linetypes_and_zero_protection() {
    let mut doc = CadDocument2D::new();
    // Reject empty and duplicate names
    assert!(doc
        .add_layer("   ".into(), 0xFFFF0000, 0.25, LineTypeKind::Continuous)
        .is_err());
    assert!(doc
        .add_layer("0".into(), 0xFFFF0000, 0.25, LineTypeKind::Continuous)
        .is_err());

    let walls = doc
        .add_layer("Walls".into(), 0xFF22C55E, 0.35, LineTypeKind::Dashed)
        .unwrap();
    assert!(doc
        .add_layer("walls".into(), 0xFF0000FF, 0.25, LineTypeKind::Center)
        .is_err());

    doc.set_active_layer(walls.id).unwrap();
    let l1 = doc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(50.0, 0.0))
        .unwrap();

    // Layer 0 cannot be renamed or deleted, but style can be edited.
    assert!(doc
        .update_layer_by_name(
            "0".into(),
            "Zero".into(),
            0xFFFFFFFF,
            0.25,
            LineTypeKind::Continuous,
            true,
            false,
            "OSIFont".into(),
            false,
            false,
            0.0,
        )
        .is_err());
    assert!(doc.delete_layer_by_name("0".into()).is_err());
    let l0 = doc
        .update_layer_by_name(
            "0".into(),
            "0".into(),
            0xFF00FF00,
            0.50,
            LineTypeKind::Hidden,
            true,
            false,
            "OSIFont".into(),
            false,
            false,
            0.0,
        )
        .unwrap();
    assert_eq!(l0.linetype, LineTypeKind::Hidden);

    // Rename Walls -> Structure and update linetype + lock.
    let renamed = doc
        .update_layer_by_name(
            "Walls".into(),
            "Structure".into(),
            0xFFEF4444,
            0.70,
            LineTypeKind::Center,
            true,
            true,
            "OSIFont".into(),
            false,
            false,
            0.0,
        )
        .unwrap();
    assert_eq!(renamed.name, "Structure");
    assert_eq!(renamed.linetype, LineTypeKind::Center);
    assert_eq!(doc.entities.get(&l1).unwrap().layer_id, walls.id);

    // Locked layer cannot be selected or erased.
    assert!(doc.select_at(Point2D::new(25.0, 0.0), 2.0, false).is_none());
    assert!(doc.erase_entities(&[l1]).is_err());

    // Deleting active layer switches active to 0 and reassigns entities to 0.
    let reassigned = doc.delete_layer_by_name("Structure".into()).unwrap();
    assert_eq!(reassigned, 1);
    assert_eq!(doc.active_layer_id, 0);
    assert_eq!(doc.entities.get(&l1).unwrap().layer_id, 0);
    assert!(doc.dirty);

    // Undo restores layer and entity assignment.
    assert!(doc.undo());
    assert_eq!(doc.entities.get(&l1).unwrap().layer_id, walls.id);
    assert_eq!(doc.active_layer_id, walls.id);
}

#[test]
fn xline_excluded_from_bounds_and_round_trips() {
    let mut doc = CadDocument2D::new();
    let _l = doc
        .add_line(Point2D::new(100.0, 100.0), Point2D::new(200.0, 150.0))
        .unwrap();
    let xl = doc
        .add_xline(Point2D::new(50.0, 50.0), Point2D::new(1.0, 0.0))
        .unwrap();
    let xl2 = doc
        .add_xline(Point2D::new(150.0, 50.0), Point2D::new(0.0, 1.0))
        .unwrap();

    // XLine must NEVER affect document_bounds().
    let b = doc.document_bounds().unwrap();
    assert!((b.min_x - 100.0).abs() < 1e-6);
    assert!((b.min_y - 100.0).abs() < 1e-6);
    assert!((b.max_x - 200.0).abs() < 1e-6);
    assert!((b.max_y - 150.0).abs() < 1e-6);

    // XLines still clip into render buffer and support Intersection OSNAP.
    let buf = doc.build_render_buffer(Bounds2D::new(0.0, 0.0, 300.0, 300.0), 1.0);
    assert_eq!(buf.visible_entities, 3);
    let snap = doc.query_snap(Point2D::new(150.5, 50.5), 5.0, None).unwrap();
    assert_eq!(snap.kind, SnapKind::Intersection);
    assert!((snap.point.x - 150.0).abs() < 1e-5);
    assert!((snap.point.y - 50.0).abs() < 1e-5);

    // XLine can act as cutting edge for Trim.
    let v_line = doc
        .add_line(Point2D::new(120.0, 0.0), Point2D::new(120.0, 100.0))
        .unwrap();
    assert!(doc.trim_at(Point2D::new(120.0, 10.0), 2.0).unwrap());
    assert!(!doc.entities.contains_key(&v_line));
    let _ = (xl, xl2);

    // Round-trip XLine through DXF and DWG.
    for (path, force_dxf) in [
        ("/tmp/s25cad_xline_rt.dxf", true),
        ("/tmp/s25cad_xline_rt.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        let xline_count = loaded
            .entities
            .values()
            .filter(|e| matches!(e.geometry, cad_core::EntityGeometry::XLine { .. }))
            .count();
        assert_eq!(xline_count, 2, "expected 2 XLines after round-trip in {path}");
        let lb = loaded.document_bounds().unwrap();
        assert!((lb.min_x - 100.0).abs() < 1e-4 && (lb.min_y - 50.0).abs() < 1e-4);
        let _ = std::fs::remove_file(path);
    }
}

#[test]
fn point_ellipse_spline_bounds_and_round_trip() {
    let mut doc = CadDocument2D::new();
    let p_id = doc.add_point(Point2D::new(10.0, 20.0)).unwrap();
    let e_id = doc
        .add_ellipse(
            Point2D::new(100.0, 50.0),
            Point2D::new(30.0, 0.0),
            0.5,
            0.0,
            std::f64::consts::TAU,
        )
        .unwrap();
    let s_id = doc
        .add_spline(
            vec![
                Point2D::new(0.0, 0.0),
                Point2D::new(40.0, 30.0),
                Point2D::new(80.0, -10.0),
                Point2D::new(120.0, 20.0),
            ],
            false,
        )
        .unwrap();

    // Verify finite bounds
    assert!(doc.entities.get(&p_id).unwrap().try_bounds().is_some());
    let eb = doc.entities.get(&e_id).unwrap().try_bounds().unwrap();
    assert!((eb.min_x - 70.0).abs() < 1e-5 && (eb.max_x - 130.0).abs() < 1e-5);
    assert!((eb.min_y - 35.0).abs() < 1e-5 && (eb.max_y - 65.0).abs() < 1e-5);
    assert!(doc.entities.get(&s_id).unwrap().try_bounds().is_some());

    // Node & Quadrant OSNAP
    let ns = doc.query_snap(Point2D::new(10.5, 20.2), 3.0, None).unwrap();
    assert_eq!(ns.kind, SnapKind::Node);
    let qs = doc.query_snap(Point2D::new(100.2, 65.3), 3.0, None).unwrap();
    assert_eq!(qs.kind, SnapKind::Quadrant);

    // Round-trip through DXF and DWG
    for (path, force_dxf) in [
        ("/tmp/s25cad_new_ents_rt.dxf", true),
        ("/tmp/s25cad_new_ents_rt.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        let sum = loaded.load_file(path).unwrap();
        assert_eq!(sum.entities_count, 3, "expected 3 entities in {path}");
        let has_pt = loaded
            .entities
            .values()
            .any(|e| matches!(e.geometry, cad_core::EntityGeometry::Point { .. }));
        let has_el = loaded
            .entities
            .values()
            .any(|e| matches!(e.geometry, cad_core::EntityGeometry::Ellipse { .. }));
        let has_sp = loaded
            .entities
            .values()
            .any(|e| matches!(e.geometry, cad_core::EntityGeometry::Spline { .. }));
        assert!(has_pt && has_el && has_sp, "missing entity kind in {path}");
        let _ = std::fs::remove_file(path);
    }
}

#[test]
fn meter_scale_dimstyle_initializes_new_dimensions() {
    use acadrust::entities::{Dimension as AcadDimension, DimensionLinear, Line as AcadLine};
    use acadrust::tables::DimStyle;
    use acadrust::{CadDocument, DwgWriter, DxfVersion, DxfWriter, EntityType, Vector3};

    let mut acad_doc = CadDocument::with_version(DxfVersion::AC1032);
    let mut ds = DimStyle::new("Meters");
    ds.dimtxt = 0.1;
    ds.dimasz = 0.08;
    ds.dimexo = 0.04;
    ds.dimscale = 1.0;
    let _ = acad_doc.dim_styles.add(ds);
    acad_doc.header.current_dimstyle_name = "Meters".to_string();

    let wall = AcadLine::from_coords(0.0, 0.0, 0.0, 2.15, 0.0, 0.0);
    acad_doc.add_entity(EntityType::Line(wall)).unwrap();
    let mut d = DimensionLinear::horizontal(Vector3::new(0.0, 0.0, 0.0), Vector3::new(2.15, 0.0, 0.0));
    d.definition_point = Vector3::new(0.0, 0.4, 0.0);
    d.base.style_name = "Meters".to_string();
    acad_doc
        .add_entity(EntityType::Dimension(Box::new(AcadDimension::Linear(d))))
        .unwrap();

    let tmp_dxf = "/tmp/s25cad_meter_dimstyle.dxf";
    let tmp_dwg = "/tmp/s25cad_meter_dimstyle.dwg";
    DxfWriter::new(&acad_doc)
        .with_version(DxfVersion::AC1032)
        .write_to_file(tmp_dxf)
        .unwrap();
    DwgWriter::write_to_file(tmp_dwg, &acad_doc).unwrap();

    for path in [tmp_dxf, tmp_dwg] {
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        assert!(
            (loaded.dim_text_height - 0.1).abs() < 1e-4,
            "expected dim_text_height ~0.1 in {path}, got {}",
            loaded.dim_text_height
        );
        // Newly placed dimension with auto text_height = 0.0 must inherit ~0.1, NOT 2.5.
        let new_id = loaded
            .add_dimension(
                Point2D::new(0.0, 0.0),
                Point2D::new(1.5, 0.0),
                Point2D::new(0.75, -0.35),
                false,
                0.0,
            )
            .unwrap();
        match &loaded.entities.get(&new_id).unwrap().geometry {
            cad_core::EntityGeometry::Dimension { text_height, .. } => {
                assert!(
                    (*text_height - 0.1).abs() < 1e-4,
                    "expected new dimension text_height ~0.1 in {path}, got {text_height}"
                );
            }
            other => panic!("expected Dimension, got {other:?}"),
        }
        let _ = std::fs::remove_file(path);
    }
}

#[test]
fn per_entity_linetype_override_persists_and_renders() {
    let mut doc = CadDocument2D::new();
    doc.set_active_style_overrides(None, None, Some(LineTypeKind::Center));
    let l1 = doc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 0.0))
        .unwrap();
    let buf = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 110.0, 10.0), 0.5);
    assert_eq!(buf.segment_linetypes, vec![LineTypeKind::Center.code()]);

    // Updating selected style overrides only the targeted property.
    doc.selected_ids.insert(l1);
    doc.update_selected_style(None, false, None, false, None, true, Some(LineTypeKind::DashDot))
        .unwrap();
    assert_eq!(
        doc.entities.get(&l1).unwrap().linetype_override,
        Some(LineTypeKind::DashDot)
    );

    for (path, force_dxf) in [
        ("/tmp/s25cad_lt_override.dxf", true),
        ("/tmp/s25cad_lt_override.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        let ent = loaded.entities.values().next().unwrap();
        assert_eq!(
            ent.linetype_override,
            Some(LineTypeKind::DashDot),
            "expected DashDot linetype_override after round-trip in {path}"
        );
        let rbuf = loaded.build_render_buffer(Bounds2D::new(-10.0, -10.0, 110.0, 10.0), 0.5);
        assert_eq!(rbuf.segment_linetypes, vec![LineTypeKind::DashDot.code()]);
        let _ = std::fs::remove_file(path);
    }
}

#[test]
fn hatch_boundary_clipping_solid_and_round_trip() {
    use cad_core::HatchPattern;

    let mut doc = CadDocument2D::new();
    // Outer rectangle (0,0)-(100,60) and inner island (30,20)-(70,40).
    let outer_id = doc
        .add_rectangle(Point2D::new(0.0, 0.0), Point2D::new(100.0, 60.0))
        .unwrap();
    let island_id = doc
        .add_rectangle(Point2D::new(30.0, 20.0), Point2D::new(70.0, 40.0))
        .unwrap();

    // Mode A: selected closed objects detect outer + island.
    let b_sel = doc
        .find_hatch_boundary_from_ids(&[outer_id, island_id])
        .expect("Mode A boundary");
    assert_eq!(b_sel.outer_loop.len(), 4);
    assert_eq!(b_sel.islands.len(), 1);

    // Mode B: pick internal point inside outer but outside island.
    let b_pick = doc
        .find_hatch_boundary_at(Point2D::new(10.0, 10.0))
        .expect("Mode B boundary");
    assert_eq!(b_pick.outer_loop.len(), 4);
    assert_eq!(b_pick.islands.len(), 1);

    // ANSI31 hatch: no pattern segment midpoint may fall inside the island hole!
    let h_ansi = doc
        .add_hatch(
            b_pick.outer_loop.clone(),
            b_pick.islands.clone(),
            HatchPattern::Ansi31,
            2.0,
            0.0,
        )
        .unwrap();
    let buf_ansi = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 110.0, 70.0), 0.5);
    let mut ansi_seg_count = 0usize;
    for (idx, chunk) in buf_ansi.segments.chunks_exact(4).enumerate() {
        if buf_ansi.segment_entity_ids[idx] == h_ansi {
            ansi_seg_count += 1;
            let mx = 0.5 * (chunk[0] + chunk[2]) as f64;
            let my = 0.5 * (chunk[1] + chunk[3]) as f64;
            let in_hole = mx > 30.01 && mx < 69.99 && my > 20.01 && my < 39.99;
            assert!(!in_hole, "ANSI31 hatch leaked into island hole at ({mx}, {my})");
        }
    }
    assert!(ansi_seg_count > 5, "expected clipped ANSI31 hatch segments");

    // Solid hatch emits lightweight filled_polygons with 1 hole contour.
    let h_solid = doc
        .add_hatch(
            b_sel.outer_loop,
            b_sel.islands,
            HatchPattern::Solid,
            1.0,
            0.0,
        )
        .unwrap();
    let buf_solid = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 110.0, 70.0), 0.5);
    let poly = buf_solid
        .filled_polygons
        .iter()
        .find(|p| p.entity_id == h_solid)
        .expect("expected Solid filled polygon");
    assert_eq!(poly.outer.len(), 8);
    assert_eq!(poly.holes.len(), 1);

    // Hit-test inside hatch returns hatch; inside island hole does not return 0 distance.
    assert_eq!(doc.entities.get(&h_solid).unwrap().distance_to(Point2D::new(10.0, 10.0)), 0.0);
    assert!(doc.entities.get(&h_solid).unwrap().distance_to(Point2D::new(50.0, 30.0)) > 5.0);

    // DXF and DWG round-trip preserves both hatches and their island holes.
    for (path, force_dxf) in [
        ("/tmp/s25cad_hatch_rt.dxf", true),
        ("/tmp/s25cad_hatch_rt.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        let hatches: Vec<_> = loaded
            .entities
            .values()
            .filter(|e| matches!(e.geometry, cad_core::EntityGeometry::Hatch { .. }))
            .collect();
        assert_eq!(hatches.len(), 2, "expected 2 hatches after round-trip in {path}");
        for h in hatches {
            if let cad_core::EntityGeometry::Hatch { islands, .. } = &h.geometry {
                assert_eq!(islands.len(), 1, "expected 1 island hole in {path}");
            }
        }
        let _ = std::fs::remove_file(path);
    }
}

#[test]
fn seven_modify_operations_and_undo() {
    // 1. Scale
    let mut doc = CadDocument2D::new();
    let l1 = doc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(10.0, 0.0))
        .unwrap();
    let c1 = doc.add_circle(Point2D::new(20.0, 0.0), 5.0).unwrap();
    doc.scale_entities(&[l1, c1], Point2D::ZERO, 2.0).unwrap();
    assert!((doc.get_entity_properties(l1).unwrap().length_or_area - 20.0).abs() < 1e-6);
    assert!((doc.get_entity_properties(c1).unwrap().radius.unwrap() - 10.0).abs() < 1e-6);
    assert!(doc.undo());
    assert!((doc.get_entity_properties(l1).unwrap().length_or_area - 10.0).abs() < 1e-6);

    // 2. Stretch (partial crossing window moves only endpoints inside)
    let moved = doc
        .stretch_in_window(Bounds2D::new(8.0, -5.0, 12.0, 5.0), 15.0, 0.0)
        .unwrap();
    assert_eq!(moved, 1);
    let lp = doc.get_entity_properties(l1).unwrap();
    assert!((lp.p1.x - 0.0).abs() < 1e-6); // outside window -> anchored!
    assert!((lp.p2.unwrap().x - 25.0).abs() < 1e-6); // inside window -> shifted +15!
    assert!(doc.undo());
    assert!((doc.get_entity_properties(l1).unwrap().p2.unwrap().x - 10.0).abs() < 1e-6);

    // 3. Array (rectangular + polar)
    let r_ids = doc.array_rectangular(&[l1], 2, 3, 20.0, 30.0).unwrap();
    assert_eq!(r_ids.len(), 5);
    let p_ids = doc
        .array_polar(&[c1], Point2D::ZERO, 4, 360.0, true)
        .unwrap();
    assert_eq!(p_ids.len(), 3);
    assert!(doc.undo());
    assert_eq!(doc.entities.len(), 7);

    // 4. Chamfer
    let mut cdoc = CadDocument2D::new();
    let ch1 = cdoc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 0.0))
        .unwrap();
    let ch2 = cdoc
        .add_line(Point2D::new(100.0, 0.0), Point2D::new(100.0, 80.0))
        .unwrap();
    assert!(cdoc
        .chamfer_lines(
            ch1,
            Point2D::new(10.0, 0.0),
            ch2,
            Point2D::new(100.0, 70.0),
            10.0,
            15.0,
        )
        .unwrap());
    assert_eq!(cdoc.entities.len(), 3); // 2 trimmed lines + bevel line
    assert!((cdoc.get_entity_properties(ch1).unwrap().p2.unwrap().x - 90.0).abs() < 1e-6);
    assert!((cdoc.get_entity_properties(ch2).unwrap().p2.unwrap().y - 15.0).abs() < 1e-6);
    assert!(cdoc.undo());
    assert_eq!(cdoc.entities.len(), 2);

    // 5. Break (Line span removal + Circle -> Arc)
    let mut bdoc = CadDocument2D::new();
    let bl = bdoc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 0.0))
        .unwrap();
    let parts = bdoc
        .break_entity_at(bl, Point2D::new(30.0, 0.0), Some(Point2D::new(60.0, 0.0)))
        .unwrap();
    assert_eq!(parts.len(), 2);
    let bc = bdoc.add_circle(Point2D::new(0.0, 50.0), 20.0).unwrap();
    let arc_parts = bdoc
        .break_entity_at(bc, Point2D::new(20.0, 50.0), Some(Point2D::new(0.0, 70.0)))
        .unwrap();
    assert_eq!(arc_parts.len(), 1);
    assert!(matches!(
        bdoc.entities.get(&arc_parts[0]).unwrap().geometry,
        cad_core::EntityGeometry::Arc { .. }
    ));

    // 6. Join (collinear lines -> 1 line, touching lines -> Polyline)
    let mut jdoc = CadDocument2D::new();
    let j1 = jdoc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(20.0, 0.0))
        .unwrap();
    let j2 = jdoc
        .add_line(Point2D::new(20.0, 0.0), Point2D::new(50.0, 0.0))
        .unwrap();
    let joined_line = jdoc.join_entities_by_ids(&[j1, j2], 0.5).unwrap();
    assert_eq!(jdoc.entities.len(), 1);
    assert!((jdoc.get_entity_properties(joined_line).unwrap().length_or_area - 50.0).abs() < 1e-6);

    let j3 = jdoc
        .add_line(Point2D::new(50.0, 0.0), Point2D::new(50.0, 30.0))
        .unwrap();
    let joined_pl = jdoc.join_entities_by_ids(&[joined_line, j3], 0.5).unwrap();
    assert!(matches!(
        jdoc.entities.get(&joined_pl).unwrap().geometry,
        cad_core::EntityGeometry::Polyline { .. }
    ));

    // 7. Explode (Polyline -> Lines, Dimension -> Lines + Text, Hatch -> Polyline + Lines)
    let exploded_pl = jdoc.explode_entities(&[joined_pl]).unwrap();
    assert_eq!(exploded_pl.len(), 2);
    assert!(jdoc.undo());
    assert_eq!(jdoc.entities.len(), 1);

    let dim_id = jdoc
        .add_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(50.0, 0.0),
            Point2D::new(25.0, -10.0),
            true,
            3.0,
        )
        .unwrap();
    let exploded_dim = jdoc.explode_entities(&[dim_id]).unwrap();
    assert!(exploded_dim.len() >= 4);
    assert!(jdoc.undo());
}

#[test]
fn multi_hatch_preview_and_atomic_batch_undo() {
    use cad_core::{HatchBoundary, HatchPattern};

    let mut doc = CadDocument2D::new();
    let b1 = HatchBoundary {
        outer_loop: vec![
            Point2D::new(0.0, 0.0),
            Point2D::new(20.0, 0.0),
            Point2D::new(20.0, 20.0),
            Point2D::new(0.0, 20.0),
        ],
        islands: Vec::new(),
    };
    let b2 = HatchBoundary {
        outer_loop: vec![
            Point2D::new(40.0, 0.0),
            Point2D::new(60.0, 0.0),
            Point2D::new(60.0, 20.0),
            Point2D::new(40.0, 20.0),
        ],
        islands: Vec::new(),
    };

    // Live pattern preview matches both ANSI31 and Solid modes.
    let p_ansi = doc.preview_hatch_boundaries(&[b1.clone(), b2.clone()], HatchPattern::Ansi31, 1.0, 0.0);
    assert!(!p_ansi.segments.is_empty());
    assert!(p_ansi.filled_polygons.is_empty());

    let p_solid = doc.preview_hatch_boundaries(&[b1.clone(), b2.clone()], HatchPattern::Solid, 1.0, 0.0);
    assert_eq!(p_solid.filled_polygons.len(), 2);

    // Atomic batch commit creates 2 hatches and ONE undo removes both.
    let ids = doc
        .add_hatches_batch(vec![b1, b2], HatchPattern::Ansi31, 1.0, 45.0)
        .unwrap();
    assert_eq!(ids.len(), 2);
    assert_eq!(doc.entities.len(), 2);
    assert!(doc.undo());
    assert_eq!(doc.entities.len(), 0);
    assert!(doc.redo());
    assert_eq!(doc.entities.len(), 2);
}

#[test]
fn block_create_insert_explode_and_round_trip() {
    use cad_core::{BlockCreateMode, LineTypeKind};

    let mut doc = CadDocument2D::new();
    let wall_layer = doc
        .add_layer("WALLS".into(), 0xFF00FF00, 0.50, LineTypeKind::Dashed)
        .unwrap();

    // Draw two lines on layer "0" (should inherit parent BlockReference's layer on expansion).
    let l1 = doc
        .add_line(Point2D::new(10.0, 10.0), Point2D::new(30.0, 10.0))
        .unwrap();
    let l2 = doc
        .add_line(Point2D::new(30.0, 10.0), Point2D::new(30.0, 20.0))
        .unwrap();

    let ref1 = doc
        .create_block(
            "DoorSym".into(),
            Point2D::new(10.0, 10.0),
            &[l1, l2],
            BlockCreateMode::ConvertToBlock,
        )
        .unwrap()
        .expect("ConvertToBlock should return BlockReference id");
    assert_eq!(doc.entities.len(), 1);
    assert_eq!(doc.list_blocks().len(), 1);
    assert_eq!(doc.list_blocks()[0].entity_count, 2);

    // Cannot delete block definition while referenced.
    assert!(doc.delete_block_definition("DoorSym".into()).is_err());

    // Insert a second instance on layer WALLS scaled 2x and rotated 90 degrees CCW.
    doc.set_active_layer(wall_layer.id).unwrap();
    let ref2 = doc
        .insert_block(
            "DoorSym".into(),
            Point2D::new(100.0, 50.0),
            2.0,
            2.0,
            std::f64::consts::FRAC_PI_2,
        )
        .unwrap();

    // Render buffer expands ref2 into 2 segments tagged with ref2 ID and WALLS color/linetype.
    let buf = doc.build_render_buffer(Bounds2D::new(-50.0, -50.0, 200.0, 200.0), 0.5);
    let mut ref2_segs = 0usize;
    for (i, &eid) in buf.segment_entity_ids.iter().enumerate() {
        if eid == ref2 {
            ref2_segs += 1;
            assert_eq!(buf.segment_colors[i], 0xFF00FF00);
            assert_eq!(buf.segment_linetypes[i], LineTypeKind::Dashed.code());
        }
    }
    assert_eq!(ref2_segs, 2);

    // Hit-test on expanded child line returns the parent BlockReference id!
    // Line 1 (0,0)-(20,0) scaled 2x + rotated 90° at (100,50) -> (100,50)-(100,90).
    let hit = doc.hit_test(Point2D::new(100.0, 70.0), 1.0);
    assert_eq!(hit, Some(ref2));

    // DXF and DWG round-trip preserves block definition and both BlockReferences.
    for (path, force_dxf) in [
        ("/tmp/s25cad_block_rt.dxf", true),
        ("/tmp/s25cad_block_rt.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        assert!(loaded.blocks.contains_key("DoorSym"), "missing block def in {path}");
        let refs: Vec<_> = loaded
            .entities
            .values()
            .filter(|e| matches!(e.geometry, cad_core::EntityGeometry::BlockReference { .. }))
            .collect();
        assert_eq!(refs.len(), 2, "expected 2 BlockReferences in {path}");
        let _ = std::fs::remove_file(path);
    }

    // Explode ref2 replaces it with 2 top-level Lines inheriting layer WALLS.
    let exploded = doc.explode_entities(&[ref2]).unwrap();
    assert_eq!(exploded.len(), 2);
    for id in &exploded {
        assert_eq!(doc.entities.get(id).unwrap().layer_id, wall_layer.id);
    }
    assert!(doc.undo());
    assert!(doc.entities.contains_key(&ref2));
    let _ = ref1;
}

#[test]
fn select_in_rect_window_vs_crossing_and_layer_filters() {
    use cad_core::LineTypeKind;

    let mut doc = CadDocument2D::new();
    let hidden_layer = doc
        .add_layer("HIDDEN_L".into(), 0xFFFF0000, 0.25, LineTypeKind::Continuous)
        .unwrap();
    let locked_layer = doc
        .add_layer("LOCKED_L".into(), 0xFF00FFFF, 0.25, LineTypeKind::Continuous)
        .unwrap();

    // 1. Fully inside [10..50, 10..50]
    let inside_line = doc
        .add_line(Point2D::new(20.0, 20.0), Point2D::new(40.0, 40.0))
        .unwrap();
    // 2. Partially crosses right border of [10..50, 10..50]
    let crossing_line = doc
        .add_line(Point2D::new(40.0, 30.0), Point2D::new(70.0, 30.0))
        .unwrap();
    // 3. Diagonal line (0,0)-(100,100) misses [60..80, 10..30], even though its AABB overlaps!
    let diag_miss = doc
        .add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 100.0))
        .unwrap();
    // 4. Infinite XLine passing through (30, 30)
    let xline_hit = doc
        .add_xline(Point2D::new(30.0, 0.0), Point2D::new(0.0, 1.0))
        .unwrap();
    // 5. Entity inside hidden layer (should never be selected)
    doc.set_active_layer(hidden_layer.id).unwrap();
    let _hidden_ent = doc
        .add_line(Point2D::new(25.0, 25.0), Point2D::new(35.0, 25.0))
        .unwrap();
    let mut hl = hidden_layer;
    hl.visible = false;
    doc.update_layer(hl).unwrap();
    // 6. Entity inside locked layer (should never be selected)
    doc.set_active_layer(locked_layer.id).unwrap();
    let _locked_ent = doc
        .add_line(Point2D::new(25.0, 35.0), Point2D::new(35.0, 35.0))
        .unwrap();
    let mut ll = locked_layer;
    ll.locked = true;
    doc.update_layer(ll).unwrap();

    // Blue Window [10..50, 10..50]: strictly contains ONLY inside_line (excludes crossing_line, XLine, hidden, locked).
    let win = doc.select_in_rect(Point2D::new(10.0, 10.0), Point2D::new(50.0, 50.0), false, false);
    assert_eq!(win, vec![inside_line]);

    // Green Crossing [10..50, 10..50]: hits inside_line, crossing_line, diag_miss, xline_hit.
    let cr1 = doc.select_in_rect(Point2D::new(10.0, 10.0), Point2D::new(50.0, 50.0), true, false);
    assert!(cr1.contains(&inside_line));
    assert!(cr1.contains(&crossing_line));
    assert!(cr1.contains(&xline_hit));
    assert!(cr1.contains(&diag_miss));
    assert_eq!(cr1.len(), 4);

    // Green Crossing [60..80, 10..30]: diag_miss AABB [0..100, 0..100] overlaps box,
    // but the line y=x NEVER touches [60..80, 10..30] — must NOT be selected!
    let cr2 = doc.select_in_rect(Point2D::new(60.0, 10.0), Point2D::new(80.0, 30.0), true, false);
    assert!(!cr2.contains(&diag_miss), "diagonal line falsely selected via AABB overlap");
    assert!(cr2.contains(&crossing_line));
    assert_eq!(cr2, vec![crossing_line]);
}

#[test]
fn angular_dimension_2ln_3pt_arc_explode_transforms_and_round_trip() {
    let mut doc = CadDocument2D::new();

    // 1. Two non-touching lines that intersect virtually at (0, 0).
    let l1 = doc
        .add_line(Point2D::new(10.0, 0.0), Point2D::new(30.0, 0.0))
        .unwrap();
    let l2 = doc
        .add_line(Point2D::new(0.0, 10.0), Point2D::new(0.0, 30.0))
        .unwrap();

    // Quadrant selection via arc_point (all 4 quadrants of perpendicular lines are 90°).
    let q1 = doc
        .resolve_angular_dim_from_entities(l1, l2, Point2D::new(15.0, 15.0))
        .expect("should resolve 2-line angular dim in Q1");
    assert!((q1.angle_deg - 90.0).abs() < 1e-3);
    assert_eq!(q1.label, "90°");
    assert!(q1.vertex.dist(Point2D::new(0.0, 0.0)) < 1e-6);

    // Non-orthogonal virtual lines: y=0 and y=x (45° in Q1/Q3, 135° in Q2/Q4).
    let l3 = doc
        .add_line(Point2D::new(10.0, 10.0), Point2D::new(25.0, 25.0))
        .unwrap();
    let acute = doc
        .resolve_angular_dim_from_entities(l1, l3, Point2D::new(20.0, 5.0))
        .unwrap();
    assert!((acute.angle_deg - 45.0).abs() < 1e-3);
    let obtuse = doc
        .resolve_angular_dim_from_entities(l1, l3, Point2D::new(-5.0, 15.0))
        .unwrap();
    assert!((obtuse.angle_deg - 135.0).abs() < 1e-3);

    let d_2ln = doc
        .add_angular_dimension(
            acute.vertex,
            acute.arm1,
            acute.arm2,
            acute.arc_point,
            true,
            "".into(),
            2.0,
        )
        .unwrap();
    let props_2ln = doc.entities.get(&d_2ln).unwrap().to_properties();
    assert_eq!(props_2ln.kind_name, "Angular Dimension");
    assert!((props_2ln.length_or_area - 45.0).abs() < 1e-2);
    assert_eq!(props_2ln.text_content.as_deref(), Some("45°"));

    // 2. 3-point angular dim: acute (90°) and reflex (270°).
    let d_acute = doc
        .add_angular_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(20.0, 0.0),
            Point2D::new(0.0, 20.0),
            Point2D::new(10.0, 10.0),
            false,
            "".into(),
            2.0,
        )
        .unwrap();
    let p_ac = doc.entities.get(&d_acute).unwrap().to_properties();
    assert!((p_ac.length_or_area - 90.0).abs() < 1e-2);

    let d_reflex = doc
        .add_angular_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(20.0, 0.0),
            Point2D::new(0.0, 20.0),
            Point2D::new(-10.0, -10.0),
            false,
            "".into(),
            2.0,
        )
        .unwrap();
    let p_rf = doc.entities.get(&d_reflex).unwrap().to_properties();
    assert!((p_rf.length_or_area - 270.0).abs() < 1e-2);
    assert_eq!(p_rf.text_content.as_deref(), Some("270°"));

    // 3. Single-Arc angular dim mode.
    let arc_id = doc
        .add_arc(Point2D::new(50.0, 50.0), 15.0, 0.0, std::f64::consts::FRAC_PI_3)
        .unwrap();
    let arc_dim_prev = doc
        .resolve_angular_dim_from_entities(arc_id, 0, Point2D::new(70.0, 55.0))
        .expect("should resolve single-arc angular dim");
    assert!((arc_dim_prev.angle_deg - 60.0).abs() < 1e-2);
    assert_eq!(arc_dim_prev.label, "60°");

    // 4. Render emits exactly ONE label per angular dim and hit-test hits the arc.
    let buf = doc.build_render_buffer(Bounds2D::new(-50.0, -50.0, 100.0, 100.0), 0.25);
    let reflex_labels: Vec<_> = buf.texts.iter().filter(|t| t.entity_id == d_reflex).collect();
    assert_eq!(reflex_labels.len(), 1);
    assert_eq!(reflex_labels[0].content, "270°");
    let r = (10.0f64).hypot(10.0);
    let hit = doc.hit_test(Point2D::new(-r, 0.0), 1.5);
    assert_eq!(hit, Some(d_reflex));

    // 5. DXF & DWG round-trip preserves angular dimensions.
    for (path, force_dxf) in [
        ("/tmp/s25cad_angdim_rt.dxf", true),
        ("/tmp/s25cad_angdim_rt.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        let ang_count = loaded
            .entities
            .values()
            .filter(|e| {
                matches!(
                    &e.geometry,
                    cad_core::EntityGeometry::Dimension {
                        angular: Some(_),
                        ..
                    }
                )
            })
            .count();
        assert_eq!(ang_count, 3, "expected 3 angular dims after round-trip in {path}");
        let _ = std::fs::remove_file(path);
    }

    // 6. Move, Rotate, Scale preserve angle measurement; Explode creates Arc + Lines + Text.
    doc.move_entities(&[d_acute], 10.0, 5.0).unwrap();
    doc.rotate_entities(&[d_acute], Point2D::new(10.0, 5.0), std::f64::consts::FRAC_PI_4)
        .unwrap();
    doc.scale_entities(&[d_acute], Point2D::new(10.0, 5.0), 2.0).unwrap();
    let p_after = doc.entities.get(&d_acute).unwrap().to_properties();
    assert!((p_after.length_or_area - 90.0).abs() < 1e-2);

    let exploded = doc.explode_entities(&[d_acute]).unwrap();
    assert!(exploded.len() >= 4);
    assert!(exploded
        .iter()
        .any(|id| matches!(doc.entities.get(id).unwrap().geometry, cad_core::EntityGeometry::Arc { .. })));
    assert!(exploded
        .iter()
        .any(|id| matches!(doc.entities.get(id).unwrap().geometry, cad_core::EntityGeometry::Text { .. })));
    assert!(doc.undo());
    assert!(doc.entities.contains_key(&d_acute));
}

#[test]
fn otrack_tangent_angles_line_and_arc_endpoint() {
    let mut doc = CadDocument2D::new();
    // Slanted line at ~33.9°
    let angle_deg = 33.9_f64;
    let rad = angle_deg.to_radians();
    let end = Point2D::new(50.0 * rad.cos(), 50.0 * rad.sin());
    doc.add_line(Point2D::new(0.0, 0.0), end).unwrap();

    let snap_line = doc
        .query_snap(Point2D::new(end.x + 0.5, end.y - 0.5), 5.0, None)
        .expect("should snap to slanted line endpoint");
    assert_eq!(snap_line.kind, SnapKind::Endpoint);
    assert!(!snap_line.tangent_angles_rad.is_empty());
    let got_deg = snap_line.tangent_angles_rad[0].to_degrees();
    assert!((got_deg - angle_deg).abs() < 0.01, "expected {angle_deg}°, got {got_deg}°");

    // Quarter arc centered at (100, 0), radius 20, start_angle = 0 -> tangent at (120, 0) is 90° (PI/2).
    doc.add_arc(Point2D::new(100.0, 0.0), 20.0, 0.0, std::f64::consts::FRAC_PI_2)
        .unwrap();
    let snap_arc = doc
        .query_snap(Point2D::new(120.2, 0.1), 5.0, None)
        .expect("should snap to arc start endpoint");
    assert_eq!(snap_arc.kind, SnapKind::Endpoint);
    assert!(!snap_arc.tangent_angles_rad.is_empty());
    assert!(
        (snap_arc.tangent_angles_rad[0] - std::f64::consts::FRAC_PI_2).abs() < 1e-3,
        "expected PI/2 tangent, got {}",
        snap_arc.tangent_angles_rad[0]
    );
}

#[test]
fn text_style_crud_propagation_and_round_trip() {
    use cad_core::CadTextStyle;

    let mut doc = CadDocument2D::new();
    // Standard is seeded with OSIFont and protected from deletion.
    assert!(doc.text_styles.contains_key("Standard"));
    assert_eq!(doc.text_styles["Standard"].font_name, "OSIFont");
    assert!(doc.delete_text_style("Standard".into()).is_err());

    let custom = CadTextStyle {
        name: "TITLE".into(),
        font_name: "Liberation Sans".into(),
        is_bold: true,
        is_italic: true,
        fixed_height: 0.0,
        width_factor: 1.25,
        oblique_angle_deg: 12.0,
    };
    doc.upsert_text_style(custom.clone()).unwrap();
    doc.set_active_text_style("TITLE".into()).unwrap();

    let tid = doc
        .add_text(Point2D::new(10.0, 10.0), "PLAN VIEW".into(), 5.0, 0.0)
        .unwrap();
    let props = doc.entities.get(&tid).unwrap().to_properties();
    assert_eq!(props.text_style_name.as_deref(), Some("TITLE"));

    let buf = doc.build_render_buffer(Bounds2D::new(0.0, 0.0, 100.0, 100.0), 0.25);
    assert_eq!(buf.texts.len(), 1);
    let tp = &buf.texts[0];
    assert_eq!(tp.font_name, "Liberation Sans");
    assert!(tp.is_bold);
    assert!(tp.is_italic);
    assert!((tp.width_factor - 1.25).abs() < 1e-3);
    assert!((tp.oblique_angle_deg - 12.0).abs() < 1e-3);

    // Editing style updates rendered text immediately.
    let mut updated = custom.clone();
    updated.font_name = "Roboto".into();
    updated.width_factor = 0.85;
    doc.upsert_text_style(updated).unwrap();
    let buf2 = doc.build_render_buffer(Bounds2D::new(0.0, 0.0, 100.0, 100.0), 0.25);
    assert_eq!(buf2.texts[0].font_name, "Roboto");
    assert!((buf2.texts[0].width_factor - 0.85).abs() < 1e-3);

    // DXF & DWG round-trip preserves text style definition and entity link.
    for (path, force_dxf) in [
        ("/tmp/s25cad_tstyle_rt.dxf", true),
        ("/tmp/s25cad_tstyle_rt.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        let ts = loaded.text_styles.get("TITLE").expect("missing TITLE style");
        assert_eq!(ts.font_name, "Roboto");
        assert!((ts.width_factor - 0.85).abs() < 1e-3);
        assert!((ts.oblique_angle_deg - 12.0).abs() < 1e-2);
        let _ = std::fs::remove_file(path);
    }

    // Deleting TITLE reassigns Text back to Standard.
    let reassigned = doc.delete_text_style("TITLE".into()).unwrap();
    assert_eq!(reassigned, 1);
    assert_eq!(
        doc.entities.get(&tid).unwrap().to_properties().text_style_name.as_deref(),
        Some("Standard")
    );
}

#[test]
fn dim_style_crud_scale_arrows_units_and_round_trip() {
    use cad_core::{CadDimStyle, CadTextStyle, DimArrowType, DimTextVertical};

    let mut doc = CadDocument2D::new();
    assert!(doc.dim_styles.contains_key("Standard"));
    assert!(doc.dim_styles.contains_key("ISO-25"));
    assert!(doc.delete_dim_style("Standard".into()).is_err());

    doc.upsert_text_style(CadTextStyle {
        name: "DIMFONT".into(),
        font_name: "Liberation Mono".into(),
        is_bold: false,
        is_italic: false,
        fixed_height: 0.0,
        width_factor: 1.0,
        oblique_angle_deg: 0.0,
    })
    .unwrap();

    let arch = CadDimStyle {
        name: "ARCH_MM".into(),
        dim_line_color: Some(0xFF00FF00),
        ext_line_color: Some(0xFFFF0000),
        ext_line_extend: 1.0,
        ext_line_offset: 0.5,
        suppress_ext_1: false,
        suppress_ext_2: false,
        arrow_type: DimArrowType::ClosedFilled,
        arrow_size: 1.5,
        text_style: "DIMFONT".into(),
        font_name: "Liberation Mono".into(),
        text_bold: false,
        text_italic: false,
        text_color: Some(0xFFFFFF00),
        text_height: 2.0,
        text_placement_v: DimTextVertical::Above,
        text_aligned: true,
        text_gap: 0.5,
        overall_scale: 2.0,
        precision: 2,
        prefix: "W=".into(),
        suffix: " mm".into(),
        scale_factor: 1.0,
        suppress_trailing_zeros: false,
        angular_precision: 1,
    };
    doc.upsert_dim_style(arch.clone()).unwrap();
    doc.set_active_dim_style("ARCH_MM".into()).unwrap();

    let did = doc
        .add_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(100.0, 0.0),
            Point2D::new(50.0, 20.0),
            false,
            0.0,
        )
        .unwrap();

    let buf = doc.build_render_buffer(Bounds2D::new(-50.0, -50.0, 150.0, 100.0), 0.25);
    assert_eq!(buf.texts.len(), 1);
    assert_eq!(buf.texts[0].content, "W=100.00 mm");
    assert_eq!(buf.texts[0].font_name, "Liberation Mono");
    assert!((buf.texts[0].height - 4.0).abs() < 1e-3, "overall_scale 2.0 * text_height 2.0 = 4.0");
    // ClosedFilled emits 2 filled triangle arrowheads!
    assert_eq!(buf.filled_polygons.len(), 2);

    // DXF & DWG round-trip preserves DimStyle settings.
    for (path, force_dxf) in [
        ("/tmp/s25cad_dstyle_rt.dxf", true),
        ("/tmp/s25cad_dstyle_rt.dwg", false),
    ] {
        doc.save_file(path, CadFileVersion::R2018, force_dxf).unwrap();
        let mut loaded = CadDocument2D::new();
        loaded.load_file(path).unwrap();
        let ds = loaded.dim_styles.get("ARCH_MM").expect("missing ARCH_MM dimstyle");
        assert!((ds.overall_scale - 2.0).abs() < 1e-3);
        assert_eq!(ds.prefix, "W=");
        assert_eq!(ds.suffix, " mm");
        assert_eq!(ds.precision, 2);
        assert_eq!(ds.text_style, "DIMFONT");
        let _ = std::fs::remove_file(path);
    }

    // Deleting ARCH_MM reassigns dimension back to Standard.
    let reassigned = doc.delete_dim_style("ARCH_MM".into()).unwrap();
    assert_eq!(reassigned, 1);
    assert_eq!(
        doc.entities.get(&did).unwrap().to_properties().dim_style_name.as_deref(),
        Some("Standard")
    );
}

#[test]
fn ten_dim_arrows_and_angular_text_non_clipping() {
    use cad_core::geometry::{compute_angular_dim_styled, oriented_box_intersects_segment, tessellate_arc};
    use cad_core::DimTextVertical;
    use cad_core::{CadDimStyle, DimArrowType};

    let all_arrows = [
        DimArrowType::ClosedFilled,
        DimArrowType::ClosedBlank,
        DimArrowType::Open30,
        DimArrowType::Open90,
        DimArrowType::ArchitecturalTick,
        DimArrowType::Oblique,
        DimArrowType::Dot,
        DimArrowType::DotBlank,
        DimArrowType::OriginIndicator,
        DimArrowType::None,
    ];

    for arrow in all_arrows {
        let mut doc = CadDocument2D::new();
        let mut ds = CadDimStyle::standard();
        ds.arrow_type = arrow;
        doc.upsert_dim_style(ds).unwrap();
        doc.add_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(100.0, 0.0),
            Point2D::new(50.0, 20.0),
            false,
            0.0,
        )
        .unwrap();
        doc.add_angular_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(40.0, 0.0),
            Point2D::new(28.0, 28.0),
            Point2D::new(30.0, 12.0),
            false,
            String::new(),
            0.0,
        )
        .unwrap();
        let buf = doc.build_render_buffer(Bounds2D::new(-100.0, -100.0, 150.0, 100.0), 0.25);
        assert_eq!(buf.texts.len(), 2, "arrow={arrow:?}");
        if matches!(arrow, DimArrowType::ClosedFilled | DimArrowType::Dot) {
            assert_eq!(buf.filled_polygons.len(), 4, "expected 4 filled arrow glyphs for {arrow:?}");
        } else {
            assert_eq!(buf.filled_polygons.len(), 0, "expected 0 filled polygons for {arrow:?}");
        }
    }

    // Helper: assert zero intersection between text box and emitted arc/arm segments.
    let assert_no_clip = |comp: &cad_core::geometry::AngularDimComputed, tag: &str| {
        let (tw, th) = comp.label_box_size;
        assert!(
            !oriented_box_intersects_segment(comp.label_pos, tw, th, comp.label_rot_rad, comp.ext1.0, comp.ext1.1),
            "{tag}: text box intersects ext1"
        );
        assert!(
            !oriented_box_intersects_segment(comp.label_pos, tw, th, comp.label_rot_rad, comp.ext2.0, comp.ext2.1),
            "{tag}: text box intersects ext2"
        );
        for &(sa, ea) in &comp.arc_spans {
            if ea <= sa + 1e-6 { continue; }
            let mut flat = Vec::new();
            tessellate_arc(comp.vertex, comp.radius, sa, ea, 48, &mut flat);
            for c in flat.chunks_exact(4) {
                let a = Point2D::new(c[0] as f64, c[1] as f64);
                let b = Point2D::new(c[2] as f64, c[3] as f64);
                assert!(
                    !oriented_box_intersects_segment(comp.label_pos, tw, th, comp.label_rot_rad, a, b),
                    "{tag}: text box intersects arc segment ({a:?} -> {b:?}), pos={:?}, box=({tw:.2},{th:.2})",
                    comp.label_pos
                );
            }
        }
    };

    // 45° downward-opening angle (centered around 270°) in both Above and Centered modes.
    let a1 = 247.5_f64.to_radians();
    let a2 = 292.5_f64.to_radians();
    let r = 30.0;
    let down_above = compute_angular_dim_styled(
        Point2D::ZERO,
        Point2D::new(r * a1.cos(), r * a1.sin()),
        Point2D::new(r * a2.cos(), r * a2.sin()),
        Point2D::new(0.0, -r),
        false,
        0.625,
        0.625,
        1.25,
        2.5,
        0.625,
        DimTextVertical::Above,
        true,
        Some("45.00°"),
    )
    .unwrap();
    assert!(!down_above.is_narrow);
    assert_no_clip(&down_above, "45° downward Above");

    let down_centered = compute_angular_dim_styled(
        Point2D::ZERO,
        Point2D::new(r * a1.cos(), r * a1.sin()),
        Point2D::new(r * a2.cos(), r * a2.sin()),
        Point2D::new(0.0, -r),
        false,
        0.625,
        0.625,
        1.25,
        2.5,
        0.625,
        DimTextVertical::Centered,
        true,
        Some("45.00°"),
    )
    .unwrap();
    assert_eq!(down_centered.arc_spans.len(), 2, "Centered mode must split arc into 2 sub-arcs");
    assert_no_clip(&down_centered, "45° downward Centered");

    // 12° acute narrow angle — flips arrows outside and places text cleanly without clipping.
    let n1 = 0.0_f64;
    let n2 = 12.0_f64.to_radians();
    let nr = 25.0;
    let acute = compute_angular_dim_styled(
        Point2D::ZERO,
        Point2D::new(nr * n1.cos(), nr * n1.sin()),
        Point2D::new(nr * n2.cos(), nr * n2.sin()),
        Point2D::new(nr * (0.5 * n2).cos(), nr * (0.5 * n2).sin()),
        false,
        0.625,
        0.625,
        1.25,
        2.5,
        0.625,
        DimTextVertical::Above,
        true,
        Some("12.00°"),
    )
    .unwrap();
    assert!(acute.is_narrow, "12° angle with r=25 and text_h=2.5 must trigger narrow layout");
    assert_eq!(acute.arc_spans.len(), 3, "narrow layout emits interior arc + 2 exterior tails");
    assert_no_clip(&acute, "12° acute");
}

#[test]
fn layer_text_style_propagation_and_entity_override() {
    use cad_core::LineTypeKind;

    let mut doc = CadDocument2D::new();
    let layer = doc
        .add_layer_with_text_style(
            "ANNOT".into(),
            0xFFFFFFFF,
            0.25,
            LineTypeKind::Continuous,
            "Liberation Serif".into(),
            true,
            false,
            3.5,
        )
        .unwrap();
    doc.set_active_layer(layer.id).unwrap();

    // ByLayer text inherits layer font, bold, and default height (height=0.0 -> 3.5).
    let t_bylayer = doc
        .add_text_styled(Point2D::new(0.0, 0.0), "ByLayer".into(), 0.0, 0.0, None, None, None, 1.0, 0.0)
        .unwrap();
    // Explicit override takes priority over layer default.
    let _t_override = doc
        .add_text_styled(
            Point2D::new(20.0, 0.0),
            "Override".into(),
            5.0,
            0.0,
            Some("Liberation Mono".into()),
            Some(false),
            Some(true),
            1.2,
            10.0,
        )
        .unwrap();

    let buf = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 50.0, 20.0), 0.1);
    let p_bl = buf.texts.iter().find(|t| t.content == "ByLayer").unwrap();
    assert_eq!(p_bl.font_name, "Liberation Serif");
    assert!(p_bl.is_bold);
    assert!(!p_bl.is_italic);
    assert!((p_bl.height - 3.5).abs() < 1e-3);

    let p_ov = buf.texts.iter().find(|t| t.content == "Override").unwrap();
    assert_eq!(p_ov.font_name, "Liberation Mono");
    assert!(!p_ov.is_bold);
    assert!(p_ov.is_italic);
    assert!((p_ov.width_factor - 1.2).abs() < 1e-3);
    assert!((p_ov.oblique_angle_deg - 10.0).abs() < 1e-3);

    // Editing the layer font propagates immediately to ByLayer text without touching Override text.
    doc.update_layer_by_name(
        "ANNOT".into(),
        "ANNOT".into(),
        0xFFFFFFFF,
        0.25,
        LineTypeKind::Continuous,
        true,
        false,
        "Roboto".into(),
        false,
        true,
        3.5,
    )
    .unwrap();
    let buf2 = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 50.0, 20.0), 0.1);
    let p_bl2 = buf2.texts.iter().find(|t| t.entity_id == t_bylayer).unwrap();
    assert_eq!(p_bl2.font_name, "Roboto");
    assert!(!p_bl2.is_bold);
    assert!(p_bl2.is_italic);
    let p_ov2 = buf2.texts.iter().find(|t| t.content == "Override").unwrap();
    assert_eq!(p_ov2.font_name, "Liberation Mono");
}

#[test]
fn match_properties_general_type_specific_locked_and_undo() {
    use cad_core::{CadDimStyle, HatchPattern, LineTypeKind, MatchPropFlags};

    let mut doc = CadDocument2D::new();
    let l_src = doc
        .add_layer_with_text_style("SRC".into(), 0xFFFF0000, 0.5, LineTypeKind::Dashed, "OSIFont".into(), false, false, 0.0)
        .unwrap();
    let l_lock = doc
        .add_layer_with_text_style("LOCKED".into(), 0xFF888888, 0.25, LineTypeKind::Continuous, "OSIFont".into(), false, false, 0.0)
        .unwrap();

    // Source Text & target Text + locked Line
    doc.set_active_layer(l_src.id).unwrap();
    let src_txt = doc
        .add_text_styled(
            Point2D::new(0.0, 0.0),
            "Src".into(),
            6.0,
            0.0,
            Some("Roboto".into()),
            Some(true),
            Some(false),
            1.3,
            8.0,
        )
        .unwrap();
    doc.update_entity_style(src_txt, l_src.id, Some(0xFF00FF00), Some(0.7), Some(LineTypeKind::Center))
        .unwrap();

    doc.set_active_layer(0).unwrap();
    let dst_txt = doc
        .add_text_styled(Point2D::new(10.0, 0.0), "Dst".into(), 2.5, 0.0, None, None, None, 1.0, 0.0)
        .unwrap();
    let dst_line = doc.add_line(Point2D::new(0.0, 5.0), Point2D::new(10.0, 5.0)).unwrap();

    doc.set_active_layer(l_lock.id).unwrap();
    let locked_line = doc.add_line(Point2D::new(0.0, 10.0), Point2D::new(10.0, 10.0)).unwrap();
    doc.update_layer_by_name(
        "LOCKED".into(),
        "LOCKED".into(),
        0xFF888888,
        0.25,
        LineTypeKind::Continuous,
        true,
        true,
        "OSIFont".into(),
        false,
        false,
        0.0,
    )
    .unwrap();

    let count = doc
        .match_properties(src_txt, &[dst_txt, dst_line, locked_line], MatchPropFlags::default())
        .unwrap();
    assert_eq!(count, 2, "locked_line must be skipped");
    assert_eq!(doc.entities.get(&locked_line).unwrap().layer_id, l_lock.id);

    let dt = doc.entities.get(&dst_txt).unwrap().to_properties();
    assert_eq!(dt.layer_id, l_src.id);
    assert_eq!(dt.color_override, Some(0xFF00FF00));
    assert_eq!(dt.linetype_override, Some(LineTypeKind::Center));
    assert_eq!(dt.text_font_name.as_deref(), Some("Roboto"));
    assert_eq!(dt.text_is_bold, Some(true));
    assert!((dt.text_height.unwrap() - 6.0).abs() < 1e-3);
    assert!((dt.text_width_factor.unwrap() - 1.3).abs() < 1e-3);
    assert!((dt.text_oblique_angle_deg.unwrap() - 8.0).abs() < 1e-3);

    let dl = doc.entities.get(&dst_line).unwrap();
    assert_eq!(dl.layer_id, l_src.id);
    assert_eq!(dl.color_override, Some(0xFF00FF00));

    // Undo restores both dst_txt and dst_line atomically.
    assert!(doc.undo());
    assert_eq!(doc.entities.get(&dst_txt).unwrap().layer_id, 0);
    assert_eq!(doc.entities.get(&dst_txt).unwrap().to_properties().text_font_name, None);
    assert_eq!(doc.entities.get(&dst_line).unwrap().layer_id, 0);

    // Filter flag test: layer-only copy must NOT copy color or text_style.
    let only_layer = MatchPropFlags {
        layer: true,
        color: false,
        linetype: false,
        lineweight: false,
        text_style: false,
        dim_style: false,
        hatch: false,
    };
    doc.match_properties(src_txt, &[dst_txt], only_layer).unwrap();
    let dt2 = doc.entities.get(&dst_txt).unwrap().to_properties();
    assert_eq!(dt2.layer_id, l_src.id);
    assert_eq!(dt2.color_override, None);
    assert_eq!(dt2.text_font_name, None);

    // Dimension -> Dimension and Hatch -> Hatch type-specific matching
    doc.set_active_layer(0).unwrap();
    let mut ds = CadDimStyle::standard();
    ds.name = "CUSTOM_DIM".into();
    ds.text_height = 4.0;
    doc.upsert_dim_style(ds).unwrap();
    let d1 = doc.add_dimension(Point2D::ZERO, Point2D::new(20.0, 0.0), Point2D::new(10.0, 5.0), false, 4.0).unwrap();
    doc.set_entity_dim_style(d1, "CUSTOM_DIM".into()).unwrap();
    let d2 = doc.add_dimension(Point2D::ZERO, Point2D::new(30.0, 0.0), Point2D::new(15.0, 10.0), false, 2.5).unwrap();
    doc.match_properties(d1, &[d2], MatchPropFlags::default()).unwrap();
    assert_eq!(doc.entities.get(&d2).unwrap().to_properties().dim_style_name.as_deref(), Some("CUSTOM_DIM"));

    let sq = vec![Point2D::new(0.0, 0.0), Point2D::new(10.0, 0.0), Point2D::new(10.0, 10.0), Point2D::new(0.0, 10.0)];
    let h1 = doc.add_hatch(sq.clone(), vec![], HatchPattern::Brick, 2.0, 30.0).unwrap();
    let h2 = doc.add_hatch(sq, vec![], HatchPattern::Solid, 1.0, 0.0).unwrap();
    doc.match_properties(h1, &[h2], MatchPropFlags::default()).unwrap();
    let hp = doc.entities.get(&h2).unwrap().to_properties();
    assert_eq!(hp.hatch_pattern, Some(HatchPattern::Brick));
    assert!((hp.hatch_scale.unwrap() - 2.0).abs() < 1e-3);
    assert!((hp.hatch_angle_deg.unwrap() - 30.0).abs() < 1e-3);
}

#[test]
fn page_setup_get_and_set_round_trip() {
    use cad_core::{DrawingUnit, PageSetup, PaperSize, PlotArea, PlotOrientation, PlotStyle};

    let mut doc = CadDocument2D::new();
    let initial = doc.get_page_setup();
    assert_eq!(initial.paper_size, PaperSize::A4);
    assert_eq!(initial.orientation, PlotOrientation::Landscape);
    assert_eq!(initial.plot_area, PlotArea::Extents);
    assert_eq!(initial.plot_style, PlotStyle::Monochrome);
    assert!(initial.fit_to_paper);

    let custom = PageSetup {
        paper_size: PaperSize::A3,
        orientation: PlotOrientation::Portrait,
        plot_area: PlotArea::Window,
        window_min: Point2D::new(-10.0, -5.0),
        window_max: Point2D::new(40.0, 25.0),
        fit_to_paper: false,
        drawing_unit: DrawingUnit::Meters,
        scale_numerator_mm: 1.0,
        scale_denominator_units: 50.0,
        center_plot: false,
        margin_mm: 15.0,
        plot_style: PlotStyle::Color,
        plot_lineweights: false,
        plot_sheet_border: true,
    };
    doc.set_page_setup(custom.clone());
    let round_trip = doc.get_page_setup();
    assert_eq!(round_trip, custom);
}

#[test]
fn plot_buffer_excludes_xlines_hidden_selection_and_tessellates_smoothly() {
    use cad_core::{Bounds2D, HatchPattern, LineTypeKind};

    let mut doc = CadDocument2D::new();

    // Hidden layer line must be skipped in plot buffer.
    let mut hidden_layer = doc
        .add_layer("HIDDEN_NOTES".into(), 0xFFFF0000, 0.25, LineTypeKind::Continuous)
        .unwrap();
    doc.set_active_layer(hidden_layer.id).unwrap();
    let hidden_line = doc.add_line(Point2D::new(0.0, 0.0), Point2D::new(100.0, 100.0)).unwrap();
    hidden_layer.visible = false;
    doc.update_layer(hidden_layer).unwrap();

    // Back to layer "0": add visible line (selected!), circle, XLine, Solid hatch, dimension, text.
    doc.set_active_layer(0).unwrap();
    let vis_line = doc.add_line(Point2D::new(0.0, 0.0), Point2D::new(10.0, 0.0)).unwrap();
    let xline_id = doc.add_xline(Point2D::new(5.0, 5.0), Point2D::new(1.0, 0.0)).unwrap();
    let circle_id = doc.add_circle(Point2D::new(5.0, 5.0), 3.0).unwrap();
    let sq = vec![
        Point2D::new(12.0, 0.0),
        Point2D::new(18.0, 0.0),
        Point2D::new(18.0, 6.0),
        Point2D::new(12.0, 6.0),
    ];
    let hatch_id = doc.add_hatch(sq, vec![], HatchPattern::Solid, 1.0, 0.0).unwrap();
    let dim_id = doc
        .add_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(10.0, 0.0),
            Point2D::new(5.0, -3.0),
            false,
            1.2,
        )
        .unwrap();
    let text_id = doc
        .add_text(Point2D::new(2.0, 8.0), "PLAN A".into(), 1.0, 0.0)
        .unwrap();

    // Select visible line — plot buffer MUST NOT mark it selected or emit grips.
    doc.selected_ids.insert(vis_line);

    // 1:10 mm/unit => 0.1 world units per mm, circle radius 3 => 30 mm on paper.
    let buf = doc.build_plot_buffer(Bounds2D::new(-10.0, -10.0, 30.0, 20.0), 0.1);

    assert!(buf.selected_grips.is_empty(), "plot buffer must have no selection grips");
    assert!(
        buf.segment_selected.iter().all(|&f| f == 0),
        "plot buffer must ignore selected_ids"
    );
    assert!(
        !buf.segment_entity_ids.contains(&hidden_line),
        "hidden layer entity must not appear in plot buffer"
    );
    assert!(
        !buf.segment_entity_ids.contains(&xline_id),
        "XLine construction line must not appear in plot buffer"
    );
    assert!(buf.segment_entity_ids.contains(&vis_line));
    let circle_segs = buf
        .segment_entity_ids
        .iter()
        .filter(|&&id| id == circle_id)
        .count();
    let paper_r_mm = 3.0 / 0.1; // 30.0 mm
    let chord_err_mm = paper_r_mm * (1.0 - (std::f64::consts::PI / circle_segs as f64).cos());
    assert!(
        circle_segs >= 40 && chord_err_mm <= 0.08,
        "expected smooth print-grade circle tessellation (chord_err <= 0.08mm), got {circle_segs} segments ({chord_err_mm:.4}mm)"
    );
    assert!(
        buf.filled_polygons.iter().any(|p| p.entity_id == hatch_id),
        "solid hatch should emit filled polygon"
    );
    assert!(
        buf.segment_entity_ids.contains(&dim_id),
        "dimension segments should be emitted in plot buffer"
    );
    assert!(
        buf.texts.iter().any(|t| t.entity_id == text_id && t.content == "PLAN A"),
        "text entity should be emitted in plot buffer"
    );
    assert!(
        buf.texts.iter().any(|t| t.entity_id == dim_id),
        "dimension label should be emitted in plot buffer"
    );
}

#[test]
fn leader_crud_render_transform_explode_match_and_round_trip() {
    use cad_core::{Bounds2D, CadFileVersion, DimArrowType, EntityGeometry, MatchPropFlags};

    use cad_core::LeaderTextPlacement;
    let mut doc = CadDocument2D::new();
    let pts = vec![Point2D::new(0.0, 0.0), Point2D::new(10.0, 10.0)];
    let lid = doc
        .add_leader(
            pts,
            5.0,
            "BOLT M12\nTYP. 4X".into(),
            2.5,
            Some(DimArrowType::ClosedFilled),
            1.5,
            Some("Carlito".into()),
            Some(true),
            Some(false),
            LeaderTextPlacement::AtEnd,
        )
        .unwrap();

    // Rendering emits shaft + horizontal dogleg + filled arrowhead polygon + multi-line text.
    let buf = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 40.0, 30.0), 0.1);
    let segs = buf.segment_entity_ids.iter().filter(|&&id| id == lid).count();
    assert!(segs >= 2, "expected shaft + dogleg segments, got {segs}");
    assert!(
        buf.filled_polygons.iter().any(|p| p.entity_id == lid),
        "ClosedFilled leader arrowhead should emit filled polygon"
    );
    let txt = buf.texts.iter().find(|t| t.entity_id == lid).expect("leader text missing");
    assert_eq!(txt.content, "BOLT M12\nTYP. 4X");
    assert_eq!(txt.h_align, 0, "right-extending dogleg should left-align text");
    assert_eq!(txt.font_name, "Carlito");
    assert!(txt.is_bold);

    // Move transform shifts tip and elbow cleanly.
    doc.move_entities(&[lid], 5.0, 2.0).unwrap();
    let moved_props = doc.entities.get(&lid).unwrap().to_properties();
    assert!((moved_props.p1.x - 5.0).abs() < 1e-6);
    assert!((moved_props.p1.y - 2.0).abs() < 1e-6);

    // Match Properties (Leader -> Leader).
    let l2 = doc
        .add_leader(
            vec![Point2D::new(20.0, 0.0), Point2D::new(10.0, 10.0)],
            1.0,
            "SECOND".into(),
            1.0,
            Some(DimArrowType::Dot),
            0.8,
            None,
            None,
            None,
            LeaderTextPlacement::Below,
        )
        .unwrap();
    doc.match_properties(lid, &[l2], MatchPropFlags::default()).unwrap();
    let l2p = doc.entities.get(&l2).unwrap().to_properties();
    assert_eq!(l2p.leader_arrow_type, Some(DimArrowType::ClosedFilled));
    assert_eq!(l2p.text_font_name.as_deref(), Some("Carlito"));
    assert!((l2p.leader_landing_length.unwrap() - 5.0).abs() < 1e-6);
    assert_eq!(l2p.leader_text_placement, Some(LeaderTextPlacement::AtEnd));

    // Explode emits Polyline shaft + landing Line + arrowhead lines + Text.
    let exploded = doc.explode_entities(&[l2]).unwrap();
    assert!(exploded.len() >= 3);
    assert!(exploded.iter().any(|id| matches!(doc.entities.get(id).unwrap().geometry, EntityGeometry::Polyline { .. })));
    assert!(exploded.iter().any(|id| matches!(doc.entities.get(id).unwrap().geometry, EntityGeometry::Text { .. })));

    // DXF round-trip preserves Leader + single folded annotation text (no duplicate MText!).
    let dxf_path = std::env::temp_dir().join("slatecad_leader_test.dxf");
    doc.save_file(dxf_path.to_str().unwrap(), CadFileVersion::R2018, true).unwrap();
    let mut loaded = CadDocument2D::new();
    loaded.load_file(dxf_path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&dxf_path);
    let leaders: Vec<_> = loaded
        .entities
        .values()
        .filter(|e| matches!(e.geometry, EntityGeometry::Leader { .. }))
        .collect();
    assert_eq!(leaders.len(), 1, "expected exactly 1 imported Leader");
    let dup_texts: Vec<_> = loaded
        .entities
        .values()
        .filter(|e| matches!(&e.geometry, EntityGeometry::Text { content, .. } if content.contains("BOLT M12")))
        .collect();
    assert_eq!(dup_texts.len(), 0, "companion MText must fold into Leader without duplicating");
    if let EntityGeometry::Leader { text, .. } = &leaders[0].geometry {
        assert!(text.contains("BOLT M12"), "leader text lost on DXF round-trip: {text}");
    }
}

#[test]
fn test_imported_dxf_horizontal_leader_and_bottom_mtext() {
    use cad_core::{Bounds2D, DimArrowType, EntityGeometry, LeaderTextPlacement};
    use acadrust::entities::{
        AttachmentPoint, EntityType, Leader as AcadLeader, LeaderCreationType, LeaderPathType,
        MText as AcadMText,
    };
    use acadrust::types::Vector3;
    use acadrust::{CadDocument, DxfVersion, DxfWriter};

    let mut acad_doc = CadDocument::new();

    // Companion MText anchored BottomLeft slightly above a horizontal bar at y=20.
    let mut mt = AcadMText::new();
    mt.value = "4-16Ø\\PTOP BARS".to_string();
    mt.insertion_point = Vector3::new(11.0, 20.6, 0.0);
    mt.height = 2.0;
    mt.attachment_point = AttachmentPoint::BottomLeft;
    let ann_h = acad_doc.add_entity(EntityType::MText(Box::new(mt))).unwrap();

    // Primary leader whose final segment is ALREADY horizontal (10,20)->(30,20).
    let mut ld1 = AcadLeader::new();
    ld1.path_type = LeaderPathType::StraightLine;
    ld1.creation_type = LeaderCreationType::WithText;
    ld1.vertices = vec![
        Vector3::new(0.0, 0.0, 0.0),
        Vector3::new(10.0, 20.0, 0.0),
        Vector3::new(30.0, 20.0, 0.0),
    ];
    ld1.annotation_handle = ann_h;
    ld1.text_height = 2.0;
    acad_doc.add_entity(EntityType::Leader(ld1)).unwrap();

    // Secondary rebar shaft sharing the SAME annotation_handle.
    let mut ld2 = AcadLeader::new();
    ld2.path_type = LeaderPathType::StraightLine;
    ld2.creation_type = LeaderCreationType::WithText;
    ld2.vertices = vec![
        Vector3::new(5.0, 0.0, 0.0),
        Vector3::new(10.0, 20.0, 0.0),
    ];
    ld2.annotation_handle = ann_h;
    ld2.text_height = 2.0;
    acad_doc.add_entity(EntityType::Leader(ld2)).unwrap();

    // Standalone BottomLeft MText above a line (must import with v_align = 3, NOT Baseline 0).
    let mut standalone = AcadMText::new();
    standalone.value = "STANDALONE\\PNOTE".to_string();
    standalone.insertion_point = Vector3::new(50.0, 20.5, 0.0);
    standalone.height = 2.0;
    standalone.attachment_point = AttachmentPoint::BottomLeft;
    acad_doc.add_entity(EntityType::MText(Box::new(standalone))).unwrap();

    let path = std::env::temp_dir().join("slatecad_horiz_leader_test.dxf");
    DxfWriter::new(&acad_doc)
        .with_version(DxfVersion::AC1032)
        .write_to_file(path.to_str().unwrap())
        .unwrap();

    let mut doc = CadDocument2D::new();
    doc.load_file(path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&path);

    let leaders: Vec<_> = doc
        .entities
        .values()
        .filter(|e| matches!(e.geometry, EntityGeometry::Leader { .. }))
        .collect();
    assert_eq!(leaders.len(), 2, "both shafts should be imported");

    let mut text_owners = 0;
    for l in &leaders {
        if let EntityGeometry::Leader {
            landing_length,
            text,
            text_placement,
            text_anchor_override,
            text_v_align_override,
            points,
            ..
        } = &l.geometry
        {
            if points.len() == 3 {
                assert!(
                    (*landing_length).abs() < 1e-6,
                    "horizontal imported leader must NOT add a second synthetic dogleg, got {landing_length}"
                );
            }
            if !text.is_empty() {
                text_owners += 1;
                assert_eq!(*text_placement, LeaderTextPlacement::Above);
                assert_eq!(*text_v_align_override, Some(3));
                let anc = text_anchor_override.expect("anchor override must be preserved");
                assert!((anc.x - 11.0).abs() < 1e-4 && (anc.y - 20.6).abs() < 1e-4);
            }
        }
    }
    assert_eq!(text_owners, 1, "shared annotation handle must attach text to exactly one leader");

    // Standalone MText must preserve v_align = 3 (Bottom).
    let buf = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 100.0, 50.0), 0.1);
    let st_txt = buf
        .texts
        .iter()
        .find(|t| t.content.contains("STANDALONE"))
        .expect("standalone MText missing");
    assert_eq!(st_txt.v_align, 3, "BottomLeft MText must map to v_align = 3 (Bottom)");

    // Explicitly changing placement via update_leader_properties clears text_anchor_override.
    let owner_id = leaders
        .iter()
        .find(|l| matches!(&l.geometry, EntityGeometry::Leader { text, .. } if !text.is_empty()))
        .unwrap()
        .id;
    doc.update_leader_properties(
        owner_id,
        "4-16Ø\nTOP BARS".into(),
        2.0,
        DimArrowType::ClosedFilled,
        1.0,
        8.0,
        None,
        None,
        None,
        LeaderTextPlacement::Below,
    )
    .unwrap();
    if let EntityGeometry::Leader {
        text_placement,
        text_anchor_override,
        ..
    } = &doc.entities.get(&owner_id).unwrap().geometry
    {
        assert_eq!(*text_placement, LeaderTextPlacement::Below);
        assert!(text_anchor_override.is_none(), "changing placement must clear anchor override");
    }
}

#[test]
fn test_leader_text_placement_modes_and_roundtrip() {
    use cad_core::{Bounds2D, CadFileVersion, DimArrowType, EntityGeometry, LeaderTextPlacement};
    let mut doc = CadDocument2D::new();
    let l_above = doc
        .add_leader(
            vec![Point2D::new(0.0, 0.0), Point2D::new(10.0, 10.0)],
            4.0,
            "LONG CALLOUT NOTE".into(),
            2.0,
            Some(DimArrowType::ClosedFilled),
            1.2,
            None,
            None,
            None,
            LeaderTextPlacement::Above,
        )
        .unwrap();
    let l_below = doc
        .add_leader(
            vec![Point2D::new(50.0, 0.0), Point2D::new(40.0, 10.0)],
            4.0,
            "LEFT NOTE".into(),
            2.0,
            Some(DimArrowType::Open30),
            1.2,
            None,
            None,
            None,
            LeaderTextPlacement::Below,
        )
        .unwrap();
    let l_end = doc
        .add_leader(
            vec![Point2D::new(0.0, 30.0), Point2D::new(10.0, 40.0)],
            5.0,
            "END NOTE".into(),
            2.0,
            Some(DimArrowType::Dot),
            1.2,
            None,
            None,
            None,
            LeaderTextPlacement::AtEnd,
        )
        .unwrap();

    let buf = doc.build_render_buffer(Bounds2D::new(-20.0, -20.0, 100.0, 60.0), 0.1);
    let t_above = buf.texts.iter().find(|t| t.entity_id == l_above).unwrap();
    assert!(t_above.y > 10.0 + 0.4, "Above text must sit above landing bar y=10, got {}", t_above.y);
    assert_eq!(t_above.v_align, 3, "Above uses Bottom v_align=3");
    assert_eq!(t_above.h_align, 0, "right-extending leader uses Left h_align=0");

    let t_below = buf.texts.iter().find(|t| t.entity_id == l_below).unwrap();
    assert!(t_below.y < 10.0 - 0.4, "Below text must sit below landing bar y=10, got {}", t_below.y);
    assert_eq!(t_below.v_align, 2, "Below uses Top v_align=2");
    assert_eq!(t_below.h_align, 2, "left-extending leader uses Right h_align=2");

    let t_end = buf.texts.iter().find(|t| t.entity_id == l_end).unwrap();
    assert!((t_end.y - 40.0).abs() < 1e-3, "AtEnd text centers on landing y=40");
    assert_eq!(t_end.v_align, 1, "AtEnd uses Middle v_align=1");

    // Explode Above leader preserves v_align = 3 on emitted Text entity.
    let exploded = doc.explode_entities(&[l_above]).unwrap();
    let ex_txt = exploded
        .iter()
        .find_map(|id| match &doc.entities.get(id).unwrap().geometry {
            EntityGeometry::Text { v_align, position, .. } => Some((*v_align, *position)),
            _ => None,
        })
        .expect("exploded leader missing Text");
    assert_eq!(ex_txt.0, 3);
    assert!(ex_txt.1.y > 10.4);

    // DXF round-trip preserves Below placement.
    let path = std::env::temp_dir().join("slatecad_leader_placements_test.dxf");
    doc.save_file(path.to_str().unwrap(), CadFileVersion::R2018, true).unwrap();
    let mut loaded = CadDocument2D::new();
    loaded.load_file(path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&path);
    let below_loaded = loaded
        .entities
        .values()
        .find(|e| matches!(&e.geometry, EntityGeometry::Leader { text, .. } if text == "LEFT NOTE"))
        .expect("LEFT NOTE leader missing after DXF round-trip");
    if let EntityGeometry::Leader { text_placement, .. } = &below_loaded.geometry {
        assert_eq!(*text_placement, LeaderTextPlacement::Below);
    }
}

#[test]
fn test_dim_text_vertical_all_four_modes_and_override() {
    use cad_core::entity::{CachedDimSegment, CachedDimText, DimensionBlockCache};
    use cad_core::geometry::{compute_angular_dim_styled, oriented_box_intersects_segment};
    use cad_core::{Bounds2D, DimTextVertical, EntityGeometry};

    let mut doc = CadDocument2D::new();
    let dim_id = doc
        .add_dimension(
            Point2D::new(0.0, 0.0),
            Point2D::new(50.0, 0.0),
            Point2D::new(25.0, 15.0),
            false,
            2.5,
        )
        .unwrap();

    // Inject a dummy block_cache to verify update_dimension_text_layout clears it.
    if let Some(ent) = doc.entities.get_mut(&dim_id) {
        if let EntityGeometry::Dimension { block_cache, .. } = &mut ent.geometry {
            *block_cache = Some(DimensionBlockCache {
                segments: vec![CachedDimSegment {
                    start: Point2D::new(0.0, 15.0),
                    end: Point2D::new(50.0, 15.0),
                    color_override: None,
                    lineweight_override: None,
                    linetype_override: None,
                }],
                label: Some(CachedDimText {
                    content: "CACHED".into(),
                    position: Point2D::new(25.0, 15.0),
                    height: 2.5,
                    rotation_rad: 0.0,
                    h_align: 1,
                    v_align: 1,
                    wrap_width: 0.0,
                    color_override: None,
                }),
            });
        }
    }

    // Centered override clears cache and splits the dimension line cleanly around text.
    doc.update_dimension_text_layout(dim_id, Some(DimTextVertical::Centered), Some(false))
        .unwrap();
    if let EntityGeometry::Dimension { block_cache, .. } = &doc.entities.get(&dim_id).unwrap().geometry {
        assert!(block_cache.is_none(), "update_dimension_text_layout must clear block_cache");
    }
    let buf_c = doc.build_render_buffer(Bounds2D::new(-20.0, -20.0, 100.0, 50.0), 0.1);
    let txt_c = buf_c.texts.iter().find(|t| t.entity_id == dim_id).unwrap();
    assert!((txt_c.y - 15.0).abs() < 1e-3);
    assert_eq!(txt_c.rotation_rad, 0.0);
    // No rendered segment of this dimension should cross through the centered text box.
    let tw = txt_c.content.chars().count() as f64 * 2.5 * 0.65;
    for (idx, eid) in buf_c.segment_entity_ids.iter().enumerate() {
        if *eid != dim_id {
            continue;
        }
        let a = Point2D::new(buf_c.segments[idx * 4] as f64, buf_c.segments[idx * 4 + 1] as f64);
        let b = Point2D::new(buf_c.segments[idx * 4 + 2] as f64, buf_c.segments[idx * 4 + 3] as f64);
        assert!(
            !oriented_box_intersects_segment(
                Point2D::new(txt_c.x as f64, txt_c.y as f64),
                tw * 0.9,
                2.5 * 0.9,
                0.0,
                a,
                b,
            ),
            "centered dim segment {a:?}->{b:?} clipped through text box"
        );
    }

    // Above / Below / Outside positions.
    doc.update_dimension_text_layout(dim_id, Some(DimTextVertical::Above), None).unwrap();
    let buf_a = doc.build_render_buffer(Bounds2D::new(-20.0, -20.0, 100.0, 50.0), 0.1);
    let txt_a = buf_a.texts.iter().find(|t| t.entity_id == dim_id).unwrap();
    assert!(txt_a.y > 15.0 + 1.0, "Above text must sit above y=15, got {}", txt_a.y);

    doc.update_dimension_text_layout(dim_id, Some(DimTextVertical::Below), None).unwrap();
    let buf_b = doc.build_render_buffer(Bounds2D::new(-20.0, -20.0, 100.0, 50.0), 0.1);
    let txt_b = buf_b.texts.iter().find(|t| t.entity_id == dim_id).unwrap();
    assert!(txt_b.y < 15.0 - 1.0, "Below text must sit below y=15, got {}", txt_b.y);

    doc.update_dimension_text_layout(dim_id, Some(DimTextVertical::Outside), None).unwrap();
    let buf_o = doc.build_render_buffer(Bounds2D::new(-20.0, -20.0, 100.0, 50.0), 0.1);
    let txt_o = buf_o.texts.iter().find(|t| t.entity_id == dim_id).unwrap();
    assert!(txt_o.x > 50.0, "Outside text must sit beyond d2.x=50, got {}", txt_o.x);

    // Verify angular dimension supports Above, Centered, Below, Outside cleanly.
    let r = 35.0;
    for mode in [
        DimTextVertical::Above,
        DimTextVertical::Centered,
        DimTextVertical::Below,
        DimTextVertical::Outside,
    ] {
        let comp = compute_angular_dim_styled(
            Point2D::ZERO,
            Point2D::new(r, 0.0),
            Point2D::new(0.0, r),
            Point2D::new(
                r * std::f64::consts::FRAC_1_SQRT_2,
                r * std::f64::consts::FRAC_1_SQRT_2,
            ),
            false,
            0.625,
            0.625,
            1.25,
            2.5,
            0.625,
            mode,
            true,
            Some("90.0°"),
        )
        .unwrap();
        let dist_r = comp.label_pos.len();
        match mode {
            DimTextVertical::Above => assert!(dist_r > r + 1.0, "Above angular must be outside r"),
            DimTextVertical::Outside => assert!(dist_r > r + 2.0, "Outside angular must be further outside r"),
            DimTextVertical::Below => assert!(dist_r < r - 1.0, "Below angular must be inside r"),
            DimTextVertical::Centered => {
                assert!((dist_r - r).abs() < 1e-6);
                assert_eq!(comp.arc_spans.len(), 2, "Centered angular must split arc");
            }
        }
    }
}

#[test]
fn test_meter_scale_leader_bar_length_and_imported_roundtrip() {
    use acadrust::entities::{
        AttachmentPoint, EntityType, Leader as AcadLeader, LeaderCreationType, LeaderPathType,
        MText as AcadMText,
    };
    use acadrust::types::Vector3;
    use acadrust::{CadDocument, DxfVersion, DxfWriter};
    use cad_core::{Bounds2D, CadFileVersion, DimArrowType, EntityGeometry, LeaderTextPlacement};

    let mut doc = CadDocument2D::new();
    let elbow = Point2D::new(2.0, 3.0);
    let lid = doc
        .add_leader(
            vec![Point2D::new(1.0, 2.0), elbow],
            0.15,
            "Ron".into(),
            0.1,
            Some(DimArrowType::ClosedFilled),
            0.05,
            None,
            None,
            None,
            LeaderTextPlacement::Above,
        )
        .unwrap();

    let buf = doc.build_render_buffer(Bounds2D::new(-10.0, -10.0, 10.0, 10.0), 0.01);
    let mut horiz_len = 0.0f64;
    for (idx, eid) in buf.segment_entity_ids.iter().enumerate() {
        if *eid != lid {
            continue;
        }
        let x0 = buf.segments[idx * 4] as f64;
        let y0 = buf.segments[idx * 4 + 1] as f64;
        let x1 = buf.segments[idx * 4 + 2] as f64;
        let y1 = buf.segments[idx * 4 + 3] as f64;
        if (y1 - y0).abs() < 1e-4 && (x1 - x0).abs() > 1e-4 {
            horiz_len += (x1 - x0).abs();
        }
    }
    assert!(
        horiz_len > 0.15 && horiz_len < 0.35,
        "Expected tight meter-scale landing bar ~0.226 for \"Ron\", got {horiz_len}"
    );
    assert!(
        (horiz_len - 0.226).abs() < 0.01,
        "Expected exact span 0.186 + 0.04 = 0.226, got {horiz_len}"
    );

    let txt = buf.texts.iter().find(|t| t.entity_id == lid).expect("Ron text missing");
    assert_eq!(txt.h_align, 0, "Right-extending Above leader must left-align text");
    assert_eq!(txt.v_align, 3, "Above leader must bottom-align text");
    let expected_x = elbow.x + 0.2 * 0.1;
    assert!(
        (txt.x as f64 - expected_x).abs() < 0.05,
        "Expected text_x near {expected_x}, got {}",
        txt.x
    );

    // Imported horizontal leader on meter drawing with oversized Standard dimstyle (dimasz=2.5, text_h=0.1).
    let mut acad_doc = CadDocument::new();
    if let Some(std_ds) = acad_doc.dim_styles.get_mut("Standard") {
        std_ds.dimasz = 2.5;
        std_ds.dimscale = 1.0;
        std_ds.dimtxt = 2.5;
    }

    let mut mt1 = AcadMText::new();
    mt1.value = "RCC 1:1.5:3".into();
    mt1.insertion_point = Vector3::new(1.05, 2.02, 0.0);
    mt1.height = 0.1;
    mt1.attachment_point = AttachmentPoint::BottomLeft;
    let h1 = acad_doc.add_entity(EntityType::MText(Box::new(mt1))).unwrap();

    let mut ld1 = AcadLeader::new();
    ld1.path_type = LeaderPathType::StraightLine;
    ld1.creation_type = LeaderCreationType::WithText;
    ld1.hookline_enabled = true;
    ld1.vertices = vec![
        Vector3::new(0.0, 1.0, 0.0),
        Vector3::new(1.0, 2.0, 0.0),
        Vector3::new(1.9, 2.0, 0.0), // exact 0.9m imported bar
    ];
    ld1.annotation_handle = h1;
    ld1.text_height = 0.1;
    acad_doc.add_entity(EntityType::Leader(ld1)).unwrap();

    // 2-point imported leader with companion MText (acadrust 0.7 strips hookline elbow).
    let mut mt2 = AcadMText::new();
    mt2.value = "12mm Ø at 150mm c/c".into();
    mt2.insertion_point = Vector3::new(3.05, 2.02, 0.0);
    mt2.height = 0.1;
    mt2.attachment_point = AttachmentPoint::BottomLeft;
    let h2 = acad_doc.add_entity(EntityType::MText(Box::new(mt2))).unwrap();

    let mut ld2 = AcadLeader::new();
    ld2.path_type = LeaderPathType::StraightLine;
    ld2.creation_type = LeaderCreationType::WithText;
    ld2.hookline_enabled = true;
    ld2.vertices = vec![
        Vector3::new(2.5, 1.0, 0.0),
        Vector3::new(3.0, 2.0, 0.0),
    ];
    ld2.annotation_handle = h2;
    ld2.text_height = 0.1;
    acad_doc.add_entity(EntityType::Leader(ld2)).unwrap();

    let path = std::env::temp_dir().join("slatecad_meter_leader_test.dxf");
    DxfWriter::new(&acad_doc)
        .with_version(DxfVersion::AC1032)
        .write_to_file(path.to_str().unwrap())
        .unwrap();

    let mut imported = CadDocument2D::new();
    imported.load_file(path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&path);

    let rcc = imported
        .entities
        .values()
        .find(|e| matches!(&e.geometry, EntityGeometry::Leader { text, .. } if text == "RCC 1:1.5:3"))
        .expect("RCC leader missing");
    let rcc_buf = imported.build_render_buffer(Bounds2D::new(-10.0, -10.0, 10.0, 10.0), 0.01);
    let mut rcc_horiz = 0.0f64;
    for (idx, eid) in rcc_buf.segment_entity_ids.iter().enumerate() {
        if *eid != rcc.id {
            continue;
        }
        let x0 = rcc_buf.segments[idx * 4] as f64;
        let y0 = rcc_buf.segments[idx * 4 + 1] as f64;
        let x1 = rcc_buf.segments[idx * 4 + 2] as f64;
        let y1 = rcc_buf.segments[idx * 4 + 3] as f64;
        if (y1 - y0).abs() < 1e-4 && (x1 - x0).abs() > 1e-4 {
            rcc_horiz += (x1 - x0).abs();
        }
    }
    assert!(
        (rcc_horiz - 0.9).abs() < 1e-3,
        "Imported horizontal leader must emit zero extra landing bar beyond 0.9m, got {rcc_horiz}"
    );

    // 2-point imported leader with companion MText above restores a proportional underline bar
    // covering "12mm Ø at 150mm c/c" (NOT 0.0 and NOT a giant 3.75m bar from Standard dimasz=2.5).
    let rebar = imported
        .entities
        .values()
        .find(|e| matches!(&e.geometry, EntityGeometry::Leader { text, .. } if text.contains("12mm")))
        .expect("rebar leader missing");
    if let EntityGeometry::Leader {
        landing_length,
        arrow_size,
        ..
    } = &rebar.geometry
    {
        assert!(
            *landing_length > 1.1 && *landing_length < 1.5,
            "2-pt imported leader with Above text should restore proportional underline bar (~1.25m), got {landing_length}"
        );
        assert!(*arrow_size <= 0.15, "arrow_size must be clamped vs text_h=0.1, got {arrow_size}");
    }

    // DXF round-trip preserves exact 0.9m bar length on RCC leader.
    let rt_path = std::env::temp_dir().join("slatecad_meter_leader_rt.dxf");
    imported.save_file(rt_path.to_str().unwrap(), CadFileVersion::R2018, true).unwrap();
    let mut reloaded = CadDocument2D::new();
    reloaded.load_file(rt_path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&rt_path);
    let rcc_rt = reloaded
        .entities
        .values()
        .find(|e| matches!(&e.geometry, EntityGeometry::Leader { text, .. } if text == "RCC 1:1.5:3"))
        .expect("RCC leader missing after round-trip");
    let rt_buf = reloaded.build_render_buffer(Bounds2D::new(-10.0, -10.0, 10.0, 10.0), 0.01);
    let mut rt_horiz = 0.0f64;
    for (idx, eid) in rt_buf.segment_entity_ids.iter().enumerate() {
        if *eid != rcc_rt.id {
            continue;
        }
        let x0 = rt_buf.segments[idx * 4] as f64;
        let y0 = rt_buf.segments[idx * 4 + 1] as f64;
        let x1 = rt_buf.segments[idx * 4 + 2] as f64;
        let y1 = rt_buf.segments[idx * 4 + 3] as f64;
        if (y1 - y0).abs() < 1e-4 && (x1 - x0).abs() > 1e-4 {
            rt_horiz += (x1 - x0).abs();
        }
    }
    assert!(
        (rt_horiz - 0.9).abs() < 1e-3,
        "DXF round-trip must preserve exact 0.9m bar length, got {rt_horiz}"
    );
}

#[test]
fn test_multi_shaft_imported_leader_arrow_sizing() {
    use acadrust::entities::{
        AttachmentPoint, EntityType, Leader as AcadLeader, LeaderCreationType, LeaderPathType,
        MText as AcadMText,
    };
    use acadrust::types::Vector3;
    use acadrust::{CadDocument, DxfVersion, DxfWriter};
    use cad_core::{Bounds2D, EntityGeometry};

    let mut acad_doc = CadDocument::new();
    if let Some(std_ds) = acad_doc.dim_styles.get_mut("Standard") {
        std_ds.dimtxt = 2.5;
        std_ds.dimasz = 2.5;
        std_ds.dimscale = 1.0;
    }

    let mut mt = AcadMText::new();
    mt.value = "12mm Ø @ 150 c/c".into();
    mt.insertion_point = Vector3::new(3.05, 2.02, 0.0);
    mt.height = 0.08;
    mt.attachment_point = AttachmentPoint::BottomLeft;
    let shared_handle = acad_doc.add_entity(EntityType::MText(Box::new(mt))).unwrap();

    let shaft_paths = [
        vec![
            Vector3::new(0.5, 0.5, 0.0),
            Vector3::new(2.0, 2.0, 0.0),
            Vector3::new(3.0, 2.0, 0.0),
        ],
        vec![
            Vector3::new(1.0, 0.5, 0.0),
            Vector3::new(2.0, 2.0, 0.0),
        ],
        vec![
            Vector3::new(1.5, 0.5, 0.0),
            Vector3::new(2.0, 2.0, 0.0),
        ],
    ];
    for verts in shaft_paths {
        let mut ld = AcadLeader::new();
        ld.path_type = LeaderPathType::StraightLine;
        ld.creation_type = LeaderCreationType::WithText;
        ld.hookline_enabled = true;
        ld.vertices = verts;
        ld.annotation_handle = shared_handle;
        ld.text_height = 2.5; // unconfigured Standard dimstyle height
        acad_doc.add_entity(EntityType::Leader(ld)).unwrap();
    }

    let path = std::env::temp_dir().join("slatecad_multi_shaft_leader_test.dxf");
    DxfWriter::new(&acad_doc)
        .with_version(DxfVersion::AC1032)
        .write_to_file(path.to_str().unwrap())
        .unwrap();

    let mut imported = CadDocument2D::new();
    imported.load_file(path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&path);

    let leaders: Vec<_> = imported
        .entities
        .values()
        .filter(|e| matches!(&e.geometry, EntityGeometry::Leader { .. }))
        .collect();
    assert_eq!(leaders.len(), 3, "Expected exactly 3 imported Leader shafts");

    let mut text_owners = 0usize;
    let mut leader_ids = Vec::new();
    for ent in &leaders {
        leader_ids.push(ent.id);
        if let EntityGeometry::Leader {
            text,
            arrow_size,
            landing_length,
            ..
        } = &ent.geometry
        {
            if !text.is_empty() {
                text_owners += 1;
            }
            assert!(
                *arrow_size <= 0.15 && *arrow_size >= 0.04,
                "Expected arrow_size in [0.04, 0.15] derived from paired MText height 0.08, got {arrow_size}"
            );
            if !text.is_empty() {
                assert!(
                    *landing_length > 0.7 && *landing_length < 1.1,
                    "Owning shaft ending at x=3.0 before Above text at x=3.05 should restore underline bar, got {landing_length}"
                );
            } else {
                assert_eq!(
                    *landing_length, 0.0,
                    "Secondary multi-shaft leader must keep landing_length == 0.0"
                );
            }
        }
    }
    assert_eq!(text_owners, 1, "Exactly one leader shaft should own the shared MText");

    let buf = imported.build_render_buffer(Bounds2D::new(-10.0, -10.0, 10.0, 10.0), 0.01);
    let arrow_fills: Vec<_> = buf
        .filled_polygons
        .iter()
        .filter(|f| leader_ids.contains(&f.entity_id) && f.outer.len() == 6)
        .collect();
    assert_eq!(
        arrow_fills.len(),
        3,
        "Expected 3 ClosedFilled arrow triangles (one per shaft)"
    );
    for fill in arrow_fills {
        let tx = fill.outer[0] as f64;
        let ty = fill.outer[1] as f64;
        let b1x = fill.outer[2] as f64;
        let b1y = fill.outer[3] as f64;
        let b2x = fill.outer[4] as f64;
        let b2y = fill.outer[5] as f64;
        let mid_x = 0.5 * (b1x + b2x);
        let mid_y = 0.5 * (b1y + b2y);
        let length = ((tx - mid_x).powi(2) + (ty - mid_y).powi(2)).sqrt();
        let width = ((b1x - b2x).powi(2) + (b1y - b2y).powi(2)).sqrt();
        assert!(
            length <= 0.15 && length >= 0.04,
            "Arrow triangle length out of range: {length}"
        );
        let ratio = width / length;
        assert!(
            (ratio - 1.0 / 3.0).abs() < 0.02,
            "Expected AutoCAD ~1:3 width-to-length ratio, got {ratio} (w={width}, l={length})"
        );
    }
}

#[test]
fn test_restored_imported_leader_underlines_and_plot_explode() {
    use acadrust::entities::{
        AttachmentPoint, EntityType, Leader as AcadLeader, LeaderCreationType, LeaderPathType,
        MText as AcadMText,
    };
    use acadrust::types::Vector3;
    use acadrust::{CadDocument, DxfVersion, DxfWriter};
    use cad_core::entity::leader_resolved_layout;
    use cad_core::{Bounds2D, EntityGeometry, LeaderTextPlacement};

    let mut acad_doc = CadDocument::new();
    if let Some(std_ds) = acad_doc.dim_styles.get_mut("Standard") {
        std_ds.dimtxt = 2.5;
        std_ds.dimasz = 2.5;
        std_ds.dimscale = 1.0;
    }

    // 1. Right-extending imported callout (2-pt shaft + MText above with wide rectangle_width = 5.0m).
    let mut mt_right = AcadMText::new();
    mt_right.value = "RCC 1:1.5:3".into();
    mt_right.insertion_point = Vector3::new(1.05, 2.02, 0.0);
    mt_right.height = 0.08;
    mt_right.rectangle_width = 5.0; // must be ignored!
    mt_right.attachment_point = AttachmentPoint::BottomLeft;
    let h_right = acad_doc.add_entity(EntityType::MText(Box::new(mt_right))).unwrap();

    let mut ld_right = AcadLeader::new();
    ld_right.path_type = LeaderPathType::StraightLine;
    ld_right.creation_type = LeaderCreationType::WithText;
    ld_right.hookline_enabled = true;
    ld_right.vertices = vec![
        Vector3::new(0.2, 1.0, 0.0),
        Vector3::new(1.0, 2.0, 0.0),
    ];
    ld_right.annotation_handle = h_right;
    ld_right.text_height = 2.5;
    acad_doc.add_entity(EntityType::Leader(ld_right)).unwrap();

    // 2. Left-extending multi-shaft imported callout (3 shafts sharing MText to the left of last.x).
    let mut mt_left = AcadMText::new();
    mt_left.value = "12mm Ø Dia at 150mm c/c".into();
    mt_left.insertion_point = Vector3::new(6.95, 5.02, 0.0);
    mt_left.height = 0.08;
    mt_left.attachment_point = AttachmentPoint::BottomRight;
    let h_left = acad_doc.add_entity(EntityType::MText(Box::new(mt_left))).unwrap();

    let left_shafts = [
        vec![Vector3::new(8.0, 3.5, 0.0), Vector3::new(7.0, 5.0, 0.0)],
        vec![Vector3::new(7.5, 3.5, 0.0), Vector3::new(7.0, 5.0, 0.0)],
        vec![Vector3::new(6.5, 3.5, 0.0), Vector3::new(7.0, 5.0, 0.0)],
    ];
    for verts in left_shafts {
        let mut ld = AcadLeader::new();
        ld.path_type = LeaderPathType::StraightLine;
        ld.creation_type = LeaderCreationType::WithText;
        ld.hookline_enabled = true;
        ld.vertices = verts;
        ld.annotation_handle = h_left;
        ld.text_height = 2.5;
        acad_doc.add_entity(EntityType::Leader(ld)).unwrap();
    }

    // 3. Already full-width imported horizontal leader (bar covers [10.0, 11.2], text spans ~[10.05, 10.60]).
    let mut mt_full = AcadMText::new();
    mt_full.value = "CC 1:2:4".into();
    mt_full.insertion_point = Vector3::new(10.05, 2.02, 0.0);
    mt_full.height = 0.08;
    mt_full.attachment_point = AttachmentPoint::BottomLeft;
    let h_full = acad_doc.add_entity(EntityType::MText(Box::new(mt_full))).unwrap();

    let mut ld_full = AcadLeader::new();
    ld_full.path_type = LeaderPathType::StraightLine;
    ld_full.creation_type = LeaderCreationType::WithText;
    ld_full.hookline_enabled = true;
    ld_full.vertices = vec![
        Vector3::new(9.2, 1.0, 0.0),
        Vector3::new(10.0, 2.0, 0.0),
        Vector3::new(11.2, 2.0, 0.0),
    ];
    ld_full.annotation_handle = h_full;
    ld_full.text_height = 2.5;
    acad_doc.add_entity(EntityType::Leader(ld_full)).unwrap();

    let path = std::env::temp_dir().join("slatecad_restored_underlines_test.dxf");
    DxfWriter::new(&acad_doc)
        .with_version(DxfVersion::AC1032)
        .write_to_file(path.to_str().unwrap())
        .unwrap();

    let mut imported = CadDocument2D::new();
    imported.load_file(path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&path);

    // Check 1: Right-extending imported callout ("RCC 1:1.5:3", 11 chars * 0.08 * 0.62 = 0.5456m).
    let rcc = imported
        .entities
        .values()
        .find(|e| matches!(&e.geometry, EntityGeometry::Leader { text, .. } if text == "RCC 1:1.5:3"))
        .expect("RCC right-extending leader missing");
    let rcc_dogleg_end = if let EntityGeometry::Leader {
        points,
        landing_length,
        text,
        text_height,
        text_placement,
        text_anchor_override,
        text_h_align_override,
        text_v_align_override,
        ..
    } = &rcc.geometry
    {
        assert_eq!(*text_placement, LeaderTextPlacement::Above);
        let text_max_x = 1.05 + 11.0 * 0.08 * 0.62;
        assert!(
            *landing_length > 0.5 && *landing_length < 1.2,
            "Expected proportional right-extending underline (NOT 0.0 and NOT 3.75/5.0), got {landing_length}"
        );
        let (dogleg_end, text_pos, h_align, v_align) = leader_resolved_layout(
            points,
            *landing_length,
            text,
            *text_height,
            *text_placement,
            *text_anchor_override,
            *text_h_align_override,
            *text_v_align_override,
        )
        .expect("layout missing");
        assert!(
            dogleg_end.x > text_max_x,
            "Expected dogleg_end.x ({}) > text_max_x ({text_max_x})",
            dogleg_end.x
        );
        assert_eq!(h_align, 0);
        assert_eq!(v_align, 3);
        assert!(
            text_pos.y > dogleg_end.y,
            "Text must stay strictly above the underline bar"
        );
        dogleg_end
    } else {
        unreachable!()
    };

    // Check 2: Left-extending multi-shaft callout ("12mm Ø Dia at 150mm c/c").
    let left_leaders: Vec<_> = imported
        .entities
        .values()
        .filter(|e| {
            matches!(&e.geometry, EntityGeometry::Leader { points, .. } if points.last().map(|p| (p.x - 7.0).abs() < 1e-4 && (p.y - 5.0).abs() < 1e-4).unwrap_or(false))
        })
        .collect();
    assert_eq!(left_leaders.len(), 3, "Expected 3 left-extending shafts");
    let mut extended_count = 0usize;
    let mut left_ids = Vec::new();
    for ent in &left_leaders {
        left_ids.push(ent.id);
        if let EntityGeometry::Leader {
            points,
            landing_length,
            text,
            text_height,
            text_placement,
            text_anchor_override,
            text_h_align_override,
            text_v_align_override,
            arrow_size,
            ..
        } = &ent.geometry
        {
            assert!(*arrow_size <= 0.15, "Arrow size must remain <= 0.15m, got {arrow_size}");
            if *landing_length > 0.0 {
                extended_count += 1;
                assert!(!text.is_empty(), "Only the owning shaft may extend an underline bar");
                let text_w = text.chars().count() as f64 * (*text_height) * 0.62;
                let text_min_x = 6.95 - text_w;
                let (dogleg_end, _, _, _) = leader_resolved_layout(
                    points,
                    *landing_length,
                    text,
                    *text_height,
                    *text_placement,
                    *text_anchor_override,
                    *text_h_align_override,
                    *text_v_align_override,
                )
                .expect("left layout missing");
                assert!(
                    dogleg_end.x < text_min_x,
                    "Expected left-extending bar dogleg_end.x ({}) < text_min_x ({text_min_x})",
                    dogleg_end.x
                );
            } else {
                assert!(text.is_empty(), "Owning shaft should have extended leftward");
            }
        }
    }
    assert_eq!(extended_count, 1, "Exactly 1 left-extending shaft must emit the underline bar");

    // Verify all 3 left-extending arrowheads remain <= 0.15m at 3:1 ratio.
    let plot_buf = imported.build_plot_buffer(Bounds2D::new(-5.0, -5.0, 20.0, 20.0), 0.05);
    let left_fills: Vec<_> = plot_buf
        .filled_polygons
        .iter()
        .filter(|f| left_ids.contains(&f.entity_id) && f.outer.len() == 6)
        .collect();
    assert_eq!(left_fills.len(), 3, "Expected 3 arrow triangles in plot buffer");
    for fill in left_fills {
        let tx = fill.outer[0] as f64;
        let ty = fill.outer[1] as f64;
        let b1x = fill.outer[2] as f64;
        let b1y = fill.outer[3] as f64;
        let b2x = fill.outer[4] as f64;
        let b2y = fill.outer[5] as f64;
        let mid_x = 0.5 * (b1x + b2x);
        let mid_y = 0.5 * (b1y + b2y);
        let length = ((tx - mid_x).powi(2) + (ty - mid_y).powi(2)).sqrt();
        let width = ((b1x - b2x).powi(2) + (b1y - b2y).powi(2)).sqrt();
        assert!(length <= 0.15, "Left shaft arrow length too big: {length}");
        assert!((width / length - 1.0 / 3.0).abs() < 0.02, "Expected 3:1 arrow ratio");
    }

    // Check 3: Already full-width imported horizontal leader keeps landing_length == 0.0.
    let full = imported
        .entities
        .values()
        .find(|e| matches!(&e.geometry, EntityGeometry::Leader { text, .. } if text == "CC 1:2:4"))
        .expect("Full-width leader missing");
    if let EntityGeometry::Leader { landing_length, .. } = &full.geometry {
        assert_eq!(
            *landing_length, 0.0,
            "Already full-width imported horizontal leader must keep landing_length == 0.0"
        );
    }

    // Check 4: Plot buffer AND Explode both emit the restored underline segment for RCC.
    let mut plot_found_underline = false;
    for (idx, eid) in plot_buf.segment_entity_ids.iter().enumerate() {
        if *eid != rcc.id {
            continue;
        }
        let x0 = plot_buf.segments[idx * 4] as f64;
        let y0 = plot_buf.segments[idx * 4 + 1] as f64;
        let x1 = plot_buf.segments[idx * 4 + 2] as f64;
        let y1 = plot_buf.segments[idx * 4 + 3] as f64;
        if (y0 - 2.0).abs() < 1e-3
            && (y1 - 2.0).abs() < 1e-3
            && (x0 - 1.0).abs() < 1e-3
            && (x1 - rcc_dogleg_end.x).abs() < 1e-3
        {
            plot_found_underline = true;
        }
    }
    assert!(
        plot_found_underline,
        "build_plot_buffer must emit the restored underline segment for RCC leader"
    );

    let rcc_id = rcc.id;
    let exploded_ids = imported.explode_entities(&[rcc_id]).expect("explode_entities failed");
    let explode_found_underline = exploded_ids.iter().any(|id| {
        imported.entities.get(id).is_some_and(|e| {
            matches!(
                e.geometry,
                EntityGeometry::Line { start, end }
                if (start.y - 2.0).abs() < 1e-3
                    && (end.y - 2.0).abs() < 1e-3
                    && (start.x - 1.0).abs() < 1e-3
                    && (end.x - rcc_dogleg_end.x).abs() < 1e-3
            )
        })
    });
    assert!(
        explode_found_underline,
        "explode_entity must emit the restored underline Line for RCC leader"
    );
}

#[test]
fn raster_image_crud_hit_osnap_transforms_order_and_roundtrip() {
    use cad_core::{snap_flags, Bounds2D, CadFileVersion, EntityGeometry, MatchPropFlags, SnapKind};

    let mut doc = CadDocument2D::new();
    let img_under = doc
        .add_raster_image(
            "plan_under.png".into(),
            Point2D::new(0.0, 0.0),
            10.0,
            6.0,
            0.0,
            1000,
            600,
            0.35,
            true,
            -10,
        )
        .unwrap();
    let img_over = doc
        .add_raster_image(
            "logo_over.png".into(),
            Point2D::new(2.0, 1.0),
            4.0,
            2.0,
            0.0,
            400,
            200,
            0.0,
            false,
            10,
        )
        .unwrap();

    // Upright bounds & vectors
    let props = doc.get_entity_properties(img_under).unwrap();
    assert_eq!(props.kind_name, "RasterImage");
    assert_eq!(props.image_path.as_deref(), Some("plan_under.png"));
    assert!((props.image_width.unwrap() - 10.0).abs() < 1e-6);
    assert!((props.image_height.unwrap() - 6.0).abs() < 1e-6);
    assert!((props.image_fade.unwrap() - 0.35).abs() < 1e-4);
    assert_eq!(props.image_draw_order, Some(-10));
    assert_eq!(props.grips.len(), 4);

    // Frame-edge hit-testing: interior tap must NOT steal selection!
    let ent_under = doc.entities.get(&img_under).unwrap();
    assert!(ent_under.distance_to(Point2D::new(5.0, 3.0)) > 2.5);
    assert!(ent_under.distance_to(Point2D::new(5.0, 0.0)) < 1e-6);
    assert!(ent_under.distance_to(Point2D::new(10.0, 3.0)) < 1e-6);

    // OSNAP: corners (Endpoint) and edge midpoints (Midpoint)
    doc.osnap_mask = snap_flags::ENDPOINT;
    let snap_corner = doc
        .query_snap(Point2D::new(10.05, 6.04), 0.3, None)
        .expect("corner endpoint snap missing");
    assert_eq!(snap_corner.kind, SnapKind::Endpoint);
    assert!(snap_corner.point.dist(Point2D::new(10.0, 6.0)) < 1e-5);

    doc.osnap_mask = snap_flags::MIDPOINT;
    let snap_mid = doc
        .query_snap(Point2D::new(5.02, 6.04), 0.3, None)
        .expect("top edge midpoint snap missing");
    assert_eq!(snap_mid.kind, SnapKind::Midpoint);
    assert!(snap_mid.point.dist(Point2D::new(5.0, 6.0)) < 1e-5);
    doc.osnap_mask = snap_flags::ALL;

    // Draw order sorting: underlay (-10) before overlay (10), and show_border=false hides border on plot
    let vp = Bounds2D::new(-5.0, -5.0, 20.0, 20.0);
    let buf = doc.build_render_buffer(vp, 0.05);
    assert_eq!(buf.images.len(), 2);
    assert_eq!(buf.images[0].id, img_under);
    assert_eq!(buf.images[1].id, img_over);
    let plot_buf = doc.build_plot_buffer(vp, 0.05);
    let over_border_segs = plot_buf
        .segment_entity_ids
        .iter()
        .filter(|id| **id == img_over)
        .count();
    assert_eq!(over_border_segs, 0, "show_border=false must hide frame in PlotBuffer");
    let under_border_segs = plot_buf
        .segment_entity_ids
        .iter()
        .filter(|id| **id == img_under)
        .count();
    assert_eq!(under_border_segs, 4, "show_border=true must emit 4 frame lines in PlotBuffer");

    // Match Properties: RasterImage -> RasterImage copies fade, show_image, show_border
    doc.match_properties(
        img_under,
        &[img_over],
        MatchPropFlags {
            layer: true,
            color: true,
            lineweight: true,
            linetype: true,
            text_style: false,
            dim_style: false,
            hatch: false,
        },
    )
    .unwrap();
    let over_after = doc.get_entity_properties(img_over).unwrap();
    assert!((over_after.image_fade.unwrap() - 0.35).abs() < 1e-4);
    assert_eq!(over_after.image_show_border, Some(true));

    // Transforms: Move, Rotate, Scale, Mirror
    doc.move_entities(&[img_under], 3.0, 4.0).unwrap();
    let p_mv = doc.get_entity_properties(img_under).unwrap();
    assert!(p_mv.p1.dist(Point2D::new(3.0, 4.0)) < 1e-6);

    doc.rotate_entities(&[img_under], Point2D::new(3.0, 4.0), std::f64::consts::FRAC_PI_2)
        .unwrap();
    let p_rot = doc.get_entity_properties(img_under).unwrap();
    assert!((p_rot.image_rotation_rad.unwrap() - std::f64::consts::FRAC_PI_2).abs() < 1e-5);

    doc.scale_entities(&[img_under], Point2D::new(3.0, 4.0), 2.0).unwrap();
    let p_sc = doc.get_entity_properties(img_under).unwrap();
    assert!((p_sc.image_width.unwrap() - 20.0).abs() < 1e-5);
    assert!((p_sc.image_height.unwrap() - 12.0).abs() < 1e-5);

    // Undo / Redo for draw order
    assert_eq!(doc.set_entity_draw_order(&[img_under], 20).unwrap(), 1);
    assert_eq!(doc.get_entity_properties(img_under).unwrap().image_draw_order, Some(20));
    doc.undo();
    assert_eq!(doc.get_entity_properties(img_under).unwrap().image_draw_order, Some(-10));
    doc.redo();
    assert_eq!(doc.get_entity_properties(img_under).unwrap().image_draw_order, Some(20));

    // DXF round-trip safety (preserves path, dimensions, pixel size, fade, u/v vectors)
    let dxf_path = std::env::temp_dir().join("slatecad_raster_rt.dxf");
    doc.save_file(dxf_path.to_str().unwrap(), CadFileVersion::R2018, true).unwrap();
    let mut reloaded = CadDocument2D::new();
    reloaded.load_file(dxf_path.to_str().unwrap()).unwrap();
    let _ = std::fs::remove_file(&dxf_path);
    let rt_imgs: Vec<_> = reloaded
        .entities
        .values()
        .filter(|e| matches!(e.geometry, EntityGeometry::RasterImage { .. }))
        .collect();
    assert_eq!(rt_imgs.len(), 2, "Both RasterImages must survive DXF round-trip");
    let found_plan = rt_imgs.iter().any(|e| {
        matches!(
            &e.geometry,
            EntityGeometry::RasterImage { image_path, fade, width_px, height_px, .. }
            if image_path == "plan_under.png" && (*fade - 0.35).abs() < 0.02 && *width_px == 1000 && *height_px == 600
        )
    });
    assert!(found_plan, "DXF round-trip must preserve image path, pixel dims, and fade");

    // DWG round-trip safety (must not panic or drop entities)
    let dwg_path = std::env::temp_dir().join("slatecad_raster_rt.dwg");
    if doc.save_file(dwg_path.to_str().unwrap(), CadFileVersion::R2018, false).is_ok() {
        let mut reloaded_dwg = CadDocument2D::new();
        let res = reloaded_dwg.load_file(dwg_path.to_str().unwrap());
        let _ = std::fs::remove_file(&dwg_path);
        assert!(res.is_ok(), "DWG reload must succeed without panicking");
        let cnt = reloaded_dwg
            .entities
            .values()
            .filter(|e| matches!(e.geometry, EntityGeometry::RasterImage { .. }))
            .count();
        assert_eq!(cnt, 2, "Both RasterImages should survive DWG round-trip");
    }
}

#[test]
fn otrack_ray_entity_intersections_video_scenarios() {
    use cad_core::{snap_flags, SnapKind, TrackRay};

    let mut doc = CadDocument2D::new();
    doc.osnap_enabled = true;
    doc.osnap_mask = snap_flags::ALL;

    // Scenario 1 (video_1.mp4 0:01-0:03):
    // Acquired ENDPOINT at (6.94, -80.73) casting vertical OTRACK ray (90 deg)
    // intersecting a slanted Line passing through (6.94, -63.60).
    let slanted1 = doc
        .add_line(Point2D::new(-5.0, -58.60), Point2D::new(25.0, -71.10))
        .unwrap();
    let vert_ray = TrackRay {
        origin: Point2D::new(6.94, -80.73),
        angle_rad: std::f64::consts::FRAC_PI_2,
        kind: "Ortho".into(),
        label: String::new(),
    };
    let cursor1 = Point2D::new(7.10, -63.55);
    let expected1_y = -58.60 + (6.94 + 5.0) * (-71.10 - (-58.60)) / 30.0;
    let hit1 = doc
        .query_track_ray_intersection(cursor1, 1.5, &[vert_ray])
        .expect("Vertical OTRACK ray must intersect slanted Line");
    assert_eq!(hit1.entity_id, slanted1);
    assert_eq!(hit1.label, "Track × Int");
    assert!((hit1.point.x - 6.94).abs() < 1e-5);
    assert!((hit1.point.y - expected1_y).abs() < 1e-4);

    // Confirm NEAREST would otherwise have been returned near the cursor (proving ray x object must outrank NEAREST).
    let raw_snap1 = doc.query_snap(cursor1, 1.5, None).expect("NEAREST snap expected");
    assert_eq!(raw_snap1.kind, SnapKind::Nearest);
    assert!(raw_snap1.point.dist(hit1.point) > 0.05);

    // Scenario 2 (video_1.mp4 0:05-0:10):
    // Acquired ENDPOINT at (-11.51, -42.28) casting Ext: 136.5° ray up-left across another slanted Line.
    let ext_rad = 136.5_f64.to_radians();
    let origin2 = Point2D::new(-11.51, -42.28);
    let ip2_exact = Point2D::new(
        origin2.x + 12.0 * ext_rad.cos(),
        origin2.y + 12.0 * ext_rad.sin(),
    );
    let line2 = doc
        .add_line(
            Point2D::new(ip2_exact.x - 4.0, ip2_exact.y - 6.0),
            Point2D::new(ip2_exact.x + 4.0, ip2_exact.y + 6.0),
        )
        .unwrap();
    let ext_ray = TrackRay {
        origin: origin2,
        angle_rad: ext_rad,
        kind: "Ext".into(),
        label: "Ext: 136.5°".into(),
    };
    let cursor2 = Point2D::new(ip2_exact.x + 0.12, ip2_exact.y - 0.08);
    let hit2 = doc
        .query_track_ray_intersection(cursor2, 1.2, &[ext_ray.clone()])
        .expect("Ext 136.5° ray must intersect slanted Line");
    assert_eq!(hit2.entity_id, line2);
    assert_eq!(hit2.label, "Ext × Int");
    assert!(hit2.point.dist(ip2_exact) < 1e-5);

    // Backward direction along the SAME Ext ray also intersects an entity behind origin2.
    let ip2_back = Point2D::new(
        origin2.x - 8.0 * ext_rad.cos(),
        origin2.y - 8.0 * ext_rad.sin(),
    );
    doc.add_line(
        Point2D::new(ip2_back.x - 3.0, ip2_back.y),
        Point2D::new(ip2_back.x + 3.0, ip2_back.y),
    )
    .unwrap();
    let hit2_back = doc
        .query_track_ray_intersection(ip2_back.add(0.05, 0.05), 1.0, &[ext_ray])
        .expect("Backward Ext ray must intersect horizontal Line");
    assert!(hit2_back.point.dist(ip2_back) < 1e-5);

    // Scenario 3: Polyline segment, Circle, and Arc intersections.
    let pl = doc
        .add_polyline(
            vec![
                Point2D::new(0.0, 10.0),
                Point2D::new(10.0, 15.0),
                Point2D::new(20.0, 10.0),
            ],
            false,
        )
        .unwrap();
    let hray = TrackRay {
        origin: Point2D::new(-5.0, 12.5),
        angle_rad: 0.0,
        kind: "Ortho".into(),
        label: String::new(),
    };
    let hit_pl = doc
        .query_track_ray_intersection(Point2D::new(5.1, 12.6), 1.0, &[hray.clone()])
        .expect("Track ray must intersect Polyline segment");
    assert_eq!(hit_pl.entity_id, pl);
    assert!(hit_pl.point.dist(Point2D::new(5.0, 12.5)) < 1e-5);

    let circ = doc.add_circle(Point2D::new(30.0, 12.5), 5.0).unwrap();
    let hit_c = doc
        .query_track_ray_intersection(Point2D::new(25.1, 12.4), 1.0, &[hray.clone()])
        .expect("Track ray must intersect Circle");
    assert_eq!(hit_c.entity_id, circ);
    assert!(hit_c.point.dist(Point2D::new(25.0, 12.5)) < 1e-5);

    // Upper semicircle centered at (50, 12.5), radius 5.0 -> horizontal ray at y=15.5 hits x = 50 + 4 = 54.0.
    let arc = doc
        .add_arc(Point2D::new(50.0, 12.5), 5.0, 0.0, std::f64::consts::PI)
        .unwrap();
    let arc_ray = TrackRay {
        origin: Point2D::new(40.0, 15.5),
        angle_rad: 0.0,
        kind: "Ext".into(),
        label: "Ext: 0.0°".into(),
    };
    let hit_a = doc
        .query_track_ray_intersection(Point2D::new(54.1, 15.4), 1.0, &[arc_ray])
        .expect("Ext ray must intersect Arc");
    assert_eq!(hit_a.entity_id, arc);
    assert_eq!(hit_a.label, "Ext × Int");
    assert!(hit_a.point.dist(Point2D::new(54.0, 15.5)) < 1e-4);
}












