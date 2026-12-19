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

package org.catrobat.catroid.ui.recyclerview.dialog

import android.app.Activity
import android.app.Dialog
import android.content.ContentResolver
import android.content.DialogInterface
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.cast.CastManager
import org.catrobat.catroid.common.BrickValues
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.common.Constants.IMAGE_DIRECTORY_NAME
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.bricks.PlaceAtBrick
import org.catrobat.catroid.io.StorageOperations
import org.catrobat.catroid.merge.ImportProjectHelper
import org.catrobat.catroid.ui.SpriteActivity.EXTRA_ROTATION
import org.catrobat.catroid.ui.SpriteActivity.EXTRA_X_TRANSFORM
import org.catrobat.catroid.ui.SpriteActivity.EXTRA_Y_TRANSFORM
import org.catrobat.catroid.ui.SpriteActivity.REQUEST_CODE_VISUAL_PLACEMENT
import org.catrobat.catroid.ui.dialogs.CreateObjectNameDialog
import org.catrobat.catroid.ui.recyclerview.fragment.SpriteListFragment
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment
import org.catrobat.catroid.utils.Utils
import org.catrobat.catroid.visualplacement.VisualPlacementActivity
import java.io.File
import java.io.IOException

class NewSpriteDialogFragment(
    private val emptySprite: Boolean,
    private val lookDataName: String,
    private val lookFileName: String,
    private val contentResolver: ContentResolver?,
    private val uri: Uri?,
    private val currentFragment: Fragment,
    private val isObject: Boolean,
    private val importProjectHelper: ImportProjectHelper?
) : DialogFragment() {
    constructor(emptySprite: Boolean, lookDataName: String, currentFragment: Fragment) :
        this(emptySprite, lookDataName, "", null, null, currentFragment, false, null)

    private var sprite: Sprite? = null
    private var nameDialog: CreateObjectNameDialog? = null
    private var placementX: Int? = null
    private var placementY: Int? = null
    private var previousSprite: Sprite? = null
    private var placing = false

    companion object {
        val TAG: String = NewSpriteDialogFragment::class.java.simpleName
        private const val REQUEST_PLACE_BEFORE_CREATE = 4711
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val currentScene = ProjectManager.getInstance().currentlyEditedScene
        val dialog = CreateObjectNameDialog(
            context = requireContext(),
            initialName = lookDataName,
            existingNames = currentScene.spriteList.map { it.name },
            showVisualPlace = !emptySprite && hasVisibleImage(),
            emptyObject = emptySprite,
            onVisualPlace = { onVisualPlaceClicked() },
            onCreate = { name, placeVisually -> handleCreate(name, placeVisually, currentScene) },
            onCancelCreate = { handleCancel() }
        )
        nameDialog = dialog
        return dialog
    }

    private fun hasVisibleImage(): Boolean {
        if (isObject) return true
        val imageUri = uri ?: return false
        return try {
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bitmap = contentResolver?.openInputStream(imageUri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return true
            if (!bitmap.hasAlpha()) return true
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            pixels.any { (it ushr 24) != 0 }
        } catch (e: Exception) {
            Log.e(TAG, Log.getStackTraceString(e))
            true
        }
    }

    private fun onVisualPlaceClicked() {
        if (placing) return
        if (isObject) {
            nameDialog?.setVisualPlaceChecked(nameDialog?.isVisualPlaceChecked != true)
            return
        }
        placing = true
        try {
            val cacheDir = File(requireContext().cacheDir, "neo_object_place")
            cacheDir.mkdirs()
            val file = StorageOperations.copyUriToDir(contentResolver, uri, cacheDir, lookFileName)
            val tempSprite = Sprite(lookDataName)
            tempSprite.lookList.add(LookData(lookDataName, file))
            previousSprite = ProjectManager.getInstance().currentSprite
            ProjectManager.getInstance().currentSprite = tempSprite
            val intent = Intent(requireContext(), VisualPlacementActivity::class.java)
            intent.putExtra(EXTRA_X_TRANSFORM, placementX ?: BrickValues.X_POSITION)
            intent.putExtra(EXTRA_Y_TRANSFORM, placementY ?: BrickValues.Y_POSITION)
            intent.putExtra(EXTRA_ROTATION, 90f)
            startActivityForResult(intent, REQUEST_PLACE_BEFORE_CREATE)
        } catch (e: Exception) {
            placing = false
            Log.e(TAG, Log.getStackTraceString(e))
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PLACE_BEFORE_CREATE) return
        placing = false
        ProjectManager.getInstance().currentSprite = previousSprite
        previousSprite = null
        if (resultCode == Activity.RESULT_OK && data?.extras != null) {
            placementX = data.extras?.getInt(VisualPlacementActivity.X_COORDINATE_BUNDLE_ARGUMENT)
            placementY = data.extras?.getInt(VisualPlacementActivity.Y_COORDINATE_BUNDLE_ARGUMENT)
            nameDialog?.setVisualPlaceChecked(true)
        }
    }

    private fun handleCreate(name: String, placeVisually: Boolean, currentScene: Scene) {
        if (isObject) {
            sprite = importProjectHelper?.addObjectDataToNewSprite(null)
            sprite?.rename(name)
            currentScene.addSprite(sprite)
        } else {
            sprite = Sprite(name)
            currentScene.addSprite(sprite)
            if (!emptySprite) {
                addLookDataToSprite(currentScene, name)
            }
        }
        val created = sprite
        if (created != null && placementX != null && placementY != null) {
            val startScript = StartScript()
            created.prependScript(startScript)
            startScript.addBrick(PlaceAtBrick(placementX!!, placementY!!))
        }
        if (currentFragment is SpriteListFragment) {
            currentFragment.notifyDataSetChanged()
            currentFragment.animateSpriteAppearance(name)
        }
        if (placeVisually && placementX == null && isObject) {
            startVisualPlacementActivity()
        }
        if (showCastDialog()) {
            CastManager.getInstance().openDeviceSelectorOrDisconnectDialog(activity as? AppCompatActivity)
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        org.catrobat.catroid.collab.PresenceReporter.reportList()
    }

    private fun handleCancel() {
        try {
            if (Constants.MEDIA_LIBRARY_CACHE_DIRECTORY.exists()) {
                StorageOperations.deleteDir(Constants.MEDIA_LIBRARY_CACHE_DIRECTORY)
            }
            val placeCache = File(requireContext().cacheDir, "neo_object_place")
            if (placeCache.exists()) {
                StorageOperations.deleteDir(placeCache)
            }
        } catch (exception: IOException) {
            Log.e(TAG, Log.getStackTraceString(exception))
        }
    }

    private fun showCastDialog(): Boolean = SettingsFragment.isCastSharedPreferenceEnabled(activity) &&
        ProjectManager.getInstance().currentProject.isCastProject &&
        !CastManager.getInstance().isConnected

    private fun addLookDataToSprite(currentScene: Scene?, name: String?) {
        try {
            val imageDirectory = File(
                currentScene?.directory,
                IMAGE_DIRECTORY_NAME
            )
            val file = StorageOperations.copyUriToDir(
                contentResolver, uri,
                imageDirectory,
                lookFileName
            )
            Utils.removeExifData(imageDirectory, lookFileName)
            val lookData = LookData(name, file)
            if (lookData.imageMimeType == null) {
                imgFormatNotSupportedDialog()
                currentScene?.removeSprite(sprite)
            } else {
                sprite?.lookList?.add(lookData)
                lookData.collisionInformation.calculate()
            }
        } catch (e: IOException) {
            Log.e(TAG, Log.getStackTraceString(e))
        }
    }

    private fun startVisualPlacementActivity() {
        ProjectManager.getInstance().currentSprite = sprite
        val intent = Intent(requireContext(), VisualPlacementActivity::class.java)
        intent.putExtra(EXTRA_X_TRANSFORM, BrickValues.X_POSITION)
        intent.putExtra(EXTRA_Y_TRANSFORM, BrickValues.Y_POSITION)
        val initialDir = sprite?.look?.motionDirectionInUserInterfaceDimensionUnit ?: 90f
        intent.putExtra(EXTRA_ROTATION, initialDir)
        activity?.startActivityForResult(intent, REQUEST_CODE_VISUAL_PLACEMENT)
    }

    private fun imgFormatNotSupportedDialog() {
        val alertDialog = androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setMessage(getString(R.string.Image_format_not_supported))
            .setPositiveButton(getString(R.string.ok)) { dialog: DialogInterface, _ ->
                dialog.cancel()
            }
            .create()
        alertDialog.show()
    }
}
