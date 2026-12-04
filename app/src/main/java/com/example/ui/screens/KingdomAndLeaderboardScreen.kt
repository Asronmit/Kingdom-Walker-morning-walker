package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Alliance
import com.example.data.model.Battle
import com.example.data.model.Friendship
import com.example.data.model.GeoPointData
import com.example.data.model.Kingdom
import com.example.data.model.ProgressionRules
import com.example.data.model.Territory
import com.example.data.model.UserProfile
import com.example.data.remote.LocalPreferences
import com.example.engine.TerritoryCaptureEngine
import com.example.tracking.LiveTrackingSnapshot
import com.example.tracking.rememberLiveDeviceLocation
import com.example.ui.components.AvatarBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.components.RoyalGoldButton
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryBlue
import com.example.ui.theme.TerritoryGreen
import com.example.ui.theme.TerritoryPurple
import com.example.ui.theme.TerritoryRed

// --- ARENA WRAPPER (Clean 2-Segment Switcher: Ranks | Battles) ---

@Composable
fun ArenaScreen(
    profile: UserProfile,
    currentUserId: String,
    battles: List<Battle>,
    kingdoms: List<Kingdom>,
    friendships: List<Friendship>,
    alliances: List<Alliance>,
    initialTab: Int = 0,
    onRespondToBattle: (String, Boolean) -> Unit,
    onChallengeKingdom: (Kingdom) -> Unit,
    onConcludeBattle: (Battle) -> Unit,
    onGoToMapToWalk: () -> Unit,
    onSendFriendRequest: (Kingdom) -> Unit,
    onRespondFriendRequest: (String, Boolean) -> Unit,
    onCreateAlliance: (String, String, String, String) -> Unit,
    onJoinAlliance: (Alliance) -> Unit
) {
    var arenaTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Leaderboard", "Battles").forEachIndexed { idx, label ->
                val active = arenaTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) TerritoryPurple else Color.Transparent)
                        .clickable { arenaTab = idx }
                        .padding(vertical = 10.dp)
                        .testTag("arena_tab_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (arenaTab == 0) {
            LeaderboardScreen(
                profile = profile,
                currentUserId = currentUserId,
                kingdoms = kingdoms,
                friendships = friendships,
                alliances = alliances,
                onSendFriendRequest = onSendFriendRequest,
                onRespondFriendRequest = onRespondFriendRequest,
                onChallengeKingdom = onChallengeKingdom,
                onCreateAlliance = onCreateAlliance,
                onJoinAlliance = onJoinAlliance
            )
        } else {
            BattleScreen(
                profile = profile,
                currentUserId = currentUserId,
                battles = battles,
                rivalKingdoms = kingdoms,
                onRespondToBattle = onRespondToBattle,
                onChallengeKingdom = onChallengeKingdom,
                onConcludeBattle = onConcludeBattle,
                onGoToMapToWalk = onGoToMapToWalk
            )
        }
    }
}

// --- MY KINGDOM MANAGEMENT SCREEN ---

@Composable
fun MyKingdomScreen(
    profile: UserProfile,
    currentUserId: String,
    allTerritories: List<Territory>,
    onBack: () -> Unit,
    onUpdateKingdomBranding: (name: String, bannerColor: String, emblem: String) -> Unit
) {
    BackHandler(onBack = onBack)

    val myTerritories = remember(allTerritories, currentUserId) {
        allTerritories.filter { it.ownerId == currentUserId }
    }
    val context = LocalContext.current
    val localPrefs = remember(context) { LocalPreferences(context.applicationContext) }
    val savedMapLoc by localPrefs.savedMapLocation.collectAsStateWithLifecycle(initialValue = null)

    var showCustomizeDialog by remember { mutableStateOf(false) }
    var mapZoom by remember { mutableFloatStateOf(15.8f) }
    var mapPan by remember { mutableStateOf(Offset.Zero) }
    val (deviceLoc, _) = rememberLiveDeviceLocation(
        enabled = savedMapLoc == null && myTerritories.isEmpty()
    )

    val useSavedPin = savedMapLoc != null
    val effectivePoint = if (useSavedPin) savedMapLoc?.toGeoPoint() else (deviceLoc.point ?: savedMapLoc?.toGeoPoint())
    val effectivePlaceLabel = if (useSavedPin) {
        savedMapLoc?.label ?: profile.city
    } else {
        deviceLoc.placeLabel ?: savedMapLoc?.label ?: profile.city.ifBlank { "India" }
    }

    val center = myTerritories.firstOrNull()?.let { GeoPointData(it.centerLat, it.centerLng) }
        ?: effectivePoint
        ?: TerritoryCaptureEngine.DEFAULT_FALLBACK_CENTER

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("my_kingdom_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                    }
                    Column {
                        Text(profile.kingdomName, style = MaterialTheme.typography.headlineSmall, color = RoyalGold)
                        Text(
                            "Lv.${profile.level} ${profile.rankTitle} • ${effectivePlaceLabel.ifBlank { "My Realm" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { showCustomizeDialog = true },
                    modifier = Modifier.testTag("customize_kingdom_btn")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = "Customize Kingdom", tint = RoyalGold)
                }
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.5.dp, TerritoryPurple.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
            ) {
                TacticalKingdomMapCanvas(
                    center = center,
                    zoomLevel = mapZoom,
                    panOffset = mapPan,
                    onPanZoom = { p, z ->
                        mapZoom = (mapZoom + (z - 1f) * 2.5f).coerceIn(4.0f, 19.0f)
                        mapPan = Offset(mapPan.x + p.x, mapPan.y + p.y)
                    },
                    satelliteMode = false,
                    currentUserId = currentUserId,
                    territories = allTerritories,
                    tracking = LiveTrackingSnapshot(),
                    deviceLocation = effectivePoint,
                    deviceAccuracyMeters = if (useSavedPin) 0f else deviceLoc.accuracyMeters
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xB807111F))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GoldenCrownEmblem(modifier = Modifier.size(28.dp))
                    Text("Your Kingdom", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    Text(ProgressionRules.formatArea(profile.totalAreaSqM), style = MaterialTheme.typography.titleLarge, color = RoyalGold)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KingdomStatBox("Zones", "${profile.territoryCount}", TerritoryPurple, Modifier.weight(1f))
                KingdomStatBox("Strength", "%,d".format(profile.kingdomStrength), RoyalGold, Modifier.weight(1f))
                KingdomStatBox("Win Rate", "${profile.winRatePercent}%", EmeraldSuccess, Modifier.weight(1f))
            }
        }

        item {
            Text("Captured Territories", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        }
        if (myTerritories.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No territories captured yet. Open the Map tab and complete a walking loop to claim your first territory!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(myTerritories, key = { it.id }) { t ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = ProgressionRules.formatArea(t.areaSqM),
                                style = MaterialTheme.typography.titleMedium,
                                color = RoyalGold
                            )
                            Text(
                                text = "%,d steps • %s".format(t.stepsUsed, ProgressionRules.formatDistance(t.distanceMeters)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (t.status == "CONTESTED") DangerCrimson.copy(alpha = 0.22f) else TerritoryPurple.copy(alpha = 0.25f)
                        ) {
                            Text(
                                text = t.status,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (t.status == "CONTESTED") DangerCrimson else Color(0xFFE0B3FF),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomizeDialog) {
        var newName by remember(profile.kingdomName) { mutableStateOf(profile.kingdomName) }
        var newColor by remember(profile.bannerColor) { mutableStateOf(profile.bannerColor) }
        var newEmblem by remember(profile.bannerEmblem) { mutableStateOf(profile.bannerEmblem) }
        val colors = listOf("purple" to TerritoryPurple, "gold" to RoyalGold, "blue" to TerritoryBlue, "red" to TerritoryRed, "green" to TerritoryGreen)

        AlertDialog(
            onDismissRequest = { showCustomizeDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Customize Kingdom & Territory", color = RoyalGold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Kingdom / Territory Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Banner Color", style = MaterialTheme.typography.labelMedium, color = RoyalGold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        colors.forEach { (key, col) ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(if (newColor == key) 3.dp else 1.dp, if (newColor == key) Color.White else Color.Transparent, CircleShape)
                                    .clickable { newColor = key }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.trim().length >= 2) {
                            onUpdateKingdomBranding(newName.trim(), newColor, newEmblem)
                            showCustomizeDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomizeDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun KingdomStatBox(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier, contentPadding = PaddingValues(12.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = valueColor)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// --- STREAMLINED LEADERBOARD, FRIENDS & ALLIANCES ---

private enum class LeaderboardScope(val label: String) {
    GLOBAL("Global"), COUNTRY("Country"), CITY("City"), FRIENDS("Friends")
}

private enum class LeaderboardMetric(val label: String) {
    STEPS("Steps"), TERRITORY("Territory"), BATTLES("Wins")
}

@Composable
fun LeaderboardScreen(
    profile: UserProfile,
    currentUserId: String,
    kingdoms: List<Kingdom>,
    friendships: List<Friendship>,
    alliances: List<Alliance>,
    onSendFriendRequest: (Kingdom) -> Unit,
    onRespondFriendRequest: (String, Boolean) -> Unit,
    onChallengeKingdom: (Kingdom) -> Unit,
    onCreateAlliance: (String, String, String, String) -> Unit,
    onJoinAlliance: (Alliance) -> Unit
) {
    var activeSection by remember { mutableIntStateOf(0) } // 0=Ranks, 1=Friends, 2=Alliances
    var selectedScope by remember { mutableStateOf(LeaderboardScope.GLOBAL) }
    var selectedMetric by remember { mutableStateOf(LeaderboardMetric.STEPS) }
    var searchQuery by remember { mutableStateOf("") }
    var showCreateAllianceDialog by remember { mutableStateOf(false) }

    val acceptedFriendIds = remember(friendships, currentUserId) {
        friendships.filter { it.status == "ACCEPTED" }
            .flatMap { it.memberUids }
            .filter { it != currentUserId }
            .toSet()
    }

    val filteredRanked = remember(kingdoms, selectedScope, selectedMetric, acceptedFriendIds, profile) {
        val scoped = when (selectedScope) {
            LeaderboardScope.GLOBAL -> kingdoms
            LeaderboardScope.COUNTRY -> kingdoms.filter { profile.country.isBlank() || it.country.equals(profile.country, ignoreCase = true) }
            LeaderboardScope.CITY -> kingdoms.filter { profile.city.isBlank() || it.city.equals(profile.city, ignoreCase = true) }
            LeaderboardScope.FRIENDS -> kingdoms.filter { it.ownerId == currentUserId || it.ownerId in acceptedFriendIds }
        }
        when (selectedMetric) {
            LeaderboardMetric.STEPS -> scoped.sortedByDescending { it.totalSteps }
            LeaderboardMetric.TERRITORY -> scoped.sortedByDescending { it.totalAreaSqM }
            LeaderboardMetric.BATTLES -> scoped.sortedByDescending { it.battlesWon }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Rankings", "Friends", "Alliances").forEachIndexed { idx, title ->
                    val active = activeSection == idx
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) RoyalGold else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { activeSection = idx }
                            .testTag("leaderboard_section_$idx")
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (active) MidnightNavy else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        when (activeSection) {
            0 -> {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LeaderboardScope.entries) { scope ->
                            val selected = scope == selectedScope
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) TerritoryPurple.copy(alpha = 0.85f) else Color.Transparent,
                                border = BorderStroke(1.dp, if (selected) RoyalGold else Color.White.copy(alpha = 0.2f)),
                                modifier = Modifier.clickable { selectedScope = scope }.testTag("scope_${scope.name.lowercase()}")
                            ) {
                                Text(
                                    scope.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        items(LeaderboardMetric.entries) { metric ->
                            val selected = metric == selectedMetric
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) NeonCyan.copy(alpha = 0.22f) else Color.Transparent,
                                border = BorderStroke(1.dp, if (selected) NeonCyan else Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier.clickable { selectedMetric = metric }.testTag("metric_${metric.name.lowercase()}")
                            ) {
                                Text(
                                    metric.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) NeonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                itemsIndexed(filteredRanked, key = { _, k -> k.ownerId }) { index, k ->
                    val rank = index + 1
                    val isMe = k.ownerId == currentUserId
                    val metricText = when (selectedMetric) {
                        LeaderboardMetric.STEPS -> "%,d Steps".format(k.totalSteps)
                        LeaderboardMetric.TERRITORY -> ProgressionRules.formatArea(k.totalAreaSqM)
                        LeaderboardMetric.BATTLES -> "${k.battlesWon} Wins"
                    }
                    val medalColor = when (rank) {
                        1 -> RoyalGold
                        2 -> Color(0xFFD1D5DB)
                        3 -> Color(0xFFCD7F32)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        goldBorder = rank <= 3 || isMe,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (rank <= 3) medalColor.copy(alpha = 0.22f) else Color.Transparent)
                                    .border(1.dp, if (rank <= 3) medalColor else Color.Transparent, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("$rank", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = medalColor)
                            }
                            Spacer(Modifier.width(10.dp))
                            AvatarBadge(k.avatarId, k.ownerDisplayName, size = 38.dp, borderColor = medalColor)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMe) "${k.ownerDisplayName} (You)" else k.ownerDisplayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${k.kingdomName} • Lv.${k.level}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = metricText,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (rank == 1) RoyalGold else NeonCyan
                            )
                        }
                    }
                }
            }

            1 -> {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search players or kingdoms") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("friends_search_input")
                    )
                }

                val pendingIncoming = friendships.filter { it.status == "PENDING" && it.recipientId == currentUserId }
                if (pendingIncoming.isNotEmpty()) {
                    item { Text("Incoming Requests", style = MaterialTheme.typography.titleMedium, color = RoyalGold) }
                    items(pendingIncoming, key = { it.id }) { req ->
                        GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = true) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(req.requesterName, style = MaterialTheme.typography.titleSmall, color = Color.White)
                                    Text(req.requesterKingdomName, style = MaterialTheme.typography.labelSmall, color = RoyalGold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onRespondFriendRequest(req.id, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess, contentColor = MidnightNavy)
                                    ) { Text("Accept") }
                                    TextButton(onClick = { onRespondFriendRequest(req.id, false) }) { Text("Decline") }
                                }
                            }
                        }
                    }
                }

                val searchResults = kingdoms.filter { k ->
                    k.ownerId != currentUserId && (
                        searchQuery.isBlank() ||
                            k.ownerDisplayName.contains(searchQuery, ignoreCase = true) ||
                            k.kingdomName.contains(searchQuery, ignoreCase = true)
                        )
                }
                if (searchResults.isEmpty()) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "No other players found yet. Invite friends to join Step Kingdom!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(searchResults, key = { it.ownerId }) { target ->
                        val alreadyFriend = target.ownerId in acceptedFriendIds
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    AvatarBadge(target.avatarId, target.ownerDisplayName, size = 38.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(target.ownerDisplayName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                        Text("${target.kingdomName} • ${ProgressionRules.formatArea(target.totalAreaSqM)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (!alreadyFriend) {
                                        IconButton(onClick = { onSendFriendRequest(target) }) {
                                            Icon(Icons.Filled.PersonAdd, contentDescription = "Add Friend", tint = NeonCyan)
                                        }
                                    }
                                    IconButton(onClick = { onChallengeKingdom(target) }) {
                                        Icon(Icons.Filled.Shield, contentDescription = "Challenge", tint = DangerCrimson)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                item {
                    RoyalGoldButton(
                        text = "Create Alliance",
                        onClick = { showCreateAllianceDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "create_alliance_btn"
                    )
                }
                if (alliances.isEmpty()) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Filled.Groups, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(36.dp))
                                Spacer(Modifier.height(6.dp))
                                Text("No Alliances Yet", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    "Create the first alliance to team up with friends.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(alliances, key = { it.id }) { alliance ->
                        val isMember = currentUserId in alliance.memberUids
                        GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = isMember) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("[${alliance.tag}] ${alliance.name}", style = MaterialTheme.typography.titleMedium, color = RoyalGold)
                                    Text(
                                        "${alliance.memberCount} Members • ${ProgressionRules.formatArea(alliance.totalAreaSqM)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!isMember) {
                                    Button(
                                        onClick = { onJoinAlliance(alliance) },
                                        colors = ButtonDefaults.buttonColors(containerColor = TerritoryPurple)
                                    ) {
                                        Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Join")
                                    }
                                } else {
                                    Text("Joined", style = MaterialTheme.typography.labelMedium, color = EmeraldSuccess)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateAllianceDialog) {
        var name by remember { mutableStateOf("") }
        var tag by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateAllianceDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Create Alliance", color = RoyalGold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Alliance Name") }, singleLine = true)
                    OutlinedTextField(value = tag, onValueChange = { tag = it.take(6) }, label = { Text("Tag (2-6 chars)") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, maxLines = 2)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.trim().length >= 2 && tag.trim().length >= 2) {
                            onCreateAlliance(name.trim(), tag.trim(), desc.trim(), "shield")
                            showCreateAllianceDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateAllianceDialog = false }) { Text("Cancel") }
            }
        )
    }
}
