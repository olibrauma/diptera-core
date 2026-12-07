package com.olibrauma.dipteracore.engine.vsim

/**
 * The vSIM storage the edition provides, plus unusable vSIMs kept outside it. **They change together, so they are passed
 * as one value** (passed separately, the same vSIM would appear as both "usable" and "unusable" in the middle of a switch).
 *
 * @property store The vSIM storage. **Null means not decided yet.** vSIMs are not loaded until it is (reading an empty
 *   storage would mean there are no vSIMs). When replaced, it only reads again; what to do with the previous storage's
 *   content is the replacer's job.
 * @property locked vSIMs still on the device but not usable now. **The edition decides what they are and why.**
 *   Always empty for Core alone. They are listed in an unusable form.
 */
data class VsimSource(
    val store: ProfileStore?,
    val locked: List<ArcProfile> = emptyList(),
)

/**
 * The vSIMs on the device: the storage read ([store]), the usable ones read from it ([profiles]), the unusable ones
 * ([locked]), and the selected id. **Held as one value.** Even while the storage is being read again, they stay a
 * combination from the same moment (replaced together once reading finishes).
 */
data class VsimHoldings(
    val store: ProfileStore?,
    val profiles: List<ArcProfile>,
    val locked: List<ArcProfile>,
    val activeId: String?,
)
