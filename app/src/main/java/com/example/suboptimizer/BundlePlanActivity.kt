package com.example.suboptimizer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.suboptimizer.ui.theme.SubOptimizerTheme

class BundlePlanActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SubOptimizerTheme { MobilePlanScreen(onBack = { finish() }) }
        }
    }
}
