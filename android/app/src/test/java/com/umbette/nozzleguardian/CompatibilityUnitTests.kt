package com.umbette.nozzleguardian

import com.umbette.nozzleguardian.engine.BrandBadge
import com.umbette.nozzleguardian.engine.CompatibilityReport
import com.umbette.nozzleguardian.engine.HeadTechnology
import com.umbette.nozzleguardian.engine.IppCodec
import com.umbette.nozzleguardian.engine.PrinterClassification
import com.umbette.nozzleguardian.engine.PrinterKind
import com.umbette.nozzleguardian.engine.PrinterStatus
import com.umbette.nozzleguardian.engine.PwgRasterEncoder
import com.umbette.nozzleguardian.engine.RasterSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Multi-brand compatibility: Apple Raster, format negotiation, classification, report links. */
class CompatibilityUnitTests {
    @Test
    fun urfGrayAndRgbRoundtrip() {
        val gray = RasterSurface(64, 40, isGrayscale = true)
        gray.drawLine(10, 20, 50, 20, 0xFF000000.toInt())
        val encGray = PwgRasterEncoder.encodeUrf(gray, dpi = 600)
        assertEquals("UNIRAST", String(encGray, 0, 7, Charsets.US_ASCII))
        assertEquals(0, encGray[7].toInt())
        assertEquals(1, encGray[11].toInt())
        val decGray = PwgRasterEncoder.decodeUrf(encGray)
        assertEquals(8, decGray.bitsPerPixel)
        assertEquals(PwgRasterEncoder.URF_CSPACE_SGRAY, decGray.colorSpace)
        assertEquals(600, decGray.dpiX)
        assertEquals(64 * 40, decGray.rawPixels.size)
        assertEquals(0, decGray.rawPixels[20 * 64 + 30].toInt())
        assertEquals(-1, decGray.rawPixels[0].toInt())

        val rgb = RasterSurface(33, 17)
        rgb.setPixel(5, 5, 0xFF00FFFF.toInt())
        val decRgb = PwgRasterEncoder.decodeUrf(PwgRasterEncoder.encodeUrf(rgb, dpi = 300))
        assertEquals(24, decRgb.bitsPerPixel)
        assertEquals(PwgRasterEncoder.URF_CSPACE_SRGB, decRgb.colorSpace)
        val off = (5 * 33 + 5) * 3
        assertEquals(listOf(0, 255, 255), (0..2).map { decRgb.rawPixels[off + it].toInt() and 0xFF })
    }

    @Test
    fun formatNegotiationPrefersNativeRaster() {
        val airPrintOnly = listOf("application/octet-stream", "image/urf", "image/jpeg", "application/pdf")
        assertEquals("image/urf", IppCodec.negotiateFormat(airPrintOnly))
        assertEquals(listOf("application/pdf", "image/jpeg"), IppCodec.getFallbackFormats("image/urf", airPrintOnly))
        assertEquals("image/pwg-raster", IppCodec.negotiateFormat(listOf("image/urf", "image/pwg-raster")))
        assertEquals("image/jpeg", IppCodec.negotiateFormat(listOf("application/vnd.hp-pcl")))
    }

    @Test
    fun urfSupportedParsing() {
        val toks = listOf("CP1", "IS1", "MT1-3-4-5-8", "PQ4", "RS300-600", "SRGB24", "V1.4", "W8")
        assertEquals(listOf(300, 600), IppCodec.parseUrfResolutions(toks))
        assertEquals(listOf("sgray_8", "srgb_8"), IppCodec.urfTypesAsPwg(toks))
        assertTrue(IppCodec.negotiatePwgForceRgb("k", IppCodec.urfTypesAsPwg(listOf("SRGB24"))))
    }

    @Test
    fun classificationAcrossBrands() {
        val inkjetPiezo = PrinterKind.INKJET to HeadTechnology.PIEZO
        val inkjetThermal = PrinterKind.INKJET to HeadTechnology.THERMAL
        val laser = PrinterKind.LASER to HeadTechnology.LASER
        val cases = mapOf(
            "EPSON ET-2810 Series" to inkjetPiezo,
            "EPSON L3150 Series" to inkjetPiezo,
            "EPSON WF-C5790 Series" to inkjetPiezo,
            "Canon G3010 series" to inkjetThermal,
            "Canon TS5150 series" to inkjetThermal,
            "Canon MAXIFY MB2150" to inkjetThermal,
            "Canon i-SENSYS MF645C" to laser,
            "HP Smart Tank 7300" to inkjetThermal,
            "HP PageWide Pro 477dw" to inkjetThermal,
            "HP Color LaserJet MFP M479fdw" to laser,
            "HP Laser 107w" to laser,
            "Brother MFC-J5340DW" to inkjetPiezo,
            "Brother DCP-T520W" to inkjetPiezo,
            "Brother HL-L2350DW series" to laser,
            "Kyocera ECOSYS P5026cdw" to laser,
            "Xerox VersaLink C405" to laser,
            "Lexmark MC3326adwe" to laser,
            "Ricoh SG 3110DN" to inkjetPiezo,
            "Pantum P2500W" to laser,
            "Kodak ESP 3.2" to inkjetThermal,
            "Unknown IPP Printer" to inkjetPiezo,
        )
        cases.forEach { (model, expected) ->
            assertEquals(model, expected, IppCodec.classifyHardware(model, emptyList()))
        }
        assertEquals(laser, IppCodec.classifyHardware("Mystery MFP", listOf("toner", "waste-toner")))
        assertEquals(inkjetThermal, IppCodec.classifyHardware("Lexmark Pro715", listOf("ink-cartridge")))
    }

    @Test
    fun brandBadgesForMoreVendors() {
        assertEquals(BrandBadge.EPSON, PrinterClassification.inferVisuals("ET-2810 Series").first)
        assertEquals(BrandBadge.BROTHER, PrinterClassification.inferVisuals("Brother DCP-T520W").first)
        assertEquals(BrandBadge.KODAK, PrinterClassification.inferVisuals("Kodak ESP 3.2").first)
        assertEquals(BrandBadge.GENERIC, PrinterClassification.inferVisuals("Acme Printer").first)
    }

    @Test
    fun compatibilityReportHasNoNetworkIdentifiers() {
        val st = PrinterStatus(
            online = true,
            makeAndModel = "EPSON ET-2810 Series",
            supportedFormats = listOf("image/pwg-raster", "image/urf", "image/jpeg"),
            endpointPath = "/ipp/print",
            usedTls = true,
            pwgResolutionsSupported = listOf(300, 360),
        )
        val url = CompatibilityReport.issueUrl(st, "Fallback", "1.6.6")
        assertTrue(url.startsWith("${CompatibilityReport.ISSUE_BASE}?template=hardware_report.yml"))
        assertTrue("model=EPSON%20ET-2810%20Series" in url)
        assertTrue("image%2Fpwg-raster%2C%20image%2Furf" in url)
        assertFalse("192.168." in url)
        val offline = CompatibilityReport.issueUrl(null, "My Printer", "1.6.6")
        assertTrue("model=My%20Printer" in offline)
    }
}
