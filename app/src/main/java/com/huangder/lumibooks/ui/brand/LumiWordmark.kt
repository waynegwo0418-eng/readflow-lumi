package com.huangder.lumibooks.ui.brand

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.huangder.lumibooks.ui.animation.AppEasing

/** The brand wordmark shown across splash and welcome. Never translated. */
object LumiCodename {
    const val CURRENT = "ReadFlow"
}

private val TightLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

/**
 * Single crisp "ReadFlow" wordmark without overlapping layers.
 */
@Composable
fun LumiWordmark(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    animate: Boolean = true,
    codename: String = LumiCodename.CURRENT,
    /** Applied to the wordmark text, e.g. a shared-element key. */
    codenameModifier: Modifier = Modifier
) {
    val colors = lumiDawnColors()
    val motion = animate && lumiDawnMotion()
    val nameIn = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) {
        if (!motion) {
            nameIn.snapTo(1f)
            return@LaunchedEffect
        }
        nameIn.animateTo(1f, tween(760, easing = AppEasing.Smooth))
    }
    val nameSize = if (compact) 28.sp else 48.sp
    Column(
        modifier.clearAndSetSemantics { contentDescription = codename },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val n = nameIn.value
        Text(
            text = codename,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontWeight = FontWeight.Black,
                fontSize = nameSize,
                lineHeight = nameSize,
                letterSpacing = (-0.03f).em,
                color = colors.ink,
                lineHeightStyle = TightLines
            ),
            modifier = Modifier
                .then(codenameModifier)
                // Layer-only entrance (no relayout per frame): fade, rise and a slight settle in scale.
                .graphicsLayer {
                    alpha = n
                    translationY = (1f - n) * 10.dp.toPx()
                    val s = 1.04f - 0.04f * n
                    scaleX = s
                    scaleY = s
                }
        )
    }
}
