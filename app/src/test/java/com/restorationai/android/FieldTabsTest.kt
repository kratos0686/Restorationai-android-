package com.restorationai.android

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.restorationai.android.ui.AppViewModel
import com.restorationai.android.ui.FieldTab
import com.restorationai.android.ui.RestorationAppMainView
import com.restorationai.android.ui.theme.RestorationAiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The phone app stays a field app: four tabs, and nothing invented when a job is started. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class FieldTabsTest {
    @get:Rule val rule = createComposeRule()

    private fun start(): AppViewModel {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent { RestorationAiTheme { RestorationAppMainView(vm) } }
        return vm
    }

    @Test
    fun onlyTheFourFieldTabs() {
        assertEquals(listOf("Jobs", "Camera", "Environment", "Assistant"), FieldTab.entries.map { it.title })
    }

    @Test
    fun everyTabOpensOnAJob() {
        val vm = start()
        rule.waitUntil(10_000) { vm.activeProject.value != null && vm.roomsList.value.isNotEmpty() }
        shot("jobs")
        rule.onNodeWithTag("tab_CAMERA").performClick()
        rule.onNodeWithText("Take photo").assertIsDisplayed()
        shot("camera")
        rule.onNodeWithTag("tab_ENVIRONMENT").performClick()
        rule.onNodeWithText("Air readings").assertIsDisplayed()
        shot("environment")
        rule.onNodeWithTag("tab_ASSISTANT").performClick()
        rule.onNodeWithText("Voice field log").assertIsDisplayed()
        rule.onNodeWithText("Write daily note").performClick()
        rule.waitUntil(10_000) { vm.generatedReport.value != null }
        shot("assistant")
    }

    @Test
    fun newJobTakesATypedAddressAndStartsWithNoRooms() {
        val vm = start()
        rule.waitUntil(10_000) { vm.activeProject.value != null }
        rule.onNodeWithTag("new_job").performClick()
        rule.onNodeWithText("Create").assertIsNotEnabled()
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("Unit 306")
        fields[1].performTextInput("100 Lake St, Seattle")
        rule.onNodeWithText("Create").performClick()
        rule.waitUntil(10_000) { vm.activeProject.value?.name == "Unit 306" }
        rule.waitForIdle()
        assertEquals("100 Lake St, Seattle", vm.activeProject.value?.address)
        assertTrue("no made-up rooms", vm.roomsList.value.isEmpty())
    }

    @Test
    fun cameraAsksForAJobFirst() {
        val vm = start()
        rule.waitUntil(10_000) { vm.activeProject.value != null }
        rule.runOnIdle { vm.clearActiveProject() }
        rule.onNodeWithTag("tab_CAMERA").performClick()
        rule.onNodeWithText("Open a job first").assertIsDisplayed()
        rule.onAllNodesWithText("Take photo").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage(filePath = "build/outputs/screens/$name.png")
}
