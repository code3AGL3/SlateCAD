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





