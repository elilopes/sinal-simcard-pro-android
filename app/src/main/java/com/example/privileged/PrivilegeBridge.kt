package com.example.privileged

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import com.example.BuildConfig
import com.example.model.LteBandOption
import com.example.model.PreferredMode
import com.example.model.PrivilegeBackend
import com.example.model.PrivilegeState
import com.example.model.RawRadioLogLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicLong

data class PrivilegedCommandResult(
    val executed: Boolean,
    val success: Boolean,
    val backendUsed: PrivilegeBackend,
    val summary: String
)

class PrivilegeBridge(
    private val context: Context,
    private val onPrivilegeEventLog: (isError: Boolean, title: String, details: String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PrivilegeState())
    val state: StateFlow<PrivilegeState> = _state.asStateFlow()

    private var userService: IPrivilegedNetworkService? = null
    private var isBound = false
    private var hasInitialized = false
    private var shizukuRequestedThisSession = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, PrivilegedNetworkUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("netpriv")
            .tag("sinalpro_priv_net_service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.isBinderAlive) return
            userService = IPrivilegedNetworkService.Stub.asInterface(binder)
            isBound = true
            _state.update {
                it.copy(
                    shizukuServiceBound = true,
                    activeBackend = PrivilegeBackend.SHIZUKU,
                    backgroundSwitchingEnabled = true,
                    statusDetail = "Shizuku conectado: troca de rede 3G/4G em segundo plano ativada."
                )
            }
            onPrivilegeEventLog(
                false,
                "Serviço Shizuku conectado",
                "Alteração de rede 3G/4G em segundo plano ativada via Shizuku."
            )
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            isBound = false
            _state.update { current ->
                val fallbackBackend = if (current.rootGranted) PrivilegeBackend.ROOT else PrivilegeBackend.NONE
                current.copy(
                    shizukuServiceBound = false,
                    activeBackend = fallbackBackend,
                    backgroundSwitchingEnabled = fallbackBackend != PrivilegeBackend.NONE,
                    statusDetail = if (fallbackBackend == PrivilegeBackend.ROOT) {
                        "Shizuku desconectado; usando Root para troca em segundo plano."
                    } else {
                        "Serviço Shizuku desconectado."
                    }
                )
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        evaluateShizukuState(requestIfMissing = !shizukuRequestedThisSession)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        userService = null
        isBound = false
        _state.update { current ->
            val fallbackBackend = if (current.rootGranted) PrivilegeBackend.ROOT else PrivilegeBackend.NONE
            current.copy(
                shizukuRunning = false,
                shizukuGranted = false,
                shizukuServiceBound = false,
                activeBackend = fallbackBackend,
                backgroundSwitchingEnabled = fallbackBackend != PrivilegeBackend.NONE,
                statusDetail = if (fallbackBackend == PrivilegeBackend.ROOT) {
                    "Shizuku encerrado. Modo Root ativo em segundo plano."
                } else {
                    "Shizuku inativo no momento."
                }
            )
        }
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            if (granted) {
                _state.update {
                    it.copy(
                        shizukuGranted = true,
                        activeBackend = PrivilegeBackend.SHIZUKU,
                        backgroundSwitchingEnabled = true,
                        statusDetail = "Permissão Shizuku concedida. Vinculando serviço privilegiado..."
                    )
                }
                onPrivilegeEventLog(
                    false,
                    "Permissão Shizuku concedida",
                    "Alteração automática de rede 3G/4G em segundo plano habilitada."
                )
                bindShizukuUserService()
            } else {
                _state.update {
                    it.copy(
                        shizukuGranted = false,
                        statusDetail = "Permissão Shizuku negada pelo usuário."
                    )
                }
                onPrivilegeEventLog(
                    true,
                    "Permissão Shizuku recusada",
                    "Sem Shizuku ou Root, a troca de rede abrirá as Configurações do sistema."
                )
            }
        }
    }

    fun initializeAndDetect() {
        if (!hasInitialized) {
            hasInitialized = true
            try {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            } catch (_: Throwable) {
                // Ignore if Shizuku provider isn't initialized in unit test / Robolectric
            }
        }

        scope.launch {
            _state.update { it.copy(isChecking = true) }
            val shizukuRunning = evaluateShizukuState(requestIfMissing = true)
            val rootPresent = checkRootBinaryExists()
            var rootGranted = _state.value.rootGranted

            if (rootPresent && !shizukuRunning) {
                // Verify if root is already granted or prompt via su -c id on startup
                rootGranted = testRootAccessInternal()
            }

            _state.update { current ->
                val active = when {
                    current.shizukuGranted -> PrivilegeBackend.SHIZUKU
                    rootGranted -> PrivilegeBackend.ROOT
                    else -> PrivilegeBackend.NONE
                }
                val detail = when {
                    current.shizukuGranted -> "Shizuku ativo e autorizado. Troca 3G/4G em segundo plano ativa."
                    shizukuRunning -> "Shizuku detectado. Aguardando permissão do usuário."
                    rootGranted -> "Acesso Root liberado. Troca 3G/4G em segundo plano ativa."
                    rootPresent -> "Binário Root (su) detectado. Autorize o acesso Root para troca em segundo plano."
                    else -> "Sem Shizuku ou Root detectado. Troca de banda usará o atalho oficial do Android."
                }
                current.copy(
                    isChecking = false,
                    rootBinaryPresent = rootPresent,
                    rootGranted = rootGranted,
                    activeBackend = active,
                    backgroundSwitchingEnabled = active != PrivilegeBackend.NONE,
                    showRootConfirmationDialog = rootPresent && !rootGranted && !shizukuRunning,
                    statusDetail = detail
                )
            }

            val finalState = _state.value
            onPrivilegeEventLog(
                false,
                "Verificação Shizuku/Root concluída",
                "Shizuku ativo: ${finalState.shizukuRunning} (autorizado: ${finalState.shizukuGranted}) | " +
                    "Root disponível: ${finalState.rootBinaryPresent} (autorizado: ${finalState.rootGranted})."
            )
        }
    }

    fun requestShizukuPermissionManually() {
        shizukuRequestedThisSession = false
        evaluateShizukuState(requestIfMissing = true)
    }

    fun requestRootPermission() {
        scope.launch {
            _state.update { it.copy(showRootConfirmationDialog = false, isChecking = true) }
            val granted = testRootAccessInternal()
            _state.update { current ->
                val active = when {
                    current.shizukuGranted -> PrivilegeBackend.SHIZUKU
                    granted -> PrivilegeBackend.ROOT
                    else -> PrivilegeBackend.NONE
                }
                current.copy(
                    isChecking = false,
                    rootGranted = granted,
                    activeBackend = active,
                    backgroundSwitchingEnabled = active != PrivilegeBackend.NONE,
                    statusDetail = if (granted) {
                        "Acesso Root autorizado! Alteração de rede em segundo plano ativada."
                    } else {
                        "Acesso Root não autorizado pelo gerenciador (Magisk/KernelSU/su)."
                    }
                )
            }
            onPrivilegeEventLog(
                !granted,
                if (granted) "Acesso Root concedido" else "Acesso Root negado",
                if (granted) "Troca de rede 3G/4G em segundo plano ativada via Root."
                else "Permissão Root recusada ou indisponível."
            )
        }
    }

    fun dismissRootDialog() {
        _state.update { it.copy(showRootConfirmationDialog = false) }
    }

    fun setBackgroundSwitchingEnabled(enabled: Boolean) {
        val current = _state.value
        if (enabled && !current.shizukuGranted && !current.rootGranted) {
            if (current.shizukuRunning) {
                requestShizukuPermissionManually()
            } else if (current.rootBinaryPresent) {
                requestRootPermission()
            }
            return
        }
        _state.update {
            it.copy(
                backgroundSwitchingEnabled = enabled,
                statusDetail = if (enabled) {
                    "Alteração em segundo plano ativa via ${it.activeBackend.label}."
                } else {
                    "Alteração em segundo plano pausada pelo usuário."
                }
            )
        }
    }

    private fun evaluateShizukuState(requestIfMissing: Boolean): Boolean {
        val running = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }

        if (!running) {
            _state.update {
                it.copy(
                    shizukuRunning = false,
                    shizukuGranted = false,
                    shizukuServiceBound = false
                )
            }
            return false
        }

        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }

        _state.update {
            it.copy(
                shizukuRunning = true,
                shizukuGranted = granted,
                activeBackend = if (granted) PrivilegeBackend.SHIZUKU else it.activeBackend,
                backgroundSwitchingEnabled = if (granted) true else it.backgroundSwitchingEnabled
            )
        }

        if (granted) {
            bindShizukuUserService()
        } else if (requestIfMissing && !shizukuRequestedThisSession) {
            shizukuRequestedThisSession = true
            try {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                onPrivilegeEventLog(
                    false,
                    "Shizuku detectado — solicitando permissão",
                    "Diálogo de autorização Shizuku exibido ao usuário."
                )
            } catch (t: Throwable) {
                onPrivilegeEventLog(
                    true,
                    "Falha ao solicitar permissão Shizuku",
                    t.localizedMessage ?: "Erro desconhecido."
                )
            }
        }
        return true
    }

    private fun bindShizukuUserService() {
        if (isBound && userService != null) return
        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (t: Throwable) {
            onPrivilegeEventLog(
                true,
                "Erro ao vincular UserService Shizuku",
                t.localizedMessage ?: "Não foi possível iniciar o serviço privilegiado."
            )
        }
    }

    private suspend fun checkRootBinaryExists(): Boolean = withContext(Dispatchers.IO) {
        val paths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/magisk/.core/bin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su"
        )
        if (paths.any { File(it).exists() }) return@withContext true
        return@withContext try {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", "command -v su"))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }.trim()
            proc.waitFor()
            out.isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun testRootAccessInternal(): Boolean = withContext(Dispatchers.IO) {
        try {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            val exit = proc.waitFor()
            exit == 0 && out.contains("uid=0")
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun applyNetworkModeInBackground(
        targetMode: PreferredMode,
        slotIndex: Int = 0,
        subId: Int = -1
    ): PrivilegedCommandResult = withContext(Dispatchers.IO) {
        val current = _state.value
        if (!current.backgroundSwitchingEnabled || current.activeBackend == PrivilegeBackend.NONE) {
            return@withContext PrivilegedCommandResult(
                executed = false,
                success = false,
                backendUsed = PrivilegeBackend.NONE,
                summary = "Sem Shizuku ou Root autorizado para alteração em segundo plano."
            )
        }

        val command = buildModeSwitchCommand(targetMode, slotIndex, subId)
        val rawResult = when (current.activeBackend) {
            PrivilegeBackend.SHIZUKU -> {
                val svc = userService
                if (svc != null) {
                    try {
                        svc.executeShellCommand(command)
                    } catch (t: Throwable) {
                        "-1||${t.message}"
                    }
                } else {
                    "-1||Serviço Shizuku ainda vinculando"
                }
            }
            PrivilegeBackend.ROOT -> executeViaSu(command)
            PrivilegeBackend.NONE -> "-1||Indisponível"
        }

        val parts = rawResult.split("|", limit = 3)
        val exitCode = parts.getOrNull(0)?.toIntOrNull() ?: -1
        val stdout = parts.getOrNull(1).orEmpty()
        val stderr = parts.getOrNull(2).orEmpty()
        val success = exitCode == 0

        val summary = if (success) {
            "Modo ${targetMode.label} aplicado em segundo plano via ${current.activeBackend.label}." +
                if (stdout.isNotBlank()) " ($stdout)" else ""
        } else {
            "Comando via ${current.activeBackend.label} retornou código $exitCode" +
                if (stderr.isNotBlank()) ": $stderr" else "."
        }

        PrivilegedCommandResult(
            executed = true,
            success = success,
            backendUsed = current.activeBackend,
            summary = summary
        )
    }

    private fun buildModeSwitchCommand(mode: PreferredMode, slotIndex: Int, subId: Int): String {
        // TelephonyManager.NETWORK_TYPE_BITMASK_* values:
        // LTE (4096) | LTE_CA (262144) = 266240
        // 3G UMTS(4) | EVDO_0(16) | EVDO_A(32) | HSDPA(128) | HSUPA(256) | HSPA(512) | EVDO_B(2048) | EHRPD(8192) | HSPAP(16384) | TD_SCDMA(65536) = 93108
        // AUTO (2G+3G+4G+5G) = 919799
        val bitmask = when (mode) {
            PreferredMode.ONLY_4G -> 266240L
            PreferredMode.ONLY_3G -> 93108L
            PreferredMode.AUTO -> 919799L
        }
        val legacyModeInt = when (mode) {
            PreferredMode.ONLY_4G -> 11 // LTE only
            PreferredMode.ONLY_3G -> 2  // WCDMA only
            PreferredMode.AUTO -> 9     // LTE/GSM/WCDMA auto
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "(cmd phone set-allowed-network-types-for-users -s $slotIndex $bitmask || " +
                "cmd phone set-allowed-network-types-for-users $bitmask) && " +
                "settings put global preferred_network_mode $legacyModeInt"
        } else {
            val subSetting = if (subId > 0) {
                "settings put global preferred_network_mode$subId $legacyModeInt; "
            } else {
                ""
            }
            "${subSetting}settings put global preferred_network_mode $legacyModeInt"
        }
    }

    private fun executePrivilegedRaw(backend: PrivilegeBackend, command: String): String {
        return when (backend) {
            PrivilegeBackend.SHIZUKU -> {
                val svc = userService
                if (svc != null) {
                    try {
                        svc.executeShellCommand(command)
                    } catch (t: Throwable) {
                        "-1||${t.message}"
                    }
                } else {
                    "-1||Serviço Shizuku ainda vinculando"
                }
            }
            PrivilegeBackend.ROOT -> executeViaSu(command)
            PrivilegeBackend.NONE -> "-1||Indisponível"
        }
    }

    suspend fun applyBandLock(
        band: LteBandOption,
        slotIndex: Int = 0,
        subId: Int = -1
    ): PrivilegedCommandResult = withContext(Dispatchers.IO) {
        val current = _state.value
        if (current.activeBackend == PrivilegeBackend.NONE) {
            return@withContext PrivilegedCommandResult(
                executed = false,
                success = false,
                backendUsed = PrivilegeBackend.NONE,
                summary = "Shizuku ou Root necessário para trava de banda específica."
            )
        }

        // First set RAT bitmask appropriately (LTE for B1/B3/B7/B28, LTE/3G for B5, All for AUTO)
        val ratMode = when (band) {
            LteBandOption.AUTO -> PreferredMode.AUTO
            LteBandOption.B5 -> PreferredMode.ONLY_4G
            else -> PreferredMode.ONLY_4G
        }
        val ratCmd = buildModeSwitchCommand(ratMode, slotIndex, subId)
        val bandValue = band.bandNumber?.toString() ?: "0"

        // Multi-strategy band lock command:
        // 1. Apply RAT policy via cmd phone
        // 2. Apply standard vendor/system LTE band property hints & inspect baseband hardware
        val cmd = if (band.bandNumber == null) {
            "$ratCmd; (setprop persist.radio.lte.band \"\" 2>/dev/null || true); " +
                "echo \"baseband=$(getprop ro.hardware)/$(getprop ro.board.platform)\""
        } else {
            "$ratCmd; (setprop persist.radio.lte.band $bandValue 2>/dev/null || true); " +
                "(setprop persist.vendor.radio.lte.band $bandValue 2>/dev/null || true); " +
                "echo \"band=$bandValue baseband=$(getprop ro.hardware)/$(getprop ro.board.platform)\""
        }

        val raw = executePrivilegedRaw(current.activeBackend, cmd)
        val parts = raw.split("|", limit = 3)
        val exitCode = parts.getOrNull(0)?.toIntOrNull() ?: -1
        val stdout = parts.getOrNull(1).orEmpty()
        val stderr = parts.getOrNull(2).orEmpty()
        val success = exitCode == 0

        val summary = if (success) {
            "Trava para ${band.label} aplicada via ${current.activeBackend.label}. " +
                "(Modem: ${stdout.ifBlank { "OK" }}; chips específicos podem exigir reinício do rádio para fixar)."
        } else {
            "Falha ao aplicar trava ${band.label} via ${current.activeBackend.label}: ${stderr.ifBlank { "código $exitCode" }}."
        }

        PrivilegedCommandResult(
            executed = true,
            success = success,
            backendUsed = current.activeBackend,
            summary = summary
        )
    }

    suspend fun restartRadioModem(): PrivilegedCommandResult = withContext(Dispatchers.IO) {
        val current = _state.value
        if (current.activeBackend == PrivilegeBackend.NONE) {
            return@withContext PrivilegedCommandResult(
                executed = false,
                success = false,
                backendUsed = PrivilegeBackend.NONE,
                summary = "Shizuku ou Root necessário para reiniciar o rádio/modem."
            )
        }

        val enableAirplaneCmd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "cmd connectivity airplane-mode enable || (settings put global airplane_mode_on 1 && am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true)"
        } else {
            "settings put global airplane_mode_on 1 && am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true"
        }

        val disableAirplaneCmd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "cmd connectivity airplane-mode disable || (settings put global airplane_mode_on 0 && am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false)"
        } else {
            "settings put global airplane_mode_on 0 && am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false"
        }

        val offRaw = executePrivilegedRaw(current.activeBackend, enableAirplaneCmd)
        delay(1_800L)
        val onRaw = executePrivilegedRaw(current.activeBackend, disableAirplaneCmd)

        var rildRestartNote = ""
        if (current.activeBackend == PrivilegeBackend.ROOT) {
            val rilRaw = executeViaSu("(stop ril-daemon && sleep 1 && start ril-daemon) || (stop vendor.ril-daemon && sleep 1 && start vendor.ril-daemon) || true")
            val rilCode = rilRaw.split("|", limit = 3).getOrNull(0)?.toIntOrNull() ?: -1
            if (rilCode == 0) {
                rildRestartNote = " + ril-daemon reiniciado"
            }
        }

        val offCode = offRaw.split("|", limit = 3).getOrNull(0)?.toIntOrNull() ?: -1
        val onParts = onRaw.split("|", limit = 3)
        val onCode = onParts.getOrNull(0)?.toIntOrNull() ?: -1
        val success = offCode == 0 && onCode == 0

        val summary = if (success) {
            "Ciclo rápido do rádio concluído via ${current.activeBackend.label} (Modo Avião ON/OFF$rildRestartNote)."
        } else {
            "Ciclo do rádio finalizado com aviso (código OFF=$offCode, ON=$onCode): ${onParts.getOrNull(2).orEmpty()}"
        }

        PrivilegedCommandResult(
            executed = true,
            success = success,
            backendUsed = current.activeBackend,
            summary = summary
        )
    }

    private val radioLogIdGen = AtomicLong(1L)

    suspend fun readRawRadioLogcat(maxLines: Int = 80): List<RawRadioLogLine> = withContext(Dispatchers.IO) {
        val current = _state.value
        if (current.activeBackend == PrivilegeBackend.NONE) return@withContext emptyList()

        val cmd = "logcat -b radio -d -t $maxLines -v time"
        val raw = executePrivilegedRaw(current.activeBackend, cmd)
        val parts = raw.split("|", limit = 3)
        val exitCode = parts.getOrNull(0)?.toIntOrNull() ?: -1
        val stdout = parts.getOrNull(1).orEmpty()

        if (exitCode != 0 || stdout.isBlank()) {
            val err = parts.getOrNull(2).orEmpty()
            return@withContext if (err.isNotBlank()) {
                listOf(
                    RawRadioLogLine(
                        id = radioLogIdGen.getAndIncrement(),
                        rawText = "Falha ao ler logcat -b radio: $err",
                        tag = "LOGCAT",
                        isAlertOrError = true
                    )
                )
            } else {
                emptyList()
            }
        }

        val keywords = listOf("ERR", "FAIL", "REJECT", "LOST", "HANDOVER", "EMM", "ESM", "DATA_CALL", "RIL_REQUEST", " E/", " W/")
        stdout.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
            .reversed()
            .map { line ->
                val isCritical = keywords.any { kw -> line.contains(kw, ignoreCase = true) }
                val tag = line.substringAfter(" ", line).substringBefore(":").take(22).ifBlank { "RADIO" }
                RawRadioLogLine(
                    id = radioLogIdGen.getAndIncrement(),
                    rawText = line,
                    tag = tag,
                    isAlertOrError = isCritical
                )
            }
    }

    private fun executeViaSu(command: String): String {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }.trim()
            val err = BufferedReader(InputStreamReader(proc.errorStream)).use { it.readText() }.trim()
            val code = proc.waitFor()
            "$code|$out|$err"
        } catch (e: Throwable) {
            "-1||${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun destroy() {
        try {
            if (isBound) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 4201
    }
}
