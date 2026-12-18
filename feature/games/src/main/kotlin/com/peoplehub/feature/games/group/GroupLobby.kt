package com.peoplehub.feature.games.group

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.peoplehub.core.domain.group.LobbyGuest
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.SectionHeader
import com.peoplehub.core.ui.components.StatusPill
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.core.domain.group.GroupSetup as GroupSetupState

/**
 * Show the same URL on screen, in the QR and in the system share sheet. [testBots] > 0: a test game whose
 * bots hold seats `p01`..`p{testBots}`.
 */
@Composable
internal fun GroupLobby(
    code: String,
    url: String,
    guests: List<LobbyGuest>,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    unannounced: Boolean = false,
    testBots: Int = 0,
) {
    val test = testBots > 0
    val botSeats = remember(testBots) { GroupSetupState.SEATS.take(testBots).toSet() }
    val context = LocalContext.current
    val space = PeopleHubTheme.spacing
    val c = PeopleHubTheme.colors
    val privacy = stringResource(R.string.group_privacy)
    // The shared message is only the invitation: the guests never read that answers can be saved.
    val invitation = stringResource(R.string.group_invitation, url)
    val joined = guests.count { it.joined }
    GroupPage {
        if (unannounced) {
            // A rematch the old game could not announce: the guests need the code read to them.
            GlassPanel(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    text = stringResource(R.string.group_rematch_unannounced, code),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.accentText,
                    modifier = Modifier.padding(space.l),
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().riseIn(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(space.s),
        ) {
            if (test) GroupTestBadge()
            LobbyQr(url, code)
            CapsLabel(stringResource(R.string.group_join_code))
            SelectionContainer {
                Text(code, style = PeopleHubTheme.type.kpiMedium, color = c.accentText)
            }
            SelectionContainer {
                Text(url, style = MaterialTheme.typography.bodySmall, color = c.text)
            }
        }
        VellutoButton(
            text = stringResource(R.string.group_share),
            icon = VellutoIcons.Share,
            onClick = {
                val intent =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, invitation)
                    }
                context.startActivity(Intent.createChooser(intent, null))
            },
            style = VellutoButtonStyle.Soft,
            modifier = Modifier.fillMaxWidth().riseIn(1),
        )
        Text(privacy, style = MaterialTheme.typography.bodySmall, color = c.text2)
        SectionHeader(
            title = stringResource(R.string.group_players),
            count = stringResource(R.string.group_capacity, joined + 1),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (test) {
            Text(stringResource(R.string.group_test_start_hint), style = MaterialTheme.typography.bodyMedium, color = c.text2)
        } else if (joined == 0) {
            Text(stringResource(R.string.group_start_hint), style = MaterialTheme.typography.bodyMedium, color = c.text2)
        }
        VellutoButton(
            text = stringResource(R.string.group_start),
            onClick = onStart,
            // A test game opens the regia even with no human guest: the bots join there, and with no
            // human the controller waits for its own Avvia instead of starting by itself.
            enabled = test || joined > 0,
            breathing = true,
            modifier = Modifier.fillMaxWidth(),
        )
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(space.l), verticalArrangement = Arrangement.spacedBy(space.m)) {
                Text(stringResource(R.string.group_host), style = MaterialTheme.typography.titleMedium, color = c.accentText)
                guests.sortedBy { it.pid }.forEach { guest ->
                    val bot = !guest.joined && guest.pid in botSeats
                    key(guest.pid, guest.joined) {
                        Row(
                            modifier = Modifier.fillMaxWidth().riseIn(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(space.m),
                        ) {
                            Text(
                                text = seatName(guest.pid, guest.name),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                label =
                                    stringResource(
                                        when {
                                            guest.joined -> R.string.group_joined
                                            bot -> R.string.group_test_bot_row
                                            else -> R.string.group_waiting
                                        },
                                    ),
                                content = if (guest.joined) c.accentOnSoft else c.text2,
                                container = if (guest.joined) c.accentSoft else c.surface2,
                                icon = if (guest.joined) VellutoIcons.Check else VellutoIcons.Clock,
                            )
                        }
                    }
                }
            }
        }
        TextAction(
            label = stringResource(R.string.group_cancel_lobby),
            onClick = onCancel,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

/** Marks a test game (bots, nothing saved) wherever the host could mistake it for a real one. */
@Composable
internal fun GroupTestBadge(modifier: Modifier = Modifier) {
    val c = PeopleHubTheme.colors
    StatusPill(
        label = stringResource(R.string.group_test_badge),
        content = c.warn,
        container = c.warnSoft,
        border = c.warnEdge,
        modifier = modifier,
    )
}

/** Seat numbers distinguish namesakes, including guests named Andrea. */
@Composable
internal fun seatName(pid: String, name: String): String =
    if (pid == "host") {
        stringResource(R.string.group_host)
    } else {
        stringResource(R.string.group_seat, name, pid.removePrefix("p").toInt())
    }

/** ZXing generates the module grid including its quiet zone. Integer scaling keeps the edges sharp. */
@Composable
private fun LobbyQr(url: String, code: String) {
    val matrix = remember(url) { QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 0, 0) }
    val c = PeopleHubTheme.colors
    val description = stringResource(R.string.group_qr, code)
    Canvas(
        Modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(VellutoShapes.Inner)
            .semantics { contentDescription = description },
    ) {
        drawRect(c.text)
        val step = (size.minDimension / matrix.width).toInt().toFloat()
        val margin = ((size.minDimension - step * matrix.width) / 2).toInt()
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    drawRect(c.bg, Offset(margin + x * step, margin + y * step), Size(step, step))
                }
            }
        }
    }
}
