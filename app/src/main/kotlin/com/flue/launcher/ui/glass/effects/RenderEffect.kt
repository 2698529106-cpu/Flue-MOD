package com.flue.launcher.ui.glass.effects

import androidx.compose.ui.graphics.RenderEffect
import com.flue.launcher.ui.glass.BackdropEffectScope
import com.flue.launcher.ui.glass.RuntimeShader
import com.flue.launcher.ui.glass.internal.RuntimeShaderEffect
import com.flue.launcher.ui.glass.internal.chain
import com.flue.launcher.ui.glass.isRenderEffectSupported
import com.flue.launcher.ui.glass.isRuntimeShaderSupported
import org.intellij.lang.annotations.Language
import kotlin.contracts.ExperimentalContracts



fun BackdropEffectScope.effect(effect: RenderEffect) {
    if (!isRenderEffectSupported()) return

    renderEffect = renderEffect.chain(effect)
}

@OptIn(ExperimentalContracts::class)
fun BackdropEffectScope.runtimeShaderEffect(
    key: String,
    @Language("AGSL") shaderString: String,
    uniformShaderName: String,
    block: RuntimeShader.() -> Unit
) {
    if (!isRuntimeShaderSupported()) return

    val effect =
        RuntimeShaderEffect(
            runtimeShader = obtainRuntimeShader(key, shaderString).apply(block),
            uniformShaderName = uniformShaderName
        )
    renderEffect = renderEffect.chain(effect)
}