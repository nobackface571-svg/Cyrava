package fr.cyrava

import android.app.Application
import android.content.Context
import android.util.Log
import fr.cyrava.core.Rules
import fr.cyrava.data.DiagnosticsRepository
import fr.cyrava.data.LogRepository
import fr.cyrava.data.RulesRepository
import fr.cyrava.data.SettingsRepository
import fr.cyrava.service.Notifier
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CyravaApp : Application() {

    /** Portée longue durée pour les écritures (journal, réglages) lancées hors d'un écran. */
    val appScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            // Un plantage du processus arrêterait aussi le service d'accessibilité.
            CoroutineExceptionHandler { _, e -> Log.e(TAG, "Erreur ignorée dans une tâche de fond", e) },
    )

    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val journal: LogRepository by lazy { LogRepository(this, appScope) }
    val diagnostics: DiagnosticsRepository by lazy { DiagnosticsRepository(this) }

    /** Règles actives : livrées (assets/rules.json) ou importées et validées. */
    val rulesRepository: RulesRepository by lazy { RulesRepository(this) }

    val rules: Rules get() = rulesRepository.active.value.rules

    /** Travail du service depuis son démarrage (batterie, 27/11) : durées seulement, rien n'est enregistré. */
    val workMeter = fr.cyrava.core.WorkMeter()
    val workState = kotlinx.coroutines.flow.MutableStateFlow(workMeter.snapshot())

    fun recordWork(durationMs: Long, acted: Boolean) {
        workMeter.record(durationMs, acted)
        workState.value = workMeter.snapshot()
    }

    override fun onCreate() {
        // En premier : un plantage pendant le démarrage doit lui aussi être enregistré.
        CrashRecorder.install(this)
        super.onCreate()
        Notifier.createChannels(this)
        // Profil par défaut : Prudent pour une nouvelle installation, inchangé pour une existante.
        appScope.launch { settings.ensureDefaults() }
    }

    companion object {
        const val TAG = "CYRAVA"
    }
}

val Context.refusBot: CyravaApp get() = applicationContext as CyravaApp
