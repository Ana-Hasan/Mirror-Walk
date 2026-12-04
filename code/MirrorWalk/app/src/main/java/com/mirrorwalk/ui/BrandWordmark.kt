package com.mirrorwalk.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mirrorwalk.R
import com.mirrorwalk.ui.theme.MirrorWalkBrandFont

@Composable
fun MirrorWalkWordmark(
    label: String = "MirrorWalk",
    modifier: Modifier = Modifier,
    logoSize: Dp = 32.dp,
    fontSize: TextUnit = 21.sp,
    letterSpacing: TextUnit = 0.sp,
    color: Color = MaterialTheme.colorScheme.secondary
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.mirrorwalk_runner_logo),
            contentDescription = "MirrorWalk runner logo",
            modifier = Modifier.size(logoSize)
        )
        Text(
            text = label,
            color = color,
            fontFamily = MirrorWalkBrandFont,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = letterSpacing
        )
    }
}
