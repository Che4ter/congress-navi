package app.congressnavi.feature.map

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.congressnavi.core.model.Place

/** Asks how to call a [spot]. The name it has now is there already, and the first letter replaces it. */
@Composable
internal fun SpotNameDialog(spot: Place, isNew: Boolean, onSave: (String) -> Unit, onClose: () -> Unit) {
    val before = spot.title()
    val field = rememberTextFieldState(before, TextRange(0, before.length))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val save = {
        val name = field.text.toString()
        // An untouched suggestion stays one, so that it follows the language of the phone.
        onSave(if (spot.isUnnamed && name == before) "" else name)
        onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(if (isNew) R.string.place_star else R.string.place_rename)) },
        text = {
            OutlinedTextField(
                state = field,
                modifier = Modifier.focusRequester(focus),
                label = { Text(stringResource(R.string.spot_name)) },
                inputTransformation = InputTransformation.maxLengthTrim(MOST_LETTERS),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                onKeyboardAction = { save() },
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        },
        confirmButton = { TextButton(save) { Text(stringResource(R.string.spot_save)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.spot_cancel)) } },
    )
}

/** The settings keep no more either. */
private const val MOST_LETTERS = 60
