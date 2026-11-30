package dev.izumi.appopsnext.presentation.diagnostics

import dev.izumi.appopsnext.appops.model.AppOpsReadState
import dev.izumi.appopsnext.model.DeviceSummary
import dev.izumi.appopsnext.privilege.WorkingMode
import dev.izumi.appopsnext.shizuku.model.PrivilegedServiceState
import dev.izumi.appopsnext.shizuku.model.ShizukuState

data class DiagnosticsUiState(
    val device: DeviceSummary,
    val workingMode: WorkingMode = WorkingMode.SHIZUKU,
    /** Shizuku mode only: the Shizuku API is served by Sui rather than the Shizuku app. */
    val isSui: Boolean = false,
    val shizukuState: ShizukuState = ShizukuState.Checking,
    val privilegedServiceState: PrivilegedServiceState =
        PrivilegedServiceState.Disconnected,
    val appOpsReadState: AppOpsReadState = AppOpsReadState.WaitingForBackend,
    val diagnosticReport: String = "",
    val diagnosticEventCount: Int = 0,
)
