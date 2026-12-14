package com.huangder.lumibooks.ui.settings

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.huangder.lumibooks.R
import com.huangder.lumibooks.domain.model.EARLY_DONOR_NOTICE_ID
import com.huangder.lumibooks.domain.model.ReceivedNotice
import com.huangder.lumibooks.ui.theme.EBookReaderTheme
import com.huangder.lumibooks.ui.theme.MotionPreference
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w360dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoticeHistoryScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyHistoryAndRemoteNoticeCanBeOpenedAndClosedAndDonorNoticeIsHidden() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val title = "ReadFlow Release Note"
        val message = "Update notes for ReadFlow"
        val notices = mutableStateOf(emptyList<ReceivedNotice>())
        compose.setContent {
            EBookReaderTheme(appTheme = "lumi", motionPreference = MotionPreference.REDUCED) {
                NoticeHistoryScreen(notices.value, onBack = {})
            }
        }

        compose.onNodeWithText(context.getString(R.string.notice_history_empty)).assertIsDisplayed()
        compose.runOnIdle {
            notices.value = listOf(
                ReceivedNotice(EARLY_DONOR_NOTICE_ID, "Donor title", "Donor body", 2L),
                ReceivedNotice("remote-release", title, message, 1L)
            )
        }
        compose.onNodeWithText("Donor title").assertDoesNotExist()
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithText(context.getString(R.string.close)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.close)).performClick()
        compose.onNodeWithText(context.getString(R.string.close)).assertDoesNotExist()
        compose.onNodeWithTag("settings-toolbar").assertIsDisplayed()
        compose.onNodeWithText(title).assertIsDisplayed()
    }
}
