package com.studioham.icec.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studioham.icec.designsystem.resources.Res
import com.studioham.icec.designsystem.resources.ic_photo_large
import com.studioham.icec.designsystem.resources.ic_retry
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * Figma 340:294 (갤러리 LoadFailed): an icon, a title, one line and an optional [action], centered. The gallery's
 * permission, empty and failure states and the photo load failure of the editor screens use it (UX-058).
 */
@Composable
fun EmptyMessage(
    icon: DrawableResource,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) {
    Column(modifier.widthIn(max = ContentMaxWidth), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(icon), null)
        Spacer(Modifier.height(16.dp))
        BasicText(
            title,
            Modifier.semantics { heading() },
            style =
                TextStyle(
                    Color.White,
                    18.sp,
                    FontWeight.Bold,
                    fontFamily = Pretendard(),
                    letterSpacing = (-0.45).sp,
                    lineHeight = 27.sp,
                    textAlign = TextAlign.Center,
                ),
        )
        BasicText(
            body,
            style = TextStyle(IcecColors.MutedSlate, 14.sp, fontFamily = Pretendard(), lineHeight = 22.75.sp, textAlign = TextAlign.Center),
        )
        Spacer(Modifier.height(12.dp))
        action()
    }
}

/** Figma `CTA / Text Emphasis`: a lime text button, at least 48dp, with an optional [icon] and [trailing] icon. */
@Composable
fun TextAction(
    icon: DrawableResource?,
    label: String,
    modifier: Modifier = Modifier,
    trailing: DrawableResource? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Image(painterResource(icon), null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(IcecColors.NeonLime))
        BasicText(label, style = TextStyle(IcecColors.NeonLime, 14.sp, FontWeight.Medium, fontFamily = Pretendard(), lineHeight = 21.sp))
        if (trailing != null) Image(painterResource(trailing), null, Modifier.size(16.dp))
    }
}

@Preview
@Composable
private fun EmptyMessagePreview() {
    Column(Modifier.background(Color.Black).padding(24.dp)) {
        // Placeholder text: each screen passes its own string resources.
        EmptyMessage(Res.drawable.ic_photo_large, "Title", "One line of body text.") {
            TextAction(Res.drawable.ic_retry, "Action") {}
        }
    }
}
