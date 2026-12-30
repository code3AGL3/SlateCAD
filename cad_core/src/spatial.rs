use std::collections::HashMap;

use rstar::{RTree, RTreeObject, AABB};

use crate::entity::EntityId;
use crate::types::Bounds2D;

/// Entry stored inside the R*-tree spatial index.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct SpatialEntry {
    pub entity_id: EntityId,
    pub min_x: f64,
    pub min_y: f64,
    pub max_x: f64,
    pub max_y: f64,
}

impl SpatialEntry {
    pub fn new(entity_id: EntityId, b: Bounds2D) -> Self {
        Self {
            entity_id,
            min_x: b.min_x,
            min_y: b.min_y,
            max_x: b.max_x,
            max_y: b.max_y,
        }
    }
}

impl RTreeObject for SpatialEntry {
    type Envelope = AABB<[f64; 2]>;

    fn envelope(&self) -> Self::Envelope {
        AABB::from_corners([self.min_x, self.min_y], [self.max_x, self.max_y])
    }
}

/// R*-tree spatial index for fast viewport culling, hit-testing, and OSNAP queries.
#[derive(Default)]
pub struct SpatialIndex {
    tree: RTree<SpatialEntry>,
    entries: HashMap<EntityId, SpatialEntry>,
}

impl SpatialIndex {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn clear(&mut self) {
        self.tree = RTree::new();
        self.entries.clear();
    }

    pub fn bulk_load(&mut self, items: impl IntoIterator<Item = (EntityId, Bounds2D)>) {
        self.entries.clear();
        let mut vec = Vec::new();
        for (id, bounds) in items {
            let entry = SpatialEntry::new(id, bounds);
            self.entries.insert(id, entry);
            vec.push(entry);
        }
        self.tree = RTree::bulk_load(vec);
    }

    pub fn upsert(&mut self, entity_id: EntityId, bounds: Bounds2D) {
        if let Some(old) = self.entries.remove(&entity_id) {
            self.tree.remove(&old);
        }
        let entry = SpatialEntry::new(entity_id, bounds);
        self.entries.insert(entity_id, entry);
        self.tree.insert(entry);
    }

    pub fn remove(&mut self, entity_id: EntityId) {
        if let Some(old) = self.entries.remove(&entity_id) {
            self.tree.remove(&old);
        }
    }

    pub fn query_bounds(&self, bounds: Bounds2D) -> Vec<EntityId> {
        let env = AABB::from_corners([bounds.min_x, bounds.min_y], [bounds.max_x, bounds.max_y]);
        self.tree
            .locate_in_envelope_intersecting(env)
            .map(|e| e.entity_id)
            .collect()
    }

    pub fn len(&self) -> usize {
        self.entries.len()
    }

    pub fn is_empty(&self) -> bool {
        self.entries.is_empty()
    }
}
