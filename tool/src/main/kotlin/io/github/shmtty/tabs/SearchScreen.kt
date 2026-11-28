package io.github.shmtty.tabs

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import io.github.shmtty.tabs.ui.ToolSurface
import com.thelightphone.lp3Keyboard.ui.KeyboardOptions
import com.thelightphone.lp3Keyboard.ui.LayoutOptions
import com.thelightphone.lp3Keyboard.ui.viewmodel.EnQwertyLp3KeyboardViewModel
import com.thelightphone.lp3Keyboard.ui.viewmodel.Lp3KeyboardViewModel
import com.thelightphone.lp3Keyboard.ui.viewmodel.TextFieldKeyboardCallback
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightTextInputEditor
import com.thelightphone.sdk.ui.LocalHapticsEnabled
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The search box. Always opens empty, always uses the built-in Light keyboard with no
 * emoji key and no key animation. Returns the query to the screen that opened it, after
 * this screen has closed, so that screen can show results.
 */
class SearchScreen(
    private val sealed: SealedLightActivity,
    private val title: String = "Search",
) : SimpleLightScreen<String>(sealed), ViewModelStoreOwner {

    override val viewModelStore = ViewModelStore()

    override fun onScreenDestroy() = viewModelStore.clear()

    @Composable
    override fun Content() {
        val state = rememberTextFieldState("")
        val haptics = LocalHapticsEnabled.current
        val submit by rememberUpdatedState { text: CharSequence ->
            val q = text.toString().trim()
            if (q.isNotEmpty()) goBack(q)
        }
        val capsTarget = remember { mutableStateOf<Lp3KeyboardViewModel<*>?>(null) }
        val callback = remember(state) {
            TextFieldKeyboardCallback(
                state,
                true,
                { submit(state.text) },
                { if (haptics) sealed.vibrator.click() },
                null,
            )
        }
        val keyboard: Lp3KeyboardViewModel<*> = remember(callback) {
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    EnQwertyLp3KeyboardViewModel<Unit>(
                        callback,
                        keyboardOptionsFlow = MutableStateFlow(KEYBOARD),
                        optionsForLayout = { LayoutOptions(!it.isRootLayout) },
                    ) as T
            }
            ViewModelProvider(this, factory)[EnQwertyLp3KeyboardViewModel::class.java]
        }
        capsTarget.value = keyboard

        ToolSurface {
            LightTextInputEditor(
                title = title,
                state = state,
                onSubmit = { submit(it) },
                onBack = { goBack() },
                viewModel = keyboard,
                submitIcon = LightIcons.SEARCH,
                singleLine = true,
            )
        }
    }

    private companion object {
        /** no emoji, return key submits, no voice, no key animation, no swipe typing */
        val KEYBOARD = KeyboardOptions(emptyList(), true, false, false, false)
    }
}
