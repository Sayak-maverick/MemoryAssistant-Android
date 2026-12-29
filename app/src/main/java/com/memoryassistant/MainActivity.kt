package com.memoryassistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.memoryassistant.data.database.AppDatabase
import com.memoryassistant.data.models.Item
import com.memoryassistant.data.repository.ItemRepository
import com.memoryassistant.data.services.AuthService
import com.memoryassistant.ui.components.ItemCard
import com.memoryassistant.ui.screens.AddEditItemScreen
import com.memoryassistant.ui.screens.LoginScreen
import com.memoryassistant.ui.theme.MemoryAssistantTheme

class MainActivity : ComponentActivity() {

    private val authService = AuthService()
    private lateinit var database: AppDatabase
    private lateinit var repository: ItemRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        database = AppDatabase.getDatabase(applicationContext)
        repository = ItemRepository(database.itemDao())

        setContent {
            MemoryAssistantTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AuthenticationFlow(authService, repository)
                }
            }
        }
    }
}

@Composable
fun AuthenticationFlow(authService: AuthService, repository: ItemRepository) {
    var isLoggedIn by remember { mutableStateOf(authService.isUserLoggedIn()) }
    var isLocalMode by remember { mutableStateOf(false) }

    if (isLoggedIn || isLocalMode) {
        HomeScreen(
            repository = repository,
            isCloudSynced = isLoggedIn,
            onLogout = {
                if (isLoggedIn) authService.signOut()
                isLoggedIn = false
                isLocalMode = false
            }
        )
    } else {
        LoginScreen(
            authService = authService,
            onLoginSuccess = {
                isLoggedIn = true
                isLocalMode = false
            },
            onContinueOffline = {
                isLocalMode = true
            }
        )
    }
}

@Composable
fun HomeScreen(
    repository: ItemRepository,
    isCloudSynced: Boolean = false,
    onLogout: () -> Unit = {}
) {
    var currentScreen by remember { mutableStateOf<String?>(null) }
    val items by repository.getAllItems().collectAsState(initial = emptyList())
    var seededOnce by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!seededOnce && items.isEmpty()) {
            seededOnce = true
            repository.insertDummyData()
        }
    }

    when (currentScreen) {
        null -> {
            HomeScreenContent(
                items = items,
                isCloudSynced = isCloudSynced,
                onLogout = onLogout,
                onAddItem = { currentScreen = "add" },
                onEditItem = { itemId -> currentScreen = itemId }
            )
        }
        "add" -> {
            AddEditItemScreen(
                repository = repository,
                itemId = null,
                onBack = { currentScreen = null },
                onSaved = { currentScreen = null }
            )
        }
        else -> {
            AddEditItemScreen(
                repository = repository,
                itemId = currentScreen,
                onBack = { currentScreen = null },
                onSaved = { currentScreen = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenContent(
    items: List<Item>,
    isCloudSynced: Boolean,
    onLogout: () -> Unit,
    onAddItem: () -> Unit,
    onEditItem: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }

    val availableTags = remember(items) {
        items.flatMap { it.labels }
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(6)
    }

    val filteredItems = remember(items, searchQuery, selectedFilter) {
        items.filter { item ->
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                (item.description?.lowercase()?.contains(q) == true) ||
                (item.locationName?.lowercase()?.contains(q) == true) ||
                (item.audioTranscription?.lowercase()?.contains(q) == true) ||
                item.labels.any { it.lowercase().contains(q) }

            val matchesFilter = when (selectedFilter) {
                "All" -> true
                "Located" -> !item.locationName.isNullOrBlank() || item.latitude != null
                "Voice" -> item.audioUrl != null || !item.audioTranscription.isNullOrBlank()
                else -> item.labels.any { it.equals(selectedFilter, ignoreCase = true) }
            }

            matchesQuery && matchesFilter
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Memory Assistant",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isCloudSynced) "${items.size} items · Cloud synced" else "${items.size} items · Local vault",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onLogout) {
                        Text(
                            text = if (isCloudSynced) "Sign Out" else "Sign In",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddItem,
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                shape = RoundedCornerShape(16.dp),
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Remember Item", fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Where did I leave...?") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // Filter Chips
            val filters = listOf("All", "Located", "Voice") + availableTags
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filters) { filter ->
                    val label = if (filter in listOf("All", "Located", "Voice")) filter else "#$filter"
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(label) }
                    )
                }
            }

            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (items.isEmpty()) "Your memory vault is empty" else "No matching items",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (items.isEmpty()) "Tap Remember Item to save your first spot." else "Try a different search word or reset your filter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        ItemCard(
                            item = item,
                            onClick = { onEditItem(item.id) }
                        )
                    }
                }
            }
        }
    }
}
