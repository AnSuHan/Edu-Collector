package com.glorygem.educollector

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glorygem.educollector.ui.EduApp
import com.glorygem.educollector.ui.startTargetOf
import com.glorygem.educollector.ui.theme.EduTheme
import com.glorygem.educollector.work.Notifier

class MainActivity : ComponentActivity() {
    /** 알림을 눌러 들어오면 해당 화면으로. */
    private var start by mutableStateOf(startTargetOf(null))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) start = startTargetOf(intent?.getStringExtra(Notifier.EXTRA_TAB))
        setContent {
            EduTheme { EduApp(start, onStartConsumed = { start = null }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start = startTargetOf(intent.getStringExtra(Notifier.EXTRA_TAB))
    }
}
