package com.metrolist.shared

/**
 * Short commit the running binary was built from. Overwritten at CI build time by
 * scripts/write_build_watermark.py so a screenshot can prove which package is installed.
 */
internal const val BUILD_WATERMARK: String = "489103c"
