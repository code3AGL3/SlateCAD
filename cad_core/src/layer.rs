/// CAD layer definition.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct Layer {
    pub id: u32,
    pub name: String,
    /// Packed ARGB8888 color (e.g. 0xFFFFFFFF for white on AMOLED dark canvas).
    pub color_argb: u32,
    /// Stroke lineweight in millimeters.
    pub lineweight_mm: f32,
    pub visible: bool,
    pub locked: bool,
}

impl Layer {
    pub fn default_layer_zero() -> Self {
        Self {
            id: 0,
            name: "0".to_string(),
            color_argb: 0xFFEAEFF5,
            lineweight_mm: 0.25,
            visible: true,
            locked: false,
        }
    }
}
