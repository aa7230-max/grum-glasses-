package com.fersaiyan.cyanbridge.grum

import android.content.Context
import android.util.Log
import com.fersaiyan.cyanbridge.agent.LocalAgentPrefs
import com.fersaiyan.cyanbridge.localmodels.remote.RemoteOpenAiPrefs
import com.fersaiyan.cyanbridge.shared.ai.GrumAiChoice
import com.fersaiyan.cyanbridge.shared.glasses.GlassesAssistantMode
import com.fersaiyan.cyanbridge.shared.prefs.AssistantPrefs
import com.fersaiyan.cyanbridge.shared.prefs.get
import com.fersaiyan.cyanbridge.shared.prefs.set
import com.fersaiyan.cyanbridge.shared.settings.AgentProviderType

/**
 * 구름 안경: the home screen's three AI chips, applied to the engine's own routing.
 *
 * The engine decides a glasses question from two stored settings — [GlassesAssistantMode] and the custom provider —
 * and the 구름 server sits behind the Local provider's remote server ([RemoteOpenAiPrefs]). So a chip is not a new
 * backend: it selects one of the routes the engine already has ([GrumAiChoice] documents each one).
 *
 * - 구름이: custom provider, Local agent, remote server on (the 구름 server, model `grum`).
 * - 제미나이: phone assistant for a button question; Live goes straight to Gemini because [GrumLive] stops minting
 *   구름이 tokens when this choice is not 구름이.
 * - 스카이 기본: custom provider, Local agent, remote server **off**, so the on-device model answers.
 */
object GrumAiMode {
    private const val TAG = "GrumAiMode"

    fun choice(context: Context): GrumAiChoice = AssistantPrefs.GrumAi.choice[context]

    /** Records the tap and makes the engine follow it. */
    fun setChoice(context: Context, choice: GrumAiChoice) {
        AssistantPrefs.GrumAi.choice[context] = choice
        apply(context, choice)
        Log.i(TAG, "AI choice -> ${choice.wire}")
    }

    /** Makes the stored engine routing match [choice] (also run at startup, so an older install is corrected). */
    fun apply(context: Context, choice: GrumAiChoice = choice(context)) {
        when (choice) {
            GrumAiChoice.GRUM -> {
                LocalAgentPrefs.setGlassesAssistantMode(context, GlassesAssistantMode.CUSTOM_AI_PROVIDER)
                LocalAgentPrefs.setProviderType(context, AgentProviderType.LOCAL_AGENT)
                RemoteOpenAiPrefs.setEnabled(context, true)
            }

            GrumAiChoice.GEMINI -> {
                // Button questions are handed to the phone's assistant app (Gemini on a Samsung phone).
                LocalAgentPrefs.setGlassesAssistantMode(context, GlassesAssistantMode.PHONE_ASSISTANT)
                // Nothing in this mode should quietly answer as 구름이.
                RemoteOpenAiPrefs.setEnabled(context, false)
            }

            GrumAiChoice.SKY -> {
                LocalAgentPrefs.setGlassesAssistantMode(context, GlassesAssistantMode.CUSTOM_AI_PROVIDER)
                LocalAgentPrefs.setProviderType(context, AgentProviderType.LOCAL_AGENT)
                // Remote off = the Local provider runs the on-device model.
                RemoteOpenAiPrefs.setEnabled(context, false)
            }
        }
    }

    /** Live sessions talk to 구름이 only in the 구름이 choice. */
    fun liveUsesGrum(context: Context): Boolean = choice(context) == GrumAiChoice.GRUM
}
