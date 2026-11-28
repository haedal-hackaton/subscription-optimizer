package com.example.suboptimizer

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay

@Composable
internal fun WalletMascot(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.wallet_intro_0), contentDescription = null, modifier = modifier)
}

@Composable
internal fun WalletReceiptLauncher(onClick: () -> Unit) {
    val colors = dashboardColors()
    val transition = rememberInfiniteTransition(label = "영수증 속 지갑")
    val peek by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(keyframes {
            durationMillis = 4800
            0f at 3120
            1f at 3650
            1f at 4320
            0f at 4800
        }),
        label = "지갑 움직임"
    )
    Box(
        Modifier.size(width = 64.dp, height = 68.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "도망가는 지갑 이스터에그 시작" }
    ) {
        Surface(
            modifier = Modifier.align(Alignment.CenterEnd).offset(x = (-6).dp)
                .size(width = 45.dp, height = 50.dp).rotate(11f),
            shape = RoundedCornerShape(6.dp),
            color = colors.tile,
            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.35f))
        ) {
            Box(Modifier.padding(5.dp).clearAndSetSemantics {}) {
                Text("– – –", Modifier.align(Alignment.TopCenter), color = colors.muted, fontSize = 10.sp)
                Text("₩", Modifier.align(Alignment.BottomEnd), color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        WalletMascot(
            Modifier.align(Alignment.CenterStart).size(46.dp).graphicsLayer {
                translationY = (2.dp.toPx() - 6.dp.toPx() * peek)
                rotationZ = -12f + 9f * peek
            }
        )
        Surface(
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-14).dp, y = 5.dp)
                .size(width = 11.dp, height = 18.dp).rotate(11f),
            shape = RoundedCornerShape(8.dp),
            color = Color.Transparent,
            border = BorderStroke(2.dp, colors.accent)
        ) {}
    }
}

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

// Catch effect from the UI preview (4cce570), in playback order.
private val walletCatchFrames = intArrayOf(
    R.drawable.wallet_catch_00,
    R.drawable.wallet_catch_01,
    R.drawable.wallet_catch_02,
    R.drawable.wallet_catch_03,
    R.drawable.wallet_catch_04,
    R.drawable.wallet_catch_05,
    R.drawable.wallet_catch_06,
    R.drawable.wallet_catch_07,
    R.drawable.wallet_catch_08,
    R.drawable.wallet_catch_09,
    R.drawable.wallet_catch_10,
    R.drawable.wallet_catch_11,
    R.drawable.wallet_catch_12,
    R.drawable.wallet_catch_13,
    R.drawable.wallet_catch_14
)

internal fun walletCatchFrameIndex(elapsedMillis: Long): Int? {
    if (elapsedMillis < 0L) return null
    return (elapsedMillis / 85L).takeIf { it < walletCatchFrames.size }?.toInt()
}

@Composable
internal fun WalletEasterEgg(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setDimAmount(0f) }

        val position = remember { Animatable(walletAtRest.position, Offset.VectorConverter) }
        var image by remember { mutableIntStateOf(walletAtRest.image) }
        var catchFrame by remember { mutableIntStateOf(0) }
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
                val start = withFrameMillis { it }
                while (true) {
                    catchFrame = withFrameMillis { walletCatchFrameIndex(it - start) } ?: break
                }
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

        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
            val walletWidth = minOf(maxWidth * (132f / 390f), maxHeight * 0.4f)
            val walletHeight = walletWidth * (110f / 132f)
            val travelX = maxWidth - walletWidth
            val travelY = maxHeight - walletHeight
            if (showSpeech && !caught) {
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
            val catchSize = walletWidth * (300f / 132f)
            val spriteWidth = if (caught) catchSize else walletWidth
            val spriteHeight = if (caught) catchSize else walletHeight
            val extraWidth = (spriteWidth - walletWidth) / 2f
            val extraHeight = (spriteHeight - walletHeight) / 2f
            val catchTarget = if (caught) Modifier else Modifier.clickable(
                role = Role.Button,
                onClickLabel = "지갑 잡기",
                interactionSource = null,
                indication = null,
                onClick = { caught = true }
            )
            Image(
                painterResource(if (caught) walletCatchFrames[catchFrame] else image),
                contentDescription = if (caught) null else "도망가는 지갑",
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (travelX * position.value.x - extraWidth).roundToPx(),
                            (travelY * position.value.y - extraHeight).roundToPx()
                        )
                    }
                    .size(spriteWidth, spriteHeight)
                    .then(catchTarget)
            )
        }
    }
}
