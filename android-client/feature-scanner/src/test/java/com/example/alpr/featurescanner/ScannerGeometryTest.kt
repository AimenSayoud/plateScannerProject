package com.example.alpr.featurescanner

import com.example.alpr.featurescanner.camera.Roi
import com.example.alpr.featurescanner.camera.ScannerGeometry
import org.junit.Assert.assertEquals
import org.junit.Test

class ScannerGeometryTest {

    @Test
    fun roiIsCentredAndClampedToFrame() {
        // Portrait 1080x1920 frame: 972 wide, 486 high, centred
        assertEquals(Roi(54, 717, 972, 486), ScannerGeometry.roiFor(1080, 1920))
        // Very wide frame: height is clamped to the frame
        val wide = ScannerGeometry.roiFor(4000, 1000)
        assertEquals(1000, wide.height)
        assertEquals(0, wide.top)
    }

    @Test
    fun fillCenterMappingCropsTheLongSide() {
        // 1080x1920 frame shown in a 1080x1800 view: scale = 1.0, 60 px cropped top and bottom
        val m = ScannerGeometry.FrameToView(1080, 1920, 1080f, 1800f)
        assertEquals(0f, m.x(0.0), 1e-4f)
        assertEquals(-60f, m.y(0.0), 1e-4f)
        assertEquals(1800f, m.y(1920.0) - 60f, 1e-3f)
    }

    @Test
    fun fillCenterMappingScalesUp() {
        // 480x640 frame in a 1080x1440 view: uniform scale 2.25, no offset
        val m = ScannerGeometry.FrameToView(480, 640, 1080f, 1440f)
        assertEquals(1080f, m.x(480.0), 1e-3f)
        assertEquals(1440f, m.y(640.0), 1e-3f)
    }
}
