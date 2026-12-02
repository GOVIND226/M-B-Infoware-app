package com.mbinfoware.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.mbinfoware.app.R
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.location.DetectedLocationAddress
import com.mbinfoware.app.security.onGoogleSignInClicked
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenBorder
import com.mbinfoware.app.ui.theme.ActionGreenSoft
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.DangerBorder
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Signature M B Infoware launch splash screen:
 * Seamless Royal Blue (#2563EB -> #1D4ED8) canvas showcasing the crisp Light Variant emblem
 * with choreographed spring entrance, luminous ripple rings, specular sheen sweep,
 * staggered brand typography, and a fluid handoff into the authentication flow.
 */
@Composable
fun SplashIntroScreen(
    isAuthCheckComplete: Boolean,
    onFinished: () -> Unit
) {
    val logoScale = remember { Animatable(0.62f) }
    val logoAlpha = remember { Animatable(0f) }
    val logoOffsetY = remember { Animatable(28f) }
    val ripple1 = remember { Animatable(0f) }
    val ripple2 = remember { Animatable(0f) }
    val sheenProgress = remember { Animatable(-0.6f) }
    val progressAnim = remember { Animatable(0f) }
    val exitLift = remember { Animatable(0f) }

    var showWordmark by remember { mutableStateOf(false) }
    var showTagline by remember { mutableStateOf(false) }
    var animationFloorReached by remember { mutableStateOf(false) }
    var exitStarted by remember { mutableStateOf(false) }

    // Keep state objects undelegated so animation ticks are read ONLY inside draw/graphicsLayer
    // scopes — avoiding full-screen recompositions on 60Hz budget GPUs (e.g. Snapdragon 662).
    val infiniteTransition = rememberInfiniteTransition(label = "splash_ambient")
    val orbitAngleState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_angle"
    )
    val glowPulseState = infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )

    // Stage 1-3: Choreographed entrance sequence
    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        }
        launch {
            logoOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        launch {
            delay(100)
            ripple1.animateTo(1f, tween(950, easing = FastOutSlowInEasing))
        }
        launch {
            delay(280)
            ripple2.animateTo(1f, tween(1050, easing = FastOutSlowInEasing))
        }
        launch {
            delay(420)
            sheenProgress.animateTo(1.6f, tween(720, easing = FastOutSlowInEasing))
        }
        launch {
            delay(280)
            showWordmark = true
        }
        launch {
            delay(460)
            showTagline = true
        }
        launch {
            delay(500)
            progressAnim.animateTo(0.84f, tween(950, easing = FastOutSlowInEasing))
            animationFloorReached = true
        }
    }

    // Stage 4: Wait until entrance completes & auth check settles (with safety cap), then smoothly hand off
    LaunchedEffect(animationFloorReached, isAuthCheckComplete) {
        if (!animationFloorReached || exitStarted) return@LaunchedEffect
        if (!isAuthCheckComplete) {
            delay(550)
        }
        exitStarted = true
        progressAnim.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        delay(80)
        exitLift.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        onFinished()
    }

    val backgroundBrush = remember {
        Brush.verticalGradient(
            colors = listOf(BrandBlue, Color(0xFF2158DF), BrandBlueDark)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .testTag("splash_screen")
    ) {
        // Static architectural top-right highlight cached once per screen size
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val highlightCenter = Offset(size.width * 0.88f, size.height * 0.12f)
                    val highlightRadius = (size.minDimension * 0.45f).coerceAtLeast(1f)
                    val highlightBrush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                        center = highlightCenter,
                        radius = highlightRadius
                    )
                    onDrawBehind {
                        drawCircle(
                            brush = highlightBrush,
                            radius = highlightRadius,
                            center = highlightCenter
                        )
                    }
                }
        )

        // Luminous atmospheric bloom cached once and pulsed purely via GPU transform matrix
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val pulse = glowPulseState.value
                    scaleX = pulse
                    scaleY = pulse
                    transformOrigin = TransformOrigin(0.5f, 0.44f)
                }
                .drawWithCache {
                    val emblemCenter = Offset(x = size.width / 2f, y = size.height * 0.44f)
                    val bloomRadius = (size.minDimension * 0.62f).coerceAtLeast(1f)
                    val bloomBrush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = emblemCenter,
                        radius = bloomRadius
                    )
                    onDrawBehind {
                        drawCircle(
                            brush = bloomBrush,
                            radius = bloomRadius,
                            center = emblemCenter
                        )
                    }
                }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp, vertical = 28.dp)
                .graphicsLayer {
                    val lift = exitLift.value
                    alpha = 1f - lift * 0.28f
                    scaleX = 1f + lift * 0.04f
                    scaleY = 1f + lift * 0.04f
                    translationY = -lift * 16.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Center Brand Focal Point
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(164.dp)
                        .graphicsLayer {
                            scaleX = logoScale.value
                            scaleY = logoScale.value
                            alpha = logoAlpha.value
                            translationY = logoOffsetY.value.dp.toPx()
                        }
                ) {
                    // Expanding shockwave ripples & precision orbital light arcs centered on the emblem
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r1 = ripple1.value
                        if (r1 > 0f && r1 < 1f) {
                            val r = 56.dp.toPx() + r1 * 132.dp.toPx()
                            drawCircle(
                                color = Color.White.copy(alpha = (1f - r1) * 0.34f),
                                radius = r,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                        val r2 = ripple2.value
                        if (r2 > 0f && r2 < 1f) {
                            val r = 56.dp.toPx() + r2 * 164.dp.toPx()
                            drawCircle(
                                color = Color.White.copy(alpha = (1f - r2) * 0.22f),
                                radius = r,
                                center = center,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                        val orbit = orbitAngleState.value
                        drawArc(
                            color = Color.White.copy(alpha = 0.42f),
                            startAngle = orbit,
                            sweepAngle = 96f,
                            useCenter = false,
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = Color.White.copy(alpha = 0.18f),
                            startAngle = orbit + 180f,
                            sweepAngle = 64f,
                            useCenter = false,
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    // Crisp Light Variant Logo Tile (White tile + Royal Blue MB shopping bag)
                    Surface(
                        shape = RoundedCornerShape(30.dp),
                        color = SurfaceWhite,
                        shadowElevation = 22.dp,
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.9f)),
                        modifier = Modifier
                            .size(116.dp)
                            .testTag("splash_app_logo")
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.mb_splash_logo_light),
                            contentDescription = "M B Infoware Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    drawContent()
                                    val sweep = sheenProgress.value
                                    if (sweep in -0.5f..1.55f) {
                                        val bandWidth = size.width * 0.45f
                                        val startX = sweep * size.width
                                        drawRect(
                                            brush = Brush.linearGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.White.copy(alpha = 0.45f),
                                                    Color.Transparent
                                                ),
                                                start = Offset(startX - bandWidth, 0f),
                                                end = Offset(startX + bandWidth, size.height)
                                            )
                                        )
                                    }
                                }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(26.dp))

                AnimatedVisibility(
                    visible = showWordmark,
                    enter = fadeIn(tween(420, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it / 3 }
                ) {
                    Text(
                        text = BusinessInfo.NAME,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp
                        ),
                        color = SurfaceWhite,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("splash_brand_title")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                AnimatedVisibility(
                    visible = showTagline,
                    enter = fadeIn(tween(380, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 2 }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                        ) {
                            Text(
                                text = "EST. 1995  •  SURENDRANAGAR",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.1.sp
                                ),
                                color = SurfaceWhite,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Genuine Printers, Ink & Express Service",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.86f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Bottom Minimal Progress Track (drawn in drawBehind to avoid per-frame layout passes)
            AnimatedVisibility(
                visible = showTagline,
                enter = fadeIn(tween(360))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(172.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.24f))
                            .drawBehind {
                                val fraction = progressAnim.value.coerceIn(0f, 1f)
                                if (fraction > 0f) {
                                    val radius = size.height / 2f
                                    drawRoundRect(
                                        color = SurfaceWhite,
                                        size = Size(width = size.width * fraction, height = size.height),
                                        cornerRadius = CornerRadius(radius, radius)
                                    )
                                }
                            }
                            .testTag("splash_progress_bar")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isAuthCheckComplete) "Ready" else "Preparing your store…",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        }
    }
}

/**
 * Clean, calm, single-step Welcome & Sign-In screen designed for effortless entry.
 */
@Composable
fun AuthGateScreen(
    onAuthSuccess: () -> Unit,
    promptMessage: String? = null,
    onContinueAsGuest: (() -> Unit)? = null,
    onOpenPrivacyPolicy: (() -> Unit)? = null,
    onOpenTerms: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by rememberSaveable { mutableStateOf(false) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var showHeroCard by remember { mutableStateOf(false) }
    var showSignInCard by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(60)
        showHeroCard = true
        delay(90)
        showSignInCard = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        if (onContinueAsGuest != null) {
            IconButton(
                onClick = onContinueAsGuest,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .size(48.dp)
                    .testTag("auth_close_guest_button")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Continue browsing as guest", tint = InkPrimary)
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = BrandBlue,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(72.dp)
                    .testTag("auth_app_logo")
            ) {
                Image(
                    painter = painterResource(id = R.drawable.mb_launcher_icon),
                    contentDescription = "M B Infoware Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Welcome to ${BusinessInfo.NAME}",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = InkPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = promptMessage ?: "Order genuine printers, toner refills, and accessories in just a few taps.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            AnimatedVisibility(
                visible = showHeroCard,
                enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 6 }
            ) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.printers_banner),
                        contentDescription = "M B Infoware Showroom",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(165.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            AnimatedVisibility(
                visible = showSignInCard,
                enter = fadeIn(tween(280, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 5 }
            ) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Sign in with Google",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = InkPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Sign in once — you'll stay signed in automatically with your cart, orders, addresses, and bills saved.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary,
                            textAlign = TextAlign.Center
                        )

                        if (errorMessage != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = DangerSoft,
                                border = BorderStroke(1.dp, DangerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMessage!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DangerRed,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = {
                                errorMessage = null
                                isLoading = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onAuthSuccess = {
                                        isLoading = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isLoading = false
                                        errorMessage = msg
                                    },
                                    onAuthCancelled = {
                                        isLoading = false
                                        errorMessage = "Sign-in was cancelled. Tap below to try again or continue browsing."
                                    }
                                )
                            },
                            enabled = !isLoading,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("google_sign_in_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = Color.White,
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Signing you in...",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            } else {
                                Text(
                                    text = "Continue with Google",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (onContinueAsGuest != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onContinueAsGuest,
                                enabled = !isLoading,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, BrandBlueBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("browse_as_guest_button")
                            ) {
                                Text("Browse Catalog as Guest", color = BrandBlue, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onOpenPrivacyPolicy != null) {
                                TextButton(onClick = onOpenPrivacyPolicy) {
                                    Text("Privacy Policy", style = MaterialTheme.typography.labelMedium, color = BrandBlue)
                                }
                            }
                            if (onOpenPrivacyPolicy != null && onOpenTerms != null) {
                                Text("•", color = InkMuted)
                            }
                            if (onOpenTerms != null) {
                                TextButton(onClick = onOpenTerms) {
                                    Text("Terms of Service", style = MaterialTheme.typography.labelMedium, color = BrandBlue)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccountOnboardingScreen(
    profile: UserProfile,
    isBusy: Boolean,
    detectedLocation: DetectedLocationAddress? = null,
    onCompleteProfile: (name: String, phone: String, street: String, city: String, pincode: String) -> Unit
) {
    var name by rememberSaveable(profile.name) { mutableStateOf(profile.name) }
    var phone by rememberSaveable(profile.phone) { mutableStateOf(profile.phone) }
    var street by rememberSaveable { mutableStateOf(detectedLocation?.street.orEmpty()) }
    var city by rememberSaveable { mutableStateOf(detectedLocation?.city ?: BusinessInfo.CITY) }
    var pincode by rememberSaveable { mutableStateOf(detectedLocation?.pincode ?: BusinessInfo.PINCODE) }

    LaunchedEffect(detectedLocation) {
        if (detectedLocation != null && street.isBlank()) {
            street = detectedLocation.street
            city = detectedLocation.city
            pincode = detectedLocation.pincode
        }
    }

    val needsPhoneForStreet = street.trim().isNotEmpty() &&
        street.trim() != detectedLocation?.street &&
        phone.trim().count { it.isDigit() } < 6

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = ActionGreenSoft,
                border = BorderStroke(1.dp, ActionGreenBorder)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Signed in",
                        tint = ActionGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Signed in as ${profile.email}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ActionGreen
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Almost ready!",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = InkPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Add your phone and address so ordering takes just one tap.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary
            )

            Spacer(modifier = Modifier.height(18.dp))

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Your Delivery Details",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkPrimary
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Your Name *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_name_input")
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(if (street.trim().isNotEmpty()) "Phone Number *" else "Phone Number (Optional)") },
                        singleLine = true,
                        isError = needsPhoneForStreet,
                        supportingText = if (needsPhoneForStreet) {
                            { Text("Enter your phone number so we can save your delivery address") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_phone_input")
                    )
                    OutlinedTextField(
                        value = street,
                        onValueChange = { street = it },
                        label = { Text("House / Shop Address (Optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = city,
                            onValueChange = { city = it },
                            label = { Text("City") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = pincode,
                            onValueChange = { pincode = it },
                            label = { Text("Pincode") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Button(
                onClick = {
                    onCompleteProfile(
                        name.ifBlank { profile.name },
                        phone,
                        street,
                        city,
                        pincode
                    )
                },
                enabled = !isBusy && name.trim().isNotEmpty() && !needsPhoneForStreet,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandBlue,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("onboarding_enter_store_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text(
                        text = "Start Shopping",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = { onCompleteProfile(profile.name, "", "", BusinessInfo.CITY, BusinessInfo.PINCODE) },
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Skip for now", color = InkSecondary)
            }
        }
    }
}
