package iad1tya.echo.music.license

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import iad1tya.echo.music.ui.theme.BrandAccent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import kotlinx.coroutines.launch

/**
 * The single source of truth for the advertised subscription price. Two screens hardcoded it
 * independently and had drifted apart ($3.74 on the subscribe screen, $10 on the device-blocked one),
 * so the price a paying customer saw depended on which screen they happened to reach. Anything that
 * shows the price must read this constant, and it must match the actual Gumroad product.
 */
const val SUBSCRIPTION_PRICE = "US$3.74"

/** The other billing periods of the same Gumroad product; like [SUBSCRIPTION_PRICE], they must match it. */
const val QUARTERLY_SUBSCRIPTION_PRICE = "US$10"
const val SEMIANNUAL_SUBSCRIPTION_PRICE = "US$15"
const val YEARLY_SUBSCRIPTION_PRICE = "US$24"

private const val GUMROAD_URL = "https://toberto.gumroad.com/l/JR-MUSIC-PRO-OFFICIAL"

/** Aura premium dark: Ground with a whisper of teal at the top. */
@Composable
private fun auraLicenseBackground(): Brush = Brush.verticalGradient(
    colors = listOf(
        AuraPalette.Teal.copy(alpha = 0.08f).compositeOver(AuraPalette.Ground),
        AuraPalette.Ground,
        AuraPalette.GroundRaised,
    ),
)

// Opens the Gumroad checkout in an in-app Chrome Custom Tab (the user never leaves the app). Falls
// back to any external browser if Custom Tabs aren't available on the device.
// Owner 2026-12-21: «?wanted=true» skips the product page and lands on the checkout itself (monthly preselected, the
// period is changed there with «Edit»; checked on the live product that day).
private fun openGumroad(context: Context) {
    val uri = Uri.parse("$GUMROAD_URL?wanted=true")
    runCatching {
        androidx.browser.customtabs.CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, uri)
    }.onFailure {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }
}

/** Returns clipboard text if it looks like a Gumroad license key (XXXXXXXX-…×4), else null. */
private fun clipboardLicenseKey(context: Context): String? {
    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
        ?: return null
    val text = clip.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
        ?: return null
    val licenseFormat = Regex("^[A-Za-z0-9]{8}(-[A-Za-z0-9]{8}){3}$")
    return text.takeIf { licenseFormat.matches(it) }
}

@Composable
private fun LicenseScaffold(
    subtitle: String,
    hint: String,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BrandAccent,
            secondary = AuraPalette.Teal,
            background = AuraPalette.Ground,
            surface = AuraPalette.GroundRaised,
            onPrimary = AuraPalette.OnAccent,
            onBackground = AuraPalette.OnGround,
            onSurface = AuraPalette.OnGround,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(auraLicenseBackground())
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 28.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = AuraPalette.OnGround, fontWeight = FontWeight.Light)) {
                        append("AURA ")
                    }
                    withStyle(SpanStyle(color = BrandAccent, fontWeight = FontWeight.SemiBold)) {
                        append("HI-RES")
                    }
                },
                fontSize = 28.sp,
                letterSpacing = 6.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = AuraPalette.OnGround.copy(alpha = 0.85f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = hint,
                color = AuraPalette.OnGroundMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            content()
        }
    }
}

@Composable
private fun StatusCard(text: String, color: Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AuraShapes.Card,
        colors = CardDefaults.cardColors(containerColor = AuraPalette.SurfaceFill),
        border = BorderStroke(1.dp, AuraPalette.SurfaceLine),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = AuraShapes.Card,
        colors = ButtonDefaults.buttonColors(
            containerColor = AuraPalette.Teal,
            contentColor = AuraPalette.OnAccent,
            disabledContainerColor = AuraPalette.Teal.copy(alpha = 0.35f),
            disabledContentColor = AuraPalette.OnAccent.copy(alpha = 0.5f),
        ),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

@Composable
private fun SecondaryOutlinedButton(
    text: String,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    semiBold: Boolean = false,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = height),
        shape = AuraShapes.Card,
        border = BorderStroke(1.dp, AuraPalette.SurfaceLine),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = AuraPalette.OnGround,
            disabledContentColor = AuraPalette.OnGroundDisabled,
        ),
    ) {
        Text(
            text,
            fontWeight = if (semiBold) FontWeight.SemiBold else FontWeight.Bold,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun LoadingLicenseScreen() {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BrandAccent,
            secondary = AuraPalette.Teal,
            background = AuraPalette.Ground,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().background(auraLicenseBackground()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(color = AuraPalette.Teal)
            Spacer(Modifier.height(16.dp))
            Text("Verificando licencia…", color = AuraPalette.OnGroundMuted, fontSize = 14.sp)
        }
    }
}

/** Welcome (FIRST_RUN, with demo button) or demo-expired prompt (onTryDemo = null). */
@Composable
fun ActivationPromptScreen(
    demoExpired: Boolean,
    onTryDemo: (() -> Unit)?,
    onHaveSubscription: () -> Unit,
    onSubscribe: () -> Unit,
) {
    LicenseScaffold(
        subtitle = if (demoExpired) "Tu prueba terminó" else "Bienvenido",
        hint = if (demoExpired) {
            "Tu demo de 3 días terminó. Para seguir usando Aura necesitas una suscripción: mensual, trimestral, semestral o anual. El pago no es para escuchar música: sostiene el proyecto y da acceso a la app oficial."
        } else {
            "Prueba gratis 3 días, sin tarjeta y sin cobros automáticos. Después, para seguir usando Aura necesitas una suscripción: mensual, trimestral, semestral o anual."
        },
    ) {
        // Owner 2026-12-21: subscribing goes straight to the payment link, without the key-and-plans screen first.
        PrimaryButton("Suscribirme (eliges el plan al pagar)", onClick = onSubscribe)
        Spacer(Modifier.height(8.dp))
        // The key screen's prices and terms (rows 794/822) are skipped now, so they are said here, before paying.
        Text(
            text = "Mensual $SUBSCRIPTION_PRICE, trimestral $QUARTERLY_SUBSCRIPTION_PRICE, semestral " +
                "$SEMIANNUAL_SUBSCRIPTION_PRICE o anual $YEARLY_SUBSCRIPTION_PRICE (el mejor precio), + impuestos. " +
                "El plan se cambia al pagar con «Edit». Se renueva sola hasta que la canceles. No hay reembolsos.",
            color = AuraPalette.OnGroundMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        SecondaryOutlinedButton("Ya me suscribí", onClick = onHaveSubscription)
        if (onTryDemo != null) {
            Spacer(Modifier.height(12.dp))
            SecondaryOutlinedButton("Probar gratis (3 días)", onClick = onTryDemo)
        }
    }
}

@Composable
fun SubscriptionEntryScreen(
    onActivated: () -> Unit,
    onBack: () -> Unit,
    initialKey: String = "",
    /** Owner 2026-12-21: open the payment link right away; this screen stays under it to catch the key on return. */
    openCheckoutOnStart: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(initialKey) }
    var checkoutOpened by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (openCheckoutOnStart && !checkoutOpened) {
            checkoutOpened = true
            openGumroad(context)
        }
    }
    // Row 530: the email of the purchase. Optional; with it the same license runs on several devices.
    var email by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusColor by remember { mutableStateOf(Color(0xFFFF6B6B)) }
    var autoTried by remember { mutableStateOf<String?>(null) }

    fun activate(k: String) {
        if (k.isBlank() || loading) return
        loading = true
        status = null
        scope.launch {
            val result = LicenseManager.activateSubscription(context, k, email)
            loading = false
            when (result) {
                LicenseStatus.ACTIVE -> onActivated()
                LicenseStatus.ENDED -> {
                    statusColor = Color(0xFFFFB74D)
                    status = "Esta suscripción está cancelada o vencida. Renueva el pago en Gumroad."
                }
                LicenseStatus.DEVICE_MISMATCH -> {
                    statusColor = Color(0xFFFFB74D)
                    status = if (email.isBlank()) {
                        "Esta clave ya está en uso en otro equipo. Para usarla en varios equipos escribe el correo con el que " +
                            "compraste la licencia; si no, usa el equipo original o espera unos días."
                    } else {
                        "Esta licencia ya está activa en el máximo de equipos. Espera unos días a que se libere alguno."
                    }
                }
                LicenseStatus.DEVICE_SHARED -> {
                    statusColor = Color(0xFFFFB74D)
                    status = "Esta licencia ya la usan dos personas, con un equipo cada una. Un equipo libera su lugar tras 2 días sin usar Aura."
                }
                LicenseStatus.DEVICE_FULL -> {
                    statusColor = Color(0xFFFFB74D)
                    status = "Esta licencia ya está en el máximo de equipos. Un equipo libera su lugar tras 2 días sin usar Aura."
                }
                LicenseStatus.OTHER_ACCOUNT -> {
                    statusColor = Color(0xFFFFB74D)
                    status = "Esta licencia es de otra cuenta de Google. Entra con esa cuenta."
                }
                LicenseStatus.EMAIL_MISMATCH -> {
                    statusColor = Color(0xFFFFB74D)
                    status = "Ese correo no es el de la compra de la licencia. Revisa que sea el mismo con el que pagaste."
                }
                LicenseStatus.INVALID_KEY -> {
                    statusColor = Color(0xFFFF6B6B)
                    status = if (iad1tya.echo.music.tvlink.TvLinkCode.looksLikeOne(k)) {
                        "Ese es el código para vincular un dispositivo, no la clave de la licencia. Escríbelo en el teléfono donde ya usas " +
                            "Aura: Ajustes ▸ Cuentas ▸ Agregar nuevo dispositivo."
                    } else {
                        "Clave inválida. Revisa que la copiaste completa."
                    }
                }
                LicenseStatus.NETWORK_ERROR -> {
                    statusColor = Color(0xFFFF6B6B)
                    status = "Sin conexión. Conéctate a internet e inténtalo de nuevo."
                }
            }
        }
    }

    // After paying in the in-app Gumroad checkout, the user copies the license key shown on the receipt.
    // On returning here (ON_RESUME) we auto-detect it from the clipboard and activate it — no manual paste.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val detected = clipboardLicenseKey(context)
                if (detected != null && detected != autoTried && detected != key) {
                    autoTried = detected
                    key = detected
                    statusColor = AuraPalette.Teal
                    status = "Licencia detectada, activando…"
                    activate(detected)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LicenseScaffold(
        subtitle = "Activar suscripción",
        hint = "Toca \"Suscribirme\", paga sin salir de la app y la licencia se activa sola. O pega tu clave.",
    ) {
        OutlinedTextField(
            value = key,
            onValueChange = { key = it; status = null },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Clave de licencia") },
            placeholder = { Text("XXXXXXXX-XXXXXXXX-XXXXXXXX-XXXXXXXX") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            shape = AuraShapes.Card,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AuraPalette.Teal,
                unfocusedBorderColor = AuraPalette.SurfaceLine,
                focusedLabelColor = AuraPalette.Teal,
                unfocusedLabelColor = AuraPalette.OnGroundMuted,
                cursorColor = AuraPalette.Teal,
                focusedTextColor = AuraPalette.OnGround,
                unfocusedTextColor = AuraPalette.OnGround,
                focusedPlaceholderColor = AuraPalette.OnGroundGhost,
                unfocusedPlaceholderColor = AuraPalette.OnGroundGhost,
                focusedContainerColor = AuraPalette.SurfaceFill,
                unfocusedContainerColor = AuraPalette.SurfaceFill,
            ),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; status = null },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Correo de la compra (opcional)") },
            supportingText = { Text("Con ese correo puedes usar 3 equipos tuyos, o compartirla con una persona más: 1 equipo cada quien.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            shape = AuraShapes.Card,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AuraPalette.Teal,
                unfocusedBorderColor = AuraPalette.SurfaceLine,
                focusedLabelColor = AuraPalette.Teal,
                unfocusedLabelColor = AuraPalette.OnGroundMuted,
                cursorColor = AuraPalette.Teal,
                focusedTextColor = AuraPalette.OnGround,
                unfocusedTextColor = AuraPalette.OnGround,
                focusedSupportingTextColor = AuraPalette.OnGroundMuted,
                unfocusedSupportingTextColor = AuraPalette.OnGroundMuted,
                focusedContainerColor = AuraPalette.SurfaceFill,
                unfocusedContainerColor = AuraPalette.SurfaceFill,
            ),
        )
        Spacer(Modifier.height(12.dp))
        status?.let { StatusCard(it, statusColor) }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            text = if (loading) "Verificando…" else "Activar",
            enabled = !loading && key.isNotBlank(),
        ) {
            activate(key)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Mensual: $SUBSCRIPTION_PRICE al mes + impuestos\n" +
                "Trimestral: $QUARTERLY_SUBSCRIPTION_PRICE cada 3 meses + impuestos (US$3.33 al mes)\n" +
                "Semestral: $SEMIANNUAL_SUBSCRIPTION_PRICE cada 6 meses + impuestos (US$2.50 al mes)",
            color = AuraPalette.OnGroundMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Anual: $YEARLY_SUBSCRIPTION_PRICE al año + impuestos (US$2 al mes, casi a mitad de precio)",
            color = AuraPalette.Teal,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        SecondaryOutlinedButton(
            text = "Suscribirme (eliges el plan al pagar)",
            height = 48.dp,
            semiBold = true,
            onClick = { openGumroad(context) },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Se renueva sola según el plan que elijas, hasta que la canceles (en Gumroad o escribiendo a aurahires@gmail.com). El pago no es para escuchar música: sostiene el proyecto y da acceso a la app oficial. No hay reembolsos.",
            color = AuraPalette.OnGroundMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onBack) { Text("Volver", color = BrandAccent) }
    }
}

@Composable
fun RenewScreen(onActivated: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    LicenseScaffold(
        subtitle = "Suscripción vencida",
        hint = "Tu suscripción no está activa. Renuévala para seguir usando Aura. El pago no es para escuchar música: sostiene el proyecto y da acceso a la app oficial.",
    ) {
        status?.let {
            StatusCard(it, Color(0xFFFFB74D))
            Spacer(Modifier.height(12.dp))
        }
        PrimaryButton("Renovar en Gumroad") { openGumroad(context) }
        Spacer(Modifier.height(12.dp))
        SecondaryOutlinedButton(
            text = if (loading) "Comprobando…" else "Ya pagué, reintentar",
            enabled = !loading,
            onClick = {
                loading = true
                status = null
                scope.launch {
                    val r = LicenseManager.reverify(context)
                    loading = false
                    if (r == LicenseStatus.ACTIVE) onActivated()
                    else status = "Todavía no detectamos el pago. Si ya pagaste, espera un momento y reintenta."
                }
            },
        )
    }
}

@Composable
fun NeedsConnectionScreen(onRetry: () -> Unit) {
    LicenseScaffold(
        subtitle = "Conéctate a internet",
        hint = "Necesitamos verificar tu suscripción. Conéctate a internet para continuar.",
    ) {
        PrimaryButton("Reintentar", onClick = onRetry)
    }
}

/** Owner 2026-12-26: two people share the license, one device each, and this one does not fit. */
@Composable
fun DeviceSharedScreen(why: LicenseStatus?, onRetry: () -> Unit, onHaveSubscription: () -> Unit, onSubscribe: () -> Unit) {
    val context = LocalContext.current
    LicenseScaffold(
        subtitle = when (why) {
            LicenseStatus.DEVICE_FULL -> "Esta licencia ya está en ${LicensePerson.MASTER_DEVICES} equipos"
            LicenseStatus.OTHER_ACCOUNT -> "Esta licencia es de otra cuenta"
            else -> "Esta licencia está compartida"
        },
        hint = when (why) {
            LicenseStatus.DEVICE_FULL -> "Es el máximo por persona. Para usar Aura aquí, deja de usarla 2 días en otro de tus equipos."
            LicenseStatus.OTHER_ACCOUNT -> "Llegó aquí con el QR de otra cuenta de Google. Entra con esa cuenta, o escribe la clave de una licencia."
            else -> "La usan dos personas, con un equipo cada una. Para usar Aura aquí, deja de usarla 2 días en tu otro equipo " +
                "o suscríbete."
        },
    ) {
        // Through the key screen, which catches the new key on return.
        PrimaryButton("Suscribirme desde $SUBSCRIPTION_PRICE", onClick = onSubscribe)
        Spacer(Modifier.height(12.dp))
        SecondaryOutlinedButton("Ya me suscribí", onClick = onHaveSubscription)
        if (!iad1tya.echo.music.utils.GuestProfile.active) {
            // Whoever changed account on a device of their own would have no way back: Ajustes is behind this screen.
            Spacer(Modifier.height(12.dp))
            SecondaryOutlinedButton("Entrar con otra cuenta de Google", onClick = {
                context.startActivity(
                    android.content.Intent(context, iad1tya.echo.music.ui.screens.YouTubeLoginActivity::class.java),
                )
            })
        }
        Spacer(Modifier.height(12.dp))
        SecondaryOutlinedButton("Reintentar", onClick = onRetry)
    }
}

@Composable
fun DeviceBlockedScreen(onRetry: () -> Unit, onEnterEmail: () -> Unit = {}) {
    val context = LocalContext.current
    LicenseScaffold(
        subtitle = "Suscripción en otro equipo",
        hint = "Esta suscripción ya está activa en otro equipo. Sin correo, cada suscripción funciona en un solo " +
            "equipo a la vez. Si escribes el correo con el que compraste, puedes usarla en hasta 3 equipos. " +
            "También puedes esperar unos días si dejaste de usar el otro.",
    ) {
        PrimaryButton("Escribir el correo de la compra", onClick = onEnterEmail)
        Spacer(Modifier.height(12.dp))
        SecondaryOutlinedButton("Reintentar", onClick = onRetry)
        Spacer(Modifier.height(12.dp))
        SecondaryOutlinedButton(
            text = "Suscribirme (mensual, trimestral, semestral o anual: US$24 al año, renovación automática)",
            height = 48.dp,
            semiBold = true,
            onClick = { openGumroad(context) },
        )
    }
}
