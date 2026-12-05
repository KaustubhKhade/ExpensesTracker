package com.example.expensetracker

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class Tx(val id: Long, val amt: Double, val type: String, val cat: String, val note: String, val ts: Long)

val CATS = linkedMapOf(
    "Food" to 0xFFFF8A00, "Shopping" to 0xFFFF4D6D, "Travel" to 0xFF4DA8FF, "Grocery" to 0xFF3DDC97,
    "Rent" to 0xFFFFD166, "Health" to 0xFFB388FF, "Bills" to 0xFFFF6B35, "Subscriptions" to 0xFF7C83FF,
    "Investments" to 0xFFC6E03B, "Others" to 0xFF9AA0A6
)
val KW = mapOf(
    "Food" to "food lunch dinner breakfast tea coffee snack swiggy zomato restaurant cafe juice pizza burger biryani meal chai",
    "Grocery" to "grocery groceries vegetable vegetables fruit milk blinkit zepto bigbasket kirana supermarket",
    "Travel" to "petrol diesel fuel uber ola auto taxi bus train metro flight ticket cab travel toll",
    "Shopping" to "shopping clothes shirt shoes amazon flipkart myntra mall gift",
    "Rent" to "rent maintenance", "Health" to "medicine doctor hospital pharmacy medical gym health",
    "Bills" to "bill electricity recharge wifi internet water gas emi loan mobile",
    "Subscriptions" to "netflix spotify prime hotstar subscription youtube",
    "Investments" to "sip mutual stock invest investment gold fd rd"
)
val TIPS = listOf(
    "50/30/20 rule" to "Needs 50%, wants 30%, savings 20% of income. Use 60/20/20 if rent is high.",
    "24-hour rule" to "Wait a day before any non-essential purchase above ₹2,000. Most urges fade.",
    "Pay yourself first" to "Set an auto SIP/RD on salary day, then spend what remains.",
    "Log instantly" to "Add expenses right after paying. Voice makes it a 3-second habit.",
    "Credit card under 30%" to "Keep utilisation below 30% of the limit and always pay the full bill.",
    "Emergency fund" to "Build 3-6 months of expenses in a liquid FD or savings account first.",
    "Cut subscriptions" to "Review OTT/app subscriptions monthly. Cancel what you didn't use in 30 days.",
    "Weekly review" to "Every Sunday spend 5 minutes on the Home chart and adjust next week's plan.",
    "Tax saving" to "Use 80C (ELSS/PPF/EPF) before March; compare old vs new tax regime yearly.",
    "Grocery list" to "Shop with a list and after a meal. Impulse buys drop noticeably."
)

class Store(ctx: Context) {
    private val f = File(ctx.filesDir, "tx.json")
    private val p = ctx.getSharedPreferences("p", 0)
    fun load(): List<Tx> = try {
        val a = JSONArray(f.readText())
        (0 until a.length()).map { val o = a.getJSONObject(it)
            Tx(o.getLong("id"), o.getDouble("amt"), o.getString("type"), o.getString("cat"), o.getString("note"), o.getLong("ts")) }
    } catch (e: Exception) { emptyList() }
    fun save(l: List<Tx>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("amt", it.amt).put("type", it.type).put("cat", it.cat).put("note", it.note).put("ts", it.ts)) }
        f.writeText(a.toString())
    }
    var budget: Double
        get() = p.getFloat("b", 0f).toDouble()
        set(v) { p.edit().putFloat("b", v.toFloat()).apply() }
}

fun inr(n: Double) = "₹" + String.format(Locale("en", "IN"), "%,.0f", n)

fun parse(text: String): Tx? {
    val t = text.lowercase().replace(",", "")
    val m = Regex("(\\d+(\\.\\d+)?)\\s*(k|thousand)?").find(t) ?: return null
    var amt = m.groupValues[1].toDouble()
    if (m.groupValues[3].isNotEmpty()) amt *= 1000
    val inc = Regex("salary|received|earned|income|credited|refund").containsMatchIn(t)
    var cat = "Others"
    for ((k, v) in KW) if (Regex("\\b(" + v.split(" ").joinToString("|") + ")\\b").containsMatchIn(t)) { cat = k; break }
    var ts = System.currentTimeMillis()
    if (t.contains("yesterday")) ts -= 86_400_000L
    val note = text.replace(Regex("^(i\\s+)?(spent|paid|bought|received|got)\\s*", RegexOption.IGNORE_CASE), "")
        .replace("yesterday", "", true).trim().replaceFirstChar { it.uppercase() }
    return Tx(System.nanoTime(), amt, if (inc) "inc" else "exp", if (inc) "Others" else cat, note, ts)
}

class Stats(val all: List<Tx>, val budget: Double) {
    private val cal = Calendar.getInstance()
    val month = all.filter { val c = Calendar.getInstance().apply { timeInMillis = it.ts }
        c.get(Calendar.MONTH) == cal.get(Calendar.MONTH) && c.get(Calendar.YEAR) == cal.get(Calendar.YEAR) }
    val exp = month.filter { it.type == "exp" }
    val by = exp.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.amt } }
    val tot = exp.sumOf { it.amt }
    val income = month.filter { it.type == "inc" }.sumOf { it.amt }
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val dim = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val perDay = tot / day
    val proj = perDay * dim
    val left = budget - tot
    val topCat = by.maxByOrNull { it.value }?.key
}

fun advise(q: String, s: Stats): String {
    if (s.exp.isEmpty()) return "No expenses yet this month. Add one with + or say \"spent 100 on tea\" and I'll analyse it."
    val t = q.lowercase()
    val pace = "You've spent ${inr(s.tot)} in ${s.day} days (~${inr(s.perDay)}/day). Projected month-end: ${inr(s.proj)}."
    val daily = inr(maxOf(0.0, s.left) / maxOf(1, s.dim - s.day))
    return when {
        "save" in t || "saving" in t -> "$pace\nTo save more: cap ${s.topCat} (your top category, ${inr(s.by[s.topCat] ?: 0.0)}), cancel unused subscriptions, and move savings out on salary day. Keep daily spend near $daily."
        "over" in t || "where" in t -> "Biggest spend: ${s.topCat} at ${((s.by[s.topCat] ?: 0.0) / s.tot * 100).toInt()}% of your expenses. Trim 15% there first."
        "budget" in t -> if (s.budget <= 0) "You haven't set a budget yet. Tap the orange card on Home to set one." else if (s.proj > s.budget) "At this pace you'll cross your ${inr(s.budget)} budget by ${inr(s.proj - s.budget)}. Try $daily/day for the rest of the month." else "Your budget of ${inr(s.budget)} looks realistic. Projected ${inr(s.proj)}."
        "50" in t || "plan" in t -> { val i = if (s.income > 0) s.income else s.budget
            "Based on ${inr(i)}: Needs ${inr(i * .5)}, Wants ${inr(i * .3)}, Savings ${inr(i * .2)}." }
        else -> "$pace\n" + (if (s.budget <= 0) "Tip: set a monthly budget on Home." else if (s.proj > s.budget) "⚠ Above budget. Aim for $daily/day." else "✓ Under budget, keep going.") +
            "\nTop category: ${s.topCat}." + (if (s.income > 0) "\nSavings so far: ${inr(s.income - s.tot)}." else "")
    }
}

// ======================= THEME =======================
val Ink = Color(0xFF0A0A0F)
val Orange = Color(0xFFFF8A00)
val OrangeDeep = Color(0xFFFF4D00)
val OrangeSoft = Color(0xFFFFB347)
val Mint = Color(0xFF3DDC97)
val Danger = Color(0xFFFF5C5C)
val Muted = Color(0xFFA6A6B2)
val OrangeBrush: Brush = Brush.linearGradient(listOf(OrangeSoft, Orange, OrangeDeep))
val CAT_EMOJI = mapOf("Food" to "🍔", "Shopping" to "🛍️", "Travel" to "🚕", "Grocery" to "🥬", "Rent" to "🏠",
    "Health" to "💊", "Bills" to "🧾", "Subscriptions" to "📺", "Investments" to "📈", "Others" to "✨")

fun inrS(n: Double) = if (n < 0) "-" + inr(-n) else inr(n)

/** iOS-style frosted glass: translucent gradient fill + bright rim light. */
fun Modifier.glass(radius: Dp = 24.dp, strong: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.clip(shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (strong) .20f else .13f), Color.White.copy(alpha = if (strong) .08f else .04f))))
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .45f), Color.White.copy(alpha = .06f), Color.White.copy(alpha = .18f))), shape)
}

@Composable
fun Modifier.bounceClick(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) .94f else 1f, spring(dampingRatio = .5f, stiffness = 500f), label = "bounce")
    return this.graphicsLayer { scaleX = sc; scaleY = sc }.clickable(interactionSource = src, indication = null, onClick = onClick)
}

@Composable
fun rememberEnter(ms: Int = 1000): Float {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val v by animateFloatAsState(if (go) 1f else 0f, tween(ms, easing = FastOutSlowInEasing), label = "enter")
    return v
}

@Composable
fun Aurora() {
    val t = rememberInfiniteTransition(label = "aurora")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        drawRect(Ink)
        drawRect(Brush.radialGradient(listOf(Orange.copy(alpha = .40f), Color.Transparent), center = Offset(w * (.1f + .6f * a), h * .10f), radius = w * .95f))
        drawRect(Brush.radialGradient(listOf(OrangeDeep.copy(alpha = .28f), Color.Transparent), center = Offset(w * (.95f - .6f * a), h * .62f), radius = w * 1.0f))
        drawRect(Brush.radialGradient(listOf(Color(0xFF7C4DFF).copy(alpha = .16f), Color.Transparent), center = Offset(w * .2f, h * (.95f - .2f * a)), radius = w * .8f))
    }
}

@Composable
fun AnimatedInr(value: Double, fontSize: TextUnit, color: Color = Color.White) {
    val v by animateFloatAsState(value.toFloat(), tween(900, easing = FastOutSlowInEasing), label = "num")
    Text(inr(v.toDouble()), fontSize = fontSize, fontWeight = FontWeight.Light, color = color, letterSpacing = (-1).sp)
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
    focusedBorderColor = Orange, unfocusedBorderColor = Color.White.copy(alpha = .25f),
    focusedLabelColor = Orange, unfocusedLabelColor = Muted, cursorColor = Orange,
    focusedPlaceholderColor = Muted, unfocusedPlaceholderColor = Muted
)

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.bounceClick(onClick).clip(RoundedCornerShape(16.dp)).background(OrangeBrush).padding(vertical = 14.dp), Alignment.Center) {
        Text(text, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.bounceClick(onClick).glass(16.dp).padding(vertical = 14.dp), Alignment.Center) {
        Text(text, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
fun GlassDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 22.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xF2141419))
                .glass(30.dp, true).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content
        )
    }
}

// ======================= MAIN ACTIVITY =======================
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val store = Store(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Orange, onPrimary = Color.White, background = Ink, surface = Ink)) {
                CompositionLocalProvider(LocalContentColor provides Color.White) { App(store) }
            }
        }
    }
}

@Composable
fun App(store: Store) {
    val ctx = LocalContext.current
    val tx = remember { mutableStateListOf<Tx>().apply { addAll(store.load()) } }
    var budget by rememberSaveable { mutableStateOf(store.budget) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var editBudget by remember { mutableStateOf(false) }
    val chat = remember { mutableStateListOf<Pair<Boolean, String>>() }
    val s = Stats(tx.toList(), budget)
    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show()
    fun persist() = store.save(tx.toList())
    fun ask(q: String) { if (q.isBlank()) return; chat.add(true to q); chat.add(false to advise(q, Stats(tx.toList(), budget))) }

    var onVoice by remember { mutableStateOf<(String) -> Unit>({}) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { onVoice(it) }
    }
    fun listen(cb: (String) -> Unit) {
        onVoice = cb
        try {
            launcher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Say: spent 250 on lunch")
            })
        } catch (e: Exception) { toast("Voice recognition not available on this device") }
    }
    fun voiceCmd(text: String) {
        val t = text.lowercase()
        val b = Regex("budget\\D*(\\d[\\d,]*)\\s*(k|thousand)?").find(t)
        when {
            b != null && Regex("set|change|update|make").containsMatchIn(t) -> {
                budget = b.groupValues[1].replace(",", "").toDouble() * (if (b.groupValues[2].isNotEmpty()) 1000 else 1)
                store.budget = budget; toast("Budget set to ${inr(budget)}")
            }
            Regex("how much|total|summary").containsMatchIn(t) && !Regex("(spent|paid)\\s+\\d").containsMatchIn(t) ->
                toast("Spent ${inr(s.tot)} this month. ${inr(maxOf(0.0, s.left))} left.")
            Regex("advisor|advice").containsMatchIn(t) && !t.any { it.isDigit() } -> tab = 1
            Regex("\\btips?\\b").containsMatchIn(t) && !t.any { it.isDigit() } -> tab = 2
            Regex("\\b(home|dashboard)\\b").containsMatchIn(t) && !t.any { it.isDigit() } -> tab = 0
            else -> parse(text)?.let { tx.add(it); persist(); toast("Added ${inr(it.amt)} · ${it.cat}") } ?: toast("Didn't catch an amount")
        }
    }

    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(Modifier.fillMaxSize()) {
        Aurora()
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            Crossfade(targetState = tab, animationSpec = tween(300), label = "tab") { t ->
                when (t) {
                    0 -> Home(s, tx, onBudget = { editBudget = true }, onDelete = { x -> tx.remove(x); persist() })
                    1 -> Advisor(chat, imeOpen, onAsk = { ask(it) }, onMic = { listen { q -> ask(q) } })
                    else -> TipsScreen()
                }
            }
        }
        AnimatedVisibility(
            visible = tab == 0 && !imeOpen,
            enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 100.dp)
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(50.dp).bounceClick { listen { voiceCmd(it) } }.glass(25.dp, true), Alignment.Center) { Text("🎤", fontSize = 20.sp) }
                PlusFab { showAdd = true }
            }
        }
        AnimatedVisibility(
            visible = !imeOpen,
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) { GlassNav(tab) { tab = it } }
    }

    if (showAdd) AddDialog(onDismiss = { showAdd = false }, onVoice = { cb -> listen(cb) }) { t -> tx.add(t); persist(); showAdd = false }
    if (editBudget) {
        var v by remember { mutableStateOf(if (budget > 0) budget.toLong().toString() else "") }
        GlassDialog(onDismiss = { editBudget = false }) {
            Text("Monthly budget", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(v, { v = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Amount ₹") }, singleLine = true,
                shape = RoundedCornerShape(16.dp), colors = fieldColors())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Cancel", Modifier.weight(1f)) { editBudget = false }
                PrimaryButton("Save", Modifier.weight(1f)) { v.toDoubleOrNull()?.takeIf { it > 0 }?.let { budget = it; store.budget = it }; editBudget = false }
            }
        }
    }
}

@Composable
fun PlusFab(onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "plus")
    val sc by t.animateFloat(1f, 1.07f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pp")
    Box(
        Modifier.graphicsLayer { scaleX = sc; scaleY = sc }.shadow(18.dp, CircleShape, ambientColor = Orange, spotColor = Orange)
            .bounceClick(onClick).size(62.dp).clip(CircleShape).background(OrangeBrush), Alignment.Center
    ) { Text("+", fontSize = 32.sp, fontWeight = FontWeight.Light, color = Color.White) }
}

@Composable
fun GlassNav(tab: Int, onTab: (Int) -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 12.dp).fillMaxWidth().glass(34.dp, true).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf("Home" to "🏠", "Advisor" to "🤖", "Tips" to "💡").forEachIndexed { i, (l, e) ->
            val on by animateFloatAsState(if (tab == i) 1f else 0f, tween(300), label = "nav$i")
            Box(Modifier.weight(1f).bounceClick { onTab(i) }.clip(RoundedCornerShape(28.dp)), Alignment.Center) {
                Box(Modifier.matchParentSize().alpha(on).background(OrangeBrush))
                Column(Modifier.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(e, fontSize = 20.sp)
                    Text(l, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (tab == i) Color.White else Muted)
                }
            }
        }
    }
}

// ======================= HOME =======================
@Composable
fun Home(s: Stats, tx: List<Tx>, onBudget: () -> Unit, onDelete: (Tx) -> Unit) {
    var filter by remember { mutableStateOf("all") }
    val list = s.month.filter { filter == "all" || it.type == filter }.sortedByDescending { it.ts }
    val fmt = remember { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, top = 14.dp, end = 18.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date()).uppercase(), color = Muted, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Your money,", fontSize = 30.sp, fontWeight = FontWeight.Light)
                Text("your moves.", style = TextStyle(brush = OrangeBrush, fontSize = 30.sp, fontWeight = FontWeight.Bold))
            }
        }
        item { HeroCard(s, onBudget) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiniStat("INCOME", inr(s.income), Mint, Modifier.weight(1f))
                MiniStat("SAVED", inrS(s.income - s.tot), if (s.income - s.tot >= 0) Mint else Danger, Modifier.weight(1f))
            }
        }
        item { DonutCard(s) }
        item { WeekCard(tx) }
        item {
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Text("✦ AI INSIGHTS", style = TextStyle(brush = OrangeBrush, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp))
                Spacer(Modifier.height(6.dp))
                Text(advise("", s), fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "ALL", "exp" to "EXPENSES", "inc" to "INCOME").forEach { (k, l) ->
                    val sel = filter == k
                    Text(l, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) Color.White else Muted,
                        modifier = Modifier.clip(CircleShape)
                            .background(if (sel) OrangeBrush else SolidColor(Color.White.copy(alpha = .08f)))
                            .clickable { filter = k }.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
        if (list.isEmpty()) item {
            Box(Modifier.fillMaxWidth().glass().padding(28.dp), Alignment.Center) {
                Text("No transactions yet.\nTap + or 🎤 to add your first one.", color = Muted, textAlign = TextAlign.Center)
            }
        }
        items(list, key = { it.id }) { t -> TxRow(t, fmt) { onDelete(t) } }
    }
}

@Composable
fun HeroCard(s: Stats, onBudget: () -> Unit) {
    val has = s.budget > 0
    val over = has && s.tot > s.budget
    val frac by animateFloatAsState((if (has) s.tot / s.budget else 0.0).toFloat().coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing), label = "frac")
    Box(Modifier.fillMaxWidth().bounceClick(onBudget).clip(RoundedCornerShape(30.dp)).background(OrangeBrush)) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha = .14f), radius = size.width * .38f, center = Offset(size.width * .98f, 0f))
            drawCircle(Color.White.copy(alpha = .08f), radius = size.width * .30f, center = Offset(0f, size.height))
        }
        Column(Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SPENT THIS MONTH", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
                    color = Color.White.copy(alpha = .85f), modifier = Modifier.weight(1f))
                Text("💳", fontSize = 22.sp)
            }
            Spacer(Modifier.height(6.dp))
            AnimatedInr(s.tot, 44.sp)
            Text(if (over) "Over budget by ${inr(s.tot - s.budget)}" else if (!has) "No budget set yet" else "${(s.tot / s.budget * 100).toInt()}% of budget used",
                fontSize = 13.sp, color = Color.White.copy(alpha = .9f))
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = .28f))) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(CircleShape).background(Color.White))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (!has) "Set your budget" else if (s.left >= 0) "${inr(s.left)} left" else "${inr(-s.left)} over", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(if (has) "Budget ${inr(s.budget)} · tap to edit" else "Tap to set", fontSize = 12.sp, color = Color.White.copy(alpha = .85f))
            }
        }
    }
}

@Composable
fun MiniStat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.glass().padding(16.dp)) {
        Text(label, color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun DonutCard(s: Stats) {
    val prog = rememberEnter(1100)
    val ranked = s.by.entries.sortedByDescending { it.value }
    Row(Modifier.fillMaxWidth().glass().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(132.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 22.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(Color.White.copy(alpha = .08f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                if (s.tot > 0) {
                    var a = -90f
                    ranked.forEach { (k, v) ->
                        val sw = (v / s.tot).toFloat() * 360f * prog
                        drawArc(Color(CATS[k] ?: 0xFF757575), a, (sw - 2f).coerceAtLeast(0.1f), false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
                        a += sw
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.topCat?.let { CAT_EMOJI[it] } ?: "💸", fontSize = 24.sp)
                Text(if (s.tot > 0) "${s.topCat}" else "No data", fontSize = 11.sp, color = Muted)
            }
        }
        Column(Modifier.weight(1f).padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ranked.isEmpty()) Text("Spending by category will appear here.", color = Muted, fontSize = 13.sp)
            else ranked.take(5).forEach { (k, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(Color(CATS[k] ?: 0xFF757575), CircleShape))
                    Text(k, Modifier.weight(1f).padding(start = 8.dp), fontSize = 13.sp)
                    Text("${(v / s.tot * 100).toInt()}%", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun WeekCard(all: List<Tx>) {
    val e = rememberEnter(900)
    val data = remember(all) {
        val dayMs = 86_400_000L
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val today0 = c.timeInMillis
        val f = SimpleDateFormat("EEE", Locale.getDefault())
        (6 downTo 0).map { i ->
            val st = today0 - i * dayMs
            f.format(Date(st)).take(3) to all.filter { it.type == "exp" && it.ts >= st && it.ts < st + dayMs }.sumOf { it.amt }
        }
    }
    val mx = maxOf(1.0, data.maxOf { it.second })
    Column(Modifier.fillMaxWidth().glass().padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("LAST 7 DAYS", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
            Text(inr(data.sumOf { it.second }), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            data.forEachIndexed { i, (d, v) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    val h = maxOf(5f, 80f * (v / mx).toFloat() * e)
                    Box(Modifier.width(18.dp).height(h.dp).clip(RoundedCornerShape(9.dp))
                        .background(if (i == 6) OrangeBrush else SolidColor(Color.White.copy(alpha = .20f))))
                    Spacer(Modifier.height(6.dp))
                    Text(d, fontSize = 10.sp, color = if (i == 6) Orange else Muted)
                }
            }
        }
    }
}

@Composable
fun TxRow(t: Tx, fmt: SimpleDateFormat, onDelete: () -> Unit) {
    val inc = t.type == "inc"
    val c = Color(CATS[t.cat] ?: 0xFF757575)
    Row(Modifier.fillMaxWidth().glass(20.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = .28f)), Alignment.Center) {
            Text(if (inc) "💰" else (CAT_EMOJI[t.cat] ?: "✨"), fontSize = 20.sp)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.note.ifBlank { t.cat }, maxLines = 1, fontWeight = FontWeight.SemiBold)
            Text("${t.cat} · ${fmt.format(Date(t.ts))}", color = Muted, fontSize = 12.sp)
        }
        Text((if (inc) "+" else "-") + inr(t.amt), color = if (inc) Mint else Color.White, fontWeight = FontWeight.Bold)
        Text("✕", color = Muted, modifier = Modifier.clickable { onDelete() }.padding(start = 12.dp, top = 6.dp, end = 4.dp, bottom = 6.dp))
    }
}

// ======================= ADVISOR =======================
@Composable
fun Advisor(chat: List<Pair<Boolean, String>>, imeOpen: Boolean, onAsk: (String) -> Unit, onMic: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val state = rememberLazyListState()
    LaunchedEffect(chat.size) { if (chat.isNotEmpty()) state.animateScrollToItem(chat.lastIndex) }
    Column(Modifier.fillMaxSize().padding(start = 18.dp, top = 14.dp, end = 18.dp, bottom = if (imeOpen) 8.dp else 100.dp).imePadding()) {
        Text("🤖 AI Advisor", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Works offline · uses your real spending data", color = Muted, fontSize = 13.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 12.dp)) {
            items(listOf("Where am I overspending?", "How can I save more?", "Is my budget realistic?", "Give me a 50/30/20 plan")) {
                Text(it, fontSize = 12.sp, modifier = Modifier.glass(20.dp).clickable { onAsk(it) }.padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
        if (chat.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Text("Ask me anything about your money.\nTry a suggestion above ☝️", color = Muted, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(Modifier.weight(1f), state = state, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(chat) { (me, m) ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (me) Alignment.CenterEnd else Alignment.CenterStart) {
                        if (me) Text(m, Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp)).background(OrangeBrush).padding(14.dp), color = Color.White)
                        else Text(m, Modifier.widthIn(max = 300.dp).glass(20.dp).padding(14.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(48.dp).bounceClick(onMic).glass(24.dp, true), Alignment.Center) { Text("🎤", fontSize = 20.sp) }
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), placeholder = { Text("Ask about your money…") }, singleLine = true,
                shape = RoundedCornerShape(26.dp), colors = fieldColors())
            Box(Modifier.size(48.dp).bounceClick { onAsk(q); q = "" }.clip(CircleShape).background(OrangeBrush), Alignment.Center) { Text("➤", fontSize = 18.sp, color = Color.White) }
        }
    }
}

// ======================= TIPS =======================
@Composable
fun TipsScreen() {
    val tod = TIPS[Calendar.getInstance().get(Calendar.DAY_OF_MONTH) % TIPS.size]
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, top = 14.dp, end = 18.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("💡 Tips & Tricks", fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        item {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(OrangeBrush)) {
                Canvas(Modifier.matchParentSize()) {
                    drawCircle(Color.White.copy(alpha = .14f), radius = size.width * .35f, center = Offset(size.width, 0f))
                }
                Column(Modifier.padding(20.dp)) {
                    Text("TIP OF THE DAY", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, color = Color.White.copy(alpha = .85f))
                    Spacer(Modifier.height(6.dp))
                    Text(tod.first, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(tod.second, fontSize = 14.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = .95f))
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Text("🎤 Voice commands", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("\"Spent 250 on lunch\"\n\"Salary received 50000\"\n\"Spent 80 on tea yesterday\"\n\"Set budget 40000\"\n\"How much did I spend\"\n\"Open advisor\" · \"Open tips\" · \"Go home\"", color = Muted, lineHeight = 22.sp)
            }
        }
        items(TIPS) { (t, d) ->
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Text(t, fontWeight = FontWeight.Bold)
                Text(d, color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

// ======================= ADD DIALOG =======================
@Composable
fun AddDialog(onDismiss: () -> Unit, onVoice: ((String) -> Unit) -> Unit, onSave: (Tx) -> Unit) {
    var amt by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Others") }
    var type by remember { mutableStateOf("exp") }
    GlassDialog(onDismiss) {
        Text("Add transaction", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        GhostButton("🎤  Say: \"Spent 250 on lunch\"", Modifier.fillMaxWidth()) {
            onVoice { t -> parse(t)?.let { amt = it.amt.toString().removeSuffix(".0"); note = it.note; cat = it.cat; type = it.type } }
        }
        Row(Modifier.fillMaxWidth().glass(20.dp).padding(4.dp)) {
            listOf("exp" to "Expense", "inc" to "Income").forEach { (k, l) ->
                val sel = type == k
                Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (sel) OrangeBrush else SolidColor(Color.Transparent))
                    .clickable { type = k }.padding(vertical = 10.dp), Alignment.Center) {
                    Text(l, fontWeight = FontWeight.SemiBold, color = if (sel) Color.White else Muted)
                }
            }
        }
        OutlinedTextField(amt, { amt = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.fillMaxWidth(), label = { Text("Amount ₹") },
            singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") },
            singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CATS.keys.toList()) { k ->
                val sel = cat == k
                Text("${CAT_EMOJI[k] ?: ""} $k", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) Color.White else Muted,
                    modifier = Modifier.clip(CircleShape)
                        .background(if (sel) OrangeBrush else SolidColor(Color.White.copy(alpha = .08f)))
                        .clickable { cat = k }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Cancel", Modifier.weight(1f)) { onDismiss() }
            PrimaryButton("Save", Modifier.weight(1f)) {
                amt.toDoubleOrNull()?.takeIf { it > 0 }?.let { onSave(Tx(System.nanoTime(), it, type, cat, note.trim(), System.currentTimeMillis())) }
            }
        }
    }
}
