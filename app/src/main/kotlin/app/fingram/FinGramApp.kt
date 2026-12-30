package app.fingram

import android.app.Application
import app.fingram.auto.Inbox
import app.fingram.auto.InboxDatabase
import app.fingram.data.FinanceDatabase
import app.fingram.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class FinGramApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val repository by lazy { Repository(this, FinanceDatabase.open(this).dao()) }
    val inbox by lazy { Inbox(this, InboxDatabase.open(this).dao()) }
}
