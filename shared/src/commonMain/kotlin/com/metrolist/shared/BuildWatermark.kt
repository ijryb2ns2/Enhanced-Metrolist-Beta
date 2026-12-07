package com.metrolist.shared

/**
 * Short commit the running binary was built from so a screenshot can prove which package is
 * installed. On iOS this is read from Info.plist (MetrolistBuildWatermark) at runtime so CI never
 * mutates commonMain sources or invalidates the Kotlin/Native compile cache.
 */
internal expect fun buildWatermark(): String
