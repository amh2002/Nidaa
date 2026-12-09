package com.mawaqiti.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mawaqiti.plus.R

/**
 * v2.2.2 (U3): the polite update reminder.
 *
 * Three actions, exactly the owner's wording - «تحديث الآن», «لاحقاً»,
 * «تجاهل هذا الإصدار» - and nothing else. The dialog is a plain Material 3
 * [AlertDialog], which follows the app locale: it lays out right-to-left in
 * Arabic, and every string comes from `strings.xml`.
 *
 * The host shows it only while [com.nidaa.prayer.update.UpdateManager] reports
 * an open window, so dismissing it in any way (button, back, outside tap) can
 * never leave a stale surface behind: that state is the source of truth.
 */
@Composable
fun UpdateReminderDialog(
    versionName: String,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onIgnore: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        modifier = Modifier.testTag("update_reminder_dialog"),
        title = { Text(stringResource(R.string.update_reminder_title)) },
        text = {
            Text(
                // The version token is LTR inside an RTL sentence: LRI ... PDI
                // keeps its digits in order, exactly like the About dialog.
                text = stringResource(
                    R.string.update_reminder_body,
                    "\u2066$versionName\u2069"
                )
            )
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onIgnore,
                    modifier = Modifier.testTag("update_reminder_ignore")
                ) {
                    Text(stringResource(R.string.update_reminder_ignore))
                }
                TextButton(
                    onClick = onLater,
                    modifier = Modifier.testTag("update_reminder_later")
                ) {
                    Text(stringResource(R.string.update_reminder_later))
                }
                TextButton(
                    onClick = onUpdateNow,
                    modifier = Modifier.testTag("update_reminder_now")
                ) {
                    Text(stringResource(R.string.update_reminder_now))
                }
            }
        }
    )
}
