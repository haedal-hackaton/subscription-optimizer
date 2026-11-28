package com.example.suboptimizer

import android.app.DatePickerDialog
import android.content.DialogInterface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun NextPaymentDatePicker(
    initialDate: LocalDate,
    onSelect: (LocalDate?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    DisposableEffect(context, initialDate) {
        val dialog = DatePickerDialog(
            context,
            { _, year, month, day -> onSelect(LocalDate.of(year, month + 1, day)) },
            initialDate.year,
            initialDate.monthValue - 1,
            initialDate.dayOfMonth
        )
        dialog.setButton(DialogInterface.BUTTON_NEUTRAL, "지우기") { _, _ -> onSelect(null) }
        dialog.setOnDismissListener { onDismiss() }
        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).text = "설정"
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}

@Composable
internal fun SubscriptionAppPicker(
    selectedPackage: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val installed by produceState<Result<List<CatalogApp>>?>(null, context) {
        value = withContext(Dispatchers.IO) { runCatching { findLaunchableApps(context) } }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val options = (CatalogService.apps + installed?.getOrNull().orEmpty()).distinctBy { it.packageName }
    val search = query.trim()
    val matches = options.filter { app ->
        app.displayName.contains(search, ignoreCase = true) ||
            app.packageName.contains(search, ignoreCase = true)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("연결 앱 선택") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("앱 이름 검색") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (installed == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                if (installed?.isFailure == true) Text("설치 앱 목록을 불러오지 못했어요.")
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    if (matches.isEmpty() && installed != null) {
                        item { Text("일치하는 앱이 없어요.", Modifier.padding(vertical = 12.dp)) }
                    }
                    items(matches, key = { it.packageName }) { app ->
                        val selected = app.packageName == selectedPackage
                        Row(
                            Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                                onSelect(app.packageName)
                            }.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected, onClick = null)
                            Text(app.displayName)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        dismissButton = { TextButton(onClick = { onSelect(null) }) { Text("연결하지 않음") } }
    )
}
