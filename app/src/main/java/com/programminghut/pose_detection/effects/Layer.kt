package com.programminghut.pose_detection.effects

/**
 * A group of filters, ordered (docs/02 4bis, docs/03 G3). Purely a structural/
 * ordering container — no temporal state of its own (docs/03 Piano v5, I3):
 * a curve here would do the same job as each filter's own curve
 * ([AdaptiveFilter.curve]) with a different UI, for no benefit in the common
 * case of one filter per layer. If a real need for animating a whole group as
 * one unit ever appears, that is a new concept ("group modulation"), not a
 * revival of this field.
 */
class Layer(
    val id: String,
    var name: String,
    val filters: MutableList<AdaptiveFilter> = mutableListOf()
)
