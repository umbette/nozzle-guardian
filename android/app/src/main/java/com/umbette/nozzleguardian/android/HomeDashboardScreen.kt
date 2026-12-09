package com.umbette.nozzleguardian.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.umbette.nozzleguardian.R
import com.umbette.nozzleguardian.engine.LocationGroup
import com.umbette.nozzleguardian.engine.PrinterClassification
import com.umbette.nozzleguardian.engine.PrinterKind
import com.umbette.nozzleguardian.engine.PrinterProfile
import com.umbette.nozzleguardian.engine.PrinterStatus
import com.umbette.nozzleguardian.engine.ProFeature
import com.umbette.nozzleguardian.engine.WorkspaceEngine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(ui: MainUiState, viewModel: NozzleGuardianViewModel) {
    var selectedFilterLocId by remember { mutableStateOf<String?>(null) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var editingLocation by remember { mutableStateOf<LocationGroup?>(null) }
    var showAddPrinterSheet by remember { mutableStateOf(false) }

    val locById = ui.workspace.locations.associateBy { it.id }
    val activeLocationId = selectedFilterLocId ?: ui.workspace.locations.firstOrNull()?.id ?: "loc_home"

    if (showLocationSheet) {
        LocationManagerSheet(
            locations = ui.workspace.locations,
            isPro = ui.entitlement.isProActive,
            initialEdit = editingLocation,
            detectedLan = ui.currentDetectedLan,
            onRefreshLan = { viewModel.refreshCurrentLan() },
            onBindCurrentWifi = { locId -> viewModel.bindLocationToCurrentWifi(locId) },
            onDismiss = {
                showLocationSheet = false
                editingLocation = null
            },
            onCreate = { name, ssid, icon ->
                viewModel.addLocationGroup(name, ssid, icon)
                showLocationSheet = false
                editingLocation = null
            },
            onUpdate = { id, name, ssid, icon ->
                viewModel.updateLocationGroup(id, name, ssid, icon)
                showLocationSheet = false
                editingLocation = null
            },
            onDelete = { id ->
                viewModel.removeLocationGroup(id)
                if (selectedFilterLocId == id) selectedFilterLocId = null
                showLocationSheet = false
                editingLocation = null
            },
            onRequestPro = {
                showLocationSheet = false
                viewModel.requestPaywall(ProFeature.MULTI_PRINTER_LOCATIONS)
            },
        )
    }

    if (showAddPrinterSheet) {
        AddPrinterSheet(
            locationName = locById[activeLocationId]?.name ?: stringResource(R.string.loc_icon_home),
            onDismiss = { showAddPrinterSheet = false },
            onSave = { name, host, port, useTls ->
                viewModel.addPrinterProfile(activeLocationId, name, host, port, useTls, openDetail = true)
                showAddPrinterSheet = false
            },
        )
    }

    // 1. Locations Bar + Manage Action (only once there is more than one location)
    if (ui.workspace.locations.size > 1) ModernCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.home_locations_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (!ui.entitlement.isProActive) {
                ProBadge(stringResource(R.string.badge_multi_pro))
            }
            FilledTonalButton(
                onClick = {
                    viewModel.refreshCurrentLan()
                    editingLocation = selectedFilterLocId?.let { locById[it] }
                    showLocationSheet = true
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.home_location_manage), fontSize = 12.sp, maxLines = 1, softWrap = false)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val allSelected = selectedFilterLocId == null
            Surface(
                shape = RoundedCornerShape(50),
                color = if (allSelected) AccentCyan.copy(alpha = 0.20f) else CardSurfaceAlt,
                border = BorderStroke(1.dp, if (allSelected) AccentCyan else CardBorder),
                modifier = Modifier.clickable { selectedFilterLocId = null },
            ) {
                Text(
                    text = stringResource(R.string.home_location_all),
                    fontSize = 12.sp,
                    fontWeight = if (allSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (allSelected) AccentCyan else TextPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            ui.workspace.locations.forEach { loc ->
                val selected = loc.id == selectedFilterLocId
                val hasWifiBound = loc.networkFingerprint.isNotBlank() || loc.wifiSsid.isNotBlank()
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selected) AccentCyan.copy(alpha = 0.20f) else CardSurfaceAlt,
                    border = BorderStroke(1.dp, if (selected) AccentCyan else CardBorder),
                    modifier = Modifier.clickable { selectedFilterLocId = loc.id },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = locationIconVector(loc.iconKey),
                            contentDescription = null,
                            tint = if (selected) AccentCyan else TextMuted,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = loc.name,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) AccentCyan else TextPrimary,
                            maxLines = 1,
                        )
                        if (hasWifiBound) {
                            Icon(
                                imageVector = Icons.Filled.Wifi,
                                contentDescription = null,
                                tint = StatusGreen,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // 2. Printer Cards (strictly per location; friendly onboarding if empty)
    val visiblePrinters = if (selectedFilterLocId == null) {
        ui.workspace.printers
    } else {
        ui.workspace.printers.filter { it.locationId == selectedFilterLocId }
    }

    if (visiblePrinters.isEmpty()) {
        val locName = selectedFilterLocId?.let { locById[it]?.name } ?: stringResource(R.string.loc_icon_home)
        ModernCard {
            Text(
                stringResource(R.string.home_empty_location_title, locName),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                stringResource(R.string.home_empty_location_body),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.discoverPrinters() },
                    enabled = !ui.isDiscovering,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) {
                    Icon(Icons.Filled.WifiFind, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.home_discover_mdns), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        if (!ui.entitlement.isProActive && ui.workspace.printers.isNotEmpty()) {
                            viewModel.requestPaywall(ProFeature.MULTI_PRINTER_LOCATIONS)
                        } else {
                            showAddPrinterSheet = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.home_add_printer_manual), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            visiblePrinters.forEach { profile ->
                val cached = ui.printerStatuses[profile.id]
                val locationName = locById[profile.locationId]?.name
                PrinterOverviewCard(
                    profile = profile,
                    locationName = locationName,
                    cachedStatus = cached,
                    cachedKind = cached?.printerKind ?: profile.state.lastPrinterKind,
                    isBusy = ui.isBusy,
                    onRefresh = { viewModel.refreshStatus(profile.id, runDormancyCheck = false) },
                    onClick = { viewModel.openPrinterDetail(profile.id) },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                onClick = { viewModel.discoverPrinters() },
                enabled = !ui.isDiscovering,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).height(44.dp),
            ) {
                Icon(Icons.Filled.WifiFind, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(stringResource(R.string.home_discover_mdns), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = {
                    if (!ui.entitlement.isProActive && ui.workspace.printers.isNotEmpty()) {
                        viewModel.requestPaywall(ProFeature.MULTI_PRINTER_LOCATIONS)
                    } else {
                        showAddPrinterSheet = true
                    }
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).height(44.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.home_add_printer_manual), color = AccentCyan, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
            }
        }
    }

    // 3. Discovered Wi-Fi Printers Card
    if (ui.workspace.printers.isNotEmpty()) {
        MaintenanceSummaryCard(ui)
    }
    if (ui.workspace.locations.size <= 1) {
        TextButton(
            onClick = {
                viewModel.refreshCurrentLan()
                editingLocation = null
                showLocationSheet = true
            },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        ) {
            Icon(Icons.Filled.Settings, contentDescription = null, tint = TextMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.home_manage_locations), color = TextMuted, fontSize = 12.sp)
        }
    }

    // Hide printers that are already protected (same host), so "Protect" only shows new ones.
    val configuredHosts = ui.workspace.printers.map { it.state.printerHost.trim().lowercase() }.toSet()
    val newDiscovered = ui.discovered.filterNot { it.host.trim().lowercase() in configuredHosts }
    if (newDiscovered.isNotEmpty()) {
        ModernCard {
            Text(stringResource(R.string.home_discovered_title), style = MaterialTheme.typography.titleSmall)
            newDiscovered.forEach { dev ->
                val (devBrand, devSilhouette) = PrinterClassification.inferVisuals(dev.makeAndModel, kind = dev.printerKind)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSurfaceAlt)
                        .border(1.dp, AccentCyan.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        .clickable { viewModel.selectDiscoveredPrinter(dev, activeLocationId) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrinterSilhouetteArt(devSilhouette, devBrand, size = 38.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BrandPill(devBrand)
                            Text(
                                dev.makeAndModel,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            "${dev.host}:${dev.port} • ${stringResource(headTechTitleRes(dev.headTechnology))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (dev.printerKind == PrinterKind.LASER) {
                        StatusBadge(stringResource(R.string.badge_laser), StatusAmber)
                    } else {
                        Button(
                            onClick = { viewModel.selectDiscoveredPrinter(dev, activeLocationId) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(stringResource(R.string.home_discovered_protect), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrinterOverviewCard(
    profile: PrinterProfile,
    locationName: String?,
    cachedStatus: PrinterStatus?,
    cachedKind: PrinterKind,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onClick: () -> Unit,
) {
    val cachedOnline = cachedStatus?.online
    val inkMarkers = cachedStatus?.reliableInkMarkers.orEmpty()
    val hasLowInk = cachedStatus?.lowInkMarkers?.isNotEmpty() == true

    ModernCard(
        borderColor = when (cachedOnline) {
            true -> StatusGreen.copy(alpha = 0.35f)
            false -> StatusRed.copy(alpha = 0.35f)
            null -> CardBorder
        },
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            PrinterSilhouetteArt(profile.silhouette, profile.brand, size = 50.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrandPill(profile.brand)
                    Text(
                        profile.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                val hostStr = profile.state.printerHost.ifBlank { stringResource(R.string.home_unconfigured_host) }
                val locTag = locationName?.let { "$it • " } ?: ""
                Text(
                    "$locTag$hostStr:${profile.state.printerPort}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cachedKind != PrinterKind.LASER && profile.state.printerHost.isNotBlank()) {
                    IdleStatusLine(profile)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val scheduleLabel = when {
                        cachedKind == PrinterKind.LASER -> stringResource(R.string.home_schedule_laser)
                        profile.state.autoPurgeEnabled -> stringResource(R.string.home_schedule_auto_days, profile.state.inactivityThresholdDays)
                        else -> stringResource(R.string.home_schedule_manual_days, profile.state.inactivityThresholdDays)
                    }
                    StatusBadge(
                        label = scheduleLabel,
                        color = if (cachedKind == PrinterKind.LASER) StatusAmber else AccentCyan,
                    )
                    when (cachedOnline) {
                        true -> StatusBadge(stringResource(R.string.badge_online), StatusGreen)
                        false -> StatusBadge(stringResource(R.string.badge_offline), StatusRed)
                        null -> Text(stringResource(R.string.home_tap_to_configure), fontSize = 11.sp, color = TextMuted)
                    }
                    if (hasLowInk) {
                        StatusBadge(
                            label = stringResource(if (cachedKind == PrinterKind.LASER) R.string.toner_low_badge else R.string.ink_low_badge),
                            color = StatusAmber,
                        )
                    }
                }
            }
            if (profile.state.printerHost.isNotBlank()) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !isBusy,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.refresh),
                        tint = AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextMuted)
        }
        if (inkMarkers.isNotEmpty()) {
            CompactInkStrip(markers = inkMarkers)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocationManagerSheet(
    locations: List<LocationGroup>,
    isPro: Boolean,
    initialEdit: LocationGroup?,
    detectedLan: DetectedLanInfo?,
    onRefreshLan: () -> Unit,
    onBindCurrentWifi: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreate: (name: String, ssid: String, iconKey: String) -> Unit,
    onUpdate: (id: String, name: String, ssid: String, iconKey: String) -> Unit,
    onDelete: (id: String) -> Unit,
    onRequestPro: () -> Unit,
) {
    var editing by remember(initialEdit) { mutableStateOf(initialEdit) }
    var creatingNew by remember(initialEdit) { mutableStateOf(false) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }

    var nameInput by remember(editing, creatingNew) { mutableStateOf(editing?.name ?: "") }
    var ssidInput by remember(editing, creatingNew) { mutableStateOf(editing?.wifiSsid ?: "") }
    var iconKey by remember(editing, creatingNew) { mutableStateOf(editing?.iconKey ?: "home") }

    LaunchedEffect(Unit) { onRefreshLan() }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardSurface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (editing != null || creatingNew) {
                val currentEdit = editing
                Text(
                    if (currentEdit != null) stringResource(R.string.home_edit_location) else stringResource(R.string.home_add_location),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                NgTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = stringResource(R.string.home_location_name_label),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Zero-GPS 1-tap automatic Wi-Fi recognition inside existing location
                if (currentEdit != null) {
                    val liveLoc = locations.firstOrNull { it.id == currentEdit.id } ?: currentEdit
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CardSurfaceAlt,
                        border = BorderStroke(1.dp, CardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val networkText = if (liveLoc.networkLabel.isNotBlank()) {
                                stringResource(R.string.wifi_bound_chip, liveLoc.networkLabel)
                            } else {
                                stringResource(R.string.wifi_unbound_hint)
                            }
                            Text(
                                networkText,
                                fontSize = 12.sp,
                                color = if (liveLoc.networkLabel.isNotBlank()) StatusGreen else TextMuted,
                            )
                            FilledTonalButton(
                                onClick = { onBindCurrentWifi(currentEdit.id) },
                                enabled = detectedLan != null,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(40.dp),
                            ) {
                                Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                val labelSuffix = detectedLan?.let { " (${it.label})" } ?: ""
                                Text("${stringResource(R.string.wifi_bind_current_btn)}$labelSuffix", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                            }
                        }
                    }
                }

                NgTextField(
                    value = ssidInput,
                    onValueChange = { ssidInput = it },
                    label = stringResource(R.string.home_location_ssid_label),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.home_location_icon_label), fontSize = 12.sp, color = TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val iconOpts = listOf(
                        "home" to R.string.loc_icon_home,
                        "work" to R.string.loc_icon_work,
                        "studio" to R.string.loc_icon_studio,
                        "lab" to R.string.loc_icon_lab,
                    )
                    iconOpts.forEach { (key, titleRes) ->
                        val active = iconKey == key
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) AccentCyan.copy(alpha = 0.2f) else CardSurfaceAlt,
                            border = BorderStroke(1.dp, if (active) AccentCyan else CardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { iconKey = key },
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(locationIconVector(key), contentDescription = null, tint = if (active) AccentCyan else TextMuted, modifier = Modifier.size(18.dp))
                                Text(stringResource(titleRes), fontSize = 11.sp, color = if (active) AccentCyan else TextPrimary, maxLines = 1)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { editing = null; creatingNew = false },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = {
                            if (currentEdit != null) {
                                onUpdate(currentEdit.id, nameInput, ssidInput, iconKey)
                            } else {
                                onCreate(nameInput, ssidInput, iconKey)
                            }
                        },
                        enabled = nameInput.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        Text(stringResource(R.string.save))
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.home_locations_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            if (!isPro && locations.isNotEmpty()) onRequestPro() else creatingNew = true
                        },
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.home_add_location))
                    }
                }

                locations.forEach { loc ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardSurfaceAlt)
                            .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(locationIconVector(loc.iconKey), contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(loc.name, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                val sub = when {
                                    loc.networkLabel.isNotBlank() -> stringResource(R.string.wifi_bound_chip, loc.networkLabel)
                                    loc.wifiSsid.isNotBlank() -> "SSID: ${loc.wifiSsid}"
                                    else -> stringResource(R.string.wifi_unbound_hint)
                                }
                                Text(sub, fontSize = 11.sp, color = if (loc.networkLabel.isNotBlank()) StatusGreen else TextMuted, maxLines = 2)
                            }
                            if (loc.networkFingerprint.isBlank() && detectedLan != null) {
                                IconButton(onClick = { onBindCurrentWifi(loc.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.Wifi, contentDescription = stringResource(R.string.wifi_bind_current_btn), tint = StatusGreen, modifier = Modifier.size(17.dp))
                                }
                            }
                            IconButton(onClick = { editing = loc }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit), tint = AccentCyan, modifier = Modifier.size(17.dp))
                            }
                            if (locations.size > 1) {
                                IconButton(onClick = { confirmDeleteId = loc.id }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = StatusRed, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                        if (confirmDeleteId == loc.id) {
                            Text(stringResource(R.string.home_delete_location_confirm, loc.name), fontSize = 12.sp, color = StatusAmber)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { confirmDeleteId = null }) {
                                    Text(stringResource(R.string.cancel), color = TextMuted)
                                }
                                Button(
                                    onClick = { onDelete(loc.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = TextPrimary),
                                ) {
                                    Text(stringResource(R.string.home_delete_location))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPrinterSheet(
    locationName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, host: String, port: Int, useTls: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("631") }
    var useTls by remember { mutableStateOf(true) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardSurface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.add_printer_title, locationName), style = MaterialTheme.typography.titleMedium)
            NgTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.add_printer_model_hint),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NgTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = stringResource(R.string.add_printer_ip_hint),
                    modifier = Modifier.weight(2.2f),
                )
                NgTextField(
                    value = port,
                    onValueChange = { port = it.filter { c -> c.isDigit() } },
                    label = stringResource(R.string.add_printer_port_hint),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.detail_ipps_tls), color = TextPrimary, modifier = Modifier.weight(1f))
                Switch(checked = useTls, onCheckedChange = { useTls = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(46.dp)) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = { onSave(name, host, port.toIntOrNull() ?: 631, useTls) },
                    enabled = host.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.save))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}


/** "Idle N days • next purge in M days": answers "is my printer protected?" at a glance. */
@Composable
private fun IdleStatusLine(profile: PrinterProfile) {
    val st = profile.state
    val last = listOf(
        st.lastMonoActivityIso, st.lastColorActivityIso, st.lastTotalActivityIso,
        st.lastMonoPurgeIso, st.lastColorPurgeIso,
    ).mapNotNull { iso -> iso?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() } }.maxOrNull() ?: return
    val idleDays = java.time.Duration.between(last, java.time.Instant.now()).toDays().toInt().coerceAtLeast(0)
    val threshold = st.inactivityThresholdDays
    val (text, color) = when {
        idleDays == 0 -> stringResource(R.string.home_idle_today) to StatusGreen
        idleDays >= threshold -> stringResource(R.string.home_idle_due, idleDays) to StatusAmber
        else -> stringResource(R.string.home_idle_days, idleDays, threshold - idleDays) to TextMuted
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}


/** What the app has done so far, so its value is visible without opening each printer. */
@Composable
private fun MaintenanceSummaryCard(ui: MainUiState) {
    val inkjets = ui.workspace.printers.filter { it.state.lastPrinterKind != PrinterKind.LASER }
    if (inkjets.isEmpty()) return
    val est = WorkspaceEngine.aggregateInkSavings(ui.workspace)
    val lastPurge = inkjets.flatMap { listOf(it.state.lastMonoPurgeIso, it.state.lastColorPurgeIso) }
        .mapNotNull { iso -> iso?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() } }
        .maxOrNull()
    ModernCard {
        Text(stringResource(R.string.home_summary_title), style = MaterialTheme.typography.titleSmall)
        if (est.microPurgesCount + est.surgicalCleansCount == 0 || lastPurge == null) {
            Text(stringResource(R.string.home_summary_never), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        } else {
            val date = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                .format(lastPurge.atZone(java.time.ZoneId.systemDefault()))
            Text(
                stringResource(
                    R.string.home_summary_body,
                    est.microPurgesCount + est.surgicalCleansCount,
                    String.format(java.util.Locale.getDefault(), "%.3f", est.usedMl),
                    date,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
            )
        }
    }
}
