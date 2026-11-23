package com.example.suboptimizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val CatalogService.categoryLabel: String
    get() = when (this) {
        CatalogService.NETFLIX, CatalogService.YOUTUBE_PREMIUM, CatalogService.TVING -> "동영상 스트리밍"
        CatalogService.SPOTIFY -> "음악 스트리밍"
        CatalogService.COUPANG_WOW, CatalogService.NAVER_PLUS -> "쇼핑 멤버십"
        CatalogService.CHATGPT -> "AI 도구"
        CatalogService.MICROSOFT_365 -> "생산성 도구"
        CatalogService.MILLIE -> "전자책 구독"
        CatalogService.NAVER_MYBOX -> "클라우드 저장공간"
    }

@Composable
internal fun CatalogServiceBadge(service: CatalogService?, modifier: Modifier = Modifier) {
    val colors = dashboardColors()
    val background = when (service) {
        CatalogService.NETFLIX, CatalogService.SPOTIFY -> Color(0xFF141414)
        CatalogService.NAVER_PLUS -> Color(0xFF007A55)
        CatalogService.TVING -> Color(0xFFCA003E)
        CatalogService.CHATGPT -> Color(0xFF20594B)
        CatalogService.MILLIE -> Color(0xFFFFDA53)
        CatalogService.NAVER_MYBOX -> Color(0xFF05A674)
        CatalogService.COUPANG_WOW, CatalogService.MICROSOFT_365, CatalogService.YOUTUBE_PREMIUM -> Color(0xFFF4F6FB)
        null -> colors.tile
    }
    Box(
        modifier.background(background, RoundedCornerShape(11.dp)).clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        when (service) {
            CatalogService.NETFLIX -> BadgeText("N", Color(0xFFE50914), 22)
            CatalogService.NAVER_PLUS -> BadgeText("N+", Color.White, 19)
            CatalogService.TVING -> BadgeText("T", Color.White, 21)
            CatalogService.CHATGPT -> BadgeText("AI", Color.White, 17)
            CatalogService.MILLIE -> BadgeText("밀리", Color(0xFF201C0F), 14)
            CatalogService.NAVER_MYBOX -> BadgeText("MY", Color.White, 15)
            CatalogService.COUPANG_WOW -> BadgeText("WOW", Color(0xFF234C9E), 12)
            CatalogService.YOUTUBE_PREMIUM -> Canvas(Modifier.size(29.dp, 21.dp)) {
                drawRoundRect(Color(0xFFDC2626), cornerRadius = CornerRadius(size.height * 0.25f))
                val play = Path().apply {
                    moveTo(size.width * 0.42f, size.height * 0.26f)
                    lineTo(size.width * 0.69f, size.height * 0.5f)
                    lineTo(size.width * 0.42f, size.height * 0.74f)
                    close()
                }
                drawPath(play, Color.White)
            }
            CatalogService.SPOTIFY -> Canvas(Modifier.size(29.dp)) {
                drawCircle(Color(0xFF1ED760))
                repeat(3) { row ->
                    val y = size.height * (0.35f + row * 0.15f)
                    val wave = Path().apply {
                        moveTo(size.width * (0.19f + row * 0.025f), y)
                        quadraticTo(size.width * 0.5f, y - size.height * 0.14f, size.width * (0.82f - row * 0.04f), y + size.height * 0.09f)
                    }
                    drawPath(wave, background, style = Stroke(width = size.width * 0.055f, cap = StrokeCap.Round))
                }
            }
            CatalogService.MICROSOFT_365 -> Canvas(Modifier.size(24.dp)) {
                val square = size.width * 0.46f
                val step = size.width - square
                val tileColors = listOf(Color(0xFFF25022), Color(0xFF7FBA00), Color(0xFF00A4EF), Color(0xFFFFB900))
                tileColors.forEachIndexed { index, color ->
                    drawRect(color, topLeft = Offset(step * (index % 2), step * (index / 2)), size = Size(square, square))
                }
            }
            null -> DashboardIcon(DashboardGlyph.CARD, colors.accent)
        }
    }
}

@Composable
private fun BadgeText(mark: String, color: Color, fontSize: Int) {
    Text(mark, color = color, fontSize = fontSize.sp, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
}
