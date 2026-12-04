package app.hypertrophy.auth

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.hypertrophy.core.designsystem.component.PhoenixIgnitionButton
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.core.designsystem.theme.PhoenixEyebrowTextStyle

@Composable
fun AuthGateRoute(modifier: Modifier = Modifier) {
    val viewModel: AuthFlowViewModel = viewModel()
    AuthGateScreen(
        state = viewModel.state,
        onEmailChange = viewModel::onEmailChange,
        onCodeChange = viewModel::onCodeChange,
        onSubmitEmail = viewModel::requestEmailCode,
        onSubmitCode = viewModel::verifyEmailCode,
        onResendCode = viewModel::requestEmailCode,
        onEditEmail = viewModel::editEmail,
        onModeChange = viewModel::setMode,
        onGoogle = viewModel::signInWithGoogle,
        onPasskey = viewModel::signInWithPasskey,
        modifier = modifier,
    )
}

@Composable
fun AuthGateScreen(
    state: AuthUiState,
    onEmailChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSubmitEmail: () -> Unit,
    onSubmitCode: () -> Unit,
    onResendCode: () -> Unit,
    onEditEmail: () -> Unit,
    onModeChange: (AuthMode) -> Unit,
    onGoogle: () -> Unit,
    onPasskey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
    val busy = state.isBusy
    val isSignUp = state.mode == AuthMode.SignUp
    val scrollState = rememberScrollState()

    // A new auth step should start at the top of the page, even if the athlete
    // scrolled down to reach the previous action.
    LaunchedEffect(state.step, state.mode) {
        scrollState.scrollTo(0)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        AuthBackdrop(modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
                if (state.step == AuthStep.EnterEmail) {
                    AuthBrandHeader(isSignUp = isSignUp)
                    Spacer(modifier = Modifier.height(22.dp))
                    AuthModeSelector(
                        selected = state.mode,
                        enabled = !busy,
                        onSelect = onModeChange,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    AuthCard {
                        EmailForm(
                            email = state.email,
                            isSignUp = isSignUp,
                            isBusy = busy,
                            error = state.error,
                            onEmailChange = onEmailChange,
                            onSubmit = onSubmitEmail,
                        )
                    }
                } else {
                    CodeStepHeader(
                        email = state.email,
                        notice = state.notice,
                        enabled = !busy,
                        onEditEmail = onEditEmail,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    AuthCard {
                        CodeForm(
                            code = state.code,
                            isSignUp = isSignUp,
                            isBusy = busy,
                            error = state.error,
                            onCodeChange = onCodeChange,
                            onSubmit = onSubmitCode,
                            onResend = onResendCode,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                AuthDivider()
                Spacer(modifier = Modifier.height(16.dp))

                AuthProviderButton(
                    label = "Continue with Google",
                    enabled = !busy,
                    onClick = onGoogle,
                    icon = { GoogleMark() },
                )
                // Passkeys only exist for accounts that already registered one,
                // so the action is only meaningful while signing in.
                if (!isSignUp) {
                    Spacer(modifier = Modifier.height(10.dp))
                    AuthProviderButton(
                        label = "Sign in with a passkey",
                        enabled = !busy,
                        onClick = onPasskey,
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        },
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))
                AuthFooter()
            }
        }
    }
}

/** Soft ember and flare light leaking in behind the auth surface. */
@Composable
private fun AuthBackdrop(modifier: Modifier = Modifier) {
    val colors = LocalPhoenixColors.current
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.ember.copy(alpha = if (colors.isDark) 0.18f else 0.10f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.82f, size.height * 0.02f),
                radius = size.width * 1.15f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.flare.copy(alpha = if (colors.isDark) 0.06f else 0.10f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.04f, size.height * 0.82f),
                radius = size.width * 0.95f,
            ),
        )
    }
}

@Composable
private fun AuthBrandHeader(isSignUp: Boolean) {
    val colors = LocalPhoenixColors.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PhoenixMark()
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "HYPERTROPHY",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 3.2.sp,
            ),
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = if (isSignUp) "Create your account." else "Welcome back.",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isSignUp) {
                "One email code. No password to remember."
            } else {
                "Sign in to sync your training."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

/** Gradient ember tile with a layered flame mark, built without image assets. */
@Composable
private fun PhoenixMark(size: Dp = 60.dp) {
    val colors = LocalPhoenixColors.current
    val shape = RoundedCornerShape(size * 0.3f)
    Box(
        modifier = Modifier
            .size(size)
            .shadow(
                elevation = 18.dp,
                shape = shape,
                ambientColor = colors.ember.copy(alpha = if (colors.isDark) 0.45f else 0.30f),
                spotColor = colors.heat.copy(alpha = if (colors.isDark) 0.45f else 0.30f),
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(colors.ember, colors.heat)))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(size * 0.22f),
        ) {
            val w = this.size.width
            val h = this.size.height
            val outer = Path().apply {
                moveTo(w * 0.54f, h * 0.02f)
                cubicTo(w * 0.52f, h * 0.22f, w * 0.72f, h * 0.32f, w * 0.76f, h * 0.52f)
                cubicTo(w * 0.81f, h * 0.76f, w * 0.67f, h * 0.94f, w * 0.48f, h * 0.94f)
                cubicTo(w * 0.29f, h * 0.94f, w * 0.16f, h * 0.77f, w * 0.21f, h * 0.56f)
                cubicTo(w * 0.24f, h * 0.41f, w * 0.36f, h * 0.34f, w * 0.39f, h * 0.18f)
                cubicTo(w * 0.43f, h * 0.31f, w * 0.49f, h * 0.36f, w * 0.55f, h * 0.42f)
                cubicTo(w * 0.59f, h * 0.29f, w * 0.58f, h * 0.14f, w * 0.54f, h * 0.02f)
                close()
            }
            drawPath(outer, color = colors.onEmber)

            val inner = Path().apply {
                moveTo(w * 0.50f, h * 0.48f)
                cubicTo(w * 0.50f, h * 0.60f, w * 0.62f, h * 0.62f, w * 0.61f, h * 0.74f)
                cubicTo(w * 0.60f, h * 0.84f, w * 0.54f, h * 0.88f, w * 0.49f, h * 0.88f)
                cubicTo(w * 0.42f, h * 0.88f, w * 0.37f, h * 0.83f, w * 0.38f, h * 0.74f)
                cubicTo(w * 0.39f, h * 0.65f, w * 0.48f, h * 0.62f, w * 0.48f, h * 0.53f)
                cubicTo(w * 0.49f, h * 0.59f, w * 0.51f, h * 0.61f, w * 0.52f, h * 0.63f)
                cubicTo(w * 0.52f, h * 0.56f, w * 0.51f, h * 0.52f, w * 0.50f, h * 0.48f)
                close()
            }
            drawPath(inner, color = colors.flare)
        }
    }
}

@Composable
private fun AuthModeSelector(
    selected: AuthMode,
    enabled: Boolean,
    onSelect: (AuthMode) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Surface(
        shape = CircleShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .padding(4.dp)
                .selectableGroup(),
        ) {
            AuthModeTab(
                label = "Sign in",
                selected = selected == AuthMode.SignIn,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AuthMode.SignIn) },
            )
            AuthModeTab(
                label = "Create account",
                selected = selected == AuthMode.SignUp,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AuthMode.SignUp) },
            )
        }
    }
}

@Composable
private fun AuthModeTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val background = if (selected) colors.ember else Color.Transparent
    // The selected pill carries the ember fill with the ember ink the CTA
    // uses, so the tab always reads correctly in both themes.
    val contentColor = if (selected) colors.onEmber else colors.textSecondary
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(background)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
        )
    }
}

@Composable
private fun AuthCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(26.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            content = content,
        )
    }
}

@Composable
private fun EmailForm(
    email: String,
    isSignUp: Boolean,
    isBusy: Boolean,
    error: String?,
    onEmailChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = email,
                onValueChange = onEmailChange,
                label = { Text("Email address") },
                placeholder = { Text("you@example.com") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Email,
                        contentDescription = null,
                    )
                },
                singleLine = true,
                enabled = !isBusy,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (!isBusy) onSubmit() },
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    disabledTextColor = colors.textSecondary,
                    focusedContainerColor = colors.canvas,
                    unfocusedContainerColor = colors.canvas,
                    disabledContainerColor = colors.canvas,
                    cursorColor = colors.ember,
                    focusedBorderColor = colors.ember,
                    unfocusedBorderColor = colors.border,
                    disabledBorderColor = colors.border.copy(alpha = 0.6f),
                    focusedLeadingIconColor = colors.textEmber,
                    unfocusedLeadingIconColor = colors.textSecondary,
                    disabledLeadingIconColor = colors.textSecondary,
                    focusedLabelColor = colors.textEmber,
                    unfocusedLabelColor = colors.textSecondary,
                    disabledLabelColor = colors.textSecondary,
                    focusedPlaceholderColor = colors.textSecondary.copy(alpha = 0.7f),
                    unfocusedPlaceholderColor = colors.textSecondary.copy(alpha = 0.7f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "No password. We'll email you a 6-digit code.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (error != null) {
            AuthErrorBanner(message = error)
        }

        PhoenixIgnitionButton(
            text = when {
                isBusy -> "Sending code..."
                isSignUp -> "Create account"
                else -> "Continue with email"
            },
            onClick = onSubmit,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CodeForm(
    code: String,
    isSignUp: Boolean,
    isBusy: Boolean,
    error: String?,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onResend: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OtpCodeField(
            value = code,
            enabled = !isBusy,
            hasError = error != null,
            onValueChange = onCodeChange,
            onDone = { if (code.isNotBlank() && !isBusy) onSubmit() },
        )

        if (error != null) {
            AuthErrorBanner(message = error)
        }

        PhoenixIgnitionButton(
            text = when {
                isBusy -> "Verifying..."
                isSignUp -> "Verify and create account"
                else -> "Verify and sign in"
            },
            onClick = onSubmit,
            enabled = !isBusy && code.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Didn't get a code?",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            TextButton(
                onClick = onResend,
                enabled = !isBusy,
            ) {
                Text(
                    text = "Resend code",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isBusy) colors.textSecondary else colors.textEmber,
                )
            }
        }
    }
}

/**
 * Six visual slots backed by one invisible text field. Keeping a single field
 * preserves paste, autofill, deletion and IME "Done" behaviour instead of
 * juggling focus between six inputs.
 */
@Composable
private fun OtpCodeField(
    value: String,
    enabled: Boolean,
    hasError: Boolean,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val focusRequester = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    BasicTextField(
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit).take(6)) },
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.headlineSmall.copy(color = Color.Transparent),
        cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .semantics { contentDescription = "6-digit verification code" },
        decorationBox = { innerTextField ->
            Box {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(6) { index ->
                        val digit = value.getOrNull(index)?.toString().orEmpty()
                        val active = enabled &&
                            focused &&
                            index == value.length.coerceAtMost(5)
                        val borderColor = when {
                            active -> colors.ember
                            hasError -> colors.heat.copy(alpha = 0.55f)
                            else -> colors.border
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (active) {
                                        colors.ember.copy(alpha = 0.10f)
                                    } else {
                                        colors.canvas
                                    },
                                )
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(16.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (digit.isEmpty() && active) {
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(colors.ember),
                                )
                            } else {
                                Text(
                                    text = digit,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                    }
                }
                // Transparent field on top so taps focus and type normally
                // while the slots above provide the visible digits.
                Box(modifier = Modifier.matchParentSize()) {
                    innerTextField()
                }
            }
        },
    )
}

@Composable
private fun CodeStepHeader(
    email: String,
    notice: String?,
    enabled: Boolean,
    onEditEmail: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = onEditEmail,
                enabled = enabled,
                shape = CircleShape,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.size(48.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Use a different email",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "VERIFY EMAIL",
                    style = PhoenixEyebrowTextStyle,
                    color = colors.textFlare,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Check your inbox.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = notice ?: "We sent a 6-digit code to ${email.ifBlank { "your email" }}.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun AuthDivider() {
    val colors = LocalPhoenixColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = colors.border,
        )
        Text(
            text = "OR CONTINUE WITH",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = colors.border,
        )
    }
}

@Composable
private fun AuthProviderButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) colors.textPrimary else colors.textSecondary,
            )
        }
    }
}

@Composable
private fun AuthErrorBanner(message: String) {
    val colors = LocalPhoenixColors.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.heat.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
            .border(1.dp, colors.heat.copy(alpha = 0.35f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = colors.heat,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun AuthFooter() {
    val colors = LocalPhoenixColors.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "SECURED BY CLERK",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                color = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Your training data follows your signed-in account.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

private val GoogleBlue = Color(0xFF4285F4)
private val GoogleGreen = Color(0xFF34A853)
private val GoogleYellow = Color(0xFFFBBC05)
private val GoogleRed = Color(0xFFEA4335)

/** Four-colour Google mark drawn in-place so no provider asset is needed. */
@Composable
private fun GoogleMark() {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = size.minDimension * 0.18f
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val topLeft = Offset(inset, inset)
        val style = Stroke(width = stroke, cap = StrokeCap.Butt)

        drawArc(
            color = GoogleRed,
            startAngle = 180f,
            sweepAngle = 85f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = style,
        )
        drawArc(
            color = GoogleBlue,
            startAngle = 265f,
            sweepAngle = 85f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = style,
        )
        drawArc(
            color = GoogleGreen,
            startAngle = 10f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = style,
        )
        drawArc(
            color = GoogleYellow,
            startAngle = 90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = style,
        )
        drawRect(
            color = GoogleBlue,
            topLeft = Offset(size.width * 0.48f, size.height * 0.44f),
            size = Size(size.width * 0.42f, stroke),
        )
    }
}
