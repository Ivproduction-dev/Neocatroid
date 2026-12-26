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

package org.catrobat.catroid.ui

import org.catrobat.catroid.ui.animation.EditorMotion

import android.annotation.SuppressLint
import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentTransaction
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayout.OnTabSelectedListener
import com.google.android.material.tabs.TabLayout.Tab
import org.catrobat.catroid.BuildConfig
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.SpriteActivity.FRAGMENT_LOOKS
import org.catrobat.catroid.ui.SpriteActivity.FRAGMENT_SCRIPTS
import org.catrobat.catroid.ui.SpriteActivity.FRAGMENT_SOUNDS
import org.catrobat.catroid.ui.recyclerview.fragment.CatblocksScriptFragment
import org.catrobat.catroid.ui.recyclerview.fragment.CatblocksScriptFragment.Companion.TAG
import org.catrobat.catroid.ui.recyclerview.fragment.LookListFragment
import org.catrobat.catroid.ui.recyclerview.fragment.ScriptFragment
import org.catrobat.catroid.ui.recyclerview.fragment.SoundListFragment
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment
import kotlin.reflect.KFunction1

@SuppressWarnings("EmptyFunctionBlock")
private class SpriteActivityOnTabSelectedListener(val loadFragment: KFunction1<Int, Unit>) :
    OnTabSelectedListener {
    override fun onTabReselected(tab: Tab?) {}

    override fun onTabUnselected(tab: Tab?) {}

    override fun onTabSelected(tab: Tab?) {
        if (tab != null && EditorMotion.from(tab.view.context) == EditorMotion.OFF) {
            tab.view.rootView.findViewById<TabLayout>(R.id.tab_layout)?.setScrollPosition(tab.position, 0f, true)
        }
        animateTabIcon(tab)
        loadFragment(tab?.position ?: FRAGMENT_SCRIPTS)
    }

    private fun animateTabIcon(tab: Tab?) {
        val tabView = tab?.view ?: return
        val motion = EditorMotion.from(tabView.context)
        if (motion == EditorMotion.OFF) return
        for (index in 0 until tabView.childCount) {
            val child = tabView.getChildAt(index)
            if (child is ImageView) {
                child.animate().cancel()
                child.scaleX = 0.78f
                child.scaleY = 0.78f
                child.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(motion.duration(240))
                    .setInterpolator(OvershootInterpolator(2.2f))
                    .start()
            }
        }
    }
}

fun Activity?.removeTabLayout() {
    if (this is SpriteActivity) {
        val workspace = this.findViewById<View>(R.id.workspace_layout)
        if (workspace != null && workspace.visibility == View.VISIBLE) {
            return
        }

        val viewGroup = findViewById<ViewGroup>(R.id.activity_sprite) ?: return
        for (index in viewGroup.childCount - 1 downTo 0) {
            if (viewGroup.getChildAt(index).id == R.id.tab_layout) {
                viewGroup.removeViewAt(index)
            }
        }
    }
}

@SuppressLint("InflateParams")
fun Activity?.addTabLayout(selectedTabPosition: Int) {
    if (this is SpriteActivity) {
        val workspace = this.findViewById<View>(R.id.workspace_layout)
        if (workspace != null && workspace.visibility == View.VISIBLE) {
            return
        }

        val gv = findViewById<ViewGroup?>(R.id.activity_sprite) ?: return
        var existing: TabLayout? = null
        for (index in gv.childCount - 1 downTo 0) {
            val child = gv.getChildAt(index)
            if (child.id == R.id.tab_layout) {
                if (existing == null && child is TabLayout) {
                    existing = child
                } else {
                    gv.removeViewAt(index)
                }
            }
        }
        if (existing != null) {
            if (selectedTabPosition in FRAGMENT_SCRIPTS..FRAGMENT_SOUNDS &&
                existing.selectedTabPosition != selectedTabPosition
            ) {
                existing.getTabAt(selectedTabPosition)?.select()
            }
            return
        }

        val tabLayoutView = layoutInflater.inflate(R.layout.layout_tabs_sprite_activity, null)
        gv.addView(tabLayoutView, 1)
        val tabLayout = findViewById<TabLayout?>(R.id.tab_layout)
        tabLayout?.getTabAt(FRAGMENT_SCRIPTS)?.contentDescription =
            getString(R.string.neo_tab_scripts)
        tabLayout?.getTabAt(FRAGMENT_LOOKS)?.contentDescription =
            getString(R.string.neo_tab_looks)
        tabLayout?.getTabAt(FRAGMENT_SOUNDS)?.contentDescription =
            getString(R.string.neo_tab_sounds)
        tabLayout?.getTabAt(selectedTabPosition)?.select()
        tabLayout?.addOnTabSelectedListener(SpriteActivityOnTabSelectedListener(this::loadFragment))
    }
}

fun SpriteActivity.loadFragment(fragmentPosition: Int) {
    val fragmentTransaction: FragmentTransaction = supportFragmentManager.beginTransaction()
    if (unableToSelectNewFragmentFromCurrent(currentFragment)) {
        setTabSelection(currentFragment)
        return
    }
    org.catrobat.catroid.collab.PresenceReporter.reportTab(
        fragmentPosition, FRAGMENT_SCRIPTS, FRAGMENT_LOOKS, FRAGMENT_SOUNDS)

    val previousPosition = currentFragment.getTabPositionInSpriteActivity()
    val motion = EditorMotion.from(this)
    if (currentFragment.isFragmentWithTablayout() && previousPosition != fragmentPosition && motion != EditorMotion.OFF) {
        if (fragmentPosition > previousPosition) {
            fragmentTransaction.setCustomAnimations(
                R.anim.tab_enter_right, R.anim.tab_exit_left)
        } else {
            fragmentTransaction.setCustomAnimations(
                R.anim.tab_enter_left, R.anim.tab_exit_right)
        }
    }

    when (fragmentPosition) {
        FRAGMENT_SCRIPTS -> showScripts(fragmentTransaction)
        FRAGMENT_LOOKS -> fragmentTransaction.replace(
            R.id.fragment_container,
            LookListFragment(),
            LookListFragment.TAG
        )
        FRAGMENT_SOUNDS -> fragmentTransaction.replace(
            R.id.fragment_container,
            SoundListFragment(),
            SoundListFragment.TAG
        )
        else -> throw IllegalArgumentException("Invalid fragmentPosition in Activity.")
    }

    fragmentTransaction.commit()
}

private fun SpriteActivity.showScripts(fragmentTransaction: FragmentTransaction) {
    if (!BuildConfig.FEATURE_CATBLOCKS_ENABLED || !SettingsFragment.useCatBlocks(this)) {
        fragmentTransaction.replace(
            R.id.fragment_container, ScriptFragment(),
            ScriptFragment.TAG
        )
    } else {
        fragmentTransaction.replace(
            R.id.fragment_container,
            CatblocksScriptFragment(null),
            TAG
        )
    }
}

fun Fragment?.isFragmentWithTablayout() =
    this is ScriptFragment || this is LookListFragment || this is SoundListFragment

fun Fragment?.getTabPositionInSpriteActivity(): Int = when (this) {
    is ScriptFragment -> FRAGMENT_SCRIPTS
    is LookListFragment -> FRAGMENT_LOOKS
    is SoundListFragment -> FRAGMENT_SOUNDS
    else -> FRAGMENT_SCRIPTS
}

private fun unableToSelectNewFragmentFromCurrent(fragment: Fragment?) =
    fragment is ScriptFragment && fragment.isCurrentlyMoving

private fun SpriteActivity?.setTabSelection(fragment: Fragment?) {
    val tabLayout = this?.findViewById<TabLayout?>(R.id.tab_layout)
    tabLayout?.getTabAt(fragment.getTabPositionInSpriteActivity())?.select()
}
