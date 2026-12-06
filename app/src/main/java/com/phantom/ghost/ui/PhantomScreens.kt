package com.phantom.ghost.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import com.phantom.ghost.ai.PersonaMode
import com.phantom.ghost.ai.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

enum class PhantomScreen { ONBOARDING, VOICE, ASSISTANT, MEMORY, MODELS, SETTINGS }
enum class AgentState { IDLE, LISTENING, THINKING, ACTING }
enum class ThoughtKind { THOUGHT, ACTION, OBSERVATION }

@Composable
fun PhantomBrandHeader(compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Image(painterResource(com.phantom.ghost.R.drawable.phantom_emblem_official), contentDescription = "PHANTOM GHOST emblem", modifier = Modifier.size(if (compact) 38.dp else 52.dp), contentScale = ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PHANTOM", color = PhantomColors.GhostWhite, fontSize = if (compact) 16.sp else 21.sp,
                fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
            Spacer(Modifier.width(5.dp))
            Text("GHOST", color = PhantomColors.GhostCyan, fontSize = if (compact) 16.sp else 21.sp,
                fontWeight = FontWeight.Black, letterSpacing = 1.sp)
        }
    }
}

@Composable
fun PhantomMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * .5f, h * .04f); lineTo(w * .84f, h * .28f); lineTo(w * .94f, h * .55f)
            lineTo(w * .72f, h * .72f); lineTo(w * .64f, h * .96f); lineTo(w * .5f, h * .82f)
            lineTo(w * .36f, h * .96f); lineTo(w * .28f, h * .72f); lineTo(w * .06f, h * .55f)
            lineTo(w * .16f, h * .28f); close()
        }
        drawPath(p, Brush.linearGradient(listOf(PhantomColors.GhostCyan, PhantomColors.PhantomPurple)),
            style = Stroke(width = size.minDimension * .055f, cap = StrokeCap.Round))
        drawLine(PhantomColors.GhostCyan, Offset(w*.30f,h*.43f), Offset(w*.46f,h*.52f), size.minDimension*.05f)
        drawLine(PhantomColors.GhostCyan, Offset(w*.70f,h*.43f), Offset(w*.54f,h*.52f), size.minDimension*.05f)
    }
}

@Composable
fun PhantomOrb(
    size: Dp = 76.dp,
    state: AgentState = AgentState.IDLE,
    loading: Boolean = false,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "phantom-orb")
    val idleScale by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Reverse),
        label = "orb-idle-breath"
    )
    val listeningScale by transition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Reverse),
        label = "orb-listening-pulse"
    )
    val thinkingRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "orb-thinking-rotation"
    )
    var actingPeak by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state == AgentState.ACTING) {
            actingPeak = true
            kotlinx.coroutines.delay(280)
            actingPeak = false
        } else {
            actingPeak = false
        }
    }
    val actingScale by animateFloatAsState(
        targetValue = if (actingPeak) 1.1f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "orb-acting-snap"
    )
    val scale = when (state) {
        AgentState.IDLE -> idleScale
        AgentState.LISTENING -> listeningScale
        AgentState.THINKING -> 1f
        AgentState.ACTING -> actingScale
    }
    val glow = when (state) {
        AgentState.LISTENING -> PhantomColors.GhostCyan
        AgentState.THINKING -> PhantomColors.PhantomPurple
        AgentState.ACTING -> PhantomColors.GhostCyan
        AgentState.IDLE -> PhantomColors.PhantomPurple.copy(alpha = .42f)
    }
    Box(
        modifier = modifier.size(size).scale(scale)
            .glowEffect(glow, if (state == AgentState.IDLE) 10.dp else 22.dp)
            .clip(CircleShape)
            .drawBehind {
                val canvasSize = this.size
                val radius = canvasSize.minDimension / 2f
                val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                val brush = if (state == AgentState.THINKING) {
                    val radians = Math.toRadians(thinkingRotation.toDouble())
                    val delta = Offset(
                        (kotlin.math.cos(radians) * radius).toFloat(),
                        (kotlin.math.sin(radians) * radius).toFloat()
                    )
                    Brush.linearGradient(
                        colors = listOf(PhantomColors.GhostCyan, PhantomColors.PhantomPurple, PhantomColors.GhostCyan),
                        start = center - delta,
                        end = center + delta
                    )
                } else if (state == AgentState.ACTING) {
                    Brush.sweepGradient(
                        listOf(PhantomColors.GhostCyan, PhantomColors.PhantomPurple, PhantomColors.GhostCyan),
                        center = center
                    )
                } else {
                    Brush.radialGradient(
                        listOf(
                            glow.copy(alpha = if (state == AgentState.IDLE) .22f else .65f),
                            PhantomColors.PhantomBlack,
                            PhantomColors.PhantomBlack
                        ),
                        center = center,
                        radius = radius
                    )
                }
                drawCircle(brush = brush, radius = radius, center = center)
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(com.phantom.ghost.R.drawable.phantom_emblem_official),
            contentDescription = "PHANTOM GHOST orb",
            modifier = Modifier.fillMaxSize(.88f),
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.animateContentSize(animationSpec = tween(240)).glassCard().padding(16.dp), content = content)
}

@Composable
private fun ScreenTitle(kicker: String, title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(kicker, style = PhantomType.label, color = PhantomColors.GhostCyan)
        Text(title, color = PhantomColors.GhostWhite, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = PhantomColors.Muted, fontSize = 13.sp)
    }
}

@Composable
fun OnboardingScreen(onContinue: (String) -> Unit, orbModifier: Modifier = Modifier) {
    var name by rememberSaveable { mutableStateOf("") }
    BoxWithConstraints(Modifier.fillMaxSize().background(PhantomColors.PhantomBlack).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val gap = 28.dp.toPx()
            for (x in 0..(size.width/gap).toInt()) for (y in 0..(size.height/gap).toInt())
                drawCircle(PhantomColors.GhostCyan.copy(alpha=.10f), 1.1.dp.toPx(), Offset(x*gap,y*gap))
        }
        val availableWidth = maxWidth
        Column(Modifier.fillMaxWidth(.88f).widthIn(max=460.dp).verticalScroll(rememberScrollState()).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            PhantomOrb(size = if (availableWidth < 380.dp) 112.dp else 148.dp, state = AgentState.IDLE, modifier = orbModifier)
            PhantomBrandHeader()
            Text("INTELLIGENCE BEYOND THE ORDINARY", style=PhantomType.label, color=PhantomColors.GhostCyan, textAlign=TextAlign.Center)
            GlassCard(Modifier.fillMaxWidth()) {
                Text("NAME YOUR GHOST", style=PhantomType.label, color=PhantomColors.PhantomPurple)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value=name, onValueChange={name=it}, modifier=Modifier.fillMaxWidth(),
                    placeholder={Text("Name your Ghost…", color=PhantomColors.Muted)}, singleLine=true,
                    shape=PhantomShapes.Input, colors=OutlinedTextFieldDefaults.colors(
                        focusedBorderColor=PhantomColors.GhostCyan, unfocusedBorderColor=PhantomColors.GhostCyan.copy(alpha=.35f)))
            }
            PhantomButton("CONTINUE", Modifier.fillMaxWidth(), enabled=name.isNotBlank(), onClick={ onContinue(name.trim()) })
        }
    }
}

@Composable
fun VoiceprintEnrollmentScreen(onStart: () -> Unit, orbModifier: Modifier = Modifier) {
    Column(
        Modifier.fillMaxSize().background(PhantomColors.PhantomBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        PhantomBrandHeader(compact = true)
        ScreenTitle("VOICE / INPUT", "Voice enrollment", "Set up voice input for conversations with Ghost.")
        Box(Modifier.size(184.dp).then(orbModifier), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(PhantomColors.GhostCyan.copy(alpha = .18f), style = Stroke(width = 5.dp.toPx()))
                drawCircle(PhantomColors.PhantomPurple.copy(alpha = .55f), radius = size.minDimension * .43f,
                    style = Stroke(width = 1.dp.toPx()))
            }
            WaveformIcon(Modifier.size(116.dp))
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("MICROPHONE ACCESS", style = PhantomType.label, color = PhantomColors.GhostCyan)
            Text(
                "Voice input is used only when you choose to speak. Speaker recognition and voiceprint enrollment are not enabled in this build, and this screen does not record or upload a voice sample.",
                color = PhantomColors.Muted, fontSize = 12.sp
            )
        }
        PhantomButton("CONTINUE TO VOICE INPUT", Modifier.fillMaxWidth(), onClick = onStart)
    }
}

@Composable
fun LiveAudioWaveform(level: Float, modifier: Modifier = Modifier) {
    val animatedLevel by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 90),
        label = "live-microphone-level"
    )
    Canvas(modifier) {
        val bars = 15
        val centerY = size.height / 2f
        val step = size.width / bars
        val stroke = (step * 0.42f).coerceAtLeast(1.dp.toPx())
        for (index in 0 until bars) {
            val shape = 0.18f + 0.82f * kotlin.math.abs(kotlin.math.sin(index * 0.68f))
            val amplitude = (0.08f + animatedLevel * shape).coerceIn(0.08f, 1f)
            val halfHeight = size.height * 0.46f * amplitude
            val x = step * (index + 0.5f)
            drawLine(
                color = PhantomColors.GhostCyan.copy(alpha = 0.55f + 0.4f * amplitude),
                start = Offset(x, centerY - halfHeight),
                end = Offset(x, centerY + halfHeight),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}
@Composable
fun WaveformIcon(modifier: Modifier = Modifier) {
    val transition= rememberInfiniteTransition(label="wave")
    val phase by transition.animateFloat(0f,1f,infiniteRepeatable(tween(1000),RepeatMode.Restart),label="phase")
    Canvas(modifier) {
        val bars=19
        for(i in 0 until bars) {
            val x=size.width*(i+.5f)/bars
            val amp=(.18f + .72f*kotlin.math.abs(kotlin.math.sin(i*.7f+phase*6.28f))).toFloat()
            drawLine(PhantomColors.GhostCyan.copy(alpha=.45f+.5f*amp), Offset(x,size.height*(.5f-amp*.42f)),
                Offset(x,size.height*(.5f+amp*.42f)), size.width*.025f, StrokeCap.Round)
        }
    }
}

@Composable
fun MainAssistantScreen(
    onConfirmAction: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit = {},
    canSend: Boolean = true,
    modelStatusLabel: String = "MODEL STATUS UNKNOWN",
    voiceState: com.phantom.ghost.voice.VoiceUiState = com.phantom.ghost.voice.VoiceUiState(),
    onStartListening: (PersonaMode) -> Unit = {},
    onStopListening: () -> Unit = {},
    onSend: (String, PersonaMode) -> Flow<String>,
    onPlanCandidate: (String) -> Unit = {},
    onPinMessage: (ChatMessage) -> Unit = {},
    snackbarMessage: String? = null,
    onSnackbarConsumed: () -> Unit = {},
    orbModifier: Modifier = Modifier
) {
    var message by rememberSaveable { mutableStateOf("") }
    var activePersonaMode by rememberSaveable { mutableStateOf(PersonaMode.STANDARD) }
    var entries by rememberSaveable {
        mutableStateOf(arrayListOf(
            "Neural interface initialized. Load a verified local GGUF model to begin inference.",
            "Persona changes response style; they do not disable safety or permission checks."
        ))
    }
    var appendVersion by rememberSaveable { mutableIntStateOf(0) }
    fun appendEntry(value: String) {
        entries = ArrayList((entries + value).takeLast(100))
        appendVersion++
    }
    fun replaceLastEntry(value: String) {
        if (entries.isNotEmpty()) entries = ArrayList(entries.dropLast(1) + value)
    }
    var state by remember { mutableStateOf(AgentState.IDLE) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastUserMessage by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(snackbarMessage) {
        if (!snackbarMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMessage)
            onSnackbarConsumed()
        }
    }
    var generating by remember { mutableStateOf(false) }
    var lastVoiceTranscript by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(voiceState.transcript) {
        val transcript = voiceState.transcript.trim()
        if (transcript.isBlank()) {
            lastVoiceTranscript = null
        } else if (transcript != lastVoiceTranscript) {
            lastVoiceTranscript = transcript
            appendEntry("YOU (VOICE): $transcript")
            appendEntry("PHANTOM (VOICE): …")
        }
    }
    LaunchedEffect(voiceState.response) {
        if (voiceState.response.isNotBlank()) {
            val line = "PHANTOM (VOICE): " + voiceState.response
            if (entries.lastOrNull()?.startsWith("PHANTOM (VOICE): ") == true) replaceLastEntry(line) else appendEntry(line)
        }
    }
    LaunchedEffect(voiceState.error) {
        val error = voiceState.error
        if (!error.isNullOrBlank() && entries.lastOrNull() == "PHANTOM (VOICE): …") {
            replaceLastEntry("CORE STATUS: $error")
        }
    }
    var lastThoughtEvent by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(voiceState.thoughtEvents) {
        voiceState.thoughtEvents.lastOrNull()?.let { event ->
            if (event != lastThoughtEvent) {
                val category = if (event.startsWith("MEMORY_RETRIEVED")) "MEMORY / RECALL" else "VOICE / TTS"
                appendEntry("$category · $event")
                lastThoughtEvent = event
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 700.dp || maxWidth < 360.dp
        Scaffold(containerColor=PhantomColors.PhantomBlack, bottomBar={}, snackbarHost={ SnackbarHost(snackbarHostState) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=if(compact) 14.dp else 20.dp)) {
                Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=12.dp), verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.SpaceBetween) {
                    PhantomBrandHeader(compact=true)
                    StatusBadge("LOCAL CORE",PhantomColors.GhostCyan)
                }
                val orbState = when {
                    voiceState.listening -> AgentState.LISTENING
                    generating || voiceState.voiceGenerating || voiceState.transcribing || voiceState.preparing -> AgentState.THINKING
                    else -> state
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Column {
                        Text("THOUGHT STREAM",style=PhantomType.label,color=PhantomColors.PhantomPurple)
                        Text(when {
                            voiceState.preparing -> "Preparing Whisper model…"
                            voiceState.listening -> "LISTENING · Speak now"
                            voiceState.transcribing -> "Transcribing audio…"
                            voiceState.voiceGenerating -> "Generating voice response…"
                            generating -> "Generating response…"
                            canSend -> "Ready when you are."
                            else -> modelStatusLabel
                        }, color=if (voiceState.listening) PhantomColors.GhostCyan else PhantomColors.Muted,fontSize=12.sp)
                    }
                    PhantomOrb(48.dp,state=orbState,loading=generating || voiceState.transcribing || voiceState.preparing,modifier=orbModifier)
                }
                PersonaToggle(activePersonaMode, enabled = !generating && !voiceState.voiceGenerating && !voiceState.listening && !voiceState.preparing && !voiceState.transcribing) { activePersonaMode = it }
                androidx.compose.animation.AnimatedVisibility(
                    visible = voiceState.transcript.isNotBlank(),
                    enter = androidx.compose.animation.fadeIn(tween(180)) + androidx.compose.animation.expandVertically(animationSpec = tween(220)),
                    exit = androidx.compose.animation.fadeOut(tween(120)) + androidx.compose.animation.shrinkVertically(animationSpec = tween(160))
                ) { LiveTranscriptText(voiceState.transcript) }
                androidx.compose.animation.AnimatedVisibility(
                    visible = voiceState.error != null,
                    enter = androidx.compose.animation.fadeIn(tween(160)) + androidx.compose.animation.expandVertically(animationSpec = tween(180)),
                    exit = androidx.compose.animation.fadeOut(tween(120)) + androidx.compose.animation.shrinkVertically(animationSpec = tween(140))
                ) { voiceState.error?.let { error -> Text(error,Modifier.fillMaxWidth().padding(top=6.dp),color=Color(0xFFFF8585),fontSize=12.sp) } }
                val lazyListState = rememberLazyListState()
                // Animate once when a new row is appended. Do not restart the scroll animation
                // for every streamed token update to the same response row.
                LaunchedEffect(appendVersion) {
                    if (entries.isNotEmpty()) lazyListState.animateScrollToItem(entries.lastIndex)
                }
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(top=10.dp,bottom=8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(entries, key = { index, item -> if (index == entries.lastIndex) "latest:$appendVersion" else "$index:$item" }) { _, item ->
                        val kind = when {
                            item.startsWith("YOU", ignoreCase = true) -> ThoughtKind.THOUGHT
                            item.startsWith("ACTION", ignoreCase = true) ||
                                item.startsWith("CORE STATUS:", ignoreCase = true) -> ThoughtKind.ACTION
                            else -> ThoughtKind.OBSERVATION
                        }
                        ThoughtStreamItem(kind, item)
                    }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(5.dp), modifier=Modifier.fillMaxWidth().padding(bottom=10.dp)) {
                    OutlinedButton(onClick=onOpenMemory,enabled=enabled = !generating && !voiceState.voiceGenerating && !voiceState.listening && !voiceState.preparing && !voiceState.transcribing,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=3.dp,vertical=8.dp)) { Text("MEMORY",fontSize=8.sp,maxLines=1) }
                    OutlinedButton(onClick=onOpenModels,enabled=enabled = !generating && !voiceState.voiceGenerating && !voiceState.listening && !voiceState.preparing && !voiceState.transcribing,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=3.dp,vertical=8.dp)) { Text("SYSTEM",fontSize=8.sp,maxLines=1) }
                    OutlinedButton(onClick=onOpenSettings,enabled=enabled = !generating && !voiceState.voiceGenerating && !voiceState.listening && !voiceState.preparing && !voiceState.transcribing,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=3.dp,vertical=8.dp)) { Text("SETTINGS",fontSize=8.sp,maxLines=1) }
                    OutlinedButton(onClick=onConfirmAction,enabled=enabled = !generating && !voiceState.voiceGenerating && !voiceState.listening && !voiceState.preparing && !voiceState.transcribing,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=3.dp,vertical=8.dp)) { Text("ACTIONS",fontSize=8.sp,maxLines=1) }
                    OutlinedButton(onClick={ if (lastUserMessage.isNotBlank()) onPinMessage(ChatMessage("user", lastUserMessage)) }, enabled=lastUserMessage.isNotBlank(), modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=3.dp,vertical=8.dp)) { Text("PIN",fontSize=8.sp,maxLines=1) }
                }
                Surface(Modifier.fillMaxWidth().padding(bottom=12.dp),shape=RoundedCornerShape(28.dp),
                    color=PhantomColors.PhantomCharcoal,border=androidx.compose.foundation.BorderStroke(1.dp,PhantomColors.GhostCyan.copy(alpha=.3f))) {
                    Row(Modifier.padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                        if (voiceState.listening) {
                            TextButton(onClick=onStopListening) { Text("STOP",color=Color(0xFFFF8585)) }
                            LiveAudioWaveform(
                                level = voiceState.audioLevel,
                                modifier = Modifier.width(62.dp).height(26.dp)
                            )
                        } else {
                            TextButton(
                                enabled=canSend && !generating && !voiceState.voiceGenerating && !voiceState.preparing && !voiceState.transcribing,
                                onClick={onStartListening(activePersonaMode)}
                            ) { Text("🎙",fontSize=18.sp,color=PhantomColors.GhostCyan) }
                        }
                        OutlinedTextField(value=message,onValueChange={message=it},modifier=Modifier.weight(1f),
                            placeholder={Text("Type a message…",fontSize=13.sp)},singleLine=true,
                            colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=Color.Transparent,focusedBorderColor=Color.Transparent))
                        TextButton(
                            enabled = message.isNotBlank() && !generating && !voiceState.voiceGenerating && !voiceState.preparing && canSend && !voiceState.listening && !voiceState.transcribing,
                            onClick = {
                                val input = message.trim()
                                lastUserMessage = input
                                message = ""
                                generating = true
                                state = AgentState.ACTING
                                appendEntry("YOU: " + input)
                                appendEntry("PHANTOM: …")
                                scope.launch {
                                    val response = StringBuilder()
                                    try {
                                        onSend(input, activePersonaMode).collect { fragment ->
                                            response.append(fragment)
                                            replaceLastEntry("PHANTOM: " + response.toString())
                                        }
                                        if (response.isEmpty()) replaceLastEntry("No response was returned.")
                                        else onPlanCandidate(response.toString())
                                    } catch (cancelled: CancellationException) {
                                        replaceLastEntry("CORE STATUS: Response interrupted before completion.")
                                        throw cancelled
                                    } catch (error: Throwable) {
                                        replaceLastEntry("CORE STATUS: " + (error.message ?: error.javaClass.simpleName))
                                    } finally {
                                        generating = false
                                        state = AgentState.IDLE
                                    }
                                }
                            }
                        ) { Text("SEND",color=PhantomColors.GhostCyan) }
                    }
                }
            }
        }
    }
}

@Composable
fun LiveTranscriptText(transcript: String) {
    GlassCard(Modifier.fillMaxWidth().padding(top=8.dp)) {
        Text("LIVE TRANSCRIPT",style=PhantomType.label,color=PhantomColors.GhostCyan)
        Text(transcript,color=PhantomColors.GhostWhite,fontSize=13.sp,lineHeight=19.sp)
    }
}

@Composable
fun PersonaToggle(mode: PersonaMode, enabled: Boolean = true, onModeChange: (PersonaMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)
            .glassCard().padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val standardSelected = mode == PersonaMode.STANDARD
        val standardBorder by animateColorAsState(
            targetValue = if (standardSelected) PhantomColors.GhostWhite else PhantomColors.Muted.copy(alpha = .35f),
            animationSpec = tween(220),
            label = "persona-standard-border"
        )
        val alternateBorder by animateColorAsState(
            targetValue = if (!standardSelected) PhantomColors.GhostCyan else PhantomColors.PhantomPurple.copy(alpha = .45f),
            animationSpec = tween(220),
            label = "persona-alternate-border"
        )
        val standardFill by animateColorAsState(
            targetValue = if (standardSelected) PhantomColors.GhostWhite.copy(alpha = .10f) else Color.Transparent,
            animationSpec = tween(220),
            label = "persona-standard-fill"
        )
        val alternateFill by animateColorAsState(
            targetValue = if (!standardSelected) PhantomColors.PhantomPurple.copy(alpha = .18f) else Color.Transparent,
            animationSpec = tween(220),
            label = "persona-alternate-fill"
        )
        OutlinedButton(
            onClick = { onModeChange(PersonaMode.STANDARD) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(
                1.dp, standardBorder
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = standardFill
            )
        ) { Text("STANDARD", style = PhantomType.label, color = PhantomColors.GhostWhite) }
        OutlinedButton(
            onClick = { onModeChange(PersonaMode.UNRESTRICTED) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(
                1.dp, alternateBorder
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = alternateFill
            )
        ) { Text("UNRESTRICTED", style = PhantomType.label, color = PhantomColors.GhostCyan) }
    }
}

@Composable
fun ThoughtStreamItem(kind: ThoughtKind, text: String) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val revealOffset by animateDpAsState(
        targetValue = if (revealed) 0.dp else 4.dp,
        animationSpec = tween(durationMillis = 150),
        label = "thought-token-offset"
    )
    val revealAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "thought-token-alpha"
    )
    GlassCard(Modifier.fillMaxWidth().offset(y = revealOffset).alpha(revealAlpha)) {
        Row(verticalAlignment=Alignment.Top) {
            Text(kind.name,modifier=Modifier.width(94.dp),style=PhantomType.label,color=PhantomColors.GhostCyan)
            Text(text,color=PhantomColors.GhostWhite,style=PhantomType.data,lineHeight=19.sp)
        }
    }
}

@Composable
fun ActionConfirmationDialog(description: String, onConfirm: () -> Unit, onAbort: () -> Unit) {
    Dialog(onDismissRequest=onAbort) {
        GlassCard(Modifier.fillMaxWidth()) {
            Text("ACTION REQUEST",style=PhantomType.label,color=PhantomColors.GhostCyan)
            Spacer(Modifier.height(10.dp))
            Text("PHANTOM GHOST is about to:",color=PhantomColors.GhostWhite,fontWeight=FontWeight.Bold)
            Text(description,color=PhantomColors.GhostWhite)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                PhantomButton("CONFIRM",Modifier.weight(1f),onClick=onConfirm)
                OutlinedButton(onClick=onAbort,modifier=Modifier.weight(1f)) { Text("ABORT",color=PhantomColors.Muted) }
            }
        }
    }
}

@Composable
fun MemoryProfileScreen() {
    LazyColumn(Modifier.fillMaxSize().padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { ScreenTitle("PERSONAL DATA","Memory & profile","Your local assistant workspace.") }
        item { GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment=Alignment.CenterVertically) { Image(painterResource(com.phantom.ghost.R.drawable.phantom_emblem_official), contentDescription = "Ghost avatar", modifier = Modifier.size(64.dp), contentScale = ContentScale.Fit); Spacer(Modifier.width(14.dp))
                Column { Text("GHOST PROFILE",style=PhantomType.label,color=PhantomColors.GhostCyan); Text("Your Phantom identity",fontSize=19.sp,color=PhantomColors.GhostWhite) } }
        } }
        item { MemoryGraph(Modifier.fillMaxWidth().height(150.dp)) }
        item { Text("RECENT MEMORY",style=PhantomType.label,color=PhantomColors.PhantomPurple) }
        items(listOf("Conversation context","Assistant preferences","Saved local notes")) { title ->
            GlassCard(Modifier.fillMaxWidth()) { Text(title,color=PhantomColors.GhostWhite); Text("Stored in your local profile",fontSize=11.sp,color=PhantomColors.Muted) }
        }
        item { Text("SETTINGS",style=PhantomType.label,color=PhantomColors.PhantomPurple) }
        items(listOf("Voice Lock","Model Selection","Power Mode")) { setting ->
            GlassCard(Modifier.fillMaxWidth()) { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(setting,color=PhantomColors.GhostWhite); Text("CONFIGURE  ›",style=PhantomType.label,color=PhantomColors.GhostCyan)
            } }
        }
    }
}

@Composable
fun MemoryGraph(modifier: Modifier = Modifier) {
    Canvas(modifier.glassCard().padding(12.dp)) {
        val points=listOf(Offset(size.width*.5f,size.height*.5f),Offset(size.width*.2f,size.height*.25f),
            Offset(size.width*.8f,size.height*.24f),Offset(size.width*.25f,size.height*.78f),Offset(size.width*.76f,size.height*.76f))
        points.drop(1).forEach { drawLine(PhantomColors.GhostCyan.copy(alpha=.45f),points[0],it,2.dp.toPx()) }
        points.forEachIndexed { i,p -> drawCircle(if(i==0) PhantomColors.PhantomPurple else PhantomColors.GhostCyan,
            if(i==0) 9.dp.toPx() else 6.dp.toPx(),p) }
    }
}

@Composable
fun SmartNotificationBanner(text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp).glassCard()
        .clickable(onClick=onClick).padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(42.dp).background(PhantomColors.GhostCyan))
        Spacer(Modifier.width(12.dp)); PhantomMark(Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) {
            Text("GHOST NOTICE",style=PhantomType.label,color=PhantomColors.GhostCyan)
            Text(text,color=PhantomColors.GhostWhite,fontSize=12.sp)
            Text("TAP TO DISMISS",style=PhantomType.label,color=PhantomColors.Muted)
        }
    }
}

@Composable
fun ModelManagerScreen(
    status: com.phantom.ghost.model.ModelStatus,
    progress: Float,
    whisperModelLabel: String = "Not loaded",
    voiceProvenance: String = "LJSpeech voice not loaded",
    error: String?,
    onDownloadOrLoad: () -> Unit,
    onForceRedownload: () -> Unit,
    contextTokens: Int = 1024,
    onContextTokensChange: (Int) -> Unit = {}
) {
    var confirmRedownload by remember { mutableStateOf(false) }
    val androidContext = LocalContext.current
    var memoryInfo by remember { mutableStateOf(ActivityManager.MemoryInfo()) }
    val activityManager = remember {
        androidContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    }
    LaunchedEffect(activityManager) {
        while (true) {
            val sample = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(sample)
            memoryInfo = sample
            kotlinx.coroutines.delay(1_000L)
        }
    }
    val totalRamGb = memoryInfo.totalMem / (1024f * 1024f * 1024f)
    val usedRamGb = (memoryInfo.totalMem - memoryInfo.availMem) / (1024f * 1024f * 1024f)
    val ramFraction = if (memoryInfo.totalMem > 0L) {
        ((memoryInfo.totalMem - memoryInfo.availMem).toFloat() / memoryInfo.totalMem).coerceIn(0f, 1f)
    } else 0f
    val statusText = when (status) {
        com.phantom.ghost.model.ModelStatus.NOT_FOUND -> "NOT FOUND"
        com.phantom.ghost.model.ModelStatus.DOWNLOADING -> "DOWNLOADING · ${(progress * 100).toInt()}%"
        com.phantom.ghost.model.ModelStatus.VERIFYING -> "VERIFYING SHA-256"
        com.phantom.ghost.model.ModelStatus.READY -> "READY · NOT LOADED"
        com.phantom.ghost.model.ModelStatus.LOADED -> "LOADED"
        com.phantom.ghost.model.ModelStatus.ACTIVE -> "ACTIVE"
        com.phantom.ghost.model.ModelStatus.ERROR -> "ERROR"
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)) {
        ScreenTitle("DEVICE / PERFORMANCE","System health","Model files are stored in this app's private storage.")
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("DEVICE RAM", style = PhantomType.label, color = PhantomColors.GhostCyan)
                Text("%.1f / %.1f GB".format(usedRamGb, totalRamGb), style = PhantomType.data, color = PhantomColors.GhostWhite)
            }
            LinearProgressIndicator(
                progress = { ramFraction },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                color = if (ramFraction > .85f) PhantomColors.PhantomPurple else PhantomColors.GhostCyan,
                trackColor = PhantomColors.GhostCyan.copy(alpha = .12f)
            )
            Text("Live Android memory estimate · available RAM %.1f GB".format(memoryInfo.availMem / (1024f * 1024f * 1024f)),
                fontSize = 11.sp, color = PhantomColors.Muted)
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("MODEL STATUS",style=PhantomType.label,color=PhantomColors.GhostCyan)
            Text(com.phantom.ghost.model.ModelManager.MODEL_NAME,color=PhantomColors.GhostWhite,fontWeight=FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            StatusBadge(statusText, if (status == com.phantom.ghost.model.ModelStatus.ERROR) Color.Red else PhantomColors.GhostCyan)
            Text("Download size: approximately 2.02 GB · requires a stable connection and sufficient free storage.",
                fontSize=12.sp,color=PhantomColors.Muted)
            if (status == com.phantom.ghost.model.ModelStatus.DOWNLOADING || status == com.phantom.ghost.model.ModelStatus.VERIFYING) {
                LinearProgressIndicator(progress={ if (status == com.phantom.ghost.model.ModelStatus.VERIFYING) 1f else progress },
                    modifier=Modifier.fillMaxWidth(), color=PhantomColors.GhostCyan)
            }
            if (error != null) Text(error,color=Color(0xFFFF7777),fontSize=12.sp)
            Spacer(Modifier.height(8.dp))
            PhantomButton(
                when (status) {
                    com.phantom.ghost.model.ModelStatus.NOT_FOUND, com.phantom.ghost.model.ModelStatus.ERROR -> "DOWNLOAD MODEL"
                    com.phantom.ghost.model.ModelStatus.READY -> "LOAD MODEL"
                    com.phantom.ghost.model.ModelStatus.LOADED, com.phantom.ghost.model.ModelStatus.ACTIVE -> "MODEL LOADED"
                    else -> "PLEASE WAIT"
                },
                Modifier.fillMaxWidth(),
                enabled = status == com.phantom.ghost.model.ModelStatus.NOT_FOUND ||
                    status == com.phantom.ghost.model.ModelStatus.ERROR ||
                    status == com.phantom.ghost.model.ModelStatus.READY,
                onClick = onDownloadOrLoad
            )
            OutlinedButton(onClick={ confirmRedownload = true }, modifier=Modifier.fillMaxWidth(),
                enabled=status != com.phantom.ghost.model.ModelStatus.DOWNLOADING &&
                    status != com.phantom.ghost.model.ModelStatus.VERIFYING) {
                Text("FORCE RE-DOWNLOAD",color=PhantomColors.Muted)
            }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("WHISPER / EARS",style=PhantomType.label,color=PhantomColors.GhostCyan)
            Text(whisperModelLabel,color=PhantomColors.GhostWhite,fontSize=13.sp)
            Text("English base is preferred; multilingual base is selected automatically if needed.",fontSize=11.sp,color=PhantomColors.Muted)
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("PIPER / VOICE OUTPUT",style=PhantomType.label,color=PhantomColors.GhostCyan)
            Text(voiceProvenance,color=PhantomColors.GhostWhite,fontSize=12.sp)
            Text("LJSpeech medium is primary; high is the fallback. The model revision and dataset provenance are recorded when a voice loads.",fontSize=11.sp,color=PhantomColors.Muted)
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("HISTORY BUDGET  $contextTokens TOKENS",style=PhantomType.label,color=PhantomColors.GhostCyan)
            Slider(value=contextTokens.toFloat(),onValueChange={onContextTokensChange(it.toInt())},valueRange=512f..2048f,steps=2)
            Text("Controls how much recent conversation is retained before summarization. The model's native context allocation remains fixed. A 3B Q4 model can exceed available memory on some 4 GB devices.",
                fontSize=12.sp,color=PhantomColors.Muted)
        }
    }
    if (confirmRedownload) {
        AlertDialog(
            onDismissRequest = { confirmRedownload = false },
            title = { Text("Re-download the local model?") },
            text = { Text("The currently loaded model will be unloaded and its local file deleted. You will need to download and verify it again before using the assistant.") },
            confirmButton = {
                TextButton(onClick = { confirmRedownload = false; onForceRedownload() }) {
                    Text("UNLOAD & DELETE", color = PhantomColors.AlertRed)
                }
            },
            dismissButton = { TextButton(onClick = { confirmRedownload = false }) { Text("CANCEL") } }
        )
    }
}

@Composable
fun StatusBadge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text,modifier=Modifier.border(1.dp,color.copy(alpha=.5f),RoundedCornerShape(20.dp))
        .background(color.copy(alpha=.08f),RoundedCornerShape(20.dp)).padding(horizontal=10.dp,vertical=6.dp),
        style=PhantomType.label,color=color)
}

@Composable
fun PhantomButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "phantom-button-press"
    )
    OutlinedButton(onClick=onClick,modifier=modifier.heightIn(min=48.dp).scale(pressScale).animateContentSize(tween(180)),
        interactionSource=interactionSource,
        enabled=enabled,shape=RoundedCornerShape(24.dp),
        border=androidx.compose.foundation.BorderStroke(1.dp,PhantomColors.PhantomPurple),
        colors=ButtonDefaults.outlinedButtonColors(contentColor=PhantomColors.GhostWhite,disabledContentColor=PhantomColors.Muted)) {
        Text(text,style=PhantomType.label)
    }
}
