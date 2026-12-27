package com.example.s1keylite

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.s1keylite.auth.AdminGate
import com.example.s1keylite.ui.AdbLogEntry
import com.example.s1keylite.ui.AdbTerminalViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.s1keylite.ble.BleKeyService
import com.example.s1keylite.model.LiteUiState
import com.example.s1keylite.ui.S1KeyLiteViewModel
import com.example.s1keylite.ui.theme.S1KeyLiteTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (!LiteCommandCenter.isInitialized()) {
      BleKeyService.startService(this)
    }
    enableEdgeToEdge()
    setContent { S1KeyLiteTheme { S1KeyLiteApp() } }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun S1KeyLiteApp(viewModel: S1KeyLiteViewModel = viewModel()) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  var showPasswordDialog by remember { mutableStateOf(false) }
  var showTerminal by remember { mutableStateOf(false) }
  val enableBt =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.onPair() }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            "S1 Key Lite",
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { showPasswordDialog = true }),
          )
        }
      )
    },
  ) { padding ->
    if (showPasswordDialog) {
      AdminPasswordDialog(
        onDismiss = { showPasswordDialog = false },
        onUnlocked = {
          showPasswordDialog = false
          showTerminal = true
        },
      )
    }
    if (showTerminal) AdbTerminalDialog(onDismiss = { showTerminal = false })
    Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
      Column(
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
          ActionButton(
            icon = Icons.Filled.LockOpen,
            label = "Unlock",
            busy = state.busy,
            onClick = viewModel::onUnlock,
            modifier = Modifier.weight(1f).height(112.dp),
            vertical = true,
          )
          ActionButton(
            icon = Icons.Filled.Lock,
            label = "Lock",
            busy = state.busy,
            onClick = viewModel::onLock,
            modifier = Modifier.weight(1f).height(112.dp),
            vertical = true,
          )
        }
        ActionButton(
          icon = Icons.Filled.Inventory2,
          label = "Boot (trunk release)",
          busy = state.busy,
          onClick = viewModel::onBoot,
          modifier = Modifier.fillMaxWidth().height(72.dp),
          container = MaterialTheme.colorScheme.primaryContainer,
          content = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        ResultRow(state)

        // Secondary utility area: pairing and test.
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              val connected = state.paired
              val tint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
              Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  when {
                    connected -> Icons.Filled.BluetoothConnected
                    state.advertising -> Icons.Filled.BluetoothSearching
                    else -> Icons.Filled.Bluetooth
                  },
                  contentDescription = null,
                  tint = tint,
                )
              }
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(pairingText(state), style = MaterialTheme.typography.titleMedium)
                state.bleError?.let {
                  Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
              }
              Spacer(Modifier.width(8.dp))
              FilledTonalButton(
                onClick = {
                  if (state.bleError == "Bluetooth is turned off") {
                    enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                  } else {
                    viewModel.onPair()
                  }
                },
                modifier = Modifier.height(48.dp),
              ) {
                Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pair")
              }
            }
            OutlinedButton(
              onClick = viewModel::onTest,
              enabled = !state.busy,
              modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
              if (state.busy) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.dp,
                  color = LocalContentColor.current,
                )
              } else {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
              }
              Spacer(Modifier.width(8.dp))
              Text("Test: Lock \u2192 Unlock \u2192 Boot")
            }
          }
        }
      }
    }
  }
}

/** Large primary action with press-scale feedback and a spinner while a command is in flight. */
@Composable
private fun ActionButton(
  icon: ImageVector,
  label: String,
  busy: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  vertical: Boolean = false,
  container: Color = MaterialTheme.colorScheme.primary,
  content: Color = MaterialTheme.colorScheme.onPrimary,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "pressScale")
  Button(
    onClick = onClick,
    enabled = !busy,
    interactionSource = interaction,
    shape = RoundedCornerShape(24.dp),
    colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    modifier = modifier.graphicsLayer {
      scaleX = scale
      scaleY = scale
    },
  ) {
    val glyph: @Composable () -> Unit = {
      if (busy) {
        CircularProgressIndicator(
          modifier = Modifier.size(if (vertical) 32.dp else 24.dp),
          strokeWidth = 3.dp,
          color = LocalContentColor.current,
        )
      } else {
        Icon(icon, contentDescription = null, modifier = Modifier.size(if (vertical) 32.dp else 24.dp))
      }
    }
    if (vertical) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        glyph()
        Text(label, style = MaterialTheme.typography.titleMedium)
      }
    } else {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        glyph()
        Text(label, style = MaterialTheme.typography.titleMedium)
      }
    }
  }
}

@Composable
private fun ResultRow(state: LiteUiState) {
  val tone = resultTone(state.lastResultText, state.busy)
  val scheme = MaterialTheme.colorScheme
  val tint by
    animateColorAsState(
      when (tone) {
        ResultTone.Sent -> scheme.primary
        ResultTone.Warning -> scheme.tertiary
        ResultTone.Error -> scheme.error
        else -> scheme.onSurfaceVariant
      },
      label = "resultTint",
    )
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = scheme.surfaceVariant.copy(alpha = 0.5f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Crossfade(targetState = tone, label = "resultIcon") { t ->
        when (t) {
          ResultTone.Busy ->
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp, color = tint)
          else ->
            Icon(
              when (t) {
                ResultTone.Sent -> Icons.Filled.CheckCircle
                ResultTone.Warning -> Icons.Filled.Warning
                ResultTone.Error -> Icons.Filled.Error
                else -> Icons.Outlined.Info
              },
              contentDescription = null,
              tint = tint,
              modifier = Modifier.size(24.dp),
            )
        }
      }
      Text(
        if (state.busy) "Running\u2026" else state.lastResultText,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.weight(1f),
      )
    }
  }
}

private enum class ResultTone { Busy, Neutral, Sent, Warning, Error }

private fun resultTone(text: String, busy: Boolean): ResultTone =
  when {
    busy -> ResultTone.Busy
    text.startsWith("Frames sent, not confirmed") -> ResultTone.Sent
    listOf("Frames sent, but", "Partly sent", "Nothing sent", "Busy", "Cancelled").any { text.startsWith(it) } ->
      ResultTone.Warning
    listOf("Failed", "Rejected", "Timed out", "Internal error").any { text.startsWith(it) } -> ResultTone.Error
    else -> ResultTone.Neutral
  }

private fun pairingText(s: LiteUiState): String =
  when {
    s.pairingOpen -> "Pairing mode: hold Lock on the key for 5 s\u2026"
    s.keyProvisioned -> "Paired"
    else -> "Not paired"
  }

@Composable
private fun AdminPasswordDialog(onDismiss: () -> Unit, onUnlocked: () -> Unit) {
  var password by remember { mutableStateOf("") }
  var error by remember { mutableStateOf(false) }
  val submit = {
    if (AdminGate.check(password)) {
      onUnlocked()
    } else {
      password = ""
      error = true
    }
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Admin password") },
    text = {
      OutlinedTextField(
        value = password,
        onValueChange = {
          password = it
          error = false
        },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        isError = error,
        supportingText = if (error) ({ Text("Wrong password") }) else null,
      )
    },
    confirmButton = { TextButton(onClick = submit) { Text("Unlock") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun AdbTerminalDialog(onDismiss: () -> Unit, terminal: AdbTerminalViewModel = viewModel()) {
  val log by terminal.log.collectAsStateWithLifecycle()
  var commandInput by remember { mutableStateOf("") }
  var running by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val exportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
      if (uri == null) {
        Toast.makeText(context, "Export cancelled", Toast.LENGTH_SHORT).show()
        return@rememberLauncherForActivityResult
      }
      try {
        val stream = context.contentResolver.openOutputStream(uri) ?: throw java.io.IOException("cannot open file")
        stream.use { it.write(formatLog(terminal.log.value).toByteArray(Charsets.UTF_8)) }
        Toast.makeText(context, "Log exported", Toast.LENGTH_SHORT).show()
      } catch (e: Exception) {
        Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
      }
    }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(modifier = Modifier.fillMaxSize()) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("ADB terminal", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
          TextButton(onClick = onDismiss) { Text("Close") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          OutlinedTextField(
            value = commandInput,
            onValueChange = { commandInput = it },
            label = { Text("Command") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          Button(
            onClick = {
              val cmd = commandInput
              commandInput = ""
              running = true
              scope.launch {
                try {
                  terminal.runCommand(cmd)
                } finally {
                  running = false
                }
              }
            },
            enabled = commandInput.isNotBlank() && !running,
          ) {
            Text("Run")
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(onClick = terminal::clear, enabled = log.isNotEmpty()) { Text("Clear") }
          OutlinedButton(
            onClick = {
              val name = "s1-adb-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
              exportLauncher.launch(name)
            },
            enabled = log.isNotEmpty(),
          ) {
            Text("Export log")
          }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          items(log) { entry -> AdbLogRow(entry) }
        }
      }
    }
  }
}

@Composable
private fun AdbLogRow(entry: AdbLogEntry) {
  val scheme = MaterialTheme.colorScheme
  Column {
    Text(
      "${formatTimestamp(entry.timestampMs)}  ${if (entry.success) "SUCCESS" else "FAILED"}  ${entry.command}",
      style = MaterialTheme.typography.labelMedium,
      fontFamily = FontFamily.Monospace,
      color = if (entry.success) scheme.primary else scheme.error,
    )
    Text(entry.resultText, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
  }
}

private fun formatTimestamp(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

private fun formatLog(entries: List<AdbLogEntry>): String =
  entries.joinToString("") {
    "${formatTimestamp(it.timestampMs)}  ${if (it.success) "SUCCESS" else "FAILED "}  ${it.command}\n  -> ${it.resultText}\n\n"
  }
