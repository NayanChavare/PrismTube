package com.music.bitchord.ui.screens

import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.auth.GoogleAccountSession
import com.music.bitchord.data.model.Account
import com.music.bitchord.ui.icons.SfIcons

@Composable
internal fun AccountScreen(
    signedIn: Boolean,
    account: Account?,
    channelName: String?,
    googleAccounts: List<GoogleAccountSession>,
    activeAccountId: String?,
    onSignIn: () -> Unit,
    onSwitchChannel: () -> Unit,
    onSelectAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsGroup(header = "Account") {
            AccountCard(
                signedIn = signedIn,
                account = account,
                onSignIn = onSignIn,
                grouped = true,
            )
            if (signedIn) {
                RowDivider()
                SettingsRow(
                    icon = SfIcons.Person,
                    title = "Switch channel",
                    value = channelName ?: account?.name,
                    onClick = onSwitchChannel,
                )
            }
        }

        if (googleAccounts.size > 1) {
            SettingsGroup(header = "Saved accounts") {
                googleAccounts.forEachIndexed { index, session ->
                    if (index > 0) RowDivider()
                    val active = session.accountId == activeAccountId
                    SettingsRow(
                        title = session.name.ifBlank { session.email.ifBlank { session.accountId } },
                        subtitle = session.email,
                        value = if (active) stringResource(R.string.selected) else null,
                        onClick = { if (!active) onSelectAccount(session.accountId) },
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (signedIn && activeAccountId != null) {
            SettingsGroup {
                DestructiveRow(
                    label = stringResource(R.string.sign_out),
                    onClick = { onRemoveAccount(activeAccountId) },
                )
            }
        } else {
            Column(Modifier.padding(horizontal = 20.dp)) {
                PrimaryButton(
                    text = stringResource(R.string.sign_in),
                    onClick = onSignIn,
                )
            }
        }
    }
}

@Composable
internal fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "primaryButtonScale",
    )
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
