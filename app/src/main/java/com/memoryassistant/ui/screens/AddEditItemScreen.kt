package com.memoryassistant.ui.screens

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.rememberAsyncImagePainter
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.memoryassistant.data.repository.ItemRepository
import com.memoryassistant.data.services.AudioService
import com.memoryassistant.data.services.LocationService
import com.memoryassistant.data.services.VisionService
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

private val QUICK_SPOTS = listOf(
    "Entryway Table",
    "Nightstand",
    "Kitchen Counter",
    "Office Desk",
    "Coat Pocket",
    "Car Console",
    "Living Room"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun AddEditItemScreen(
    repository: ItemRepository,
    itemId: String? = null,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var labels by remember { mutableStateOf("") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showImageOptionsDialog by remember { mutableStateOf(false) }
    var isDetectingLabels by remember { mutableStateOf(false) }
    var suggestedLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var audioTranscription by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    var isTranscribing by remember { mutableStateOf(false) }
    var isPlayingAudio by remember { mutableStateOf(false) }
    var latitude by remember { mutableStateOf<Double?>(null) }
    var longitude by remember { mutableStateOf<Double?>(null) }
    var locationName by remember { mutableStateOf("") }
    var isFetchingLocation by remember { mutableStateOf(false) }

    val isEditMode = itemId != null
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val visionService = remember { VisionService(context) }
    val audioService = remember { AudioService(context) }
    val locationService = remember { LocationService(context) }

    fun detectLabelsInImage(uri: Uri) {
        coroutineScope.launch {
            isDetectingLabels = true
            try {
                val detectedLabels = visionService.detectLabels(uri)
                suggestedLabels = detectedLabels
                if (name.isBlank() && detectedLabels.isNotEmpty()) {
                    name = visionService.suggestItemName(detectedLabels)
                }
                if (labels.isBlank() && detectedLabels.isNotEmpty()) {
                    labels = detectedLabels.joinToString(", ")
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isDetectingLabels = false
            }
        }
    }

    val cameraPermissionState = rememberPermissionState(Manifest.permission.CAMERA)
    val micPermissionState = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    val locationPermissionState = rememberPermissionState(Manifest.permission.ACCESS_FINE_LOCATION)

    fun createImageFile(ctx: Context): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = ctx.getExternalFilesDir(null)
        return File.createTempFile("JPEG_${timeStamp}_", ".jpg", storageDir)
    }

    val cameraImageFile = remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            cameraImageFile.value?.let { file ->
                val uri = Uri.fromFile(file)
                imageUri = uri
                detectLabelsInImage(uri)
            }
        }
        showImageOptionsDialog = false
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            imageUri = it
            detectLabelsInImage(it)
        }
        showImageOptionsDialog = false
    }

    LaunchedEffect(itemId) {
        if (itemId != null) {
            val existing = repository.getItemById(itemId).firstOrNull()
            existing?.let {
                name = it.name
                description = it.description ?: ""
                labels = it.labels.joinToString(", ")
                imageUri = it.imageUrl?.let { url -> Uri.parse(url) }
                audioUri = it.audioUrl?.let { url -> Uri.parse(url) }
                audioTranscription = it.audioTranscription ?: ""
                latitude = it.latitude
                longitude = it.longitude
                locationName = it.locationName ?: ""
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEditMode) "Edit Item" else "Remember an Item",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isEditMode) {
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Section 1: Details
            SectionCard(title = "1. Item Details") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Item Name *") },
                    placeholder = { Text("e.g., Car Keys, Reading Glasses") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Helpful Details") },
                    placeholder = { Text("Color, pouch, or any memory cue...") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = labels,
                    onValueChange = { labels = it },
                    label = { Text("Labels") },
                    placeholder = { Text("important, daily, work") },
                    supportingText = { Text("Separate multiple labels with commas") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Section 2: Location
            SectionCard(title = "2. Where Did You Leave It?") {
                OutlinedTextField(
                    value = locationName,
                    onValueChange = { locationName = it },
                    label = { Text("Exact spot or room") },
                    placeholder = { Text("e.g., Entryway bowl near front door") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(QUICK_SPOTS) { spot ->
                        FilterChip(
                            selected = locationName == spot,
                            onClick = { locationName = spot },
                            label = { Text(spot) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        if (!locationPermissionState.status.isGranted) {
                            locationPermissionState.launchPermissionRequest()
                            return@OutlinedButton
                        }
                        coroutineScope.launch {
                            isFetchingLocation = true
                            errorMessage = null
                            try {
                                val locationData = locationService.getCurrentLocation()
                                if (locationData != null) {
                                    latitude = locationData.latitude
                                    longitude = locationData.longitude
                                    locationName = locationData.locationName
                                }
                            } catch (e: Exception) {
                                errorMessage = "Could not fetch GPS location. You can type a spot manually."
                            } finally {
                                isFetchingLocation = false
                            }
                        }
                    },
                    enabled = !isFetchingLocation,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isFetchingLocation) "Locating..." else "Use Current GPS Location")
                }

                if (latitude != null && longitude != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "GPS saved: ${"%.4f".format(latitude)}, ${"%.4f".format(longitude)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Section 3: Photo & AI
            SectionCard(title = "3. Photo & AI Tagging") {
                if (isDetectingLabels) {
                    Text(
                        text = "Analyzing photo for item labels...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (suggestedLabels.isNotEmpty() && !isDetectingLabels) {
                    Text(
                        text = "AI detected: ${suggestedLabels.joinToString(", ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (imageUri != null) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Box {
                            Image(
                                painter = rememberAsyncImagePainter(imageUri),
                                contentDescription = "Item photo",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            IconButton(
                                onClick = {
                                    imageUri = null
                                    suggestedLabels = emptyList()
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Remove photo",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { showImageOptionsDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add Photo")
                    }
                }
            }

            // Section 4: Voice Note
            SectionCard(title = "4. Voice Memory Note") {
                if (isRecording) {
                    Text(
                        text = "Recording voice note...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                if (isTranscribing) {
                    Text(
                        text = "Transcribing audio...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (audioUri != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        if (isPlayingAudio) {
                                            audioService.stopPlayback()
                                            isPlayingAudio = false
                                        } else {
                                            audioService.playAudio(audioUri!!) {
                                                isPlayingAudio = false
                                            }
                                            isPlayingAudio = true
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlayingAudio) "Stop" else "Play",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = if (isPlayingAudio) "Playing voice note..." else "Voice note attached",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        audioService.stopPlayback()
                                        isPlayingAudio = false
                                        audioUri = null
                                        audioTranscription = ""
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete audio",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            if (audioTranscription.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "“$audioTranscription”",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            if (!micPermissionState.status.isGranted) {
                                micPermissionState.launchPermissionRequest()
                                return@OutlinedButton
                            }
                            if (isRecording) {
                                val recordedUri = audioService.stopRecording()
                                isRecording = false
                                audioUri = recordedUri
                                if (recordedUri != null) {
                                    coroutineScope.launch {
                                        isTranscribing = true
                                        try {
                                            audioTranscription = audioService.transcribeAudio(recordedUri)
                                        } catch (e: Exception) {
                                            e.printStackTrace()
                                        } finally {
                                            isTranscribing = false
                                        }
                                    }
                                }
                            } else {
                                try {
                                    audioService.startRecording()
                                    isRecording = true
                                } catch (e: Exception) {
                                    errorMessage = "Could not start recording. Check microphone permission."
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isRecording) "Stop Recording" else "Record Voice Note")
                    }
                }
            }

            Button(
                onClick = {
                    errorMessage = null
                    if (name.isBlank()) {
                        errorMessage = "Please enter an item name."
                        return@Button
                    }
                    isLoading = true
                    coroutineScope.launch {
                        try {
                            val labelsList = labels.split(",")
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }

                            val spot = locationName.trim().ifBlank { null }

                            if (isEditMode && itemId != null) {
                                val originalItem = repository.getItemById(itemId).firstOrNull()
                                if (originalItem != null) {
                                    val updatedItem = originalItem.copy(
                                        name = name.trim(),
                                        description = description.trim().ifBlank { null },
                                        labels = labelsList,
                                        imageUrl = imageUri?.toString(),
                                        audioUrl = audioUri?.toString(),
                                        audioTranscription = audioTranscription.trim().ifBlank { null },
                                        latitude = latitude,
                                        longitude = longitude,
                                        locationName = spot
                                    )
                                    repository.updateItem(updatedItem)
                                }
                            } else {
                                repository.addItem(
                                    name = name.trim(),
                                    description = description.trim().ifBlank { null },
                                    labels = labelsList,
                                    imageUrl = imageUri?.toString(),
                                    audioUrl = audioUri?.toString(),
                                    audioTranscription = audioTranscription.trim().ifBlank { null },
                                    latitude = latitude,
                                    longitude = longitude,
                                    locationName = spot
                                )
                            }
                            isLoading = false
                            onSaved()
                        } catch (e: Exception) {
                            isLoading = false
                            errorMessage = e.message ?: "Failed to save item."
                        }
                    }
                },
                enabled = !isLoading && name.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (isEditMode) "Save Changes" else "Remember Item",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showImageOptionsDialog) {
        AlertDialog(
            onDismissRequest = { showImageOptionsDialog = false },
            title = { Text("Add Photo") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            if (cameraPermissionState.status.isGranted) {
                                val file = createImageFile(context)
                                cameraImageFile.value = file
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.provider",
                                    file
                                )
                                cameraLauncher.launch(uri)
                            } else {
                                cameraPermissionState.launchPermissionRequest()
                                showImageOptionsDialog = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Take Photo", modifier = Modifier.weight(1f))
                    }
                    TextButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Choose from Gallery", modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showImageOptionsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Item?") },
            text = { Text("Are you sure you want to permanently remove \"$name\"?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch {
                            if (itemId != null) {
                                repository.deleteItemById(itemId)
                                showDeleteDialog = false
                                onSaved()
                            }
                        }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
