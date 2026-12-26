/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.catrobat.catroid.content.actions

import org.catrobat.catroid.content.EventWrapper
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.eventids.EventId
import org.catrobat.catroid.content.eventids.SetLookEventId
import org.catrobat.catroid.stage.StageSprites

abstract class EventAction : AsynchronousAction() {
    protected abstract val receivingSprites: List<Sprite>
    private var event: EventWrapper? = null
    var wait = false

    override fun initialize() {
        val eventId = getEventId()
        val currentEvent = eventId?.let { EventWrapper(it, wait) }
        event = currentEvent
        if (currentEvent != null && eventId != null) {
            if (eventId is SetLookEventId && !Sprite.hasLookListener()) {
                return
            }
            val sprites = receivingSprites
            val targets = if (sprites is StageSprites) sprites.receiversFor(eventId) else sprites
            targets.forEach { sprite ->
                if (sprite.idToEventThreadMap?.containsKey(eventId) == true) {
                    sprite.look.fire(currentEvent)
                }
            }
        }
    }

    override fun isFinished() = event?.isWaitingForSprite() != true

    abstract fun getEventId(): EventId?
}
