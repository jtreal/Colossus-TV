// Colossus TV. GPL-3.0.
package app.tiviate.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tiviate.data.NetworkChecks
import app.tiviate.data.CheckState
import app.tiviate.data.CheckResult
import app.tiviate.data.checkExplanation
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.glass.*
import kotlinx.coroutines.*

@Composable
fun NetworkDiagnostics() {
    val graph = LocalGraph.current
    val ctx = LocalContext.current.applicationContext
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<CheckResult>()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var checks by remember { mutableStateOf<NetworkChecks?>(null) }
    var note by remember { mutableStateOf("") }
    fun cancel() {
        job?.cancel()
        checks?.stop()
        job = null
        checks = null
        rows = rows.filterNot { it.state == CheckState.RUNNING }
        note = "Stopped. No further checks will run."
    }
    DisposableEffect(Unit) {
        onDispose { job?.cancel(); checks?.stop() }
    }
    fun run() {
        if (job != null) return
        rows = emptyList()
        note = ""
        val test = NetworkChecks(graph, ctx)
        checks = test
        job = scope.launch {
            try { test.run { rows = it } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { note = "Unable to read the active playlist. Check its settings." }
            finally {
                if (test === checks) { job = null; checks = null }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xff123675), Midnight)))) {
        val small = maxWidth < 640.dp
        val pad = if (small) 16.dp else 36.dp
        Column(Modifier.fillMaxSize().padding(horizontal = pad, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TabletBack { nav.back() }
                Copy("Network diagnostics", if (small) 23 else 30, Modifier.weight(1f), FontWeight.Bold, lines = 2)
            }
            Spacer(Modifier.height(12.dp))
            val label = if (job != null) "Stop" else if (rows.isEmpty()) "Run checks" else "Run again"
            Pill(label, if (job != null) Icons.Rounded.Stop else Icons.Rounded.NetworkCheck,
                primary = true, small = true, modifier = Modifier.testTag("run_network_checks")) {
                if (job != null) cancel() else run()
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(vertical = 14.dp)) {
                item {
                    Copy(when {
                        note.isNotBlank() -> note
                        rows.isEmpty() -> "Test the active IPTV playlist. Short requests check the account and one sample per stream type. They can use a subscription connection. No video is saved."
                        else -> checkExplanation(rows)
                    }, 17, colour = Mist, lines = 8)
                }
                items(rows, key = { it.label }) { result ->
                    val colour = when (result.state) {
                        CheckState.OK -> Color(0xff76f3cb)
                        CheckState.FAILED -> Color(0xffffba9c)
                        else -> Mist
                    }
                    val status = when (result.state) {
                        CheckState.OK -> "Passed"
                        CheckState.FAILED -> "Failed"
                        CheckState.SKIPPED -> "Skipped"
                        CheckState.RUNNING -> "Checking"
                    }
                    Row(Modifier.fillMaxWidth().background(Pane, RoundedCornerShape(14.dp)).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Copy(result.label, 18, weight = FontWeight.SemiBold, lines = 2)
                            Copy(result.note, 15, colour = Mist, lines = 4)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Copy(status, 16, colour = colour)
                            result.ms?.let { Copy("$it ms", 14, colour = Mist) }
                        }
                    }
                }
                item {
                    Copy("Times include the request and first data. Addresses, account names and passwords are hidden.", 15, colour = Mist, lines = 4)
                    Spacer(Modifier.height(10.dp))
                    Pill("Back to settings", Icons.Rounded.Settings, small = true) { nav.back() }
                }
            }
        }
    }
}
