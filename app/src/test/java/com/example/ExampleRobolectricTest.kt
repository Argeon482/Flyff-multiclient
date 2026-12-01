package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.DEFAULT_GAME_URL
import com.example.data.SessionPreferencesRepository
import com.example.engine.BrowserGovernorScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Session Deck", appName)
  }

  @Test
  fun `normalize url defaults to flyff universe and prepends https`() {
    assertEquals(DEFAULT_GAME_URL, SessionPreferencesRepository.normalizeUrl("   "))
    assertEquals("https://universe.flyff.com/play", SessionPreferencesRepository.normalizeUrl("universe.flyff.com/play"))
    assertEquals("https://universe.flyff.com/play", SessionPreferencesRepository.normalizeUrl("https://universe.flyff.com/play"))
  }

  @Test
  fun `governor script contains fps cap and visibility spoof`() {
    val script = BrowserGovernorScript.buildDocumentStartScript(
      slotIndex = 3,
      targetFps = 1,
      resolutionScale = 0.35f,
      skipDraw = true,
      muted = true,
      spoofVisibility = true
    )
    assertTrue(script.contains("slotId: 3"))
    assertTrue(script.contains("targetFps: 1"))
    assertTrue(script.contains("visibilityState"))
    assertTrue(script.contains("drawElements"))
  }
}
