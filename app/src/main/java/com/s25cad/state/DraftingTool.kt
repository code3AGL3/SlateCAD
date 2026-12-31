package com.s25cad.state

import com.s25cad.core.Point2D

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

enum class DraftingTool(
    val label: String,
    val group: ToolGroup,
    val shortHint: String,
) {
    SELECT("Select", ToolGroup.SELECT, "Tap entity with S Pen to select"),

    // Draw tools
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
    POINT("Point", ToolGroup.DRAW, "Tap location to place point"),
    TEXT("Text", ToolGroup.DRAW, "Tap insertion point"),

    // Modify tools
    MOVE("Move", ToolGroup.MODIFY, "Select entity or tap base point"),
    COPY("Copy", ToolGroup.MODIFY, "Select entity or tap base point"),
    ROTATE("Rotate", ToolGroup.MODIFY, "Tap pivot center"),
    MIRROR("Mirror", ToolGroup.MODIFY, "Tap first mirror axis point"),
    OFFSET("Offset", ToolGroup.MODIFY, "Tap entity to offset"),
    TRIM("Trim", ToolGroup.MODIFY, "Tap segment to trim"),
    EXTEND("Extend", ToolGroup.MODIFY, "Tap line near end to extend"),
    FILLET("Fillet", ToolGroup.MODIFY, "Tap first line"),
    ERASE("Erase", ToolGroup.MODIFY, "Tap entity to erase"),

    // Annotate tools
    DIM_LINEAR("Dim Lin", ToolGroup.ANNOTATE, "Tap first extension origin"),
    DIM_ALIGNED("Dim Aln", ToolGroup.ANNOTATE, "Tap first extension origin"),
}

enum class NumericInputMode(val label: String, val unitSuffix: String) {
    LENGTH("Length", ""),
    RADIUS("Radius", ""),
    ANGLE("Angle", "°"),
    OFFSET_DIST("Offset", ""),
    FILLET_RADIUS("Fillet R", ""),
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
    val xlineMode: XLineMode = XLineMode.TWO_POINT,
    val xlineAngleDeg: Double = 0.0,
    val polygonSides: Int = 6,
    val polygonCircumscribed: Boolean = false,
    val revcloudArcLength: Double? = null,
    val revcloudDragPoints: List<Point2D> = emptyList(),
    val statusPrompt: String = DraftingTool.SELECT.shortHint,
) {
    val basePoint: Point2D? get() = points.lastOrNull()
}
