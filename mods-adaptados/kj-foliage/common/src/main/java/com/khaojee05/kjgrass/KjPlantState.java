package com.khaojee05.kjgrass;

/**
 * Implemented by every block state through AbstractBlockStateMixin: a flag that says "this plant is drawn by KJ Grass", which makes the state
 * invisible to the vanilla chunk mesher (and so to Sodium / Iris, which both ask the state for its render type).
 */
public interface KjPlantState {
    boolean kj$flagged();

    void kj$setFlagged(boolean flagged);

    /** true for a Windfall layer block with a fern baked into its model (cover = fern): the model lookup gives the layer without the fern, KJ Grass draws the fern */
    boolean kj$coverFern();

    void kj$setCoverFern(boolean on);
}
