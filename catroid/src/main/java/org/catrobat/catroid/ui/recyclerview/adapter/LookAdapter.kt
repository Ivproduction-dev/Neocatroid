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
package org.catrobat.catroid.ui.recyclerview.adapter

import android.view.View
import org.catrobat.catroid.R
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.ui.recyclerview.viewholder.ExtendedViewHolder
import org.catrobat.catroid.utils.FileMetaDataExtractor
import java.util.Locale

class LookAdapter(items: List<LookData?>?) : ExtendedRVAdapter<LookData?>(items) {
    override fun getItemLayoutResource(): Int = R.layout.view_holder_look_card

    override fun onBindViewHolder(holder: ExtendedViewHolder, position: Int) {
        animateCardIn(holder, position)
        val item = items[position]
        holder.title.text = item?.name
        val thumbnail = try {
            item?.thumbnailBitmap
        } catch (e: Exception) {
            null
        }
        if (thumbnail != null) {
            holder.image.setImageBitmap(thumbnail)
        } else {
            holder.image.setImageResource(R.drawable.ic_placeholder)
        }
        if (showDetails) {
            val measure = try {
                item?.measure
            } catch (e: Exception) {
                null
            }
            val measureString = measure?.get(0).toString() + " x " + measure?.get(1)
            val context = holder.itemView.context
            holder.details.text = String.format(
                Locale.getDefault(),
                context.getString(R.string.look_details),
                measureString,
                FileMetaDataExtractor.getSizeAsString(item?.file, context)
            )
            holder.details.visibility = View.VISIBLE
        } else {
            holder.details.visibility = View.GONE
        }
        val spriteId = org.catrobat.catroid.ProjectManager.getInstance().currentSprite?.name.orEmpty()
        val lookName = item?.name.orEmpty()
        val density = holder.itemView.context.resources.displayMetrics.density
        val locker = if (lookName.isNotEmpty()) org.catrobat.catroid.collab.ScriptLockManager.lookLockerOf(spriteId, lookName) else null

        if (locker != null) {
            holder.itemView.alpha = 0.72f
            val color = org.catrobat.catroid.collab.PresenceColors.colorInt(locker.colorHue)
            holder.itemView.foreground = org.catrobat.catroid.collab.PresenceBorderDrawable(listOf(color), density)
        } else if (lookName.isNotEmpty() && org.catrobat.catroid.collab.ScriptLockManager.isLookHeldByMe(spriteId, lookName)) {
            holder.itemView.alpha = 1.0f
            val myColor = org.catrobat.catroid.collab.PresenceColors.colorInt(org.catrobat.catroid.collab.PresenceRenderer.myHue)
            holder.itemView.foreground = org.catrobat.catroid.collab.PresenceBorderDrawable(listOf(myColor), density)
        } else {
            holder.itemView.alpha = 1.0f
            if (holder.itemView.foreground is org.catrobat.catroid.collab.PresenceBorderDrawable) {
                holder.itemView.foreground = null
            }
        }
    }
}
