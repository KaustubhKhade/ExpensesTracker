package com.example.expensetracker

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class Tx(val id: Long, val amt: Double, val type: String, val cat: String, val note: String, val ts: Long)

val CATS = linkedMapOf(
    "Food" to 0xFFE53935, "Shopping" to 0xFF1565C0, "Travel" to 0xFF0097A7, "Grocery" to 0xFF2E7D32,
    "Rent" to 0xFFF9A825, "Health" to 0xFFAB47BC, "Bills" to 0xFFEF6C00, "Subscriptions" to 0xFF5C6BC0,
    "Investments" to 0xFF9E9D24, "Others" to 0xFF757575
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
        get() = p.getFloat("b", 50000f).toDouble()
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
        "budget" in t -> if (s.proj > s.budget) "At this pace you'll cross your ${inr(s.budget)} budget by ${inr(s.proj - s.budget)}. Try $daily/day for the rest of the month." else "Your budget of ${inr(s.budget)} looks realistic. Projected ${inr(s.proj)}."
        "50" in t || "plan" in t -> { val i = if (s.income > 0) s.income else s.budget
            "Based on ${inr(i)}: Needs ${inr(i * .5)}, Wants ${inr(i * .3)}, Savings ${inr(i * .2)}." }
        else -> "$pace\n" + (if (s.proj > s.budget) "⚠ Above budget. Aim for $daily/day." else "✓ Under budget, keep going.") +
            "\nTop category: ${s.topCat}." + (if (s.income > 0) "\nSavings so far: ${inr(s.income - s.tot)}." else "")
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF00E676), onPrimary = Color.Black)) { App(store) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF111114)) {
                listOf("Home" to "🏠", "Advisor" to "🤖", "Tips" to "💡").forEachIndexed { i, (l, e) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(e, fontSize = 20.sp) }, label = { Text(l) })
                }
            }
        },
        floatingActionButton = {
            if (tab == 0) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallFloatingActionButton(onClick = { listen { voiceCmd(it) } }) { Text("🎤", fontSize = 20.sp) }
                FloatingActionButton(onClick = { showAdd = true }, containerColor = MaterialTheme.colorScheme.primary) { Text("+", fontSize = 28.sp, color = Color.Black) }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> Home(s, tx, onBudget = { editBudget = true }, onDelete = { t -> tx.remove(t); persist() })
                1 -> Advisor(chat, onAsk = { ask(it) }, onMic = { listen { q -> ask(q) } })
                else -> TipsScreen()
            }
        }
    }

    if (showAdd) AddDialog(onDismiss = { showAdd = false }, onVoice = { cb -> listen(cb) }) { t -> tx.add(t); persist(); showAdd = false }
    if (editBudget) {
        var v by remember { mutableStateOf(budget.toLong().toString()) }
        AlertDialog(onDismissRequest = { editBudget = false }, title = { Text("Monthly budget (₹)") },
            text = { OutlinedTextField(v, { v = it.filter(Char::isDigit) }, singleLine = true) },
            confirmButton = { TextButton({ v.toDoubleOrNull()?.takeIf { it > 0 }?.let { budget = it; store.budget = it }; editBudget = false }) { Text("Save") } })
    }
}

@Composable
fun Home(s: Stats, tx: List<Tx>, onBudget: () -> Unit, onDelete: (Tx) -> Unit) {
    var filter by remember { mutableStateOf("all") }
    val list = s.month.filter { filter == "all" || it.type == filter }.sortedByDescending { it.ts }
    val fmt = remember { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date()), color = Color.Gray)
            Text(inr(s.tot), fontSize = 38.sp, fontWeight = FontWeight.Bold)
            val over = s.tot > s.budget
            Text(if (over) "Over budget by ${inr(s.tot - s.budget)}" else "${(s.tot / s.budget * 100).toInt()}% of budget used",
                color = Color.White, modifier = Modifier.background(if (over) Color(0xFFE53935) else Color(0xFF2E7D32), CircleShape).padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 12.sp)
        }
        item {
            Card(Modifier.fillMaxWidth().clickable { onBudget() }, colors = CardDefaults.cardColors(Color(0xFF111114))) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Monthly budget", fontWeight = FontWeight.Bold)
                        Text(if (s.left >= 0) "${inr(s.left)} left" else "${inr(-s.left)} over", color = if (s.left >= 0) Color(0xFF00E676) else Color(0xFFE53935), fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { (s.tot / s.budget).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp), color = if (s.left >= 0) Color(0xFF00E676) else Color(0xFFE53935))
                    Text("Budget ${inr(s.budget)} · tap to edit", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(Color(0xFF111114))) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(120.dp)) {
                        if (s.tot <= 0) drawCircle(Color(0xFF1A1A1F)) else {
                            var a = -90f
                            s.by.entries.sortedByDescending { it.value }.forEach { (k, v) ->
                                val sw = (v / s.tot * 360).toFloat()
                                drawArc(Color(CATS[k] ?: 0xFF757575), a, sw, true, Offset.Zero, Size(size.width, size.height)); a += sw
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        (if (s.by.isEmpty()) CATS.keys.take(6).map { it to 0.0 } else s.by.entries.sortedByDescending { it.value }.map { it.key to it.value }).forEach { (k, v) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).background(Color(CATS[k] ?: 0xFF757575), CircleShape))
                                Text("  $k" + if (v > 0) " ${(v / s.tot * 100).toInt()}%" else "", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(Color(0x1AF5A623))) {
                Column(Modifier.padding(12.dp)) {
                    Text("✦ AI INSIGHTS", color = Color(0xFFF5A623), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(advise("", s), fontSize = 14.sp)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "ALL", "exp" to "EXPENSES", "inc" to "INCOME").forEach { (k, l) ->
                    Text(l, fontSize = 12.sp, color = if (filter == k) Color.Black else Color.Gray,
                        modifier = Modifier.background(if (filter == k) Color.White else Color(0xFF1A1A1F), CircleShape).clickable { filter = k }.padding(horizontal = 14.dp, vertical = 7.dp))
                }
            }
        }
        if (list.isEmpty()) item { Text("No transactions yet. Tap + or 🎤", color = Color.Gray, modifier = Modifier.padding(24.dp)) }
        items(list, key = { it.id }) { t ->
            val inc = t.type == "inc"
            Row(Modifier.fillMaxWidth().background(Color(0xFF111114), RoundedCornerShape(14.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).background(Color(CATS[t.cat] ?: 0xFF757575).copy(alpha = .35f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Text(if (inc) "💰" else t.cat.take(1), fontWeight = FontWeight.Bold) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(t.note.ifBlank { t.cat }, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    Text("${t.cat} · ${fmt.format(Date(t.ts))}", color = Color.Gray, fontSize = 12.sp)
                }
                Text((if (inc) "+" else "-") + inr(t.amt), color = if (inc) Color(0xFF00E676) else Color.White, fontWeight = FontWeight.Bold)
                Text("  ✕", color = Color.Gray, modifier = Modifier.clickable { onDelete(t) }.padding(6.dp))
            }
        }
        item { Spacer(Modifier.height(130.dp)) }
    }
}

@Composable
fun Advisor(chat: List<Pair<Boolean, String>>, onAsk: (String) -> Unit, onMic: () -> Unit) {
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("🤖 AI Advisor", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Works offline, free. Uses your real spending data.", color = Color.Gray, fontSize = 13.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 10.dp)) {
            items(listOf("Where am I overspending?", "How can I save more?", "Is my budget realistic?", "Give me a 50/30/20 plan")) {
                Text(it, fontSize = 12.sp, modifier = Modifier.background(Color(0xFF1A1A1F), CircleShape).clickable { onAsk(it) }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), reverseLayout = false) {
            items(chat) { (me, m) ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (me) Alignment.CenterEnd else Alignment.CenterStart) {
                    Text(m, Modifier.background(if (me) Color(0xFF1565C0) else Color(0xFF1A1A1F), RoundedCornerShape(16.dp)).padding(12.dp).widthIn(max = 300.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onMic) { Text("🎤", fontSize = 22.sp) }
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), placeholder = { Text("Ask about your money…") }, singleLine = true)
            TextButton(onClick = { onAsk(q); q = "" }) { Text("➤", fontSize = 22.sp) }
        }
    }
}

@Composable
fun TipsScreen() {
    val tod = TIPS[Calendar.getInstance().get(Calendar.DAY_OF_MONTH) % TIPS.size]
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("💡 Tips & Tricks", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        item { Card(colors = CardDefaults.cardColors(Color(0x1AF5A623))) { Column(Modifier.padding(12.dp)) {
            Text("TIP OF THE DAY", color = Color(0xFFF5A623), fontSize = 11.sp, fontWeight = FontWeight.Bold); Text("${tod.first} — ${tod.second}") } } }
        item { Card(colors = CardDefaults.cardColors(Color(0xFF111114))) { Column(Modifier.padding(14.dp)) {
            Text("🎤 Voice commands", fontWeight = FontWeight.Bold)
            Text("\"Spent 250 on lunch\"\n\"Salary received 50000\"\n\"Spent 80 on tea yesterday\"\n\"Set budget 40000\"\n\"How much did I spend\"\n\"Open advisor\" · \"Open tips\" · \"Go home\"", color = Color.Gray, lineHeight = 22.sp) } } }
        items(TIPS) { (t, d) -> Card(colors = CardDefaults.cardColors(Color(0xFF111114))) { Column(Modifier.padding(14.dp)) { Text(t, fontWeight = FontWeight.Bold); Text(d, color = Color.Gray, fontSize = 14.sp) } } }
    }
}

@Composable
fun AddDialog(onDismiss: () -> Unit, onVoice: ((String) -> Unit) -> Unit, onSave: (Tx) -> Unit) {
    var amt by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Others") }
    var type by remember { mutableStateOf("exp") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Add transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onVoice { t -> parse(t)?.let { amt = it.amt.toString().removeSuffix(".0"); note = it.note; cat = it.cat; type = it.type } } }) { Text("🎤 Say: \"Spent 250 on lunch\"") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("exp" to "Expense", "inc" to "Income").forEach { (k, l) ->
                        Text(l, color = if (type == k) Color.Black else Color.Gray, modifier = Modifier.background(if (type == k) Color.White else Color(0xFF1A1A1F), CircleShape).clickable { type = k }.padding(horizontal = 14.dp, vertical = 7.dp))
                    }
                }
                OutlinedTextField(amt, { amt = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount ₹") }, singleLine = true)
                OutlinedTextField(note, { note = it }, label = { Text("Note") }, singleLine = true)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CATS.keys.toList()) { k ->
                        Text(k, fontSize = 12.sp, color = if (cat == k) Color.Black else Color.Gray, modifier = Modifier.background(if (cat == k) Color(0xFF00E676) else Color(0xFF1A1A1F), CircleShape).clickable { cat = k }.padding(horizontal = 12.dp, vertical = 7.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton({ amt.toDoubleOrNull()?.takeIf { it > 0 }?.let { onSave(Tx(System.nanoTime(), it, type, cat, note.trim(), System.currentTimeMillis())) } }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
