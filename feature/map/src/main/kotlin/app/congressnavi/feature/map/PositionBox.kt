package app.congressnavi.feature.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.Barbara
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.PlainIconButton
import app.congressnavi.core.designsystem.R as DesignR
import app.congressnavi.core.designsystem.framed
import kotlin.math.roundToInt

/** Where the visitor is. A tap corrects it, and the icon next to it sends it to somebody. */
@Composable
internal fun PositionBox(content: MapUiState.Content, onClick: () -> Unit, onShare: () -> Unit) {
    val position = content.position
    Row(Modifier.fillMaxWidth().framed(), verticalAlignment = Alignment.CenterVertically) {
        Where(content, onClick, Modifier.weight(1f))
        if (position != null) PlainIconButton(CongressIcons.Share, stringResource(R.string.position_share), onShare)
    }
}

@Composable
private fun Where(content: MapUiState.Content, onClick: () -> Unit, modifier: Modifier) {
    val position = content.position
    Row(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 54.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Barbara(Modifier.size(36.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (position == null) stringResource(R.string.position_ask) else content.nearby?.name?.text() ?: stringResource(R.string.position_known),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val where = listOfNotNull(content.nearby?.hall?.text(), position?.point?.level?.label())
            val metres = position?.accuracy?.roundToInt() ?: 0
            val spoken = (where + stringResource(R.string.position_accuracy_spoken, metres)).joinToString(", ")
            Text(
                text = if (position == null) {
                    stringResource(if (content.isAway) R.string.position_away else R.string.position_ask_hint)
                } else {
                    (where + stringResource(R.string.position_accuracy, metres)).joinToString(", ")
                },
                modifier = if (position == null) Modifier else Modifier.semantics { contentDescription = spoken },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (position != null) {
                Text(
                    text = stringResource(DesignR.string.common_wrong_position),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }
}
