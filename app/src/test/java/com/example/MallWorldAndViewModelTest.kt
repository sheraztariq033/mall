package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CosmeticCatalog
import com.example.data.MatchRole
import com.example.game.MallWorld
import com.example.ui.MainViewModel
import com.example.ui.MatchRecapData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MallWorldAndViewModelTest {

    @Test
    fun `world collision clamps coordinates inside mall perimeter`() {
        val (x, z) = MallWorld.resolveCollision(100f, -100f, radius = 0.5f)
        assertTrue(x <= MallWorld.HALF_SIZE - 0.5f + 0.01f)
        assertTrue(z >= -MallWorld.HALF_SIZE + 0.5f - 0.01f)
    }

    @Test
    fun `raycastWallDistance stops before outer boundary`() {
        val dist = MallWorld.raycastWallDistance(
            originX = 0f,
            originZ = 24f,
            dirX = 0f,
            dirZ = 1f,
            maxDist = 6f
        )
        assertTrue("Expected camera distance clamped near wall, got $dist", dist < 3f)
    }

    @Test
    fun `demo mode persists cosmetics, stats, and best score across ViewModel restarts`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("test_bootleg_demo_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val vm1 = MainViewModel(repository = null, isDemoMode = true, prefs = prefs)
        val initialBucks = vm1.profile.value.bucks
        val flamingo = CosmeticCatalog.byId("segway_flamingo")!!

        vm1.buyOrEquipCosmetic(flamingo)
        assertEquals("segway_flamingo", vm1.profile.value.equippedSegway)
        assertEquals(initialBucks - flamingo.priceBucks, vm1.profile.value.bucks)

        vm1.onMatchFinished(
            MatchRecapData(
                won = true,
                winnerLabel = "Clean extraction!",
                role = MatchRole.BOOTLEGGER,
                swapsDone = 2,
                jailbreaksDone = 1,
                arrestsDone = 0,
                bucksEarned = 500,
                rpDelta = 75,
                fakesMade = emptyList(),
                score = 1350,
                maxCombo = 3,
                matchGrade = "S+"
            )
        )
        assertTrue(vm1.lastRecap.value!!.isNewBestScore)
        assertEquals(1350, vm1.bestScore.value)

        // Create a fresh ViewModel using the same SharedPreferences
        val vm2 = MainViewModel(repository = null, isDemoMode = true, prefs = prefs)
        assertEquals("segway_flamingo", vm2.profile.value.equippedSegway)
        assertTrue("segway_flamingo" in vm2.profile.value.unlockedItems)
        assertEquals(1350, vm2.bestScore.value)
        assertEquals(vm1.profile.value.bucks, vm2.profile.value.bucks)
    }
}
