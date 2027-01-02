package com.s25cad.state

import com.s25cad.core.AngularDimPreview
import com.s25cad.core.HatchBoundary
import com.s25cad.core.HatchPattern
import com.s25cad.core.HatchPreview
import com.s25cad.core.Point2D

/** Acquired OTRACK reference point along with normalized [0, π) tangent angles of attached segments. */
data class AcquiredOtrackPoint(
    val point: Point2D,
    val anglesRad: List<Double> = emptyList(),
)

/** Active OTRACK alignment ray with human-readable badge (e.g. "Ext: 33.9°", "Perp: 123.9°", "Par: 33.9°"). */
data class ActiveTrackRay(
    val origin: Point2D,
    val end: Point2D,
    val label: String = "",
)

enum class AngularDimMode(val shortLabel: String) {
    SELECT_ENTITIES("Line/Arc"),
    THREE_POINT("3-Point"),
}

enum class ToolGroup(val label: String) {
    SELECT("Select"),
    DRAW("Draw"),
    MODIFY("Modify"),
    ANNOTATE("Annotate"),
}

enum class XLineMode(val shortLabel: String) {
    TWO_POINT("2-Pt"),
    HORIZONTAL("H"),
    VERTICAL("V"),
    ANGLE("A"),
}

enum class HatchPickMode(val shortLabel: String) {
    PICK_POINT("Pick Pt"),
    SELECT_OBJECT("Select Obj"),
}

enum class ArrayMode(val shortLabel: String) {
    RECTANGULAR("Rect"),
    POLAR("Polar"),
}

enum class BlockDialogTab {
    MAKE,
    INSERT,
}

enum class ScaleRefStage {
    NONE,
    REF_P1,
    REF_P2,
    REF_NEW,
    NEW_P1,
    NEW_P2,
}

enum class DraftingTool(
    val label: String,
    val group: ToolGroup,
    val shortHint: String,
) {
    SELECT("Select", ToolGroup.SELECT, "Tap entity or drag box (Blue=Window / Green=Crossing)"),

    // Draw tools (all 14 classic AutoCAD Draw rail items wired!)
    LINE("Line", ToolGroup.DRAW, "Tap start point"),
    XLINE("XLine", ToolGroup.DRAW, "Tap origin (or H / V / A)"),
    POLYLINE("Polyline", ToolGroup.DRAW, "Tap vertices · Confirm to finish"),
    POLYGON("Polygon", ToolGroup.DRAW, "Tap center point"),
    RECTANGLE("Rect", ToolGroup.DRAW, "Tap first corner"),
    CIRCLE("Circle", ToolGroup.DRAW, "Tap center point"),
    ARC("Arc 3P", ToolGroup.DRAW, "Tap start point on arc"),
    REVCLOUD("Revcloud", ToolGroup.DRAW, "Drag path or tap points · Enter to finish"),
    SPLINE("Spline", ToolGroup.DRAW, "Tap fit points · Enter to finish"),
    ELLIPSE("Ellipse", ToolGroup.DRAW, "Tap center point"),
    BLOCK_INSERT("Insert Block", ToolGroup.DRAW, "Tap insertion point for block"),
    BLOCK_PICK_BASE("Block Base Pt", ToolGroup.DRAW, "Tap base point for block"),
    BLOCK_SELECT("Block Objects", ToolGroup.DRAW, "Select entities for block (tap or drag box)"),
    POINT("Point", ToolGroup.DRAW, "Tap location to place point"),
    HATCH("Hatch", ToolGroup.DRAW, "Pick regions or select closed objects"),
    TEXT("Text", ToolGroup.DRAW, "Tap insertion point"),

    // Modify tools (all 17 classic AutoCAD Modify rail items wired)
    MOVE("Move", ToolGroup.MODIFY, "Select entity or tap base point"),
    COPY("Copy", ToolGroup.MODIFY, "Select entity or tap base point"),
    ROTATE("Rotate", ToolGroup.MODIFY, "Tap pivot center"),
    MIRROR("Mirror", ToolGroup.MODIFY, "Tap first mirror axis point"),
    OFFSET("Offset", ToolGroup.MODIFY, "Tap entity to offset"),
    ARRAY("Array", ToolGroup.MODIFY, "Select entity, configure array, Apply"),
    SCALE("Scale", ToolGroup.MODIFY, "Select entity, tap base point, enter factor"),
    STRETCH("Stretch", ToolGroup.MODIFY, "Tap/drag two corners for crossing box"),
    TRIM("Trim", ToolGroup.MODIFY, "Tap segment to trim"),
    EXTEND("Extend", ToolGroup.MODIFY, "Tap line near end to extend"),
    BREAK("Break", ToolGroup.MODIFY, "Tap entity at first break point"),
    JOIN("Join", ToolGroup.MODIFY, "Tap touching/collinear entities, then Join"),
    CHAMFER("Chamfer", ToolGroup.MODIFY, "Tap first line"),
    FILLET("Fillet", ToolGroup.MODIFY, "Tap first line"),
    EXPLODE("Explode", ToolGroup.MODIFY, "Tap composite entity to explode"),
    ERASE("Erase", ToolGroup.MODIFY, "Tap entity to erase"),
    MATCH_PROPERTIES("Match Prop", ToolGroup.MODIFY, "Select source object"),

    // Annotate tools
    DIM_LINEAR("Dim Lin", ToolGroup.ANNOTATE, "Tap first extension origin"),
    DIM_ALIGNED("Dim Aln", ToolGroup.ANNOTATE, "Tap first extension origin"),
    DIM_ANGULAR("Dim Ang", ToolGroup.ANNOTATE, "Select arc or first line (Enter for 3-Point)"),
    LEADER("Leader", ToolGroup.ANNOTATE, "Tap arrowhead point"),
    IMAGE_PLACE("Attach Image", ToolGroup.DRAW, "Tap insertion corner"),
    PLOT_WINDOW("Plot Window", ToolGroup.SELECT, "Pick Window: Tap 1st corner"),
}

data class MatchPropFilter(
    val layer: Boolean = true,
    val color: Boolean = true,
    val lineweight: Boolean = true,
    val linetype: Boolean = true,
    val style: Boolean = true,
)

enum class NumericInputMode(val label: String, val unitSuffix: String) {
    LENGTH("Length", ""),
    RADIUS("Radius", ""),
    ANGLE("Angle", "°"),
    OFFSET_DIST("Offset", ""),
    FILLET_RADIUS("Fillet R", ""),
    CHAMFER_DIST1("Dist 1", ""),
    CHAMFER_DIST2("Dist 2", ""),
    SCALE_FACTOR("Scale Factor", "×"),
    SCALE_REF_LEN("New Ref Len", ""),
    HATCH_SCALE("Hatch Scale", "×"),
    HATCH_ANGLE("Hatch Angle", "°"),
    ARRAY_ROWS("Rows", ""),
    ARRAY_COLS("Cols", ""),
    ARRAY_ROW_SPACING("Row Spacing", ""),
    ARRAY_COL_SPACING("Col Spacing", ""),
    ARRAY_ITEMS("Items", ""),
    ARRAY_FILL_ANGLE("Fill Angle", "°"),
    POLYGON_SIDES("Sides", ""),
    MINOR_RADIUS("Minor R", ""),
    REVCLOUD_ARC_LEN("Arc Len", ""),
}

enum class RadialAction(val label: String) {
    TOGGLE_ORTHO("Ortho"),
    TOGGLE_OSNAP("OSNAP"),
    UNDO("Undo"),
    CONFIRM("Enter"),
    CANCEL("Cancel"),
    ZOOM_EXTENTS("Fit"),
}

data class ActiveCommandState(
    val tool: DraftingTool = DraftingTool.SELECT,
    val points: List<Point2D> = emptyList(),
    val pendingEntityId: ULong? = null,
    val pendingEntityPick: Point2D? = null,
    val lockedLength: Double? = null,
    val lockedAngleDeg: Double? = null,
    val offsetDistance: Double = 10.0,
    val filletRadius: Double = 0.0,
    val chamferDist1: Double = 2.0,
    val chamferDist2: Double = 2.0,
    val breakAtSinglePoint: Boolean = false,
    val scaleFactor: Double = 1.5,
    val scaleReferenceMode: Boolean = false,
    val scaleRefStage: ScaleRefStage = ScaleRefStage.NONE,
    val scaleRefP1: Point2D? = null,
    val scaleRefP2: Point2D? = null,
    val scaleRefLength: Double? = null,
    val scaleNewP1: Point2D? = null,
    val stretchCorner1: Point2D? = null,
    val stretchCorner2: Point2D? = null,
    val arrayMode: ArrayMode = ArrayMode.RECTANGULAR,
    val arrayRows: Int = 2,
    val arrayCols: Int = 3,
    val arrayRowSpacing: Double = 20.0,
    val arrayColSpacing: Double = 20.0,
    val arrayPolarCenter: Point2D? = null,
    val arrayPolarItems: Int = 6,
    val arrayPolarFillDeg: Double = 360.0,
    val arrayPolarRotate: Boolean = true,
    val hatchPickMode: HatchPickMode = HatchPickMode.PICK_POINT,
    val hatchPattern: HatchPattern = HatchPattern.ANSI31,
    val hatchScale: Double = 1.0,
    val hatchAngleDeg: Double = 0.0,
    val pickedHatchBoundaries: List<HatchBoundary> = emptyList(),
    val hatchPreviewData: HatchPreview? = null,
    val xlineMode: XLineMode = XLineMode.TWO_POINT,
    val xlineAngleDeg: Double = 0.0,
    val polygonSides: Int = 6,
    val polygonCircumscribed: Boolean = false,
    val revcloudArcLength: Double? = null,
    val revcloudDragPoints: List<Point2D> = emptyList(),
    val angularDimMode: AngularDimMode = AngularDimMode.SELECT_ENTITIES,
    val angularEntity1Id: ULong? = null,
    val angularEntity2Id: ULong? = null,
    val angularPreview: AngularDimPreview? = null,
    val matchSourceId: ULong? = null,
    val matchSourceSummary: String? = null,
    val matchFilters: MatchPropFilter = MatchPropFilter(),
    val statusPrompt: String = DraftingTool.SELECT.shortHint,
) {
    val basePoint: Point2D? get() = points.lastOrNull()

    /** True in Select or object-selection stages where drag-box Blue Window / Green Crossing is active. */
    fun supportsSelectionBox(selectedCount: UInt): Boolean = when (tool) {
        DraftingTool.SELECT, DraftingTool.JOIN, DraftingTool.BLOCK_SELECT -> true
        DraftingTool.MATCH_PROPERTIES -> matchSourceId != null
        DraftingTool.HATCH -> hatchPickMode == HatchPickMode.SELECT_OBJECT
        DraftingTool.MOVE,
        DraftingTool.COPY,
        DraftingTool.ROTATE,
        DraftingTool.MIRROR,
        DraftingTool.SCALE,
        DraftingTool.ARRAY -> selectedCount == 0u
        DraftingTool.ERASE, DraftingTool.EXPLODE -> true
        else -> false
    }
}
