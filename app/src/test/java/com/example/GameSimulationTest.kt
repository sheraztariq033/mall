package com.example

import android.graphics.Color
import com.example.data.MallItemType
import com.example.data.MatchRole
import com.example.game.ActorState
import com.example.game.BrushStyle
import com.example.game.ContextActionType
import com.example.game.ForgeryBitmapHelper
import com.example.game.ForgerySticker
import com.example.game.ForgeryStroke
import com.example.game.GameSimulation
import com.example.game.MallWorld
import com.example.game.PickupType
import com.example.game.VaultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameSimulationTest {

    @Test
    fun `pause freezes simulation timer and movement`() {
        val sim = GameSimulation(MatchRole.BOOTLEGGER)
        sim.isPaused = true
        sim.moveInputY = -1f
        val startTime = sim.timeRemaining
        val startZ = sim.playerZ

        repeat(20) { sim.step(0.05f) }

        assertEquals(startTime, sim.timeRemaining, 0.0001f)
        assertEquals(startZ, sim.playerZ, 0.0001f)

        sim.isPaused = false
        repeat(10) { sim.step(0.05f) }
        assertTrue(sim.timeRemaining < startTime)
        assertTrue(sim.playerZ < startZ)
    }

    @Test
    fun `stamina drains while sprinting and recovers when walking`() {
        val sim = GameSimulation(MatchRole.BOOTLEGGER)
        sim.isSprinting = true
        sim.moveInputY = -1f

        repeat(40) { sim.step(0.05f) }
        assertTrue("Stamina should drain during sprint", sim.stamina < 60f)

        // Drain to exhaustion (~1.85s more from 48f at 26/s)
        repeat(42) { sim.step(0.05f) }
        assertTrue("Stamina should enter exhaustion", sim.staminaExhausted)
        assertFalse("Sprint should disengage on exhaustion", sim.isSprinting)

        // Stop moving and recover
        sim.moveInputY = 0f
        repeat(60) { sim.step(0.05f) }
        assertFalse("Exhaustion should clear after recovery", sim.staminaExhausted)
        assertTrue("Stamina should regenerate", sim.stamina > 50f)
    }

    @Test
    fun `full heist loop steal draw swap and extract awards score and particles`() {
        val sim = GameSimulation(MatchRole.BOOTLEGGER)
        val vault = sim.vaults.first()

        // Move next to vault and steal
        sim.playerX = vault.spot.x + 1.6f
        sim.playerZ = vault.spot.z
        sim.step(0.05f)
        assertEquals(ContextActionType.STEAL, sim.lastContext.type)

        sim.triggerAction()
        assertEquals(VaultState.STOLEN_EMPTY, vault.state)
        assertEquals(vault.spot.itemType, sim.carryingItem)
        assertTrue("Steal should award points", sim.score > 0)
        assertTrue("Steal should spawn particles", sim.particles.any { it.active })

        // Move to fitting room and draw fake
        val fit = MallWorld.fittingRooms.first()
        sim.playerX = fit.x
        sim.playerZ = fit.z
        sim.step(0.05f)
        assertEquals(ContextActionType.DRAW_FAKE, sim.lastContext.type)

        sim.triggerAction()
        assertEquals(ActorState.DRAWING, sim.playerState)
        assertNotNull(sim.pendingForgeryFor)

        val fake = ForgeryBitmapHelper.renderForgery(
            vault.spot.itemType,
            listOf(
                ForgeryStroke(
                    listOf(0.2f to 0.3f, 0.5f to 0.5f, 0.8f to 0.6f),
                    Color.parseColor("#2CE5A7"),
                    0.05f,
                    BrushStyle.NEON
                )
            ),
            listOf(ForgerySticker("👑", 0.5f, 0.5f))
        )
        sim.submitForgery(fake)
        assertEquals(ActorState.ROAMING, sim.playerState)
        assertNotNull(sim.carryingFake)

        // Verify player CANNOT extract before swapping the fake
        val exitGate = MallWorld.exitGates.first()
        sim.playerX = exitGate.x
        sim.playerZ = exitGate.z
        sim.step(0.05f)
        assertFalse(
            "Should not extract before swapping a vault",
            sim.lastContext.type == ContextActionType.EXTRACT
        )

        // Return to vault and swap fake
        sim.playerX = vault.spot.x + 1.6f
        sim.playerZ = vault.spot.z
        sim.step(0.05f)
        assertEquals(ContextActionType.SWAP_FAKE, sim.lastContext.type)

        val scoreBeforeSwap = sim.score
        sim.triggerAction()
        assertEquals(VaultState.SWAPPED, vault.state)
        assertEquals(1, sim.swapsByPlayer)
        assertEquals(1, sim.comboCount)
        assertTrue(sim.score > scoreBeforeSwap)

        // Now extract at exit gate
        sim.playerX = exitGate.x
        sim.playerZ = exitGate.z
        sim.step(0.05f)
        assertEquals(ContextActionType.EXTRACT, sim.lastContext.type)

        sim.triggerAction()
        assertTrue(sim.matchFinished)
        assertTrue(sim.playerWon)
    }

    @Test
    fun `powerup pickup refills stamina and grants buff`() {
        val sim = GameSimulation(MatchRole.BOOTLEGGER)
        val espresso = sim.pickups.first { it.type == PickupType.ESPRESSO_BOOST }
        sim.stamina = 20f
        sim.playerX = espresso.x
        sim.playerZ = espresso.z

        sim.step(0.05f)

        assertFalse("Pickup should be consumed", espresso.active)
        assertEquals(100f, sim.stamina, 0.01f)
        assertTrue("Speed boost timer should be active", sim.speedBoostTimer > 4f)
        assertTrue("Pickup should grant score", sim.score >= 60)
    }

    @Test
    fun `mall cop siren pulse activates boost and cooldown`() {
        val sim = GameSimulation(
            playerRole = MatchRole.MALL_COP,
            playerSegway = "segway_flamingo",
            playerArrestFx = "fx_confetti"
        )
        assertEquals(0f, sim.sirenCooldown, 0.01f)
        sim.triggerSirenPulse()
        assertTrue(sim.sirenBoostTimer > 3f)
        assertTrue(sim.sirenCooldown >= 9.9f)
        assertEquals(1.0f, sim.playerSegwayAccentRgb[0], 0.01f)
    }

    @Test
    fun `three wrong arrests trigger bootlegger lawsuit victory`() {
        val sim = GameSimulation(MatchRole.MALL_COP)
        sim.triggerPanicStampede(0f, 0f, "Wrong arrest 1")
        sim.triggerPanicStampede(0f, 0f, "Wrong arrest 2")
        assertFalse(sim.matchFinished)
        sim.triggerPanicStampede(0f, 0f, "Wrong arrest 3")
        assertTrue(sim.matchFinished)
        assertFalse(sim.playerWon)
    }
}
