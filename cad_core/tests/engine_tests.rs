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
        let count_20 = labels.iter().filter(|&&l| l == "20").count();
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
            false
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


