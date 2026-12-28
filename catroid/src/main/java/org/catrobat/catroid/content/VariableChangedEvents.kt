package org.catrobat.catroid.content

import org.catrobat.catroid.content.eventids.WhenVariableChangedEventId
import org.catrobat.catroid.formulaeditor.UserVariable

object VariableChangedEvents {
    @JvmStatic
    fun resolveVariable(variable: UserVariable?, scope: Scope?): UserVariable? {
        variable ?: return null
        scope ?: return variable
        val project = scope.project
        if (project != null && (
            project.userVariables.any { it === variable } ||
                project.multiplayerVariables.any { it === variable } ||
                project.sceneList.any { scene -> scene.sceneVariables.any { it === variable } } ||
                project.globalScene?.sceneVariables?.any { it === variable } == true
            )) {
            return variable
        }
        scope.sprite.getUserVariable(variable.name)?.let { return it }
        if (project != null) {
            val owner = scope.sprite.myOriginal ?: scope.sprite
            val scene = project.sceneList.firstOrNull { it.spriteList.contains(owner) }
                ?: project.globalScene?.takeIf { it.spriteList.contains(owner) }
            scene?.getSceneVariable(variable.name)?.let { return it }
            project.getUserVariable(variable.name)?.let { return it }
            project.getMultiplayerVariable(variable.name)?.let { return it }
        }
        return variable
    }

    fun fireIfChanged(scope: Scope?, variable: UserVariable?, previousValue: Any?) {
        scope ?: return
        variable ?: return
        if (variable.name == null || previousValue == variable.value) return
        val eventId = WhenVariableChangedEventId.forVariable(variable)
        val sprites = scope.project?.spriteListWithClones.orEmpty()
        for (sprite in sprites) {
            if (sprite.idToEventThreadMap?.containsKey(eventId) == true) {
                sprite.look.fire(EventWrapper(eventId, false))
            }
        }
        if (sprites.none { it === scope.sprite } && scope.sprite.idToEventThreadMap?.containsKey(eventId) == true) {
            scope.sprite.look.fire(EventWrapper(eventId, false))
        }
    }
}
