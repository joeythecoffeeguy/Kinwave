package app.kinwave

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.drinkless.tdlib.TdApi

/** Where the listener is. A plain list is enough: the app is four tabs and a few screens on top. */
sealed interface Screen {
    data object Home : Screen
    data class Chat(val id: Long) : Screen
    data object Player : Screen
    data object EditCircle : Screen
}

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(false)
    private var leftAt = 0L

    private val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canLock() = BiometricManager.from(this).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    private fun unlock() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                locked = false
            }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Kinwave").setAllowedAuthenticators(authenticators).build())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        locked = Prefs.choices.value.lock
        setContent {
            KinwaveTheme {
                val choices by Prefs.choices.collectAsStateWithLifecycle()
                // With the lock on, the app is also blank in the recent-apps view and can't be screenshotted.
                if (choices.lock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                Box(Modifier.fillMaxSize().background(Paper).safeDrawingPadding()) {
                    if (locked && choices.lock) LockedScreen { unlock() } else Root()
                }
            }
        }
        if (locked) unlock()
    }

    override fun onStop() {
        super.onStop()
        leftAt = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        // Locks again after a minute away, not on every glance at another app.
        if (Prefs.choices.value.lock && leftAt != 0L && System.currentTimeMillis() - leftAt > 60_000 && !locked) {
            locked = true
            unlock()
        }
    }
}

@Composable
private fun LockedScreen(onUnlock: () -> Unit) =
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Kinwave is locked", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        BigButton("Unlock", Modifier.padding(top = 20.dp).padding(horizontal = 40.dp), onClick = onUnlock)
    }

@Composable
private fun Root() {
    if (!Tg.hasKeys) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Kinwave isn’t connected yet", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink, textAlign = TextAlign.Center)
            Text(
                "This copy was made without the two keys Telegram gives each app, so it can’t sign in. It needs a new copy made with them.",
                Modifier.padding(top = 10.dp), color = Soft, textAlign = TextAlign.Center, fontSize = 16.sp,
            )
        }
        return
    }
    val auth by Tg.auth.collectAsStateWithLifecycle()
    val choices by Prefs.choices.collectAsStateWithLifecycle()
    when (auth) {
        null, is TdApi.AuthorizationStateWaitTdlibParameters, is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing, is TdApi.AuthorizationStateClosed ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Ember) }
        is TdApi.AuthorizationStateReady -> if (!choices.setupDone) CircleSetup(first = true) { Prefs.set { it.copy(setupDone = true) } } else Signed()
        else -> SignIn(auth!!)
    }
}

@Composable
private fun Signed() {
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val open: (Screen) -> Unit = { if (stack.last() != it) stack.add(it) }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.size > 1, onBack = back)
    when (val screen = stack.last()) {
        Screen.Home -> Home(open)
        is Screen.Chat -> ChatScreen(screen.id, open, back)
        Screen.Player -> PlayerScreen(back)
        Screen.EditCircle -> CircleSetup(first = false, onDone = back)
    }
}
