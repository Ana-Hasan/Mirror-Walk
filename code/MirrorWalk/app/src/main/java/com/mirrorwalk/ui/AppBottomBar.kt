package com.mirrorwalk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The shell's tab model is intentionally small and easy to extend with Explore/Community later. */
enum class MainTab(val route: String) {
    HOME("home"),
    EXPLORE("explore"),
    RECORD("record"),
    INBOX("direct-inbox"),
    PROFILE("profile")
}

@Composable
fun AppBottomBar(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .height(72.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 12.dp,
            tonalElevation = 3.dp
        ) {}
        Row(
            Modifier.fillMaxSize().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TabItem(
                tab = MainTab.HOME,
                selectedTab = selectedTab,
                onSelect = onSelect,
                modifier = Modifier.weight(1f)
            )
            TabItem(MainTab.EXPLORE, selectedTab, onSelect, Modifier.weight(1f))
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                FilledIconButton(
                    onClick = { onSelect(MainTab.RECORD) },
                    modifier = Modifier.size(60.dp).offset(y = (-8).dp).tapFeedback().then(
                        if (selectedTab == MainTab.RECORD) Modifier.border(2.dp, MaterialTheme.colorScheme.secondary, CircleShape)
                        else Modifier
                    ),
                    shape = CircleShape,
                    colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Open run tracker")
                }
            }
            TabItem(MainTab.INBOX, selectedTab, onSelect, Modifier.weight(1f))
            TabItem(MainTab.PROFILE, selectedTab, onSelect, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TabItem(
    tab: MainTab,
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = tab == selectedTab
    val icon = when (tab) {
        MainTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
        MainTab.PROFILE -> if (selected) Icons.Filled.Person else Icons.Outlined.PersonOutline
        MainTab.EXPLORE -> Icons.Outlined.Search
        MainTab.INBOX -> Icons.Outlined.Email
        MainTab.RECORD -> Icons.Filled.Add
    }
    val label = when (tab) {
        MainTab.HOME -> "Home"
        MainTab.PROFILE -> "Profile"
        MainTab.EXPLORE -> "Explore"
        MainTab.INBOX -> "Inbox"
        MainTab.RECORD -> "+"
    }
    val foreground = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
    val highlight = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 5.dp, horizontal = 3.dp)
            .clip(RoundedCornerShape(20.dp))
            .tapFeedback()
            .clickable(role = Role.Tab, onClick = { onSelect(tab) })
            .semantics { this.selected = selected },
        shape = RoundedCornerShape(20.dp),
        color = highlight,
        contentColor = foreground
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp))
            Text(label, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        }
    }
}
