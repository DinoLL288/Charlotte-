package com.charlotte.luke.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.SessionStore
import com.charlotte.luke.nativeapp.data.createCharlotteApi
import com.charlotte.luke.nativeapp.ui.CalendarScreen
import com.charlotte.luke.nativeapp.ui.GalleryScreen
import com.charlotte.luke.nativeapp.ui.HubScreen
import com.charlotte.luke.nativeapp.ui.LoginScreen
import com.charlotte.luke.nativeapp.ui.MoodScreen
import com.charlotte.luke.nativeapp.ui.PlantScreen
import com.charlotte.luke.nativeapp.ui.theme.CharlotteLukeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sessionStore = SessionStore(applicationContext)
        val repository = CharlotteRepository(createCharlotteApi(sessionStore), sessionStore)
        setContent {
            CharlotteLukeTheme {
                CharlotteApp(repository, sessionStore)
            }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: String) {
    Hub("hub", "Hub", "💛"),
    Calendar("calendar", "Calendar", "📅"),
    Mood("mood", "Mood", "😊"),
    Plant("plant", "Plant", "🪴"),
    Gallery("gallery", "Gallery", "🖼️"),
}

@Composable
private fun CharlotteApp(repository: CharlotteRepository, sessionStore: SessionStore) {
    var signedInUser by remember { mutableStateOf(sessionStore.user?.takeIf { sessionStore.isSignedIn }) }
    val navController = rememberNavController()

    if (signedInUser == null) {
        LoginScreen(
            repository = repository,
            onSignedIn = { user -> signedInUser = user },
        )
        return
    }

    val user = signedInUser ?: return
    Scaffold(
        bottomBar = {
            NavigationBar {
                val backStackEntry by navController.currentBackStackEntryAsState()
                val current = backStackEntry?.destination?.route?.substringBefore("/")
                for (tab in Tab.entries) {
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Text(tab.icon) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Hub.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Tab.Hub.route) {
                HubScreen(repository, user, onSignOut = {
                    repository.signOut()
                    signedInUser = null
                })
            }
            composable(Tab.Calendar.route) { CalendarScreen(repository, user) }
            composable(Tab.Mood.route) { MoodScreen(repository, user) }
            composable(Tab.Plant.route) { PlantScreen(repository, user) }
            composable(Tab.Gallery.route) { GalleryScreen(repository) }
        }
    }
}
