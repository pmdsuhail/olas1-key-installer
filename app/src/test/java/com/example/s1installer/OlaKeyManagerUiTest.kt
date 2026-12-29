package com.example.s1installer

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class OlaKeyManagerUiTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun fullNavigationFlow_noTpms_noJargon_noConsoleOnHome_fiveTapPasswordGate() {
    composeRule.waitForIdle()

    // 1. Home screen loads cleanly with 3 tabs only (NO Console on home screen!)
    composeRule.onNodeWithText("Ola Key Manager").assertIsDisplayed()
    composeRule.onNode(hasContentDescription("Home")).assertIsDisplayed()
    composeRule.onNodeWithText("Health").assertIsDisplayed()
    composeRule.onNodeWithText("Apps").assertIsDisplayed()
    composeRule.onAllNodesWithText("Console", ignoreCase = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("TPMS", substring = true, ignoreCase = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("Tire Pressure", substring = true, ignoreCase = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("gRPC", substring = true, ignoreCase = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("bind-mount", substring = true, ignoreCase = true).assertCountEquals(0)
    composeRule.onNodeWithText("Ready to connect").assertIsDisplayed()
    composeRule.onNodeWithText("Connect Scooter").assertIsDisplayed()
    composeRule.onNodeWithText("Ola Key App").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("install_ola_key_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("open_ola_key_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("ola_screen_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Scooter Status").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Scooter Apps").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Version 1.1.0").assertIsDisplayed()

    // 1b. Sun/Moon dual-theme toggle flips between Daylight and Midnight Dark
    composeRule.onNodeWithContentDescription("Switch to dark mode").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithContentDescription("Switch to light mode").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithContentDescription("Switch to dark mode").assertIsDisplayed()

    // 2. Health tab -> verify no TPMS, 4 real sub-tabs, shareable summary card with Copy & Share
    composeRule.onNodeWithText("Health").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Check Scooter").assertIsDisplayed()
    composeRule.onNodeWithTag("health_top_share_button").assertIsDisplayed()
    composeRule.onNodeWithText("Refresh").assertIsDisplayed()
    composeRule.onAllNodesWithText("Tires PSI", substring = true, ignoreCase = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("TPMS", substring = true, ignoreCase = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("Motor").assertCountEquals(0)
    composeRule.onNodeWithText("Scooter Health Report").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("copy_health_report_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("share_health_report_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Battery Charge").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Live CAN Check").performScrollTo().assertIsDisplayed()

    // Sub-tab: Battery -> Real Battery Readings + Live CAN Check + Charging Estimator
    composeRule.onNode(hasText("Battery") and hasClickAction()).performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Real Battery Readings").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Charging Estimator").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Fast Charger").performScrollTo().performClick()
    composeRule.onNodeWithText("To 100%").performScrollTo().performClick()
    composeRule.waitForIdle()

    // Sub-tab: Checks -> 6 real checks + Not Available Yet note
    composeRule.onNodeWithText("Checks").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Scooter Checks").performScrollTo().assertIsDisplayed()
    composeRule.onAllNodesWithText("TPMS", substring = true, ignoreCase = true).assertCountEquals(0)
    composeRule.onNodeWithText("Memory & Storage").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Scooter Connection").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Bluetooth & Wi-Fi").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Not Available Yet").performScrollTo().assertIsDisplayed()

    // Sub-tab: Tools -> technical tools collapsed at bottom, no Open Console button
    composeRule.onNodeWithText("Tools").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Scooter Actions").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Scooter Settings").performScrollTo().assertIsDisplayed()
    composeRule.onAllNodesWithText("Open Console", ignoreCase = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("Apply Service Mode", ignoreCase = true).assertCountEquals(0)
    composeRule.onNodeWithText("More Info").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Apply Service Mode").performScrollTo().assertIsDisplayed()

    // 3. Apps tab -> plain English copy (no pm list jargon)
    composeRule.onNode(hasContentDescription("Apps")).performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Scooter Apps").assertIsDisplayed()
    composeRule.onNodeWithText("No scooter connected").assertIsDisplayed()
    composeRule.onAllNodesWithText("pm list", substring = true, ignoreCase = true).assertCountEquals(0)

    // 4. Return to Home and test 5-tap version gate -> password prompt -> Console -> Back
    composeRule.onNode(hasContentDescription("Home")).performClick()
    composeRule.waitForIdle()

    // 4 taps must NOT open password dialog
    repeat(4) {
      composeRule.onNodeWithTag("version_footer_trigger").performClick()
    }
    composeRule.waitForIdle()
    composeRule.onAllNodesWithText("Mechanic Mode").assertCountEquals(0)

    // 5th tap opens password dialog
    composeRule.onNodeWithTag("version_footer_trigger").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Mechanic Mode").assertIsDisplayed()

    // Wrong password rejected
    composeRule.onNode(hasSetTextAction()).performTextInput("wrong")
    composeRule.onNodeWithText("Unlock").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Wrong password").assertIsDisplayed()

    // Correct password unlocks hidden Console
    composeRule.onNode(hasSetTextAction()).performTextClearance()
    composeRule.onNode(hasSetTextAction()).performTextInput("admin")
    composeRule.onNodeWithText("Unlock").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Root Shell Console").assertIsDisplayed()
    composeRule.onNodeWithText("id -u").assertIsDisplayed()
    composeRule.onNodeWithText("Back").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    // Back returns to Home and hides Console again
    composeRule.onNodeWithText("Ready to connect").assertIsDisplayed()
    composeRule.onAllNodesWithText("Root Shell Console").assertCountEquals(0)
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xhdpi")
class CompactPhoneLayoutTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun compact360dpPhone_rendersAllTabsCleanly() {
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Ola Key Manager").assertIsDisplayed()
    composeRule.onNode(hasContentDescription("Home")).assertIsDisplayed()
    composeRule.onNodeWithText("Health").assertIsDisplayed()
    composeRule.onNodeWithText("Apps").assertIsDisplayed()
    composeRule.onNodeWithText("Connect Scooter").assertIsDisplayed()

    composeRule.onNodeWithText("Health").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Check Scooter").assertIsDisplayed()
    composeRule.onNodeWithTag("health_top_share_button").assertIsDisplayed()
    composeRule.onNodeWithText("Refresh").assertIsDisplayed()

    composeRule.onNode(hasContentDescription("Apps")).performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Scooter Apps").assertIsDisplayed()
  }
}
