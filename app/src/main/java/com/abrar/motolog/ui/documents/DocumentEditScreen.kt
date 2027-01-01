package com.abrar.motolog.ui.documents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator
import com.abrar.motolog.shared.domain.model.DocumentType

private const val MS_PER_DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentEditScreen(
    onNavigateBack: () -> Unit,
    onSaved: (Long) -> Unit,
    viewModel: DocumentEditViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val form = uiState.form
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.savedId) { uiState.savedId?.let(onSaved) }
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val pickPhotos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris -> viewModel.addAttachments(uris) }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.addAttachments(listOf(uri))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (uiState.isNew) "Add document" else "Edit document", fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.Close, contentDescription = "Discard changes")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { viewModel.save() },
                        enabled = !uiState.isLoading && !uiState.isSaving && !uiState.isAttaching
                    ) { Text("Save") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SelectField(
                label = "Type",
                value = form.type.displayName,
                options = DocumentType.entries.map { it.displayName },
                onSelect = { index -> viewModel.setType(DocumentType.entries[index]) }
            )

            if (form.type == DocumentType.OTHER) {
                OutlinedTextField(
                    value = form.customName,
                    onValueChange = { v -> viewModel.updateForm { it.copy(customName = v) } },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. FASTag, warranty card") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (form.type.belongsToBike) {
                val options = listOf("No bike") + uiState.bikes.map { bike ->
                    if (bike.isArchived) "${bike.name} (archived)" else bike.name
                }
                val selectedIndex = uiState.bikes.indexOfFirst { it.id == form.bikeId } + 1
                SelectField(
                    label = "Bike",
                    value = options.getOrElse(selectedIndex) { "No bike" },
                    options = options,
                    onSelect = { index ->
                        val bikeId = if (index == 0) null else uiState.bikes[index - 1].id
                        viewModel.updateForm { it.copy(bikeId = bikeId) }
                    }
                )
            }

            OutlinedTextField(
                value = form.number,
                onValueChange = { v -> viewModel.updateForm { it.copy(number = v) } },
                label = { Text(numberLabel(form.type)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth()
            )

            if (form.type != DocumentType.LICENCE && form.type != DocumentType.RC) {
                OutlinedTextField(
                    value = form.provider,
                    onValueChange = { v -> viewModel.updateForm { it.copy(provider = v) } },
                    label = { Text(if (form.type == DocumentType.INSURANCE) "Insurer (optional)" else "Issued by (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            DateField(
                label = "Issue date (optional)",
                epochDay = form.issuedDateEpochDay,
                onChange = { d -> viewModel.updateForm { it.copy(issuedDateEpochDay = d) } }
            )
            DateField(
                label = if (form.type == DocumentType.RC) "Expiry date (optional)" else "Expiry date",
                epochDay = form.expiryDateEpochDay,
                onChange = { d -> viewModel.updateForm { it.copy(expiryDateEpochDay = d) } },
                supportingText = when {
                    form.type == DocumentType.RC -> "An RC is usually valid for 15 years. Leave empty if you're not sure."
                    form.expiryDateEpochDay == null -> "Add an expiry date to get reminders."
                    else -> null
                }
            )

            OutlinedTextField(
                value = form.notes,
                onValueChange = { v -> viewModel.updateForm { it.copy(notes = v) } },
                label = { Text("Notes (optional)") },
                minLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(4.dp))
            SectionLabel("Attachments")
            if (form.attachments.isNotEmpty()) {
                AttachmentStrip(
                    names = form.attachments,
                    fileStore = viewModel.fileStore,
                    onRemove = viewModel::removeAttachment
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = !uiState.isAttaching
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add photo")
                }
                OutlinedButton(
                    onClick = { pickPdf.launch(arrayOf("application/pdf")) },
                    enabled = !uiState.isAttaching
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add PDF")
                }
                if (uiState.isAttaching) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
            Text(
                text = "Files stay on this phone. App backups keep the details but not the files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun numberLabel(type: DocumentType): String = when (type) {
    DocumentType.LICENCE -> "Licence number (optional)"
    DocumentType.RC -> "Registration number (optional)"
    DocumentType.INSURANCE -> "Policy number (optional)"
    DocumentType.PUC -> "Certificate number (optional)"
    else -> "Number (optional)"
}

/** A read-only text field that opens a menu of [options]. */
@Composable
private fun SelectField(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { expanded = true }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(
    label: String,
    epochDay: Long?,
    onChange: (Long?) -> Unit,
    supportingText: String? = null
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = epochDay?.let { DocumentExpiryCalculator.formatDate(it) }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = { Text("Pick a date") },
            trailingIcon = {
                if (epochDay != null) {
                    IconButton(onClick = { onChange(null) }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear $label")
                    }
                } else {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null)
                }
            },
            supportingText = supportingText?.let { { Text(it) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        // Tapping anywhere except the clear button opens the picker.
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(end = if (epochDay != null) 48.dp else 0.dp, bottom = if (supportingText != null) 20.dp else 0.dp)
                .clickable { showPicker = true }
        )
    }

    if (showPicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = epochDay?.let { it * MS_PER_DAY })
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    // DatePicker reports UTC midnight of the chosen day, so this is exact.
                    state.selectedDateMillis?.let { onChange(Math.floorDiv(it, MS_PER_DAY)) }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = state)
        }
    }
}
