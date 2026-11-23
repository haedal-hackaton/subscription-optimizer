package com.example.suboptimizer

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay

internal class WalletTapTrigger {
    private var firstTapMillis = 0L
    private var tapCount = 0

    fun tap(nowMillis: Long): Boolean {
        if (tapCount == 0 || nowMillis - firstTapMillis > 2_000L) {
            firstTapMillis = nowMillis
            tapCount = 0
        }
        tapCount++
        if (tapCount < 3) return false
        reset()
        return true
    }

    fun reset() {
        tapCount = 0
    }
}

// Positions from the UI preview, relative to the area a 132 × 110 sprite can travel in.
private data class WalletPose(@field:DrawableRes val image: Int, val x: Int, val y: Int) {
    val position: Offset get() = Offset(x / (390f - 132f), y / (947f - 110f))
}

private val walletAtRest = WalletPose(R.drawable.wallet_intro_0, 129, 422)
private val walletRoute = listOf(
    WalletPose(R.drawable.wallet_run_0, 7, 45),
    WalletPose(R.drawable.wallet_run_1, 237, 724),
    WalletPose(R.drawable.wallet_run_2, 106, 218),
    WalletPose(R.drawable.wallet_run_3, 12, 816),
    WalletPose(R.drawable.wallet_run_0, 249, 296),
    WalletPose(R.drawable.wallet_run_1, 41, 528),
    WalletPose(R.drawable.wallet_run_2, 177, 10),
    WalletPose(R.drawable.wallet_run_3, 248, 831),
    WalletPose(R.drawable.wallet_run_0, 8, 341),
    WalletPose(R.drawable.wallet_run_1, 146, 662),
    WalletPose(R.drawable.wallet_run_2, 62, 99),
    WalletPose(R.drawable.wallet_run_3, 250, 479),
    WalletPose(R.drawable.wallet_run_0, 84, 788),
    WalletPose(R.drawable.wallet_run_1, 18, 187),
    WalletPose(R.drawable.wallet_run_2, 211, 605),
    WalletPose(R.drawable.wallet_run_3, 124, 360),
    WalletPose(R.drawable.wallet_run_0, 9, 677),
    WalletPose(R.drawable.wallet_run_1, 249, 112),
    WalletPose(R.drawable.wallet_run_2, 114, 555)
)
private val travelTimes = listOf(810, 630, 480, 720, 560)
private val pauseTimes = listOf(380L, 260L, 180L, 300L, 220L)

@Composable
internal fun WalletEasterEgg(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setDimAmount(0f) }

        val position = remember { Animatable(walletAtRest.position, Offset.VectorConverter) }
        val opacity = remember { Animatable(1f) }
        var image by remember { mutableIntStateOf(walletAtRest.image) }
        var showSpeech by remember { mutableStateOf(true) }
        var caught by remember { mutableStateOf(false) }
        val dismiss by rememberUpdatedState(onDismiss)

        LaunchedEffect(caught) {
            suspend fun moveTo(pose: WalletPose, durationMillis: Int, pauseMillis: Long) {
                image = pose.image
                position.animateTo(pose.position, tween(durationMillis))
                delay(pauseMillis)
            }

            if (caught) {
                showSpeech = false
                moveTo(walletAtRest, 420, 100)
                opacity.animateTo(0f, tween(300))
                dismiss()
            } else {
                delay(430)
                moveTo(WalletPose(R.drawable.wallet_intro_1, 124, 420), 90, 120)
                moveTo(WalletPose(R.drawable.wallet_intro_2, 133, 424), 90, 600)
                showSpeech = false
                while (true) {
                    walletRoute.forEachIndexed { index, pose ->
                        val timing = index % travelTimes.size
                        moveTo(pose, travelTimes[timing], pauseTimes[timing])
                    }
                }
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val walletWidth = minOf(maxWidth * (132f / 390f), maxHeight * 0.4f)
            val walletHeight = walletWidth * (110f / 132f)
            val travelX = maxWidth - walletWidth
            val travelY = maxHeight - walletHeight
            if (showSpeech) {
                val speechWidth = minOf(maxWidth * (282f / 390f), maxHeight)
                val speechHeight = speechWidth * (55f / 282f)
                val speechTop = (travelY * walletAtRest.position.y - speechHeight).coerceAtLeast(0.dp)
                Image(
                    painterResource(R.drawable.wallet_speech),
                    contentDescription = "또 결제야?! 나 이제 퇴사할래!",
                    modifier = Modifier
                        .offset(x = (maxWidth - speechWidth) / 2f, y = speechTop)
                        .size(speechWidth, speechHeight)
                )
            }
            Image(
                painterResource(image),
                contentDescription = "도망가는 지갑",
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (travelX * position.value.x).roundToPx(),
                            (travelY * position.value.y).roundToPx()
                        )
                    }
                    .size(walletWidth, walletHeight)
                    .graphicsLayer { alpha = opacity.value }
                    .clickable(
                        enabled = !caught,
                        role = Role.Button,
                        onClickLabel = "지갑 잡기",
                        interactionSource = null,
                        indication = null,
                        onClick = { caught = true }
                    )
            )
        }
    }
}
