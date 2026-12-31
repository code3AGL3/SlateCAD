use crate::block::BlockDefinition;
use crate::entity::Entity2D;
use crate::layer::Layer;

/// Reversible command stored in the Undo/Redo stack.
#[derive(Debug, Clone)]
pub enum UndoCommand {
    AddEntities(Vec<Entity2D>),
    RemoveEntities(Vec<Entity2D>),
    ReplaceEntities {
        before: Vec<Entity2D>,
        after: Vec<Entity2D>,
    },
    AddLayer(Layer),
    UpdateLayer {
        before: Layer,
        after: Layer,
    },
    RemoveLayer {
        layer: Layer,
        reassigned_entity_ids: Vec<u64>,
        prev_active_layer_id: u32,
    },
    CreateBlock {
        def: BlockDefinition,
        removed_sources: Vec<Entity2D>,
        added_ref: Option<Entity2D>,
    },
    DeleteBlock {
        def: BlockDefinition,
    },
}

/// Bounded command-pattern Undo/Redo history stack.
pub struct UndoStack {
    undo_buf: Vec<UndoCommand>,
    redo_buf: Vec<UndoCommand>,
    max_depth: usize,
}

impl Default for UndoStack {
    fn default() -> Self {
        Self::new(200)
    }
}

impl UndoStack {
    pub fn new(max_depth: usize) -> Self {
        Self {
            undo_buf: Vec::new(),
            redo_buf: Vec::new(),
            max_depth,
        }
    }

    pub fn push(&mut self, cmd: UndoCommand) {
        self.redo_buf.clear();
        if self.undo_buf.len() >= self.max_depth {
            self.undo_buf.remove(0);
        }
        self.undo_buf.push(cmd);
    }

    pub fn pop_undo(&mut self) -> Option<UndoCommand> {
        self.undo_buf.pop()
    }

    pub fn push_redo(&mut self, cmd: UndoCommand) {
        self.redo_buf.push(cmd);
    }

    pub fn pop_redo(&mut self) -> Option<UndoCommand> {
        self.redo_buf.pop()
    }

    pub fn push_undo_only(&mut self, cmd: UndoCommand) {
        self.undo_buf.push(cmd);
    }

    pub fn can_undo(&self) -> bool {
        !self.undo_buf.is_empty()
    }

    pub fn can_redo(&self) -> bool {
        !self.redo_buf.is_empty()
    }

    pub fn clear(&mut self) {
        self.undo_buf.clear();
        self.redo_buf.clear();
    }
}
