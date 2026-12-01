package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.DEFAULT_GAME_URL
import com.example.data.SessionPreferencesRepository
import com.example.data.formatTickRate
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
  fun `governor script contains websocket watchdog full ipc freeze and native keep alive pump`() {
    val script = BrowserGovernorScript.buildDocumentStartScript(
      slotIndex = 3,
      tickIntervalMs = 30_000L,
      resolutionScale = 0.50f,
      skipDraw = true,
      fullIpcFreeze = true,
      isBackground = true,
      headlessDetached = false,
      coalesceTimers = false,
      silentAudioAnchor = true,
      muted = true,
      spoofVisibility = true,
      fallbackViewportWidth = 412,
      fallbackViewportHeight = 892
    )
    assertTrue(script.contains("slotId: 3"))
    assertTrue(script.contains("tickIntervalMs: 30000"))
    assertTrue(script.contains("window.WebSocket"))
    assertTrue(script.contains("uniformMatrix4fv"))
    assertTrue(script.contains("__sdNativeKeepAlivePump"))
    assertTrue(script.contains("ensureSilentAudioAnchor"))
    assertEquals("0 FPS (30s)", formatTickRate(30_000L))
    assertEquals("0.2 FPS", formatTickRate(5_000L))
    assertEquals("0.1 FPS", formatTickRate(10_000L))
  }
}
