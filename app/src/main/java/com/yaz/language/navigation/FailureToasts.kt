package com.yaz.language.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.yaz.language.translate.FileEvent
import kotlinx.coroutines.flow.Flow

/**
 * Why a download failed, said as it happens: offline-translator collects its file events and shows each failure as a
 * toast (TranslatorViewModel sends ShowToast(event.message), TranslatorApp shows it)
 * https://raw.githubusercontent.com/DavidVentura/offline-translator/e7716c6859e3d90b8883c667c1a3cfeef407df08/app/src/main/java/dev/davidv/translator/ui/screens/TranslatorApp.kt#L413-L418
 */
@Composable
internal fun FailureToasts(events: Flow<FileEvent>) {
    val context = LocalContext.current
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is FileEvent.Error -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
