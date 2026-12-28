package org.catrobat.catroid.codeanalysis

import android.content.Context
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.content.bricks.*

class ThreedCompatibilityRule(private val context: Context) : AnalysisRule {
    private val currentBricks by lazy {
        val bricks = mutableListOf<Brick>()
        for (script in ProjectManager.getInstance().currentSprite?.scriptList.orEmpty()) {
            if (!script.isCommentedOut) script.addToFlatList(bricks)
        }
        bricks
    }

    private val firstPbr by lazy { currentBricks.indexOfFirst(::isPbrSwitch) }
    private val usesPbr by lazy {
        firstPbr >= 0 || ProjectManager.getInstance().currentProject?.sceneList.orEmpty().any { scene ->
            scene.spriteList.any { sprite ->
                sprite.scriptList.any scriptLoop@{ script ->
                    if (script.isCommentedOut) return@scriptLoop false
                    val bricks = mutableListOf<Brick>()
                    script.addToFlatList(bricks)
                    bricks.any(::isPbrSwitch)
                }
            }
        }
    }

    private fun isPbrSwitch(brick: Brick) = brick is EnablePbrRenderBrick && !CodeAnalyzer.isBrickCommented(brick)

    override fun analyze(brick: Brick): AnalysisResult? {
        when (brick) {
            is SetObjectColorBrick, is SetObjectTextureBrick, is SetAmbientLightBrick,
            is SetDirectionalLightBrick, is SetShaderCodeBrick, is SetShaderUniformFloatBrick,
            is SetShaderUniformVec3Brick -> if (usesPbr) {
                return AnalysisResult(Severity.WARNING, context.getString(R.string.analysis_3d_render_1_only))
            }
            is CreateCubeBrick, is CreateSphereBrick, is ThreedCreateCylinderBrick -> {
                if (firstPbr >= 0 && currentBricks.indexOf(brick) in 0 until firstPbr) {
                    return AnalysisResult(Severity.ERROR, context.getString(R.string.analysis_3d_primitive_before_pbr))
                }
            }
            is SetMaterialBrick, is SetPostProcessingNewBrick, is SetPostProcessingBrick,
            is SetShadowQualityBrick, is SetSkyboxBrick, is SetPointLightBrick, is SetSpotLightBrick,
            is SetDirectionalLight2Brick, is SetBackgroundLightBrick, is RemovePbrLightBrick,
            is SetTextureTilingBrick, is SetAnisotropicFilterBrick, is CreateParticlesBrick,
            is SetParticleEmissionBrick, is DeleteParticlesBrick -> if (!usesPbr) {
                return AnalysisResult(Severity.ERROR, context.getString(R.string.analysis_3d_render_2_only))
            }
        }

        return null
    }
}
