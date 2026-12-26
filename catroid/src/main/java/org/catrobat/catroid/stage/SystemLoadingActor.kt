/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2024 The Catrobat Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 */

package org.catrobat.catroid.stage

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.scenes.scene2d.Actor
import kotlinx.coroutines.Job
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.io.ProjectPreload

class SystemLoadingActor(
    private val project: Project
) : Actor() {
    private var progress = 0f
    private val shapeRenderer = ShapeRenderer()
    private var font: BitmapFont = BitmapFont()
    private var loaded = false

    private var preload: ProjectPreload? = null
    private var loading: Job? = null

    init {
        val header = project.xmlHeader
        setSize(header.virtualScreenWidth.toFloat(), header.virtualScreenHeight.toFloat())
        setPosition(-header.virtualScreenWidth / 2f, -header.virtualScreenHeight / 2f)
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        if (loaded) return

        Gdx.gl.glClearColor(0f, 0f, 0f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        val wasDrawing = batch.isDrawing
        if (wasDrawing) {
            batch.end()
        }

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled)
        shapeRenderer.color = Color.DARK_GRAY
        val barW = width * 0.6f
        val barH = 20f
        val barX = (width - barW) / 2f + x
        val barY = height * 0.3f + y

        shapeRenderer.color = Color(0.2f, 0.2f, 0.2f, 1f)
        shapeRenderer.rect(barX, barY, barW, barH)

        shapeRenderer.color = Color(0f, 0.8f, 0f, 1f)
        shapeRenderer.rect(barX, barY, barW * progress, barH)
        shapeRenderer.end()

        batch.begin()
        font.color = Color.WHITE
        val text = "Loading..."
        val layout = com.badlogic.gdx.graphics.g2d.GlyphLayout(font, text)
        font.draw(batch, text, x + (width - layout.width) / 2f, barY + barH + 40f)

        font.color = Color.LIGHT_GRAY
        val pct = "${(progress * 100).toInt()}%"
        val pctLayout = com.badlogic.gdx.graphics.g2d.GlyphLayout(font, pct)
        font.draw(batch, pct, x + (width - pctLayout.width) / 2f, barY - 10f)

        if (!wasDrawing) {
            batch.end()
        }

        if (!loaded) {
            stepLoad()
        }
    }

    private fun stepLoad() {
        val assets = preload
        if (assets == null) {
            val snapshot = ProjectPreload(project)
            preload = snapshot
            loading = snapshot.start()
            progress = 0.2f
        } else {
            loaded = loading?.isCompleted == true
            progress = if (loaded) 1f else 0.2f + 0.7f * assets.progress
        }
    }

    fun isComplete(): Boolean = loaded

    fun dispose() {
        loading?.cancel()
        preload = null
        font.dispose()
        shapeRenderer.dispose()
    }
}
