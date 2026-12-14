package app.kinwave

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.drinkless.tdlib.TdApi

@Composable
private fun Logo() =
    Box(
        Modifier.size(112.dp).clip(RoundedCornerShape(27.dp)).background(Brush.linearGradient(listOf(Color(0xFFE8A257), Ember, Color(0xFF8A3812)))),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(82.dp).border(3.dp, Color.White.copy(alpha = 0.45f), CircleShape))
        Box(Modifier.size(54.dp).border(8.dp, Color.White, CircleShape))
    }

/** Signing in to the Telegram account the person already has: number, the code Telegram sends, and the extra password if they set one. */
@Composable
fun SignIn(state: TdApi.AuthorizationState) {
    val problem by Tg.problem.collectAsStateWithLifecycle()
    var text by rememberSaveable(state.constructor) { mutableStateOf(if (state is TdApi.AuthorizationStateWaitPhoneNumber) "+" else "") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Logo()
        Text("Kinwave", Modifier.padding(top = 18.dp), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("Your people, and something to hear.", color = Soft, fontSize = 16.sp)

        val (label, button, keyboard) = when (state) {
            is TdApi.AuthorizationStateWaitPhoneNumber -> Triple("Your Telegram number", "Continue", KeyboardType.Phone)
            is TdApi.AuthorizationStateWaitCode -> Triple("The code Telegram sent you", "Sign in", KeyboardType.Number)
            is TdApi.AuthorizationStateWaitPassword -> Triple("Your Telegram password", "Sign in", KeyboardType.Password)
            else -> Triple("", "", KeyboardType.Text)
        }
        if (label.isBlank()) {
            // New accounts, email sign-in and sign-in by another device are made in Telegram itself.
            Text(
                "This Telegram account needs a step Kinwave can’t do yet. Please finish setting it up in the Telegram app first, then come back.",
                Modifier.padding(top = 28.dp), color = Ink, fontSize = 16.sp, textAlign = TextAlign.Center,
            )
            TextButton(onClick = { Tg.signOut() }) { Text("Start again", color = Ember) }
        } else {
            if (state is TdApi.AuthorizationStateWaitCode) {
                Text("Telegram sent a code to ${state.codeInfo.phoneNumber}. Look in your Telegram app, or your text messages.", Modifier.padding(top = 22.dp), color = Soft, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
            if (state is TdApi.AuthorizationStateWaitPassword) {
                Text("This account has two-step verification. Enter the password you chose in Telegram.", Modifier.padding(top = 22.dp), color = Soft, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it }, label = { Text(label) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                visualTransformation = if (keyboard == KeyboardType.Password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                modifier = Modifier.fillMaxWidth().padding(top = 22.dp), shape = RoundedCornerShape(16.dp),
            )
            problem?.let { Text(it, Modifier.padding(top = 8.dp), color = Color(0xFFB3261E), fontSize = 14.sp) }
            BigButton(button, Modifier.fillMaxWidth().padding(top = 14.dp), enabled = text.trim().length >= (if (state is TdApi.AuthorizationStateWaitPhoneNumber) 7 else 1)) {
                when (state) {
                    is TdApi.AuthorizationStateWaitPhoneNumber -> Tg.step(TdApi.SetAuthenticationPhoneNumber(text.filter { it.isDigit() || it == '+' }, null))
                    is TdApi.AuthorizationStateWaitCode -> Tg.step(TdApi.CheckAuthenticationCode(text.trim()))
                    is TdApi.AuthorizationStateWaitPassword -> Tg.step(TdApi.CheckAuthenticationPassword(text))
                    else -> Unit
                }
            }
            if (state !is TdApi.AuthorizationStateWaitPhoneNumber) TextButton(onClick = { Tg.signOut() }) { Text("Use a different number", color = Ember) }
        }
        Text(
            "Kinwave signs in to your existing Telegram account and runs on Telegram’s own system. Your number goes to Telegram only. Kinwave has no servers and keeps nothing about you.",
            Modifier.padding(top = 22.dp), color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 19.sp,
        )
        Text("Not made by or affiliated with Telegram.", Modifier.padding(top = 10.dp), color = Soft, fontSize = 12.sp)
    }
}
