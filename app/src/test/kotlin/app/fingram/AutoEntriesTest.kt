package app.fingram

import android.app.Notification
import android.os.Process
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import app.fingram.auto.InboxDatabase
import app.fingram.auto.PaymentListener
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Robolectric

/** From a notification reaching the listener to an approved entry. */
class AutoEntriesTest : AppTest() {
    private val app get() = rule.activity.application as FinGramApp
    private val listener by lazy { Robolectric.setupService(PaymentListener::class.java) }
    private var clock = System.currentTimeMillis()

    private fun post(packageName: String, title: String, text: String, at: Long = clock++) {
        val notification = Notification.Builder(app, "c").setContentTitle(title).setContentText(text).setWhen(at).build()
        @Suppress("DEPRECATION")
        listener.onNotificationPosted(
            StatusBarNotification(
                packageName, packageName, 1, null, Process.myUid(), 0, 0, notification,
                UserHandle.getUserHandleForUid(Process.myUid()), at,
            ),
        )
        Thread.sleep(300)
    }

    private fun reopen() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    @Test fun notificationsBecomeEntries() {
        val kaspi = "kz.kaspi.mobile"
        val wallet = "com.google.android.apps.walletnfcrel"
        waitText("Nothing here yet")

        // Off by default.
        post(kaspi, "Kaspi Gold", "Покупка: 1 111 ₸ EARLY Доступно: 100 000 ₸")
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithText("Automatic entries").performClick()
        rule.onNodeWithText("Find payments in notifications").performClick()
        waitText("Allow notification access")
        shot("auto")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Back").performClick()

        // One payment, reported by both apps, and once more when Android repeats the notification.
        post(wallet, "MAGNUM", "KZT 5,000.00 with Visa ••1234")
        post(kaspi, "Kaspi Gold", "Покупка: 5 000 ₸ MAGNUM Доступно: 95 000 ₸")
        post(kaspi, "Kaspi Gold", "Покупка: 5 000 ₸ MAGNUM Доступно: 95 000 ₸")
        // Not payments, or not an app that was chosen.
        post(kaspi, "Kaspi Gold", "Код:1234 Вы переводите 20 000KZT. НИКОМУ НЕ ГОВОРИТЕ КОД!")
        post("com.example.chat", "Mum", "Покупка: 9 000 ₸ X Доступно: 1 ₸")
        // Unknown wording.
        post(kaspi, "Kaspi Gold", "С вас удержано 700 ₸")
        post(wallet, "TESCO", "HUF 958.00 with Visa ••1234")
        waitText("3 payments to review")
        shot("banner")

        // Coming back to the app asks about them.
        reopen()
        waitText("Review payments")
        waitText("MAGNUM")
        shot("review")
        assertEquals(1, runBlocking { app.inboxTexts().count { "MAGNUM" in it } })

        // Nothing without an amount can be approved.
        click("Dismiss", 0)
        rule.onNodeWithText("Undo").performClick()
        waitText("TESCO")
        rule.onAllNodesWithText("Approve").onFirst().assertIsNotEnabled()
        click("Dismiss", 0)
        waitGone("TESCO")
        click("Dismiss", 0)
        waitGone("удержано")

        rule.onNodeWithText("📦 Other").performClick()
        rule.onNode(hasText("🛒 Groceries") and isSelectable()).performClick()
        waitText("🛒 Groceries")
        rule.onNodeWithText("Approve").performClick()
        waitText("Nothing to review")
        rule.onNodeWithContentDescription("Back").performClick()
        waitBalance("−5 000 ₸")
        assertEquals(emptyList<String>(), runBlocking { app.inboxTexts() })

        // The category is remembered, and Change opens the editor.
        post(kaspi, "Kaspi Gold", "Покупка: 300 ₸ MAGNUM Доступно: 94 700 ₸")
        waitText("1 payment to review")
        rule.onNodeWithText("1 payment to review").performClick()
        waitText("🛒 Groceries")
        rule.onNodeWithText("Change").performClick()
        rule.onNodeWithTag("amount").performTextReplacement("250")
        rule.onNodeWithText("Save").performClick()
        waitText("Nothing to review")
        rule.onNodeWithContentDescription("Back").performClick()
        waitBalance("−5 250 ₸")

        // A refund is linked to its purchase.
        post(kaspi, "Kaspi Gold", "Возврат суммы: 5 000 ₸ MAGNUM Доступно: 99 700 ₸")
        reopen()
        waitText("Will be saved as a refund")
        rule.onNodeWithText("Approve").performClick()
        waitText("Nothing to review")
        rule.onNodeWithContentDescription("Back").performClick()
        waitBalance("−250 ₸")
    }

    private fun click(text: String, index: Int) {
        rule.onAllNodesWithText(text)[index].performClick()
    }

    private suspend fun FinGramApp.inboxTexts(): List<String> =
        InboxDatabase.open(this).dao().since(0).map { it.text }.filter { it.isNotEmpty() }
}
