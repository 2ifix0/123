package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.ui.theme.RedCritical

@Composable
fun PowerConfirmationDialog(
    action: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDangerous = action == "shutdown" || action == "restart"
    val title = when (action) {
        "shutdown" -> "Shutdown Computer?"
        "restart" -> "Restart Computer?"
        "hibernate" -> "Hibernate Computer?"
        "sleep" -> "Put Computer to Sleep?"
        "lock" -> "Lock Computer Session?"
        else -> "Execute Power Action '$action'?"
    }

    val message = when (action) {
        "shutdown" -> "This will power off the computer. You will not be able to reconnect remotely until the machine is turned back on physically or via Wake-on-LAN."
        "restart" -> "The computer will reboot. Any unsaved work on the host will be lost and the connection will temporarily disconnect."
        "hibernate" -> "The current session will be saved to disk and the computer powered down."
        "sleep" -> "The computer will enter low-power sleep mode."
        "lock" -> "The active user desktop session will be locked immediately."
        else -> "Are you sure you want to perform this power operation?"
    }

    val icon = when (action) {
        "shutdown" -> Icons.Default.PowerSettingsNew
        "restart" -> Icons.Default.RestartAlt
        "lock" -> Icons.Default.Lock
        else -> Icons.Default.Bedtime
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDangerous) RedCritical else MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(text = title)
        },
        text = {
            Text(text = message)
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = if (isDangerous) {
                    ButtonDefaults.buttonColors(containerColor = RedCritical)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag("confirm_power_button")
            ) {
                Text(text = "Confirm ${action.replaceFirstChar { it.uppercase() }}")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_power_button")
            ) {
                Text(text = "Cancel")
            }
        }
    )
}
