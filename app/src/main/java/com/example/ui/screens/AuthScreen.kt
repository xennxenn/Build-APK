package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.CinemaActionButton
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSilver
import com.example.ui.theme.TheaterSnow

@Composable
fun AuthScreen(
  isSigningIn: Boolean,
  errorMessage: String?,
  isFirebaseConfigured: Boolean = true,
  onSignInClick: () -> Unit,
  onCancelSignIn: () -> Unit = {},
  onContinueLocalOnly: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val signInFocusRequester = remember { FocusRequester() }
  LaunchedEffect(isSigningIn) {
    if (!isSigningIn) {
      runCatching { signInFocusRequester.requestFocus() }
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.radialGradient(
            colors = listOf(Color(0xFF1A1E2E), ObsidianVoid),
            radius = 1500f,
          )
        )
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(26.dp),
      color = ObsidianCard.copy(alpha = 0.94f),
      border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
      modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Image(
          painter = painterResource(id = R.drawable.ic_cinebeam_mark),
          contentDescription = stringResource(R.string.app_name),
          modifier = Modifier.size(68.dp).clip(RoundedCornerShape(18.dp)),
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
            color = TheaterSnow,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "เข้าสู่ระบบด้วย Gmail เพื่อแยกโปรไฟล์ส่วนตัวของคุณ",
            style = MaterialTheme.typography.titleMedium,
            color = ProjectorGold,
            textAlign = TextAlign.Center,
          )
        }

        Column(
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          AuthBenefitRow(
            icon = Icons.Rounded.Devices,
            tint = EmeraldLive,
            text = "จำการเข้าใช้งานอัตโนมัติในแต่ละเครื่อง และสลับดูต่อบนมือถือหรือทีวีเครื่องอื่นได้ทันที",
          )
          AuthBenefitRow(
            icon = Icons.Rounded.History,
            tint = SapphireAccent,
            text = "เก็บประวัติการรับชม ดูต่อจากวินาทีเดิม และรายการที่ถูกใจแยกตามบัญชี Gmail",
          )
          AuthBenefitRow(
            icon = Icons.Rounded.CloudDone,
            tint = ProjectorGold,
            text = "จดจำโปรไฟล์เว็บไซต์ดูหนังล่าสุดของคุณให้อัตโนมัติทุกครั้งที่เปิดแอป",
          )
          AuthBenefitRow(
            icon = Icons.Rounded.LiveTv,
            tint = CinemaCrimson,
            text = "รับชมหนัง ซีรีส์ และทีวีดิจิตอลไทยฟรีครบทุกช่องในแอปเดียว",
          )
        }

        if (!isFirebaseConfigured) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = ProjectorGold.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, ProjectorGold.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text =
                "APK นี้ยังไม่ได้ฝังไฟล์ตั้งค่า Firebase (google-services.json) จึงยังเชื่อมต่อบัญชี Gmail ไม่ได้ — หากต้องการใช้ระบบล็อกอิน Gmail ให้เพิ่ม Secret ชื่อ GOOGLE_SERVICES_JSON ใน GitHub แล้ว Build ใหม่ หรือกดเข้าใช้งานในเครื่องด้านล่างได้ทันที",
              style = MaterialTheme.typography.bodySmall,
              color = TheaterSnow,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        if (!errorMessage.isNullOrBlank()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = CinemaCrimson.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, CinemaCrimson.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = errorMessage,
              style = MaterialTheme.typography.bodySmall,
              color = TheaterSnow,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (!isFirebaseConfigured && onContinueLocalOnly != null) {
          CinemaActionButton(
            text = "เข้าใช้งานในเครื่องทันที (ไม่ใช้คลาวด์)",
            icon = Icons.Rounded.PlayArrow,
            primary = true,
            onClick = onContinueLocalOnly,
            modifier =
              Modifier.fillMaxWidth()
                .focusRequester(signInFocusRequester)
                .testTag("local_only_continue_button"),
          )
        } else if (isSigningIn) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              modifier = Modifier.padding(vertical = 4.dp),
            ) {
              CircularProgressIndicator(
                color = CinemaCrimson,
                strokeWidth = 3.dp,
                modifier = Modifier.size(26.dp),
              )
              Text(
                text = "กำลังเชื่อมต่อบัญชี Gmail…",
                style = MaterialTheme.typography.titleSmall,
                color = TheaterSnow,
              )
            }
            CinemaActionButton(
              text = "ยกเลิก / ลองใหม่",
              icon = Icons.Rounded.Close,
              primary = false,
              onClick = onCancelSignIn,
              modifier = Modifier.fillMaxWidth().testTag("google_sign_in_cancel_button"),
            )
          }
        } else {
          CinemaActionButton(
            text = "เข้าสู่ระบบด้วย Gmail (Google)",
            icon = Icons.Rounded.AccountCircle,
            primary = true,
            onClick = onSignInClick,
            modifier =
              Modifier.fillMaxWidth()
                .focusRequester(signInFocusRequester)
                .testTag("google_sign_in_button"),
          )
        }

        Text(
          text = "ข้อมูลประวัติการรับชมและโปรไฟล์เว็บไซต์จะถูกจัดเก็บอย่างปลอดภัยแยกตามบัญชีของคุณเท่านั้น",
          style = MaterialTheme.typography.labelSmall,
          color = TheaterSilver,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun AuthBenefitRow(
  icon: ImageVector,
  tint: Color,
  text: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(22.dp),
    )
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = TheaterSnow.copy(alpha = 0.88f),
      modifier = Modifier.weight(1f),
    )
  }
}
