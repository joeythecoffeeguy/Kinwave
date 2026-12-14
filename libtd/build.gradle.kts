// Telegram's own engine (TDLib 1.8.56), as built and published by the Telegram X team at github.com/tdlibx/td.
plugins { id("com.android.library") }
android {
    namespace = "org.drinkless.tdlib"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
}
dependencies { api("androidx.annotation:annotation:1.9.1") }
