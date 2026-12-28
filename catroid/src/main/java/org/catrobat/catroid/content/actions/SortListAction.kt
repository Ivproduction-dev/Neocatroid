package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.formulaeditor.UserList

class SortListAction : TemporalAction() {

    var userList: UserList? = null

    @JvmField
    var ascending = true

    override fun update(percent: Float) {
        val list = userList ?: return
        try {
            val order = if (ascending) {
                compareBy<Any?> { (it as? String)?.toDoubleOrNull() ?: (it as? Number)?.toDouble() ?: Double.MAX_VALUE }
            } else {
                compareByDescending<Any?> { (it as? String)?.toDoubleOrNull() ?: (it as? Number)?.toDouble() ?: -Double.MAX_VALUE }
            }
            list.sortItems(order)
        } catch (e: Exception) {
            return
        }
    }
}
