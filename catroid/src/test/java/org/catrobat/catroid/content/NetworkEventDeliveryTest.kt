package org.catrobat.catroid.content

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.actions.NetworkListeners
import org.catrobat.catroid.content.actions.NetworkPing
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.content.bricks.WhenTcpDisconnectedBrick
import org.catrobat.catroid.content.bricks.WhenTcpMessageBrick
import org.catrobat.catroid.content.bricks.WhenUdpMessageBrick
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.stage.StageListener
import org.catrobat.catroid.test.MockUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class NetworkEventDeliveryTest {
    private val originalApp: Application? = Gdx.app
    private val frames = LinkedBlockingQueue<Runnable>()
    private val sprites = mutableListOf<Sprite>()
    private lateinit var stage: StageListener
    private lateinit var project: Project

    @Before
    fun setUp() {
        project = Project(MockUtil.mockContextForProject(), "Network")
        ProjectManager.getInstance().currentProject = project
        stage = Mockito.mock(StageListener::class.java)
        Mockito.`when`(stage.spritesFromStage).thenReturn(sprites)
        Gdx.app = Mockito.mock(Application::class.java)
        Mockito.doAnswer {
            frames.add(it.arguments[0] as Runnable)
            null
        }.`when`(Gdx.app).postRunnable(Mockito.any(Runnable::class.java))
        NetworkEventDelivery.enterScene(stage, project, project.defaultScene)
    }

    @After
    fun tearDown() {
        NetworkEventDelivery.shutdown(stage)
        Gdx.app = originalApp
        ProjectManager.getInstance().resetProjectManager()
    }

    @Test
    fun cacheHitDoesNotReadSpritesAndChangingLaterScriptInvalidatesIt() {
        val sprite = Sprite("receiver")
        val old = WhenTcpMessageScript()
        sprite.addScript(WhenUdpMessageScript())
        sprite.addScript(old)
        sprites.add(sprite)
        val counted = object : AbstractList<Sprite>() {
            var reads = 0
            override val size: Int get() = sprites.size
            override fun get(index: Int): Sprite {
                reads++
                return sprites[index]
            }
        }
        fun listeners(version: Int) = NetworkEventDelivery.listeners(
            "tcp", counted, version, WhenTcpMessageScript::class.java
        )
        val initial = listeners(1)
        assertSame(old, initial.single().second)
        counted.reads = 0
        assertSame(initial, listeners(1))
        assertEquals(0, counted.reads)

        val replacement = WhenTcpMessageScript()
        sprite.removeScript(old)
        sprite.addScript(replacement)
        val updated = listeners(1)
        assertSame(replacement, updated.single().second)
        assertNotSame(updated, listeners(2))
        val second = Sprite("second").apply { addScript(WhenTcpMessageScript()) }
        val beforeResize = listeners(2)
        sprites.add(second)
        val resized = listeners(2)
        assertNotSame(beforeResize, resized)
        assertEquals(listOf(sprite, second), resized.map { it.first })
        val copy = NetworkEventDelivery.listeners("tcp", sprites.toList(), 2, WhenTcpMessageScript::class.java)
        assertNotSame(resized, copy)
    }

    @Test
    fun namedTcpUdpAndDisconnectRunOnFrameAndSerializeSharedVariableInArrivalOrder() {
        val sprite = Sprite("receiver")
        sprites.add(sprite)
        val variable = UserVariable("message", "initial")
        val tcp = WhenTcpMessageBrick("host").apply { setVariable(0, variable) }
        val udp = WhenUdpMessageBrick("0").apply { setVariable(0, variable) }
        val disconnect = WhenTcpDisconnectedBrick("host")
        sprite.addScript(tcp.script)
        sprite.addScript(udp.script)
        sprite.addScript(disconnect.script)
        LocalServer.fireTcpMessageEvent("skip", "other")
        UdpManager.fireUdpMessageEvent("skip", "127.0.0.1", 9000, "host")
        LocalServer.fireTcpMessageEvent("first", " host ")
        UdpManager.fireUdpMessageEvent("second", "127.0.0.1", 9000)
        LocalServer.fireTcpDisconnectedEvent("eof", "other")
        LocalServer.fireTcpDisconnectedEvent("eof", "host")

        val actions = sprite.look.actions
        assertEquals(0, actions.size)
        assertEquals(1, frames.size)
        frames.remove().run()
        assertEquals(2, actions.size)
        val first = actions[0] as ScriptSequenceAction
        assertSame(tcp.script, first.script)
        assertSame(disconnect.script, (actions[1] as ScriptSequenceAction).script)
        assertEquals("initial", variable.value)
        first.actions.first().act(0f)
        assertEquals("first", variable.value)
        first.actions.peek().act(0f)
        assertEquals(3, actions.size)
        val second = actions[2] as ScriptSequenceAction
        assertSame(udp.script, second.script)
        second.actions.first().act(0f)
        assertEquals("second", variable.value)
    }

    @Test
    fun burstKeepsOrderAcrossFramesAndReportsQueueOverflow() {
        val delivered = mutableListOf<Int>()
        repeat(513) { index ->
            NetworkEventDelivery.post("udp:burst", 600) { delivered.add(index) }
        }
        assertEquals(1, frames.size)
        frames.remove().run()
        assertEquals((0 until 64).toList(), delivered)
        assertEquals(1, frames.size)
        repeat(7) { frames.remove().run() }
        assertTrue(frames.isEmpty())
        assertEquals((0 until 512).toList(), delivered)
        assertEquals(1L, NetworkEventDelivery.droppedCount("udp:burst"))
    }

    @Test
    fun sceneSwitchDiscardsOldWorkAndDoesNotResetPerNodeLimit() {
        val delivered = mutableListOf<String>()
        NetworkEventDelivery.post("tcp:room", 1) { delivered.add("old") }
        val other = Scene("other", project)
        ProjectManager.getInstance().currentlyPlayingScene = other
        NetworkEventDelivery.enterScene(stage, project, other)
        NetworkEventDelivery.post("tcp:room", 1) { delivered.add("limited") }
        NetworkEventDelivery.post("udp:room") { delivered.add("new") }
        repeat(2) { frames.remove().run() }
        assertEquals(listOf("new"), delivered)
        assertEquals(1L, NetworkEventDelivery.droppedCount("tcp:room"))
        NetworkEventDelivery.post("udp:room") { delivered.add("stale project") }
        ProjectManager.getInstance().currentProject = Project()
        frames.remove().run()
        assertEquals(listOf("new"), delivered)
    }

    @Test
    fun previousStageCannotDeliverEventsOrShutDownItsReplacement() {
        val oldStage = stage
        val oldTcp = LocalServer.node(null)
        val oldUdp = UdpManager.node("peer")
        val oldToken = NetworkEventDelivery.current?.id
        stage = Mockito.mock(StageListener::class.java)
        NetworkEventDelivery.enterScene(stage, project, project.defaultScene)
        val currentTcp = LocalServer.node(null)
        assertNotSame(oldTcp, currentTcp)
        assertFalse(oldUdp.start(0))
        NetworkEventDelivery.shutdown(oldStage)
        assertSame(currentTcp, LocalServer.peek("0"))
        var calls = 0
        NetworkEventDelivery.post("tcp:", sceneId = oldToken) { calls++ }
        NetworkEventDelivery.post("tcp:") { calls++ }
        frames.remove().run()
        assertEquals(1, calls)
    }

    @Test
    fun listenerAppliesPackedValuesOnGameThreadAndCancellationInvalidatesPostedWrites() {
        val listeners = NetworkListeners()
        val vars = listOf(UserVariable("a", "initial"), UserVariable("b", "initial"))
        val messages = listOf("first\u0001second", "must not run")
        try {
            val task = checkNotNull(listeners.listen(null, vars, true, NetworkCursor(1, 0)) { gen, pos ->
                NetworkMessageBatch(gen, pos + 1, messages.getOrNull(pos.toInt()))
            })
            task.run()
            task.run()
            assertEquals(listOf("initial", "initial"), vars.map { it.value })
            frames.remove().run()
            task.run()
            assertTrue(frames.isEmpty())
            assertEquals(listOf("first", "second"), vars.map { it.value })
            val next = checkNotNull(listeners.listen(null, vars, false, NetworkCursor(1, 1)) { gen, pos ->
                NetworkMessageBatch(gen, pos + 1, messages.getOrNull(pos.toInt()))
            })
            next.run()
            listeners.stopAll()
            frames.remove().run()
            assertEquals(listOf("first", "second"), vars.map { it.value })
        } finally {
            listeners.stopAll()
        }
    }

    @Test
    fun cancelledPingDoesNotWriteAndResultBecomesVisibleBeforeScriptContinues() {
        val variable = UserVariable("ping", "pending")
        val old = NetworkPing(variable, true) { PingResult(true, 25) }
        val oldFrame = checkNotNull(frames.poll(5, TimeUnit.SECONDS))
        old.cancel()
        oldFrame.run()
        assertEquals("pending", variable.value)
        val next = NetworkPing(variable, true) { PingResult(true, 12) }
        val nextFrame = checkNotNull(frames.poll(5, TimeUnit.SECONDS))
        assertFalse(next.finished())
        nextFrame.run()
        assertEquals("12", variable.value)
        assertTrue(next.finished())
    }

    @Test
    fun shutdownClearsNodesRateLimitsCachedListenersAndPendingSequences() {
        val sprite = Sprite("receiver")
        sprites.add(sprite)
        val script = WhenTcpMessageScript()
        sprite.addScript(script)
        val cached = NetworkEventDelivery.listeners("tcp", sprites, 0, WhenTcpMessageScript::class.java)
        val variables = listOf(UserVariable("msg"))
        val first = ScriptSequenceAction(script)
        NetworkEventDelivery.enqueue(sprite, first, variables, "a", "tcp:")
        NetworkEventDelivery.enqueue(sprite, ScriptSequenceAction(script), variables, "b", "tcp:")
        val tcp = LocalServer.node(null)
        UdpManager.node("udp")
        assertTrue(NetworkEventDelivery.allowEvent("tcp:", 1))
        assertFalse(NetworkEventDelivery.allowEvent("tcp:", 1))
        assertEquals(1L, tcp.getDroppedEventCount())
        var detached = 0
        FirebaseSubscription().attach { detached++ }
        NetworkEventDelivery.shutdown(stage)
        NetworkEventDelivery.shutdown(stage)
        first.actions.peek().act(0f)
        assertEquals(1, sprite.look.actions.size)
        assertEquals(1, detached)
        assertNull(LocalServer.peek("0"))
        assertNull(UdpManager.peek("udp"))
        assertEquals(0L, NetworkEventDelivery.droppedCount("tcp:"))
        assertTrue(NetworkEventDelivery.allowEvent("tcp:", 1))
        assertNotSame(cached, NetworkEventDelivery.listeners("tcp", sprites, 0, WhenTcpMessageScript::class.java))
    }
}
