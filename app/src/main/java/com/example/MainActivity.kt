package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.signOutFromFamilyAccount
import com.example.data.HomestayRepository
import com.example.data.LanguagePreferences
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsFor
import com.example.ui.HomestayViewModel
import com.example.ui.MainAppShell
import com.example.ui.theme.HomestayTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val languagePreferences = remember(context) { LanguagePreferences(context) }
            val savedLanguage by languagePreferences.languageFlow
                .collectAsStateWithLifecycle(initialValue = AppLanguage.EN)

            var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUser = auth.currentUser
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }

            HomestayTheme(useMarathiTypography = savedLanguage == AppLanguage.MR) {
                CompositionLocalProvider(LocalAppStrings provides stringsFor(savedLanguage)) {
                    val user = currentUser
                    if (user == null) {
                        AuthScreen(
                            selectedLanguage = savedLanguage,
                            onLanguageSelected = { lang ->
                                scope.launch { languagePreferences.setLanguage(lang) }
                            },
                            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
                        )
                    } else {
                        val uid = user.uid
                        val credentialManager = remember(context) { CredentialManager.create(context) }
                        key(uid) {
                            val vm: HomestayViewModel = viewModel(
                                key = uid,
                                factory = viewModelFactory {
                                    initializer {
                                        val app = checkNotNull(this[APPLICATION_KEY]) {
                                            "APPLICATION_KEY missing from CreationExtras"
                                        }
                                        val databaseId = app.getString(R.string.firestore_database_id)
                                        val db = FirebaseFirestore.getInstance(databaseId)
                                        val repo = HomestayRepository(db)
                                        HomestayViewModel(
                                            appContext = app.applicationContext,
                                            repository = repo,
                                            languagePreferences = LanguagePreferences(app),
                                            currentUserId = uid,
                                            userDisplayName = user.displayName ?: "Family Host",
                                            userEmail = user.email.orEmpty()
                                        )
                                    }
                                }
                            )
                            MainAppShell(
                                viewModel = vm,
                                onLanguageSelected = { lang ->
                                    scope.launch { languagePreferences.setLanguage(lang) }
                                },
                                onSignOut = {
                                    signOutFromFamilyAccount(
                                        credentialManager = credentialManager,
                                        scope = scope
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
