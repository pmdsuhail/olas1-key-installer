package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.ui.ProvisionSheet

@Composable
fun KeyAuthTab(
  fingerprint: String,
  keyStorageNote: String,
  isKeyRevoked: Boolean,
  remoteVerified: Boolean,
  lastAcceptedCounter: Long,
  onProvision: () -> Unit,
  onToggleRevoke: () -> Unit,
  onWipe: () -> Unit,
  onImportKey: (String) -> Boolean,
) {
  var hexInput by remember { mutableStateOf("") }
  var confirmProvision by remember { mutableStateOf(false) }
  var confirmWipe by remember { mutableStateOf(false) }
  val provisioned = fingerprint.isNotEmpty()

  if (confirmProvision) {
    AlertDialog(
      onDismissRequest = { confirmProvision = false },
      title = { Text("Provision new key?") },
      text = {
        Text(
          if (provisioned) "The current remote will stop working until you enter the new key in it. The counter resets to 0."
          else "A new 256-bit key will be generated and shown once."
        )
      },
      confirmButton = {
        TextButton(onClick = { confirmProvision = false; onProvision() }, modifier = Modifier.testTag("confirm_provision_button")) {
          Text("Provision")
        }
      },
      dismissButton = { TextButton(onClick = { confirmProvision = false }) { Text("Cancel") } },
    )
  }
  if (confirmWipe) {
    AlertDialog(
      onDismissRequest = { confirmWipe = false },
      title = { Text("Wipe key?") },
      text = { Text("The key is deleted. All remote commands are rejected until you provision or import a key.") },
      confirmButton = { TextButton(onClick = { confirmWipe = false; onWipe() }) { Text("Wipe") } },
      dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } },
    )
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Icon(Icons.Outlined.VpnKey, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text("256-Bit Key", style = MaterialTheme.typography.titleLarge)
            }
            Surface(
              shape = MaterialTheme.shapes.small,
              color =
                if (!provisioned || isKeyRevoked) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.primaryContainer,
            ) {
              Text(
                text = if (!provisioned) "NO KEY" else if (isKeyRevoked) "REVOKED" else "ACTIVE",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }

          Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("KEY FINGERPRINT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(
                text = if (provisioned) fingerprint.chunked(2).joinToString(":").uppercase() else "—",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text =
                  if (remoteVerified) "Remote verified (counter $lastAcceptedCounter)"
                  else "No command accepted yet from a remote",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("remote_verified_label"),
              )
              if (keyStorageNote.isNotBlank()) {
                Text(keyStorageNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
              onClick = { confirmProvision = true },
              modifier = Modifier.weight(1f).height(48.dp).testTag("provision_key_button"),
            ) {
              Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Provision new key")
            }
            OutlinedButton(
              onClick = onToggleRevoke,
              enabled = provisioned,
              modifier = Modifier.weight(1f).height(48.dp).testTag("revoke_key_button"),
              colors =
                if (!isKeyRevoked) ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                else ButtonDefaults.outlinedButtonColors(),
            ) {
              Icon(
                if (isKeyRevoked) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (isKeyRevoked) "Enable key" else "Revoke key")
            }
          }
          OutlinedButton(
            onClick = { confirmWipe = true },
            enabled = provisioned,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("wipe_key_button"),
          ) {
            Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Wipe key")
          }
        }
      }
    }

    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Import key", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Use this if the ESP32 generated the key. Enter 64 hex characters.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = hexInput,
            onValueChange = { hexInput = it },
            label = { Text("64-char hex key") },
            singleLine = true,
            textStyle = MaterialTheme.typography.labelMedium,
            modifier = Modifier.fillMaxWidth().testTag("import_key_input"),
          )
          Button(
            onClick = { if (onImportKey(hexInput)) hexInput = "" },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("import_key_button"),
          ) {
            Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Import key")
          }
        }
      }
    }
  }
}

/** One-time key display. No copy button: read it off the screen and type it into the ESP32. */
@Composable
fun ProvisionSheetDialog(sheet: ProvisionSheet, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = {},
    properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn),
    title = { Text("New key (shown once)") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "Type these 64 hex characters into the ESP32 firmware. Then compare the fingerprint it prints.",
          style = MaterialTheme.typography.bodyMedium,
        )
        sheet.keyGroups.chunked(4).forEach { row ->
          Text(row.joinToString(" "), style = MaterialTheme.typography.titleMedium)
        }
        Text(
          "Fingerprint: ${sheet.fingerprint.chunked(2).joinToString(":").uppercase()}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          "The key cannot be shown again. If you lose it, provision a new one.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("provision_done_button")) { Text("I have saved it") }
    },
  )
}
