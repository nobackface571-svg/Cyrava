package fr.cyrava.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.cyrava.R
import fr.cyrava.core.OutcomeStatus

enum class CardTone { NORMAL, OK, WARNING, ERROR }

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    tone: CardTone = CardTone.NORMAL,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // Style de la maquette : carte bleu nuit, liseré bleu, titre doré en capitales, icône bleue.
    val (container, titleColor, iconColor, borderColor) = when (tone) {
        CardTone.NORMAL, CardTone.OK -> listOf(scheme.surfaceContainerLow, scheme.tertiary, scheme.primary, scheme.primary.copy(alpha = 0.28f))
        CardTone.WARNING -> listOf(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary.copy(alpha = 0.45f))
        CardTone.ERROR -> listOf(scheme.errorContainer, scheme.onErrorContainer, scheme.onErrorContainer, scheme.error.copy(alpha = 0.45f))
    }
    // Coins « cockpit » et petit angle lumineux en haut à gauche (maquette HUD du 12/12/2026).
    val accent = if (tone == CardTone.NORMAL || tone == CardTone.OK) scheme.primary else borderColor
    Card(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                val len = 16.dp.toPx()
                val w = 2.dp.toPx()
                val o = 10.dp.toPx()
                drawLine(accent, Offset(o, w), Offset(o + len, w), strokeWidth = w, cap = StrokeCap.Round)
                drawLine(accent, Offset(w, o), Offset(w, o + len), strokeWidth = w, cap = StrokeCap.Round)
            },
        shape = HudShape,
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(painterResource(icon), contentDescription = null, tint = iconColor, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(9.dp))
                }
                BrandTitle(title, fontSize = 13.sp, letterSpacing = 1.5.sp, color = titleColor, modifier = Modifier.semantics { heading() })
            }
            content()
        }
    }
}

@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        // Interrupteur « énergie » : piste bleu vif et pastille blanche quand il est activé.
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedBorderColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun NumberedStep(number: Int, text: String) {
    Row(Modifier.fillMaxWidth()) {
        Text("$number.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.width(24.dp), color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
fun PageHeader(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        painterResource(R.drawable.ic_arrow_back),
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.width(2.dp))
            } else {
                CyravaEmblem(size = 34.dp, decorative = true)
                Spacer(Modifier.width(10.dp))
            }
            // Titre de page doré en capitales, comme sur la maquette (chaque page a le sien), avec un halo.
            BrandTitle(
                title,
                fontSize = if (onBack != null) 17.sp else 20.sp,
                letterSpacing = if (onBack != null) 1.5.sp else 2.5.sp,
                glow = onBack == null,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        // Trait lumineux bleu puis or sous le titre (maquette HUD du 12/12/2026).
        val cyan = MaterialTheme.colorScheme.primary
        val gold = MaterialTheme.colorScheme.tertiary
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Brush.horizontalGradient(listOf(cyan, gold.copy(alpha = 0.8f), Color.Transparent))),
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun NavRow(title: String, subtitle: String?, @DrawableRes icon: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.action_open), onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Tuile d'icône « cockpit » : dégradé bleu, liseré bleu (maquette HUD du 12/12/2026).
        val primary = MaterialTheme.colorScheme.primary
        Box(
            Modifier
                .clip(HudShape)
                .background(Brush.verticalGradient(listOf(primary.copy(alpha = 0.30f), MaterialTheme.colorScheme.primaryContainer)))
                .border(1.dp, primary.copy(alpha = 0.55f), HudShape),
        ) {
            Icon(painterResource(icon), contentDescription = null,
                tint = primary, modifier = Modifier.padding(10.dp).size(21.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit, detail: String? = null, enabled: Boolean = true) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun statusColor(status: OutcomeStatus): Color = when (status) {
    // Refus réussis en bleu de marque (maquette du 09/12/2026) : vérifié (vu) ou fait avec le bouton de refus du site (non vérifiable,
    // ce que précise toujours le libellé).
    OutcomeStatus.OPTIONS_SUCCESS, OutcomeStatus.UNVERIFIED, OutcomeStatus.DIRECT_SUCCESS -> MaterialTheme.colorScheme.primary
    OutcomeStatus.PARTIAL, OutcomeStatus.HANDED_OVER -> MaterialTheme.colorScheme.tertiary
    OutcomeStatus.INCOMPLETE_CAPTURE, OutcomeStatus.IMPOSSIBLE, OutcomeStatus.INTERRUPTED -> MaterialTheme.colorScheme.error
    OutcomeStatus.OBSERVED -> MaterialTheme.colorScheme.onSurfaceVariant
}

@DrawableRes
fun statusIcon(status: OutcomeStatus): Int = when (status) {
    OutcomeStatus.OPTIONS_SUCCESS, OutcomeStatus.UNVERIFIED, OutcomeStatus.DIRECT_SUCCESS -> R.drawable.ic_check
    OutcomeStatus.PARTIAL, OutcomeStatus.INCOMPLETE_CAPTURE, OutcomeStatus.IMPOSSIBLE, OutcomeStatus.HANDED_OVER -> R.drawable.ic_warning
    OutcomeStatus.INTERRUPTED -> R.drawable.ic_stop
    OutcomeStatus.OBSERVED -> R.drawable.ic_info
}


@Composable
fun AutoDiagnosticSwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    SwitchRow(
        label = stringResource(R.string.autodiag_t),
        supporting = stringResource(R.string.autodiag_d),
        checked = checked, enabled = enabled,
        onCheckedChange = { v -> if (v) confirm = true else onChange(false) },
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.autodiag_confirm_t)) },
            text = { Text(stringResource(R.string.autodiag_confirm)) },
            confirmButton = { TextButton(onClick = { confirm = false; onChange(true) }) { Text(stringResource(R.string.autodiag_confirm_ok)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.apps_cancel)) } },
        )
    }
}
