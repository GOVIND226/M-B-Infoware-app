package com.mbinfoware.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mbinfoware.app.R
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.DangerBorder
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.WarmAmber
import com.mbinfoware.app.ui.theme.WarmAmberInk
import com.mbinfoware.app.ui.theme.WarmAmberSoft
import kotlinx.coroutines.delay

private enum class LegalDocumentType {
    TERMS,
    PRIVACY
}

private val WelcomeNavyInk = Color(0xFF0B1533)
private val WelcomeWaveLight = Color(0xFFDBEAFE)
private val WelcomeWaveMid = Color(0xFF93C5FD)
private val WelcomeWaveDeep = Color(0xFF3B82F6)
private val WelcomeElectricStart = Color(0xFF2563EB)
private val WelcomeElectricEnd = Color(0xFF1D4ED8)

/**
 * Typography-first minimalist M B Infoware Welcome Screen shown to unauthenticated users on first launch.
 */
@Composable
fun WelcomeLandingScreen(
    onGetStarted: () -> Unit,
    onBrowseAsGuest: (() -> Unit)? = null
) {
    var showHeader by remember { mutableStateOf(false) }
    var showHeroText by remember { mutableStateOf(false) }
    var showPillar1 by remember { mutableStateOf(false) }
    var showPillar2 by remember { mutableStateOf(false) }
    var showPillar3 by remember { mutableStateOf(false) }
    var showCta by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        showHeader = true
        delay(55)
        showHeroText = true
        delay(85)
        showPillar1 = true
        delay(45)
        showPillar2 = true
        delay(45)
        showPillar3 = true
        delay(40)
        showCta = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(SurfaceWhite, Color(0xFFFCFDFF), SurfaceWhite)
                )
            )
            .testTag("welcome_landing_screen")
    ) {
        WelcomeMinimalistWaveBackdrop(modifier = Modifier.fillMaxSize())

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            val safeHeight = maxHeight
            val isCompactWidth = maxWidth < 360.dp
            val isCompactHeight = safeHeight < 620.dp
            val isWideScreen = maxWidth >= 680.dp

            val horizontalPadding = when {
                isWideScreen -> 40.dp
                isCompactWidth -> 20.dp
                else -> 26.dp
            }
            val headlineFontSize = when {
                isWideScreen -> 48.sp
                isCompactWidth || isCompactHeight -> 36.sp
                else -> 43.sp
            }
            val headlineLineHeight = when {
                isWideScreen -> 54.sp
                isCompactWidth || isCompactHeight -> 42.sp
                else -> 49.sp
            }
            val descriptionFontSize = if (isCompactWidth || isCompactHeight) 14.5.sp else 16.sp
            val descriptionLineHeight = if (isCompactWidth || isCompactHeight) 22.sp else 24.5.sp

            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .heightIn(min = safeHeight)
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPadding)
                    .padding(
                        top = if (isCompactHeight) 12.dp else 20.dp,
                        bottom = if (isCompactHeight) 16.dp else 28.dp
                    ),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                AnimatedVisibility(
                    visible = showHeader,
                    enter = fadeIn(tween(300, easing = FastOutSlowInEasing))
                ) {
                    WelcomeBrandHeader()
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 24.dp else 44.dp))

                AnimatedVisibility(
                    visible = showHeroText,
                    enter = fadeIn(tween(380, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 8 }
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            shape = CircleShape,
                            color = SurfaceWhite.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, BrandBlueBorder)
                        ) {
                            Text(
                                text = stringResource(R.string.welcome_eyebrow),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                ),
                                color = BrandBlue,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(if (isCompactHeight) 16.dp else 22.dp))

                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = WelcomeNavyInk)) {
                                    append(stringResource(R.string.welcome_headline_line1))
                                    append("\n")
                                }
                                withStyle(SpanStyle(color = BrandBlue)) {
                                    append(stringResource(R.string.welcome_headline_line2))
                                }
                            },
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = headlineFontSize,
                                lineHeight = headlineLineHeight,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-1.0).sp
                            ),
                            modifier = Modifier.testTag("welcome_headline")
                        )

                        Spacer(modifier = Modifier.height(if (isCompactHeight) 14.dp else 18.dp))

                        Box(
                            modifier = Modifier
                                .width(56.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(BrandBlue, WelcomeWaveMid)
                                    )
                                )
                        )

                        Spacer(modifier = Modifier.height(if (isCompactHeight) 16.dp else 22.dp))

                        Text(
                            text = stringResource(R.string.welcome_description),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = descriptionFontSize,
                                lineHeight = descriptionLineHeight,
                                fontWeight = FontWeight.Normal
                            ),
                            color = InkSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 24.dp else 36.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("welcome_service_highlights"),
                    verticalAlignment = Alignment.Top
                ) {
                    WelcomeServiceHighlightItem(
                        visible = showPillar1,
                        icon = Icons.Filled.Layers,
                        label = stringResource(R.string.welcome_pillar_genuine),
                        modifier = Modifier.weight(1f)
                    )
                    WelcomeHighlightDivider()
                    WelcomeServiceHighlightItem(
                        visible = showPillar2,
                        icon = Icons.Filled.LocalShipping,
                        label = stringResource(R.string.welcome_pillar_delivery),
                        modifier = Modifier.weight(1f)
                    )
                    WelcomeHighlightDivider()
                    WelcomeServiceHighlightItem(
                        visible = showPillar3,
                        icon = Icons.Filled.Build,
                        label = stringResource(R.string.welcome_pillar_repair),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 26.dp else 40.dp))

                AnimatedVisibility(
                    visible = showCta,
                    enter = fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 6 }
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        WelcomePrimaryCtaButton(
                            text = stringResource(R.string.welcome_cta_get_started),
                            onClick = onGetStarted
                        )

                        if (onBrowseAsGuest != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            TextButton(
                                onClick = onBrowseAsGuest,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("welcome_browse_guest_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.welcome_cta_browse_guest),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = BrandBlue
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = stringResource(R.string.welcome_footer_reassurance),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            ),
                            color = InkMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("welcome_trust_statement")
                        )

                        Spacer(modifier = Modifier.height(if (isCompactHeight) 18.dp else 34.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeBrandHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(15.dp),
            color = SurfaceWhite,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier
                .size(52.dp)
                .testTag("welcome_brand_logo")
        ) {
            Image(
                painter = painterResource(id = R.drawable.mb_splash_logo_light),
                contentDescription = stringResource(R.string.cd_brand_logo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(30.dp)
                .background(BorderHairline)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = BusinessInfo.NAME,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp
                ),
                color = WelcomeNavyInk
            )
            Text(
                text = stringResource(R.string.welcome_badge_heritage),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.0.sp
                ),
                color = InkMuted
            )
        }
    }
}

@Composable
private fun WelcomeServiceHighlightItem(
    visible: Boolean,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) +
            slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 5 },
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BrandBlueSoft,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = BrandBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = WelcomeNavyInk,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WelcomeHighlightDivider() {
    Box(
        modifier = Modifier
            .padding(top = 8.dp)
            .width(1.dp)
            .height(54.dp)
            .background(BorderHairline)
    )
}

@Composable
private fun WelcomePrimaryCtaButton(
    text: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        label = "welcome_cta_press_scale"
    )
    val buttonShape = RoundedCornerShape(18.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isPressed) 3.dp else 10.dp,
                shape = buttonShape,
                ambientColor = BrandBlue.copy(alpha = 0.35f),
                spotColor = BrandBlue.copy(alpha = 0.40f)
            )
            .clip(buttonShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(WelcomeElectricStart, Color(0xFF1E56E8), WelcomeElectricEnd)
                )
            )
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = Color.White.copy(alpha = 0.25f)),
                role = Role.Button,
                onClick = onClick
            )
            .height(58.dp)
            .testTag("welcome_get_started_button"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.1.sp
                ),
                color = Color.White
            )
            Spacer(modifier = Modifier.width(12.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun WelcomeMinimalistWaveBackdrop(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height

            val radialCenter = Offset(w * 0.96f, h * 0.14f)
            val radialRadius = (w * 0.72f).coerceAtLeast(1f)
            val radialBrush = Brush.radialGradient(
                colors = listOf(
                    WelcomeWaveLight.copy(alpha = 0.42f),
                    WelcomeWaveLight.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = radialCenter,
                radius = radialRadius
            )

            val contourCount = 15
            val strokeStyle = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
            val contours = List(contourCount) { i ->
                val fraction = i / (contourCount - 1).toFloat()
                val alpha = 0.08f + (1f - kotlin.math.abs(fraction - 0.45f) * 1.4f).coerceIn(0f, 1f) * 0.18f
                val path = Path().apply {
                    val startX = w * (0.60f + fraction * 0.09f)
                    val startY = h * (0.28f - fraction * 0.015f)
                    val cp1X = w * (0.71f + fraction * 0.06f)
                    val cp1Y = h * (0.14f + fraction * 0.045f)
                    val cp2X = w * (0.86f + fraction * 0.05f)
                    val cp2Y = h * (0.05f + fraction * 0.065f)
                    val endX = w * 1.06f
                    val endY = h * (0.01f + fraction * 0.14f)

                    moveTo(startX, startY)
                    cubicTo(cp1X, cp1Y, cp2X, cp2Y, endX, endY)
                }
                val brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        WelcomeWaveMid.copy(alpha = alpha),
                        WelcomeWaveDeep.copy(alpha = alpha * 0.85f)
                    ),
                    start = Offset(w * 0.58f, h * 0.29f),
                    end = Offset(w * 1.04f, h * 0.05f)
                )
                path to brush
            }

            val backWave = Path().apply {
                moveTo(0f, h * 0.91f)
                cubicTo(
                    w * 0.24f, h * 0.865f,
                    w * 0.46f, h * 0.955f,
                    w * 0.74f, h * 0.905f
                )
                cubicTo(
                    w * 0.88f, h * 0.88f,
                    w * 0.95f, h * 0.865f,
                    w, h * 0.86f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            val backWaveBrush = Brush.horizontalGradient(
                colors = listOf(
                    WelcomeWaveLight.copy(alpha = 0.52f),
                    WelcomeWaveMid.copy(alpha = 0.34f),
                    WelcomeWaveLight.copy(alpha = 0.48f)
                )
            )

            val midWave = Path().apply {
                moveTo(0f, h * 0.875f)
                cubicTo(
                    w * 0.20f, h * 0.86f,
                    w * 0.42f, h * 0.92f,
                    w * 0.68f, h * 0.955f
                )
                cubicTo(
                    w * 0.84f, h * 0.975f,
                    w * 0.94f, h * 0.935f,
                    w, h * 0.915f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            val midWaveBrush = Brush.horizontalGradient(
                colors = listOf(
                    WelcomeWaveMid.copy(alpha = 0.22f),
                    WelcomeWaveLight.copy(alpha = 0.40f),
                    WelcomeWaveMid.copy(alpha = 0.42f)
                )
            )

            val frontAccentWave = Path().apply {
                moveTo(w * 0.42f, h)
                cubicTo(
                    w * 0.64f, h * 0.965f,
                    w * 0.84f, h * 0.95f,
                    w, h * 0.915f
                )
                lineTo(w, h)
                close()
            }
            val frontAccentBrush = Brush.linearGradient(
                colors = listOf(
                    WelcomeWaveMid.copy(alpha = 0.16f),
                    WelcomeWaveDeep.copy(alpha = 0.36f)
                ),
                start = Offset(w * 0.45f, h),
                end = Offset(w, h * 0.92f)
            )

            onDrawBehind {
                drawCircle(
                    brush = radialBrush,
                    radius = radialRadius,
                    center = radialCenter
                )
                contours.forEach { (path, brush) ->
                    drawPath(
                        path = path,
                        brush = brush,
                        style = strokeStyle
                    )
                }
                drawPath(path = backWave, brush = backWaveBrush)
                drawPath(path = midWave, brush = midWaveBrush)
                drawPath(path = frontAccentWave, brush = frontAccentBrush)
            }
        }
    )
}

/**
 * Dedicated Authentication Selection Screen reached after tapping "Get Started",
 * when redirected from an expired/revoked session, or when signing in from Guest Mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthSelectionScreen(
    isAuthInProgress: Boolean,
    canNavigateBack: Boolean,
    sessionNotice: String?,
    errorMessage: String?,
    isNetworkError: Boolean,
    onBack: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    onDismissSessionNotice: () -> Unit,
    onDismissError: () -> Unit,
    customSubtitle: String? = null,
    onContinueAsGuest: (() -> Unit)? = null
) {
    var activeLegalDoc by remember { mutableStateOf<LegalDocumentType?>(null) }
    var contentVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(40)
        contentVisible = true
    }

    BackHandler(enabled = canNavigateBack || isAuthInProgress) {
        onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("auth_selection_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (canNavigateBack) {
                        Surface(
                            shape = CircleShape,
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = onBack,
                                enabled = !isAuthInProgress,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("auth_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.auth_back_cd),
                                    tint = if (isAuthInProgress) InkMuted else InkPrimary
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, BorderHairline)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.mb_launcher_icon),
                                contentDescription = stringResource(R.string.cd_brand_logo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = BusinessInfo.NAME,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(tween(280, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 8 }
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.auth_title),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.4).sp
                            ),
                            color = InkPrimary,
                            modifier = Modifier.testTag("auth_selection_title")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = customSubtitle ?: stringResource(R.string.auth_subtitle),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = InkSecondary
                        )
                    }
                }

                AnimatedVisibility(
                    visible = sessionNotice != null,
                    enter = fadeIn(tween(220)) + expandVertically(),
                    exit = fadeOut(tween(180)) + shrinkVertically()
                ) {
                    sessionNotice?.let { notice ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = WarmAmberSoft,
                            border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 18.dp)
                                .testTag("auth_session_notice_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = WarmAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = notice,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = WarmAmberInk,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onDismissSessionNotice,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.cd_close),
                                        tint = WarmAmberInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp)
                    ) {
                        Button(
                            onClick = onContinueWithGoogle,
                            enabled = !isAuthInProgress,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandBlue,
                                contentColor = Color.White,
                                disabledContainerColor = BrandBlue.copy(alpha = 0.65f),
                                disabledContentColor = Color.White
                            ),
                            elevation = ButtonDefaults.buttonElevation(
                                defaultElevation = 2.dp,
                                pressedElevation = 0.dp
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("google_sign_in_button")
                        ) {
                            if (isAuthInProgress) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .testTag("auth_loading_indicator"),
                                    color = Color.White,
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.auth_signing_in),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = SurfaceWhite,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        GoogleGMark(modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.auth_option_google),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp
                                    ),
                                    color = Color.White
                                )
                            }
                        }

                        if (onContinueAsGuest != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onContinueAsGuest,
                                enabled = !isAuthInProgress,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, BrandBlueBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("auth_continue_guest_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.welcome_cta_browse_guest),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = BrandBlue
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = errorMessage != null,
                            enter = fadeIn(tween(220)) + expandVertically(),
                            exit = fadeOut(tween(180)) + shrinkVertically()
                        ) {
                            errorMessage?.let { error ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = DangerSoft,
                                    border = BorderStroke(1.dp, DangerBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 16.dp)
                                        .testTag("auth_error_banner")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.Top) {
                                            Icon(
                                                imageVector = if (isNetworkError) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                                                contentDescription = null,
                                                tint = DangerRed,
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = error,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = FontWeight.Medium,
                                                    lineHeight = 18.sp
                                                ),
                                                color = DangerRed,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(
                                                onClick = onDismissError,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.cd_close),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = InkSecondary
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                            TextButton(
                                                onClick = onContinueWithGoogle,
                                                enabled = !isAuthInProgress,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                modifier = Modifier.testTag("auth_retry_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = null,
                                                    tint = DangerRed,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = stringResource(R.string.auth_retry_action),
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = DangerRed
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                        HorizontalDivider(color = BorderHairline, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VerifiedUser,
                                contentDescription = null,
                                tint = BrandBlue,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.auth_security_note),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = InkMuted
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.auth_legal_prefix).trim(),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.auth_legal_terms),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline
                        ),
                        color = BrandBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                activeLegalDoc = LegalDocumentType.TERMS
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                            .testTag("auth_terms_link")
                    )
                    Text(
                        text = stringResource(R.string.auth_legal_and),
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Text(
                        text = stringResource(R.string.auth_legal_privacy),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline
                        ),
                        color = BrandBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                activeLegalDoc = LegalDocumentType.PRIVACY
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                            .testTag("auth_privacy_link")
                    )
                }
            }
        }
    }

    activeLegalDoc?.let { docType ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeLegalDoc = null },
            sheetState = sheetState,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            LegalDocumentSheetContent(
                type = docType,
                onClose = { activeLegalDoc = null }
            )
        }
    }
}

@Composable
private fun GoogleGMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.22f
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)

        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 215f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 140f,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 42f,
            sweepAngle = 102f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 52f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        val centerY = size.height / 2f
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.52f, centerY),
            end = Offset(size.width - inset * 0.6f, centerY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

@Composable
private fun LegalDocumentSheetContent(
    type: LegalDocumentType,
    onClose: () -> Unit
) {
    val title = when (type) {
        LegalDocumentType.TERMS -> stringResource(R.string.auth_legal_terms)
        LegalDocumentType.PRIVACY -> stringResource(R.string.auth_legal_privacy)
    }
    val sections = remember(type) {
        when (type) {
            LegalDocumentType.TERMS -> listOf(
                "1. GST-Inclusive Pricing & Delivery Fees" to
                    "All product prices shown in ${BusinessInfo.NAME} are in Indian Rupees (₹) and already include 18% GST (9% CGST + 9% SGST). Orders ≥ ₹5,000 taxable value receive FREE delivery; smaller orders include ₹149 shipping. Payment is Cash on Delivery.",
                "2. Express Surendranagar Dispatch & Courier" to
                    "Express 25–30 minute local delivery applies across Surendranagar & Wadhwan pincodes (363001, 363002, 363030, 363035) Monday–Saturday, 10:00 AM–7:00 PM. Outside pincodes ship via standard courier.",
                "3. Repair Services & OEM Warranties" to
                    "Service tickets booked through the app are inspected by certified technicians. Genuine OEM products carry official manufacturer warranties.",
                "4. AI Store Assistant Disclaimer" to
                    "AI Assistant replies help you browse and compare products. Final prices and stock at Checkout are authoritative, and any AI response can be flagged directly in-chat."
            )

            LegalDocumentType.PRIVACY -> listOf(
                "1. Information We Collect" to
                    "When you sign in with Google, we receive your name, email address, and Google account identifier to create your ${BusinessInfo.NAME} profile. Delivery phone numbers, addresses, orders, repair tickets, bulk quotes, and store assistant chats are stored securely in Cloud Firestore.",
                "2. How We Use Your Data & AI Processing" to
                    "Your data is used strictly to fulfill orders, issue GST-inclusive bills, coordinate repair services, and ground our AI Store Assistant via Google Firebase AI Logic. We never sell or share your personal details with advertisers.",
                "3. Security & Sign-Out Cache Wipe" to
                    "Data is encrypted in transit over HTTPS/TLS with strict per-user access isolation. Signing out clears cached personal data from this device.",
                "4. Account & Data Deletion" to
                    "You can permanently delete your account and personal data anytime in Account -> Manage Profile -> Delete Account & Data, or contact ${BusinessInfo.EMAIL} / ${BusinessInfo.PHONE_DISPLAY}."
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp)
            .testTag(if (type == LegalDocumentType.TERMS) "legal_terms_sheet" else "legal_privacy_sheet")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = InkPrimary
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.legal_sheet_close),
                    tint = InkSecondary
                )
            }
        }

        HorizontalDivider(color = BorderHairline)
        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            sections.forEach { (heading, body) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkPrimary
                    )
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                        color = InkSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.legal_sheet_close),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
