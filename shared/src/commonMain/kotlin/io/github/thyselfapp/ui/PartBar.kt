package io.github.thyselfapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.unit.dp

private val SegmentShape = RoundedCornerShape(4.dp)

/**
 * Which of [total] parts this is: the first [part] of them are filled in, and [label] ("Question 2 of
 * 3") says it in words, on screen and to a screen reader.
 */
@Composable
fun PartBar(part: Int, total: Int, label: String, modifier: Modifier = Modifier) {
    val colors = Thyself.colors
    Column(
        modifier =
        modifier.clearAndSetSemantics {
            contentDescription = label
            progressBarRangeInfo =
                ProgressBarRangeInfo(
                    part.coerceIn(0, total).toFloat(),
                    0f..total.toFloat(),
                    (total - 1).coerceAtLeast(0),
                )
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { index ->
                val look = segmentLook(index < part)
                val fill = look.fill
                val outline = look.outline
                Box(
                    Modifier
                        .weight(1f)
                        .height(8.dp)
                        .then(if (fill != null) Modifier.background(colors[fill], SegmentShape) else Modifier)
                        .then(
                            if (outline !=
                                null
                            ) {
                                Modifier.outline(SegmentShape, colors[outline], 1.5.dp)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
        BasicText(label, style = Thyself.type.small.copy(color = colors.quiet), modifier = Modifier.padding(top = 8.dp))
    }
}
