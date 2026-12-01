package com.marrdev.gymcoachai

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import kotlin.concurrent.thread

/**
 * Carga y muestra el anuncio recompensado de AdMob.
 *
 * El anuncio NO da los mensajes por sí mismo: se envía el uid de Firebase como `user_id` de la verificación
 * del lado del servidor (SSV) y es AdMob quien avisa al Worker (`/ssv`), que valida la firma y suma los mensajes.
 * Así una app modificada no puede regalarse mensajes.
 */
class RewardedAdManager(private val appContext: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var ad: RewardedAd? = null
    private var loading = false
    private var initStarted = false
    private var failures = 0

    /** Hay un anuncio cargado y listo para mostrarse. */
    var ready by mutableStateOf(false); private set
    var lastError by mutableStateOf<String?>(null); private set

    /** Inicializa el SDK (en segundo plano, como recomienda Google) y precarga el primer anuncio. */
    fun init() {
        if (initStarted) return
        initStarted = true
        thread(name = "admob-init") {
            MobileAds.initialize(appContext) { main.post { load() } }
        }
    }

    fun load() {
        if (loading || ad != null || !initStarted) return
        loading = true
        RewardedAd.load(
            appContext, BuildConfig.ADMOB_REWARDED_ID, AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(loaded: RewardedAd) {
                    ad = loaded; loading = false; failures = 0; ready = true; lastError = null
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    ad = null; loading = false; ready = false; lastError = error.message
                    // Sin anuncios disponibles o sin red: reintenta con calma (máx. 3 veces seguidas).
                    if (++failures <= 3) main.postDelayed({ load() }, 30_000L * failures)
                }
            },
        )
    }

    /**
     * Muestra el anuncio. [onRewarded] se llama cuando el usuario lo vio completo (el servidor lo confirma aparte);
     * [onClosed] siempre al cerrarse o si falló al mostrarse.
     */
    fun show(activity: Activity, userId: String, onRewarded: () -> Unit, onClosed: () -> Unit) {
        val current = ad ?: run { load(); onClosed(); return }
        current.setServerSideVerificationOptions(ServerSideVerificationOptions.Builder().setUserId(userId).build())
        current.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                ad = null; ready = false; onClosed(); load()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                ad = null; ready = false; lastError = error.message; onClosed(); load()
            }
        }
        current.show(activity) { _ -> onRewarded() }
    }
}
