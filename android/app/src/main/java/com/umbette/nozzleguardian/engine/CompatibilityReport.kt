package com.umbette.nozzleguardian.engine

import java.net.URLEncoder

/**
 * Builds a prefilled GitHub "Hardware Compatibility Report" issue link.
 * Only technical printer data goes in it: no IP address, host name, serial number or account data.
 */
object CompatibilityReport {
    const val ISSUE_BASE = "https://github.com/umbette/nozzle-guardian/issues/new"

    fun issueUrl(status: PrinterStatus?, fallbackModel: String, appVersion: String): String {
        val model = status?.makeAndModel?.takeIf { it.isNotBlank() } ?: fallbackModel.ifBlank { "Unknown" }
        val formats = status?.supportedFormats.orEmpty()
            .filter { it.isNotBlank() && it != "application/octet-stream" }
            .joinToString(", ")
        val details = buildString {
            appendLine("App: Android $appVersion")
            appendLine("Brand detected: ${IppCodec.detectBrand(model)}")
            if (status != null) {
                appendLine("Kind / head: ${status.printerKind.name.lowercase()} / ${status.headTechnology.name.lowercase()}")
                appendLine("Connection: ${if (status.usedTls) "IPPS (TLS)" else "IPP"}, path ${status.endpointPath}")
                appendLine("Chosen format: ${IppCodec.negotiateFormat(status.supportedFormats)}")
                if (status.pwgResolutionsSupported.isNotEmpty()) {
                    appendLine("Raster DPI: ${status.pwgResolutionsSupported.joinToString("/")}")
                }
                appendLine("Ink levels reported: ${if (status.reliableInkMarkers.isNotEmpty()) "yes" else "no"}")
                appendLine("Tanks: ${status.tankCount} (${status.inkProfile})")
                appendLine(
                    "Counters (mono / colour / total): ${status.monochromePages ?: "-"} / " +
                        "${status.colorPages ?: "-"} / ${status.totalPages ?: "-"}",
                )
                if (status.reliableInkMarkers.isNotEmpty()) {
                    appendLine("Ink: " + status.reliableInkMarkers.joinToString(", ") { "${it.name} ${it.level}%" })
                }
                status.wasteInk?.let { w ->
                    appendLine(
                        "Waste ink pads: ${w.state}" + (w.percent?.let { " ($it%)" } ?: "") +
                            if (w.eepromLocked) " - EEPROM locked" else "",
                    )
                }
                status.vendorDiagnostics?.let { appendLine("Vendor status (raw): $it") }
            } else {
                appendLine("Printer was offline when the report was opened.")
            }
        }.trimEnd()

        val params = linkedMapOf(
            "template" to "hardware_report.yml",
            "title" to "[Report]: $model",
            "model" to model,
            "formats" to formats,
            "version" to appVersion,
            "details" to details,
        )
        return ISSUE_BASE + "?" + params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
