package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun readAppNameFromContext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("LT PDF Reader", appName)
    }

    @Test
    fun dashboardRendersAllTabsAndToolsNavigationWorks() {
        composeRule.mainClock.advanceTimeBy(1000L)
        composeRule.waitForIdle()

        composeRule.waitUntil(5000L) {
            composeRule.onAllNodesWithTag("finish_folder_setup_button").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("nav_tools_tab").fetchSemanticsNodes().isNotEmpty()
        }

        if (composeRule.onAllNodesWithTag("finish_folder_setup_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("finish_folder_setup_button").performClick()
            composeRule.waitUntil(5000L) {
                composeRule.onAllNodesWithTag("nav_tools_tab").fetchSemanticsNodes().isNotEmpty()
            }
        }

        composeRule.onNodeWithText("LT PDF Reader").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tools_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("16 Complete Workspaces").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings & Performance").assertIsDisplayed()
    }
}
