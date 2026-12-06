package com.phantom.ghost

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.phantom.ghost.ui.*
import com.phantom.ghost.auth.AuthFlowScreen
import com.phantom.ghost.auth.SessionManager
import com.phantom.ghost.auth.SupabaseAuthRepository
import com.phantom.ghost.auth.ProfileSyncService
import com.phantom.ghost.auth.AuthRepository
import com.phantom.ghost.actions.ActionConfirmationOverlay
import com.phantom.ghost.actions.ActionExecutor
import com.phantom.ghost.actions.GhostPlan
import com.phantom.ghost.actions.GhostPlanParser
import com.phantom.ghost.monitor.ProactiveMonitor
import com.phantom.ghost.ai.LlamaEngine
import com.phantom.ghost.ai.TokenCounter
import com.phantom.ghost.ai.ConversationSummarizer
import com.phantom.ghost.ai.PersonaMode
import com.phantom.ghost.ai.PersonaManager
import com.phantom.ghost.ai.GenerationConfig
import com.phantom.ghost.audio.AudioRecorder
import com.phantom.ghost.audio.KotlinPhonemizer
import com.phantom.ghost.audio.PiperEngine
import com.phantom.ghost.audio.PiperOnnxBackend
import com.phantom.ghost.audio.WhisperEngine
import com.phantom.ghost.audio.WhisperModelManager
import com.phantom.ghost.model.ModelManager
import com.phantom.ghost.model.ModelStatus
import com.phantom.ghost.voice.MainAssistantViewModel
import com.phantom.ghost.memory.EmbeddingEngine
import com.phantom.ghost.memory.LocalMemoryManager
import com.phantom.ghost.memory.ProfileManager
import com.phantom.ghost.memory.MemoryWorkerScheduler
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private var incomingVerificationUri by mutableStateOf<Uri?>(null)
    private var activeVoiceViewModel: MainAssistantViewModel? = null

    override fun onStop() {
        activeVoiceViewModel?.cancelVoiceInteraction()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingVerificationUri = intent.data?.takeIf {
            it.scheme == "phantomghost" && it.host == "verify"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingVerificationUri = intent?.data?.takeIf {
            it.scheme == "phantomghost" && it.host == "verify"
        }
        val profileManager = ProfileManager(applicationContext)
        val sessionManager = SessionManager(applicationContext)
        val authRepository = SupabaseAuthRepository(sessionManager)
        val profileSyncService = ProfileSyncService()
        val embeddingEngine = EmbeddingEngine(applicationContext)
        val memoryManager = LocalMemoryManager(applicationContext, embeddingEngine, profileManager)
        val engine = LlamaEngine(
            tokenCounter = TokenCounter { text -> (text.length / 4).coerceAtLeast(1) },
            summarizer = ConversationSummarizer { turns ->
                turns.joinToString(" ") { "${it.role}: ${it.content}" }.take(1400)
            },
            personaManager = PersonaManager(profileManager.ghostName),
            memoryManager = memoryManager
        )
        val models = ModelManager(applicationContext)
        val actionExecutor = ActionExecutor(applicationContext)
        val proactiveMonitor = ProactiveMonitor(applicationContext)
        val voiceDirectory = File(getExternalFilesDir(null) ?: filesDir, "voices").apply { mkdirs() }
        val piper = PiperEngine(PiperOnnxBackend(phonemizer = KotlinPhonemizer(applicationContext)))
        val voiceVm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                MainAssistantViewModel(engine, WhisperEngine(), WhisperModelManager(applicationContext), AudioRecorder(), piper, voiceDirectory, memoryManager) as T
        })[MainAssistantViewModel::class.java]
        activeVoiceViewModel = voiceVm
        setContent {
                PhantomGhostApp(
                    engine, models, voiceVm, actionExecutor, proactiveMonitor, memoryManager,
                    profileManager, authRepository, sessionManager, profileSyncService,
                    incomingVerificationUri,
                    onVerificationHandled = {
                        val currentIntent = intent
                        currentIntent.data = null
                        setIntent(currentIntent)
                        incomingVerificationUri = null
                    }
                )
            }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PhantomGhostApp(engine: LlamaEngine, modelManager: ModelManager, voiceVm: MainAssistantViewModel, actionExecutor: ActionExecutor, proactiveMonitor: ProactiveMonitor, memoryManager: LocalMemoryManager, profileManager: ProfileManager, authRepository: AuthRepository, sessionManager: SessionManager, profileSyncService: ProfileSyncService, verificationUri: Uri?, onVerificationHandled: () -> Unit) {
    val context = LocalContext.current
    val screenStateHolder = rememberSaveableStateHolder()
    var activeAccountKey by rememberSaveable { mutableStateOf("unassigned") }
    fun activateAccountProfile(userId: String): Boolean {
        activeAccountKey = userId
        val onboardingComplete = profileManager.activateAccount(userId)
        engine.updateGhostName(profileManager.ghostName)
        engine.updateUserAddress(profileManager.preferredName, profileManager.selfReference)
        if (profileManager.autoLearnEnabled) MemoryWorkerScheduler.schedule(context)
        else MemoryWorkerScheduler.cancel(context)
        return onboardingComplete
    }
    val modelStatus by modelManager.modelState.collectAsState()
    val downloadProgress by modelManager.downloadProgress.collectAsState()
    val modelError by modelManager.lastError.collectAsState()
    val voiceState by voiceVm.state.collectAsState()
    val scope = rememberCoroutineScope()
    fun syncProfile() {
        scope.launch {
            val accessToken = authRepository.currentAccessToken()
            val localSession = sessionManager.load()
            if (localSession == null || accessToken.isNullOrBlank()) {
                Toast.makeText(context, "Profile saved on this device. Sign in again to sync it.", Toast.LENGTH_LONG).show()
            } else {
                profileSyncService.upsertProfile(
                    userId = localSession.userId,
                    localProfileId = profileManager.localProfileId,
                    displayName = profileManager.preferredName.ifBlank { profileManager.ghostName },
                    ghostName = profileManager.ghostName,
                    accessToken = accessToken
                ).onFailure {
                    Toast.makeText(context, it.message ?: "Profile sync failed.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    var pendingPersona by remember { mutableStateOf(PersonaMode.STANDARD) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voiceVm.startListening(pendingPersona)
        else Toast.makeText(context, "Microphone permission is required for voice input.", Toast.LENGTH_LONG).show()
    }
    var firstRunStage by rememberSaveable { mutableStateOf(FirstRunStage.CHECK_SESSION) }
    var sessionChecked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(authRepository, verificationUri) {
        if (verificationUri != null) {
            val tokenHash = verificationUri.getQueryParameter("token_hash").orEmpty()
            val type = verificationUri.getQueryParameter("type").orEmpty()
            when (val result = authRepository.verifyEmailLink(tokenHash, type)) {
                is com.phantom.ghost.auth.AuthResult.Authenticated -> {
                    firstRunStage = if (activateAccountProfile(result.session.userId)) {
                        FirstRunStage.COMPLETE
                    } else FirstRunStage.NAME_GHOST
                }
                is com.phantom.ghost.auth.AuthResult.Failure -> {
                    firstRunStage = FirstRunStage.AUTH
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                }
                com.phantom.ghost.auth.AuthResult.VerificationRequired -> {
                    firstRunStage = FirstRunStage.AUTH
                }
            }
            sessionChecked = true
            onVerificationHandled()
        } else if (!sessionChecked) {
            val accessToken = runCatching { authRepository.currentAccessToken() }.getOrNull()
            val activeSession = sessionManager.load()
            firstRunStage = if (accessToken != null && activeSession != null) {
                if (activateAccountProfile(activeSession.userId)) FirstRunStage.COMPLETE
                else FirstRunStage.NAME_GHOST
            } else FirstRunStage.AUTH
            sessionChecked = true
        }
    }
    val setupMicPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        profileManager.voiceInputEnabled = granted
        if (!granted) Toast.makeText(context, "Voice input can be enabled later in Android app permissions.", Toast.LENGTH_LONG).show()
        firstRunStage = FirstRunStage.ALWAYS_AVAILABLE
    }
    val proactivePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val calendarGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        if (calendarGranted) proactiveMonitor.schedule()
    }
    LaunchedEffect(modelManager) { modelManager.checkModelPresence() }
    var screen by rememberSaveable { mutableStateOf(PhantomScreen.ASSISTANT) }
    var contextTokens by rememberSaveable { mutableIntStateOf(1024) }
    LaunchedEffect(contextTokens) { voiceVm.setContextTokens(contextTokens) }

    BackHandler(enabled = firstRunStage == FirstRunStage.COMPLETE && screen != PhantomScreen.ASSISTANT) {
        voiceVm.cancelVoiceInteraction()
        screen = PhantomScreen.ASSISTANT
    }
    BackHandler(enabled = firstRunStage in setOf(
        FirstRunStage.NAME_GHOST, FirstRunStage.LOGO_REVEAL, FirstRunStage.VOICE_SETUP,
        FirstRunStage.ALWAYS_AVAILABLE, FirstRunStage.PERSONALIZE
    )) {
        firstRunStage = when (firstRunStage) {
            FirstRunStage.NAME_GHOST -> FirstRunStage.AUTH
            FirstRunStage.LOGO_REVEAL -> FirstRunStage.NAME_GHOST
            FirstRunStage.VOICE_SETUP -> FirstRunStage.LOGO_REVEAL
            FirstRunStage.ALWAYS_AVAILABLE -> FirstRunStage.VOICE_SETUP
            FirstRunStage.PERSONALIZE -> FirstRunStage.ALWAYS_AVAILABLE
            else -> firstRunStage
        }
    }
    var showAction by remember { mutableStateOf(false) }
    var pendingPlan by remember { mutableStateOf<GhostPlan?>(null) }
    var showBanner by remember { mutableStateOf(true) }
    PhantomDesignSystem {
        Surface(Modifier.fillMaxSize(), color=PhantomColors.PhantomBlack) {
            Column(Modifier.fillMaxSize().background(PhantomColors.PhantomBlack)) {
                AnimatedVisibility(
                    visible = firstRunStage == FirstRunStage.COMPLETE && screen != PhantomScreen.ASSISTANT && showBanner,
                    enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { -it / 3 }, animationSpec = tween(280)),
                    exit = fadeOut(tween(160)) + slideOutVertically(targetOffsetY = { -it / 3 }, animationSpec = tween(180))
                ) {
                    ProactiveBanner("PHANTOM GHOST is standing by.") { showBanner=false }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (firstRunStage != FirstRunStage.COMPLETE) {
                        AnimatedContent(
                            targetState = firstRunStage,
                            transitionSpec = {
                                (slideInVertically(initialOffsetY = { it / 7 }, animationSpec = tween(320)) +
                                    fadeIn(tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = tween(320))) togetherWith
                                    (slideOutVertically(targetOffsetY = { -it / 10 }, animationSpec = tween(220)) +
                                        fadeOut(tween(180)) + scaleOut(targetScale = 0.985f, animationSpec = tween(220)))
                            },
                            label = "phantom-first-run-transition"
                        ) { stage ->
                        when (stage) {
                            FirstRunStage.CHECK_SESSION -> Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                                CircularProgressIndicator(color = PhantomColors.GhostCyan)
                            }
                            FirstRunStage.AUTH -> AuthFlowScreen(authRepository, showSignInInitially = activeAccountKey != "unassigned") { session ->
                                firstRunStage = if (activateAccountProfile(session.userId)) {
                                    FirstRunStage.COMPLETE
                                } else FirstRunStage.NAME_GHOST
                            }
                            FirstRunStage.NAME_GHOST -> GhostNameSetupScreen { name ->
                                profileManager.ghostName = name
                                engine.updateGhostName(name)
                                syncProfile()
                                firstRunStage = FirstRunStage.LOGO_REVEAL
                            }
                            FirstRunStage.LOGO_REVEAL -> PhantomLogoRevealScreen { firstRunStage = FirstRunStage.VOICE_SETUP }
                            FirstRunStage.VOICE_SETUP -> VoiceSetupChoiceScreen(
                                onEnableVoiceInput = {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        profileManager.voiceInputEnabled = true
                                        firstRunStage = FirstRunStage.ALWAYS_AVAILABLE
                                    } else setupMicPermission.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onSkip = { profileManager.voiceInputEnabled = false; firstRunStage = FirstRunStage.ALWAYS_AVAILABLE }
                            )
                            FirstRunStage.ALWAYS_AVAILABLE -> AlwaysAvailableSetupScreen { requested ->
                                profileManager.handsFreeRequested = requested
                                firstRunStage = FirstRunStage.PERSONALIZE
                            }
                            FirstRunStage.PERSONALIZE -> PersonalAddressSetupScreen { preferred, reference ->
                                profileManager.preferredName = preferred
                                profileManager.selfReference = reference
                                engine.updateUserAddress(preferred, reference)
                                profileManager.onboardingComplete = true
                                syncProfile()
                                firstRunStage = FirstRunStage.COMPLETE
                            }
                            FirstRunStage.COMPLETE -> Unit
                        }
                        }
                    } else {
                        SharedTransitionLayout {
                            AnimatedContent(
                                targetState = screen,
                                transitionSpec = {
                                    val movingForward = targetState.ordinal > initialState.ordinal
                                    val enterOffset: (Int) -> Int = { width -> if (movingForward) width / 9 else -width / 9 }
                                    val exitOffset: (Int) -> Int = { width -> if (movingForward) -width / 12 else width / 12 }
                                    (slideInHorizontally(initialOffsetX = enterOffset, animationSpec = tween(320)) +
                                        fadeIn(tween(260)) + scaleIn(initialScale = 0.985f, animationSpec = tween(320))) togetherWith
                                        (slideOutHorizontally(targetOffsetX = exitOffset, animationSpec = tween(240)) +
                                            fadeOut(tween(200)) + scaleOut(targetScale = 0.99f, animationSpec = tween(240)))
                                },
                                label = "phantom-screen-transition"
                            ) { targetScreen ->
                                screenStateHolder.SaveableStateProvider("$activeAccountKey:${targetScreen.name}") {
                                val orbSharedModifier = Modifier.sharedElement(
                                    rememberSharedContentState(key = "phantom-orb"),
                                    animatedVisibilityScope = this
                                )
                                when(targetScreen) {
                        PhantomScreen.ONBOARDING -> OnboardingScreen(
                            onContinue = { name ->
                                profileManager.ghostName = name
                                engine.updateGhostName(name)
                                syncProfile()
                                screen = PhantomScreen.VOICE
                            },
                            orbModifier = orbSharedModifier
                        )
                        PhantomScreen.VOICE -> VoiceprintEnrollmentScreen(
                            onStart = { screen=PhantomScreen.ASSISTANT },
                            orbModifier = orbSharedModifier
                        )
                        PhantomScreen.ASSISTANT -> MainAssistantScreen(
                            onConfirmAction={ voiceVm.cancelVoiceInteraction(); showAction=true },
                            orbModifier = orbSharedModifier,
                            onOpenMemory={ voiceVm.cancelVoiceInteraction(); screen=PhantomScreen.MEMORY },
                            onOpenModels={ voiceVm.cancelVoiceInteraction(); screen=PhantomScreen.MODELS },
                            onOpenSettings={ voiceVm.cancelVoiceInteraction(); screen=PhantomScreen.SETTINGS },
                            canSend = modelStatus == ModelStatus.LOADED || modelStatus == ModelStatus.ACTIVE,
                            modelStatusLabel = when (modelStatus) {
                                ModelStatus.NOT_FOUND -> "Model not installed · open SYSTEM"
                                ModelStatus.DOWNLOADING -> "Downloading model…"
                                ModelStatus.VERIFYING -> "Verifying model…"
                                ModelStatus.READY -> "Model verified · open SYSTEM to load"
                                ModelStatus.LOADED, ModelStatus.ACTIVE -> "Neural core ready"
                                ModelStatus.ERROR -> "Model error · open SYSTEM"
                            },
                            voiceState=voiceState,
                            onStartListening={ mode ->
                                pendingPersona=mode
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voiceVm.startListening(mode)
                                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onStopListening={voiceVm.stopListening()},
                            onSend={input, mode -> engine.generateResponse(input, mode, GenerationConfig(contextTokens = contextTokens))},
                            onPlanCandidate={ raw ->
                                GhostPlanParser.parse(raw)?.let { plan -> pendingPlan = plan; showAction = true }
                            },
                            onPinMessage={ voiceVm.pinMessage(it) },
                            snackbarMessage=voiceState.snackbarMessage,
                            onSnackbarConsumed={ voiceVm.consumeSnackbar() }
                        )
                        PhantomScreen.MEMORY -> MemoryVaultScreen(
                            memoryManager = memoryManager,
                            profileManager = profileManager,
                            onAutoLearnChanged = { enabled ->
                                if (enabled) MemoryWorkerScheduler.schedule(context) else MemoryWorkerScheduler.cancel(context)
                            },
                            onRunNow = { MemoryWorkerScheduler.runNow(context) }
                        )
                        PhantomScreen.SETTINGS -> GhostSettingsScreen(
                            profileManager = profileManager,
                            onSave = { ghost, preferred, reference, handsFree ->
                                profileManager.ghostName = ghost
                                profileManager.preferredName = preferred
                                profileManager.selfReference = reference
                                profileManager.handsFreeRequested = handsFree
                                engine.updateGhostName(ghost)
                                engine.updateUserAddress(preferred, reference)
                                syncProfile()
                            },
                            onSignOut = {
                                scope.launch {
                                    voiceVm.cancelVoiceInteraction()
                                    MemoryWorkerScheduler.cancel(context)
                                    proactiveMonitor.cancel()
                                    // Clear in-memory conversation context and saved UI state before
                                    // another account can enter this process.
                                    engine.reset()
                                    PhantomScreen.values().forEach { savedScreen ->
                                        screenStateHolder.removeState("$activeAccountKey:${savedScreen.name}")
                                    }
                                    authRepository.signOut()
                                    screen = PhantomScreen.ASSISTANT
                                    showAction = false
                                    firstRunStage = FirstRunStage.AUTH
                                }
                            }
                        )
                        PhantomScreen.MODELS -> SystemHealthScreen(
                            status=modelStatus, progress=downloadProgress, error=modelError,
                            contextTokens = contextTokens,
                            onContextTokensChange = { contextTokens = it },
                            whisperModelLabel=voiceState.activeWhisperModel,
                            voiceProvenance=voiceState.ttsProvenance,
                            onDownloadOrLoad={
                                scope.launch {
                                    runCatching {
                                        when(modelStatus) {
                                            ModelStatus.READY -> modelManager.loadModel(engine)
                                            ModelStatus.NOT_FOUND, ModelStatus.ERROR -> { modelManager.downloadModel(); modelManager.loadModel(engine) }
                                            else -> Unit
                                        }
                                    }
                                }
                            },
                            onForceRedownload={scope.launch {
                                runCatching {
                                    engine.unloadModel()
                                    modelManager.forceRedownload()
                                }.onFailure {
                                    Toast.makeText(context, it.message ?: "The model could not be redownloaded.", Toast.LENGTH_LONG).show()
                                }
                            }}
                        )
                                }
                                }
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = firstRunStage == FirstRunStage.COMPLETE && screen != PhantomScreen.ASSISTANT,
                    enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(300)) + fadeIn(tween(240)),
                    exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(220)) + fadeOut(tween(180))
                ) {
                    NavigationBar(containerColor=PhantomColors.PhantomCharcoal, tonalElevation=0.dp) {
                        listOf(
                            Triple(PhantomScreen.ONBOARDING,"SETUP","⌂"),
                            Triple(PhantomScreen.VOICE,"VOICE","◉"),
                            Triple(PhantomScreen.ASSISTANT,"GHOST","✧"),
                            Triple(PhantomScreen.MEMORY,"MEMORY","◇"),
                            Triple(PhantomScreen.MODELS,"SYSTEM","▦"),
                            Triple(PhantomScreen.SETTINGS,"SETTINGS","⚙")
                        ).forEach { (target,label,icon) ->
                            val selected = screen == target
                            NavigationBarItem(
                                selected=selected,
                                onClick={ if (screen != target) { voiceVm.cancelVoiceInteraction(); screen=target } },
                                icon={
                                    AnimatedContent(
                                        targetState=selected,
                                        transitionSpec={ fadeIn(tween(160)) + scaleIn(initialScale=.72f, animationSpec=tween(180)) togetherWith fadeOut(tween(120)) + scaleOut(targetScale=.82f, animationSpec=tween(120)) },
                                        label="phantom-nav-icon"
                                    ) { active ->
                                        Text(icon,color=if(active) PhantomColors.GhostCyan else PhantomColors.Muted)
                                    }
                                },
                                label={
                                    AnimatedContent(
                                        targetState=selected,
                                        transitionSpec={ fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                                        label="phantom-nav-label"
                                    ) { active ->
                                        Text(label,style=PhantomType.label,fontSize=8.sp,
                                            color=if(active) PhantomColors.GhostCyan else PhantomColors.Muted)
                                    }
                                },
                                colors=NavigationBarItemDefaults.colors(
                                    selectedIconColor=PhantomColors.GhostCyan,selectedTextColor=PhantomColors.GhostCyan,
                                    indicatorColor=PhantomColors.GhostCyan.copy(alpha=.12f),unselectedTextColor=PhantomColors.Muted)
                            )
                        }
                    }
                }
            }
            if (firstRunStage == FirstRunStage.COMPLETE && showAction) ActionConfirmationOverlay(
                executor = actionExecutor,
                plan = pendingPlan,
                onEnableProactiveMonitor = {
                    val permissions = buildList {
                        add(Manifest.permission.READ_CALENDAR)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }.toTypedArray()
                    proactivePermission.launch(permissions)
                },
                onDisableProactiveMonitor = { proactiveMonitor.cancel() },
                onObservations = { execution ->
                    scope.launch {
                        engine.recordToolObservations(execution.observations.map {
                            "Step ${it.step}: ${it.action}. ${if (it.ok) "Dispatched" else "Failed"}. ${it.observation}"
                        })
                    }
                },
                onDismiss = { showAction = false; pendingPlan = null }
            )
        }
    }
}

private enum class FirstRunStage {
    CHECK_SESSION, AUTH, NAME_GHOST, LOGO_REVEAL, VOICE_SETUP, ALWAYS_AVAILABLE, PERSONALIZE, COMPLETE
}
