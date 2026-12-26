package org.catrobat.catroid.test.io

import kotlinx.coroutines.runBlocking
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.io.ProjectPreload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class ProjectPreloadTest {
    @Test
    fun sceneOnlyPreloadCanBeCancelledBeforeItStarts() = runBlocking {
        val sprite = mock(Sprite::class.java)
        val look = mock(LookData::class.java)
        `when`(sprite.lookList).thenReturn(listOf(look))
        val preload = ProjectPreload.forSprites(listOf(sprite))
        preload.cancel()
        val job = preload.start()
        job.join()
        assertTrue(job.isCancelled)
        assertSame(job, preload.start())
        verify(sprite, never()).soundList
        verify(sprite, never()).resetSprite()
        assertEquals(0f, preload.progress, 0f)
    }

    @Test
    fun keepsLiveWorldAndActorsAndChargesTheSameLookOnlyOnce() = runBlocking {
        val project = mock(Project::class.java)
        val active = mock(Scene::class.java)
        val saved = mock(Scene::class.java)
        val sprite = mock(Sprite::class.java)
        val first = mock(LookData::class.java)
        val second = mock(LookData::class.java)
        `when`(project.sceneList).thenReturn(listOf(active, saved))
        `when`(active.spriteList).thenReturn(listOf(sprite))
        `when`(saved.spriteList).thenReturn(listOf(sprite))
        `when`(sprite.lookList).thenReturn(listOf(first, second))
        `when`(sprite.soundList).thenReturn(emptyList())
        val caller = Thread.currentThread()
        `when`(first.preloadPixmap(128L)).thenAnswer {
            assertNotSame(caller, Thread.currentThread())
            96L
        }
        val preload = ProjectPreload(project, 128L)
        val job = preload.start()
        job.join()

        assertFalse(job.isCancelled)
        assertEquals(1f, preload.progress, 0f)
        verify(first).preloadPixmap(128L)
        verify(second).preloadPixmap(32L)
        verify(sprite, never()).resetSprite()
        for (scene in listOf(active, saved)) {
            verify(scene).physicsWorld
            verify(scene, never()).resetPhysicsWorld()
        }
    }
}
