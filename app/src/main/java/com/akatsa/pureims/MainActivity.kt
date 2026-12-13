package com.akatsa.pureims

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.akatsa.pureims.ui.MainScreen
import com.akatsa.pureims.ui.MainViewModel
import com.akatsa.pureims.ui.theme.PureIMSTheme

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by lazy {
        ViewModelProvider(this)[MainViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PureIMSTheme {
                MainScreen(mainViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The Wireless Debugging switch may have been toggled in Settings while away.
        mainViewModel.refreshDiag()
    }
}
