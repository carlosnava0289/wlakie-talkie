package com.example

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    private lateinit var prefs: SharedPreferences

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] ?: false
        if (micGranted) {
            val email = prefs.getString("user_email", "carlosnava0289@gmail.com") ?: "carlosnava0289@gmail.com"
            val name = prefs.getString("user_name", "Carlos Nava") ?: "Carlos Nava"
            val pin = prefs.getString("selected_pin", "") ?: ""
            if (pin.length >= 4) {
                WalkieTalkieService.startService(this, email, name.split(" ")[0], pin)
            }
        } else {
            Toast.makeText(
                this,
                "Se necesita permiso de micrófono para transmitir audio de walkie talkie.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = getSharedPreferences("walkie_talkie_prefs", Context.MODE_PRIVATE)

        setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = WalkieTheme.BgPurple
                ) {
                    WalkieTalkieApp(prefs) { permissions ->
                        requestPermissionLauncher.launch(permissions)
                    }
                }
            }
        }
    }
}

object WalkieTheme {
    val BgPurple = Color(0xFFFDF7FF)
    val TextDark = Color(0xFF1D1B20)
    val TextMuted = Color(0xFF49454F)
    val DeepPurple = Color(0xFF6750A4)
    val LightPurple = Color(0xFFEADDFF)
    val UltraLightPurple = Color(0xFFE8DEF8)
    val DarkPurple = Color(0xFF21005D)
    val BuzzerBg = Color(0xFFD0BCFF)
    val BuzzerText = Color(0xFF381E72)
    val ActiveGreen = Color(0xFF4CAF50)
    val SoftRed = Color(0xFFB3261E)
    val GlowGold = Color(0xFFFFB300)
    val LightBorder = Color(0x1B1D1B20)
    val MatteBlack = Color(0xFF121315)
}

@Composable
fun WalkieTalkieApp(
    prefs: SharedPreferences,
    onRequestPermissions: (Array<String>) -> Unit
) {
    val context = LocalContext.current

    var isAuthenticated by remember { mutableStateOf(prefs.getBoolean("is_auth", false)) }
    var userEmail by remember { mutableStateOf(prefs.getString("user_email", "carlosnava0289@gmail.com") ?: "carlosnava0289@gmail.com") }
    var userName by remember { mutableStateOf(prefs.getString("user_name", "Carlos Nava") ?: "Carlos Nava") }
    var pinText by remember { mutableStateOf(prefs.getString("selected_pin", "") ?: "") }
    var showGoogleSelector by remember { mutableStateOf(false) }

    val isRunning by WalkieTalkieService.isServiceRunning.collectAsState()
    val isBroadcasting by WalkieTalkieService.isBroadcasting.collectAsState()
    val isReceiving by WalkieTalkieService.isReceiving.collectAsState()
    val activeSpeaker by WalkieTalkieService.activeSpeakerEmail.collectAsState()

    var showRingAlert by remember { mutableStateOf(false) }
    var ringSenderName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        WalkieTalkieService.ringReceivedTrigger.collectLatest {
            ringSenderName = WalkieTalkieService.lastRingerEmail.value ?: "Alguien"
            showRingAlert = true
            kotlinx.coroutines.delay(3500)
            showRingAlert = false
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = WalkieTheme.BgPurple,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(WalkieTheme.BgPurple)
        ) {
            AnimatedContent(
                targetState = when {
                    !isAuthenticated -> 0
                    !isRunning -> 1
                    else -> 2
                },
                transitionSpec = {
                    fadeIn(animationSpec = tween(280)) togetherWith fadeOut(animationSpec = tween(280))
                },
                label = "ScreenNavigation"
            ) { screenIndex ->
                when (screenIndex) {
                    0 -> {
                        AuthScreen(
                            onSignInClick = { showGoogleSelector = true }
                        )
                    }
                    1 -> {
                        PinScreen(
                            userEmail = userEmail,
                            userName = userName,
                            initialPin = pinText,
                            onSignOut = {
                                prefs.edit().putBoolean("is_auth", false).apply()
                                isAuthenticated = false
                            },
                            onConnect = { finalPin ->
                                if (finalPin.length < 4) {
                                    Toast.makeText(context, "El PIN debe tener al menos 4 dígitos.", Toast.LENGTH_SHORT).show()
                                    return@PinScreen
                                }
                                pinText = finalPin
                                prefs.edit().putString("selected_pin", finalPin).apply()

                                val permissionsList = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    permissionsList.add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                onRequestPermissions(permissionsList.toTypedArray())

                                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    WalkieTalkieService.startService(context, userEmail, userName.split(" ")[0], finalPin)
                                } else {
                                    Toast.makeText(context, "Por favor concede permiso de micrófono.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                    2 -> {
                        TransceiverScreen(
                            pinText = pinText,
                            userEmail = userEmail,
                            isBroadcasting = isBroadcasting,
                            isReceiving = isReceiving,
                            activeSpeaker = activeSpeaker ?: "Sintonizando...",
                            onDisconnect = {
                                WalkieTalkieService.stopService(context)
                            },
                            onTimbrePress = {
                                WalkieTalkieService.sendBuzzerRing(context)
                            },
                            onTalkStateChange = { talking ->
                                WalkieTalkieService.isBroadcasting.value = talking
                            }
                        )
                    }
                }
            }

            if (showGoogleSelector) {
                GoogleAccountSelector(
                    onAccountChosen = { email, name ->
                        userEmail = email
                        userName = name
                        prefs.edit().apply {
                            putBoolean("is_auth", true)
                            putString("user_email", email)
                            putString("user_name", name)
                        }.apply()
                        isAuthenticated = true
                        showGoogleSelector = false
                    },
                    onDismiss = { showGoogleSelector = false }
                )
            }

            AnimatedVisibility(
                visible = showRingAlert,
                enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(20.dp)
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(16.dp, shape = RoundedCornerShape(16.dp)),
                    colors = CardDefaults.cardColors(containerColor = WalkieTheme.BuzzerBg),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.White.copy(alpha = 0.4f), shape = CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = "Timbre activo",
                                tint = WalkieTheme.BuzzerText,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "¡CAMPANAZO/TIMBRE!",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                color = WalkieTheme.BuzzerText
                            )
                            Text(
                                text = "Llamada de: $ringSenderName",
                                fontSize = 13.sp,
                                color = WalkieTheme.BuzzerText.copy(alpha = 0.82f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AuthScreen(onSignInClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(130.dp)
                .drawBehind {
                    drawCircle(
                        color = WalkieTheme.DeepPurple.copy(alpha = 0.05f),
                        radius = 120.dp.toPx()
                    )
                    drawCircle(
                        color = WalkieTheme.DeepPurple.copy(alpha = 0.12f),
                        radius = 90.dp.toPx()
                    )
                    drawCircle(
                        color = WalkieTheme.DeepPurple.copy(alpha = 0.22f),
                        radius = 60.dp.toPx()
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .background(WalkieTheme.LightPurple, shape = CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Radio Logo",
                    tint = WalkieTheme.DeepPurple,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(40.dp))

        Text(
            text = "VOZ INTERCOM",
            fontSize = 32.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 4.sp,
            color = WalkieTheme.TextDark,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Walkie-Talkie Simple en Segundo Plano",
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            color = WalkieTheme.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )

        Spacer(modifier = Modifier.height(60.dp))

        Button(
            onClick = onSignInClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .shadow(elevation = 2.dp, shape = RoundedCornerShape(16.dp))
                .testTag("google_signin_button"),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, WalkieTheme.LightBorder),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Canvas(modifier = Modifier.size(20.dp)) {
                    val width = size.width
                    val height = size.height
                    
                    drawArc(
                        color = Color(0xFF4285F4),
                        startAngle = -45f,
                        sweepAngle = 135f,
                        useCenter = true
                    )
                    drawArc(
                        color = Color(0xFF34A853),
                        startAngle = 90f,
                        sweepAngle = 135f,
                        useCenter = true
                    )
                    drawArc(
                        color = Color(0xFFFBBC05),
                        startAngle = 180f, sweepAngle = 90f, useCenter = true
                    )
                    drawArc(
                        color = Color(0xFFEA4335),
                        startAngle = -135f, sweepAngle = 90f, useCenter = true
                    )
                    drawCircle(color = Color.White, radius = width * 0.35f)
                    
                    drawRect(
                        color = Color(0xFF4285F4),
                        topLeft = Offset(width * 0.45f, height * 0.42f),
                        size = androidx.compose.ui.geometry.Size(width * 0.55f, height * 0.16f)
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Text(
                    text = "Acceder con Cuenta Google",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = WalkieTheme.TextDark
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "Usa tu cuenta de Google para identificarte ante tus compañeros conectados en tu misma red local o Wi-Fi.",
            fontSize = 12.sp,
            color = WalkieTheme.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
fun GoogleAccountSelector(
    onAccountChosen: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Color.White,
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                )
                .clickable(enabled = false, onClick = {})
                .padding(24.dp)
                .navigationBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .background(WalkieTheme.DeepPurple.copy(alpha = 0.15f), shape = CircleShape)
                    .align(Alignment.CenterHorizontally)
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Google",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    color = WalkieTheme.TextDark
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Acceso",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = WalkieTheme.DeepPurple
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Elige una cuenta para continuar a Voz Intercom",
                fontSize = 14.sp,
                color = WalkieTheme.TextMuted
            )

            Spacer(modifier = Modifier.height(24.dp))

            AccountRow(
                initial = "C",
                name = "Carlos Nava",
                email = "carlosnava0289@gmail.com",
                avatarColor = Color(0xFFEADDFF),
                onClick = {
                    onAccountChosen("carlosnava0289@gmail.com", "Carlos Nava")
                }
            )

            HorizontalDivider(color = WalkieTheme.LightBorder, modifier = Modifier.padding(vertical = 8.dp))

            AccountRow(
                initial = "A",
                name = "Carlos Nava (Invitado)",
                email = "invitado.nava@gmail.com",
                avatarColor = Color(0xFFE8DEF8),
                onClick = {
                    onAccountChosen("invitado.nava@gmail.com", "Carlos Nava (Invitado)")
                }
            )

            HorizontalDivider(color = WalkieTheme.LightBorder, modifier = Modifier.padding(vertical = 8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onAccountChosen("operador.tactico@gmail.com", "Operador Táctico")
                    }
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(WalkieTheme.LightPurple.copy(alpha = 0.25f), shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Agregar cuenta",
                        tint = WalkieTheme.DeepPurple
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "Usar otra cuenta virtual",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = WalkieTheme.DeepPurple
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun AccountRow(
    initial: String,
    name: String,
    email: String,
    avatarColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(avatarColor, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = WalkieTheme.DarkPurple
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = WalkieTheme.TextDark
            )
            Text(
                text = email,
                fontSize = 12.sp,
                color = WalkieTheme.TextMuted
            )
        }
    }
}

@Composable
fun PinScreen(
    userEmail: String,
    userName: String,
    initialPin: String,
    onSignOut: () -> Unit,
    onConnect: (String) -> Unit
) {
    var loadedPin by remember { mutableStateOf(initialPin) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(WalkieTheme.UltraLightPurple, shape = RoundedCornerShape(16.dp))
                .border(androidx.compose.foundation.BorderStroke(1.dp, WalkieTheme.DeepPurple.copy(alpha = 0.12f)), shape = RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(WalkieTheme.DeepPurple, shape = CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = userName.firstOrNull()?.toString() ?: "U",
                    fontWeight = FontWeight.Black,
                    color = Color.White
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(userName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = WalkieTheme.TextDark)
                Text(userEmail, fontSize = 11.sp, color = WalkieTheme.TextMuted)
            }
            IconButton(
                onClick = onSignOut,
                colors = IconButtonDefaults.iconButtonColors(contentColor = WalkieTheme.SoftRed)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cerrar sesión",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(30.dp))

        Text(
            text = "CANAL DE TRANSMISIÓN",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = WalkieTheme.DeepPurple
        )
        Text(
            text = "Ingresa un PIN numérico para agrupar tu radio local",
            fontSize = 12.sp,
            color = WalkieTheme.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .background(WalkieTheme.UltraLightPurple, shape = RoundedCornerShape(16.dp))
                .border(androidx.compose.foundation.BorderStroke(1.dp, WalkieTheme.DeepPurple.copy(alpha = 0.18f)), shape = RoundedCornerShape(16.dp))
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                val charactersToShow = 6
                for (i in 0 until charactersToShow) {
                    val digit = loadedPin.getOrNull(i)?.toString() ?: "_"
                    Text(
                        text = digit,
                        fontSize = 32.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (digit == "_") WalkieTheme.DeepPurple.copy(alpha = 0.25f) else WalkieTheme.DarkPurple,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val haptic = LocalHapticFeedback.current
            
            val numRows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("Borrar", "0", "OK")
            )

            for (row in numRows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (buttonVal in row) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                if (buttonVal == "Borrar") {
                                    if (loadedPin.isNotEmpty()) {
                                        loadedPin = loadedPin.substring(0, loadedPin.length - 1)
                                    }
                                } else if (buttonVal == "OK") {
                                    if (loadedPin.length >= 4) {
                                        onConnect(loadedPin)
                                    }
                                } else {
                                    if (loadedPin.length < 6) {
                                        loadedPin += buttonVal
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .shadow(elevation = 1.dp, shape = RoundedCornerShape(12.dp))
                                .testTag("kb_key_$buttonVal"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when (buttonVal) {
                                    "OK" -> WalkieTheme.DeepPurple
                                    "Borrar" -> WalkieTheme.SoftRed.copy(alpha = 0.12f)
                                    else -> WalkieTheme.LightPurple.copy(alpha = 0.4f)
                                }
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = buttonVal,
                                fontSize = if (buttonVal == "Borrar" || buttonVal == "OK") 14.sp else 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = when (buttonVal) {
                                    "OK" -> Color.White
                                    "Borrar" -> WalkieTheme.SoftRed
                                    else -> WalkieTheme.DarkPurple
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = { onConnect(loadedPin) },
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .shadow(elevation = 3.dp, shape = RoundedCornerShape(16.dp))
                .testTag("connect_radio_button"),
            colors = ButtonDefaults.buttonColors(containerColor = WalkieTheme.DeepPurple),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                text = "Habilitar Walkie Talkie (Fondo)",
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Estarás conectado a un intercomunicador que opera sin Internet. El canal se autogestiona localmente en segundo plano.",
            fontSize = 11.sp,
            color = WalkieTheme.TextMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun TransceiverScreen(
    pinText: String,
    userEmail: String,
    isBroadcasting: Boolean,
    isReceiving: Boolean,
    activeSpeaker: String,
    onDisconnect: () -> Unit,
    onTimbrePress: () -> Unit,
    onTalkStateChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var isHandsFreeLocked by remember { mutableStateOf(false) }

    val transition = rememberInfiniteTransition(label = "RadarWave")
    
    // Pulse animation for green connection dot and speaker circles
    val pulseAnim by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    val animPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "PhaseTick"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Top App Bar - Voz Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Voz Logo",
                    tint = WalkieTheme.TextDark,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Voz",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = WalkieTheme.TextDark
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "CANAL PIN",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = WalkieTheme.DeepPurple,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = pinText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = WalkieTheme.TextDark
                    )
                }

                IconButton(
                    onClick = onDisconnect,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = WalkieTheme.LightPurple,
                        contentColor = WalkieTheme.DarkPurple
                    ),
                    modifier = Modifier
                        .size(40.dp)
                        .border(androidx.compose.foundation.BorderStroke(1.dp, WalkieTheme.DeepPurple.copy(alpha = 0.15f)), CircleShape)
                        .testTag("stop_radio_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Desconectar Radio",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Connection Status Banner
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(elevation = 1.dp, shape = RoundedCornerShape(18.dp)),
            colors = CardDefaults.cardColors(containerColor = WalkieTheme.UltraLightPurple),
            shape = RoundedCornerShape(18.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, WalkieTheme.DeepPurple.copy(alpha = 0.08f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Pulsing active green/red status light
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(
                                    color = if (isBroadcasting) WalkieTheme.SoftRed else WalkieTheme.ActiveGreen,
                                    shape = CircleShape
                                )
                        )
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .shadow(0.dp, CircleShape)
                                .background(
                                    color = (if (isBroadcasting) WalkieTheme.SoftRed else WalkieTheme.ActiveGreen).copy(alpha = 0.25f),
                                    shape = CircleShape
                                )
                                .drawBehind {
                                    drawCircle(
                                        color = (if (isBroadcasting) WalkieTheme.SoftRed else WalkieTheme.ActiveGreen).copy(alpha = 0.35f),
                                        radius = (size.width / 2f) * pulseAnim
                                    )
                                }
                        )
                    }

                    Column {
                        val finalStatusTitle = when {
                            isBroadcasting -> "Transmitiendo..."
                            isReceiving -> "Ok - Recibiendo"
                            else -> "Conectado"
                        }
                        val finalStatusSub = when {
                            isBroadcasting -> "Tu micrófono está abierto"
                            isReceiving -> "Oigo a: ${activeSpeaker.split("@")[0]}"
                            else -> "Listo para transmitir audio"
                        }
                        Text(
                            text = finalStatusTitle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = WalkieTheme.TextDark
                        )
                        Text(
                            text = finalStatusSub,
                            fontSize = 12.sp,
                            color = WalkieTheme.TextMuted
                        )
                    }
                }

                // Mini Oscilloscope / Waveform Visualizer
                Box(
                    modifier = Modifier
                        .width(72.dp)
                        .height(30.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val width = size.width
                        val height = size.height
                        val midY = height / 2f
                        val path = Path()
                        path.moveTo(0f, midY)

                        val amplitude = when {
                            isBroadcasting -> 10.dp.toPx()
                            isReceiving -> 8.dp.toPx()
                            else -> 1.5.dp.toPx()
                        }
                        
                        val speed = when {
                            isBroadcasting || isReceiving -> 1.8f
                            else -> 0.4f
                        }

                        for (x in 0..width.toInt() step 2) {
                            val relativeX = x.toFloat() / width
                            val waveY = midY + amplitude * sin(relativeX * 3 * Math.PI.toFloat() + (animPhase * speed))
                            path.lineTo(x.toFloat(), waveY)
                        }

                        drawPath(
                            path = path,
                            color = if (isBroadcasting) WalkieTheme.SoftRed else WalkieTheme.DeepPurple,
                            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        // 3. Main Center PTT Section
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            // Concentric background speaker visualization rings
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .border(androidx.compose.foundation.BorderStroke(1.5.dp, WalkieTheme.DeepPurple.copy(alpha = 0.06f)), CircleShape)
            )
            Box(
                modifier = Modifier
                    .size(270.dp)
                    .border(androidx.compose.foundation.BorderStroke(0.8.dp, WalkieTheme.DeepPurple.copy(alpha = 0.03f)), CircleShape)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Estado Actual Indicators
                Text(
                    text = "ESTADO ACTUAL",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = WalkieTheme.TextMuted,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isBroadcasting -> "Transmitiendo"
                        isReceiving -> "Escuchando"
                        else -> "Listo para transmitir"
                    },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Light,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = WalkieTheme.TextDark
                )

                Spacer(modifier = Modifier.height(26.dp))

                // THE TALK BUTTON
                val pttBgColor = if (isBroadcasting) WalkieTheme.SoftRed else WalkieTheme.DeepPurple
                val talkLabel = if (isBroadcasting) "HABLANDO" else "PRESIONAR"
                val talkSubLabel = if (isBroadcasting) "AL AGUA" else "PARA HABLAR"

                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .shadow(
                            elevation = if (isBroadcasting) 24.dp else 12.dp,
                            shape = CircleShape,
                            ambientColor = pttBgColor.copy(alpha = 0.5f),
                            spotColor = pttBgColor.copy(alpha = 0.5f)
                        )
                        .background(pttBgColor, shape = CircleShape)
                        .border(androidx.compose.foundation.BorderStroke(8.dp, WalkieTheme.LightPurple), CircleShape)
                        .clip(CircleShape)
                        .pointerInput(isHandsFreeLocked) {
                            if (!isHandsFreeLocked) {
                                detectTapGestures(
                                    onPress = {
                                        try {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            onTalkStateChange(true)
                                            awaitRelease()
                                        } finally {
                                            onTalkStateChange(false)
                                        }
                                    }
                                )
                            }
                        }
                        .clickable(enabled = isHandsFreeLocked) {
                            val target = !isBroadcasting
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onTalkStateChange(target)
                        }
                        .testTag("ptt_voice_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        MicrophoneIcon(
                            color = Color.White,
                            modifier = Modifier.size(46.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = talkLabel,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = talkSubLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = WalkieTheme.LightPurple.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // 4. Secondary Control Buttons Row (Buzzer & HandsFree)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Buzzer / Ring Button
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        onTimbrePress()
                    },
                    modifier = Modifier
                        .size(56.dp)
                        .shadow(elevation = 2.dp, shape = RoundedCornerShape(16.dp))
                        .background(WalkieTheme.BuzzerBg, shape = RoundedCornerShape(16.dp))
                        .testTag("buzzer_ring_button"),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = WalkieTheme.BuzzerText)
                ) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = "Enviar Bell Ring",
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "TIMBRE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = WalkieTheme.DeepPurple,
                    letterSpacing = 1.sp
                )
            }

            // Hands-Free Toggle
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        val targetStatus = !isHandsFreeLocked
                        isHandsFreeLocked = targetStatus
                        if (!targetStatus) {
                            onTalkStateChange(false)
                        }
                    },
                    modifier = Modifier
                        .size(56.dp)
                        .shadow(elevation = 2.dp, shape = RoundedCornerShape(16.dp))
                        .background(
                            if (isHandsFreeLocked) WalkieTheme.DeepPurple else WalkieTheme.LightPurple.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .border(androidx.compose.foundation.BorderStroke(1.dp, WalkieTheme.DeepPurple.copy(alpha = 0.12f)), shape = RoundedCornerShape(16.dp))
                        .testTag("handsfree_switch"),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = if (isHandsFreeLocked) Color.White else WalkieTheme.DeepPurple
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Configurar Manos Libres",
                        tint = if (isHandsFreeLocked) Color.White else WalkieTheme.DeepPurple,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "FIJAR TX",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isHandsFreeLocked) WalkieTheme.DeepPurple else WalkieTheme.TextMuted,
                    letterSpacing = 1.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 5. Service Status Footer
        Row(
            modifier = Modifier
                .background(WalkieTheme.TextDark.copy(alpha = 0.05f), shape = RoundedCornerShape(20.dp))
                .border(androidx.compose.foundation.BorderStroke(1.dp, WalkieTheme.TextDark.copy(alpha = 0.08f)), shape = RoundedCornerShape(20.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Running in background",
                tint = WalkieTheme.TextMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Segundo plano activo",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = WalkieTheme.TextMuted,
                letterSpacing = 0.5.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Puedes sintonizar en segundo plano. La conexión local subsiste con la pantalla apagada.",
            fontSize = 10.sp,
            color = WalkieTheme.TextMuted.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

// Custom hand-drawn retro condenser microphone vector Composable
@Composable
fun MicrophoneIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        
        val capsuleWidth = w * 0.38f
        val capsuleHeight = h * 0.48f
        val capsuleLeft = (w - capsuleWidth) / 2f
        val capsuleTop = h * 0.15f
        
        // Capsule
        drawRoundRect(
            color = color,
            topLeft = Offset(capsuleLeft, capsuleTop),
            size = androidx.compose.ui.geometry.Size(capsuleWidth, capsuleHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(capsuleWidth / 2f, capsuleWidth / 2f)
        )
        
        // Microphone horizontal lines/grid accent
        drawLine(
            color = if (color == Color.White) WalkieTheme.MatteBlack else Color.White.copy(alpha = 0.4f),
            start = Offset(capsuleLeft + 4.dp.toPx(), capsuleTop + (capsuleHeight / 3f)),
            end = Offset(capsuleLeft + capsuleWidth - 4.dp.toPx(), capsuleTop + (capsuleHeight / 3f)),
            strokeWidth = 1.5.dp.toPx()
        )
        drawLine(
            color = if (color == Color.White) WalkieTheme.MatteBlack else Color.White.copy(alpha = 0.4f),
            start = Offset(capsuleLeft + 4.dp.toPx(), capsuleTop + (capsuleHeight * 2f / 3f)),
            end = Offset(capsuleLeft + capsuleWidth - 4.dp.toPx(), capsuleTop + (capsuleHeight * 2f / 3f)),
            strokeWidth = 1.5.dp.toPx()
        )

        // Stand arc frame
        val standRadius = w * 0.30f
        val standStroke = 2.5.dp.toPx()
        val path = Path().apply {
            arcTo(
                rect = androidx.compose.ui.geometry.Rect(
                    left = (w / 2f) - standRadius,
                    top = capsuleTop + (capsuleHeight / 2f) - (standRadius * 0.4f),
                    right = (w / 2f) + standRadius,
                    bottom = capsuleTop + capsuleHeight + 4.dp.toPx()
                ),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 180f,
                forceMoveTo = true
            )
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = standStroke, cap = StrokeCap.Round)
        )
        
        // Vertical stem handle
        val stemYStart = capsuleTop + capsuleHeight + 4.dp.toPx() + standRadius
        drawLine(
            color = color,
            start = Offset(w / 2f, stemYStart),
            end = Offset(w / 2f, h * 0.85f),
            strokeWidth = standStroke
        )
        // Base bar
        drawLine(
            color = color,
            start = Offset(w * 0.32f, h * 0.85f),
            end = Offset(w * 0.68f, h * 0.85f),
            strokeWidth = standStroke,
            cap = StrokeCap.Round
        )
    }
}
