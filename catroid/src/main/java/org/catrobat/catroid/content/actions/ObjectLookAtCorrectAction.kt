package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity

class ObjectLookAtCorrectAction : TemporalAction() {
    var scope: Scope? = null
    var objectId: Formula? = null
    var xValue: Formula? = null
    var yValue: Formula? = null
    var zValue: Formula? = null

    override fun update(percent: Float) {
        val activeScope = scope ?: return
        val engine = StageActivity.getActiveStageListener()?.threeDManager ?: return
        val id = objectId?.interpretString(activeScope) ?: return
        if (id.isEmpty()) return
        engine.objectLookAtCorrect(
            id,
            xValue?.interpretFloat(activeScope) ?: return,
            yValue?.interpretFloat(activeScope) ?: return,
            zValue?.interpretFloat(activeScope) ?: return
        )
    }
}
