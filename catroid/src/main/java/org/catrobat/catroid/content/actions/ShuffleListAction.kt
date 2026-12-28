package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.formulaeditor.UserList

class ShuffleListAction : TemporalAction() {

    var userList: UserList? = null

    override fun update(percent: Float) {
        userList?.shuffleItems()
    }
}
