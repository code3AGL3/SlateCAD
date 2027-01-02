pub mod block;
pub mod document;
pub mod entity;
pub mod ffi;
pub mod geometry;
pub mod hatch;
pub mod io_acad;
pub mod layer;
pub mod modify;
pub mod mtext;
pub mod osnap;
pub mod spatial;
pub mod styles;
pub mod types;
pub mod undo;

pub use block::{BlockCreateMode, BlockDefinition, BlockSummary};
pub use document::{AngularDimPreview, CadDocument2D, DocumentStats, RenderBuffer, RenderImage, TextPrimitive};
pub use entity::{
    AngularDimData, CachedDimSegment, CachedDimText, DimensionBlockCache, Entity2D,
    EntityGeometry, EntityId, EntityProperties,
};
pub use ffi::CadEngine;
pub use hatch::{FilledPolygon, HatchBoundary, HatchPattern, HatchPreview};
pub use io_acad::FileIoSummary;
pub use layer::{Layer, LineTypeKind};
pub use styles::{CadDimStyle, CadTextStyle, DimArrowType, DimTextVertical, LeaderTextPlacement};
pub use types::{
    snap_flags, Bounds2D, CadError, CadFileVersion, DrawingUnit, MatchPropFlags, PageSetup,
    PaperSize, PlotArea, PlotOrientation, PlotStyle, Point2D, SnapKind, SnapResult, TrackRay,
    TrackRayHit, UnitSystem,
};

uniffi::setup_scaffolding!();
