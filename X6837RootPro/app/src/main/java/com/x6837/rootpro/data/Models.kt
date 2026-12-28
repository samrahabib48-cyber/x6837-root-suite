package com.x6837.rootpro.data

data class CpuCluster(
    val id: String,
    val labelAr: String,
    val policyPath: String,
    val currentFreqKhz: Long,
    val minFreqKhz: Long,
    val maxFreqKhz: Long,
    val hwMinFreqKhz: Long,
    val hwMaxFreqKhz: Long,
    val currentGovernor: String,
    val availableGovernors: List<String>,
    val availableFreqsKhz: List<Long>,
    val relatedCpus: String
)

data class GpuInfo(
    val name: String,
    val nodePath: String,
    val currentFreqHz: Long,
    val currentGovernor: String,
    val availableGovernors: List<String>,
    val supported: Boolean
)

data class IoInfo(
    val blockName: String,
    val schedulerPath: String,
    val readAheadPath: String,
    val currentScheduler: String,
    val availableSchedulers: List<String>,
    val readAheadKb: Int,
    val supported: Boolean
)

data class BatteryInfo(
    val level: Int,
    val tempC: Float,
    val voltageMv: Int,
    val currentMa: Int,
    val status: String,
    val health: String,
    val technology: String,
    val isCharging: Boolean,
    val bypassSupported: Boolean,
    val bypassNode: String?,
    val bypassValueOn: String,
    val bypassValueOff: String,
    val bypassEnabled: Boolean,
    val bypassHint: String
)

data class ThermalInfo(
    val runningServices: List<String>,
    val allDetectedServices: List<String>,
    val isThrottlingDisabled: Boolean
)

data class LayaInfo(
    val installed: Boolean,
    val running: Boolean,
    val pid: String,
    val binaryOrModule: String
)

data class VmInfo(
    val ramTotalMb: Long,
    val ramAvailableMb: Long,
    val zramTotalMb: Long,
    val zramUsedMb: Long,
    val zramAlgo: String,
    val swappiness: Int,
    val vfsCachePressure: Int,
    val dirtyRatio: Int,
    val dirtyBackgroundRatio: Int
)

data class NetworkInfo(
    val currentTcp: String,
    val availableTcp: List<String>,
    val privateDnsMode: String,
    val privateDnsSpecifier: String,
    val wifiScanAlwaysEnabled: Boolean
)

data class StorageInfo(
    val totalGb: Float,
    val freeGb: Float,
    val usedPercent: Int
)

data class BootPropsStatus(
    val verifiedBootState: String,
    val vbmetaDeviceState: String,
    val flashLocked: String,
    val warrantyBit: String,
    val productModel: String,
    val originalModelHint: String,
    val debuggable: String,
    val fingerprint: String
)

data class LogStatus(
    val bufferSize: String,
    val logPersist: String,
    val camApTag: String,
    val aegeanTag: String,
    val powerHalTag: String
)

data class MagiskModule(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val path: String,
    val enabled: Boolean,
    val markedRemove: Boolean,
    val hasAction: Boolean,
    val hasService: Boolean,
    val hasPostFsData: Boolean
)

data class AppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val isEnabled: Boolean
)

data class SystemSnapshot(
    val deviceModel: String = "-",
    val manufacturer: String = "-",
    val androidVersion: String = "-",
    val sdkInt: Int = 0,
    val kernelVersion: String = "-",
    val soc: String = "-",
    val uptime: String = "-",
    val cpuTempC: Float = 0f,
    val bootCount: String = "0",
    val cpuClusters: List<CpuCluster> = emptyList(),
    val gpu: GpuInfo = GpuInfo("GPU", "", 0, "-", emptyList(), false),
    val io: IoInfo = IoInfo("sda", "", "", "-", emptyList(), 128, false),
    val battery: BatteryInfo = BatteryInfo(0, 0f, 0, 0, "-", "-", "-", false, false, null, "1", "0", false, ""),
    val thermal: ThermalInfo = ThermalInfo(emptyList(), emptyList(), false),
    val laya: LayaInfo = LayaInfo(false, false, "", ""),
    val vm: VmInfo = VmInfo(0, 0, 0, 0, "-", 60, 100, 20, 10),
    val network: NetworkInfo = NetworkInfo("cubic", emptyList(), "opportunistic", "", true),
    val storage: StorageInfo = StorageInfo(0f, 0f, 0),
    val bootProps: BootPropsStatus = BootPropsStatus("-", "-", "-", "-", "-", "", "-", "-"),
    val logStatus: LogStatus = LogStatus("-", "-", "-", "-", "-"),
    val animWindow: String = "1.0",
    val animTransition: String = "1.0",
    val animDuration: String = "1.0",
    val bootScriptInstalled: Boolean = false,
    val bootScriptDisabled: Boolean = false,
    val toolboxExists: Boolean = false,
    val backupExists: Boolean = false
)

data class PropItem(
    val key: String,
    val value: String
)

enum class AppTab(val titleAr: String) {
    DASHBOARD("الرئيسية"),
    KERNEL("النواة"),
    PROPS("الخصائص"),
    MODULES("الوحدات"),
    TOOLS("الأدوات")
}
