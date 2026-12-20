package com.kayai.assistant

import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kayai.assistant.data.MarketDataClient
import com.kayai.assistant.data.MarketQuote
import com.kayai.assistant.ai.FeatureAiService
import com.kayai.assistant.reminders.ReminderScheduler
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import java.util.Calendar
import java.text.SimpleDateFormat
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.Locale

private data class DrawerEntry(val title: String, val section: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val drawerEntries = listOf(
 DrawerEntry("Home","HOME",Icons.Outlined.Home), DrawerEntry("AI Core","HOME",Icons.Outlined.Hub),
 DrawerEntry("Reminders","KAAM-KAAJ",Icons.Outlined.Alarm),
 DrawerEntry("Markets","KAAM-KAAJ",Icons.Outlined.TrendingUp), DrawerEntry("Marketing","KAAM-KAAJ",Icons.Outlined.Campaign),
 DrawerEntry("Documents","KAAM-KAAJ",Icons.Outlined.Description), DrawerEntry("Meri photos","KAAM-KAAJ",Icons.Outlined.PhotoLibrary),
 DrawerEntry("Website / Coding","KAAM-KAAJ",Icons.Outlined.Code), DrawerEntry("Terminal","KAAM-KAAJ",Icons.Outlined.Terminal),
 DrawerEntry("Games","KAAM-KAAJ",Icons.Outlined.SportsEsports), DrawerEntry("Browser","KAAM-KAAJ",Icons.Outlined.Language), DrawerEntry("Phone Actions","KAAM-KAAJ",Icons.Outlined.PhoneAndroid),
 DrawerEntry("Accessibility","KAAM-KAAJ",Icons.Outlined.AccessibilityNew), DrawerEntry("Settings","SYSTEM",Icons.Outlined.Settings),
 DrawerEntry("KayAI rules","SYSTEM",Icons.Outlined.Policy), DrawerEntry("PC ⇄ Phone","SYSTEM",Icons.Outlined.SwapHoriz),
 DrawerEntry("Privacy Policy","AUR",Icons.Outlined.Lock), DrawerEntry("About","AUR",Icons.Outlined.Info),
 DrawerEntry("Upgrade","AUR",Icons.Outlined.Star), DrawerEntry("Notifications","AUR",Icons.Outlined.Notifications)
)

@Composable
internal fun KayAiFeatureDrawer(onSelect: (String) -> Unit) {
 val context = LocalContext.current
 var query by remember { mutableStateOf("") }
 val battery = remember { runCatching { context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } }.getOrNull() }
 Surface(color=MaterialTheme.colorScheme.background, modifier=Modifier.fillMaxSize()) {
  Column(Modifier.fillMaxSize().padding(horizontal=12.dp, vertical=14.dp)) {
   Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment=Alignment.CenterVertically) {
    Surface(color=MaterialTheme.colorScheme.primary, shape=RoundedCornerShape(12.dp), modifier=Modifier.size(44.dp)) {
     Icon(Icons.Outlined.AutoAwesome,"KayAI",tint=MaterialTheme.colorScheme.onPrimary,modifier=Modifier.padding(10.dp))
    }
    Column(Modifier.padding(start=12.dp)) {
     Text("KayAI",color=MaterialTheme.colorScheme.onSurface,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
     Text("Your personal AI assistant",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.weight(1f))
    Surface(color=MaterialTheme.colorScheme.surface,shape=CircleShape) {
     Row(Modifier.padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
      Icon(Icons.Outlined.Bolt,null,tint=Color(0xFFE49B24))
      Text(battery?.let { " " + it + "%" } ?: " Energy",color=MaterialTheme.colorScheme.onSurface,fontWeight=FontWeight.SemiBold)
     }
    }
   }
   OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().padding(vertical=12.dp),singleLine=true,
    placeholder={Text("Settings me dhundo")},leadingIcon={Icon(Icons.Outlined.Search,"Search menu")})
   LazyColumn(verticalArrangement=Arrangement.spacedBy(7.dp)) {
    val filtered=drawerEntries.filter { it.title.contains(query,true) || it.section.contains(query,true) }
    listOf("HOME","KAAM-KAAJ","SYSTEM","AUR").forEach { section ->
     val entries=filtered.filter { it.section==section }
     if(entries.isNotEmpty()) {
      item { Text(section,Modifier.padding(start=12.dp,top=12.dp,bottom=3.dp),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold) }
      items(entries) { entry ->
       NavigationDrawerItem(
        label={Text(entry.title,fontWeight=FontWeight.SemiBold)},selected=false,onClick={onSelect(entry.title)},
        icon={Icon(entry.icon,null)},shape=RoundedCornerShape(18.dp),
        colors=NavigationDrawerItemDefaults.colors(unselectedContainerColor=MaterialTheme.colorScheme.surface,unselectedIconColor=MaterialTheme.colorScheme.primary,unselectedTextColor=MaterialTheme.colorScheme.onSurface)
       )
      }
     }
    }
    item { Text("KayAI • Android",Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelSmall) }
   }
  }
 }
}

@Composable
private fun KayAiCoreHub(onSelect:(String)->Unit) {
 val nodes = listOf(
  Triple("MEMORY","Your saved facts and preferences",Icons.Outlined.Memory),
  Triple("SKILLS","Teach KayAI how to perform repeatable tasks",Icons.Outlined.School),
  Triple("CHARACTER","Choose how KayAI speaks and behaves",Icons.Outlined.Favorite),
  Triple("CHAT","Talk to your connected AI provider",Icons.Outlined.Chat),
  Triple("SOUL","Set core values and boundaries",Icons.Outlined.AutoAwesome),
  Triple("SETTINGS","Providers, API keys, voice and appearance",Icons.Outlined.Settings)
 )
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Text("KayAI Neural Core",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  Text("Six connected modules. Each module opens its real settings or workspace; your saved context is supplied to future AI conversations.",color=MaterialTheme.colorScheme.onSurfaceVariant)
  Card(colors=CardDefaults.cardColors(containerColor=Color(0xFF092B45)),shape=RoundedCornerShape(28.dp),modifier=Modifier.fillMaxWidth()) {
   Column(Modifier.fillMaxWidth().padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
    KayAiAvatar(KayAiAvatarMood.IDLE,Modifier.size(190.dp))
    Text("KAYAI CORE",color=Color(0xFF9DEBFF),fontWeight=FontWeight.Bold)
    Text("AI connection hub",color=Color.White.copy(alpha=.8f),style=MaterialTheme.typography.bodySmall)
   }
  }
  nodes.forEachIndexed { index,node ->
   Card(
    onClick={onSelect(node.first)},
    colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),
    shape=RoundedCornerShape(18.dp),
    modifier=Modifier.fillMaxWidth()
   ) {
    Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
     Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.primary.copy(alpha=.14f)) {
      Icon(node.third,node.first,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(11.dp).size(24.dp))
     }
     Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
      Text(node.first,fontWeight=FontWeight.Bold,letterSpacing=1.2.sp)
      Text(node.second,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
     }
     Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.primary)
    }
   }
   if(index != nodes.lastIndex) Box(Modifier.padding(start=32.dp).width(2.dp).height(7.dp).background(MaterialTheme.colorScheme.primary.copy(alpha=.55f)))
  }
 }
}

@Composable
private fun AiCoreProfileEditor(
 title:String,
 description:String,
 prefs:android.content.SharedPreferences,
 key:String,
 defaultValue:String
) {
 var value by remember(title) { mutableStateOf(prefs.getString(key,defaultValue) ?: defaultValue) }
 var saved by remember(title) { mutableStateOf(false) }
 Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Text(description,color=MaterialTheme.colorScheme.onSurfaceVariant)
  OutlinedTextField(
   value=value,onValueChange={value=it.take(8_000);saved=false},
   modifier=Modifier.fillMaxWidth(),minLines=7,maxLines=14,
   label={Text("$title instructions")},
   supportingText={Text("Saved locally. Included in future KayAI AI requests.")}
  )
  Button(onClick={prefs.edit().putString(key,value.trim()).apply();saved=true},enabled=value.isNotBlank()) {
   Icon(Icons.Outlined.Save,null); Spacer(Modifier.width(8.dp)); Text("Save $title")
  }
  if(saved) Text("$title saved and connected to AI chat.",color=MaterialTheme.colorScheme.secondary)
 }
}

@Composable
internal fun KayAiFeatureScreen(title:String, onSelect:(String)->Unit = {}) {
 if (title == "Phone Actions") { PhoneActionsScreen(); return }
 if (title == "AI Core") { KayAiCoreHub(onSelect); return }
 val context=LocalContext.current
 val prefs=remember { context.getSharedPreferences("kayai_feature_data",0) }
 var input by remember(title) { mutableStateOf("") }
 var output by remember(title) { mutableStateOf("") }
 var score by remember(title) { mutableIntStateOf(0) }
 var marketQuotes by remember(title) { mutableStateOf<List<MarketQuote>>(emptyList()) }
 var marketLoading by remember(title) { mutableStateOf(false) }
 var actionLoading by remember(title) { mutableStateOf(false) }
 var reminderItems by remember(title) { mutableStateOf(if (title == "Reminders") ReminderScheduler.all(context) else emptyList()) }
 var reminderAt by remember(title) { mutableLongStateOf(System.currentTimeMillis() + 60 * 60 * 1000L) }
 val dateFormat = remember { SimpleDateFormat("EEE, dd MMM • hh:mm a", Locale.getDefault()) }
 val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> output = if (granted) "Notification permission granted." else "Notifications are disabled. Enable them in Android Settings." }
 val scope = rememberCoroutineScope()
 fun launch(intent:Intent,success:String) {
  runCatching { if(intent.resolveActivity(context.packageManager)==null) error("No compatible app is installed."); context.startActivity(intent); output=success }
   .onFailure { output=it.message ?: "Unable to open this feature." }
 }
 fun share(text:String) {
  val send=Intent(Intent.ACTION_SEND).apply { type="text/plain"; putExtra(Intent.EXTRA_TEXT,text) }
  launch(Intent.createChooser(send,"Share with"),"Android share sheet opened.")
 }
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.background).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Text(title,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  when(title) {
   "Skills" -> AiCoreProfileEditor(
    title="Skills",
    description="Define reusable abilities and instructions KayAI should consider during conversations. These are guidance, not unrestricted background automation.",
    prefs=prefs,key="skills_profile",
    defaultValue="When asked to plan a task, break it into clear steps.\\nFor coding, inspect the existing project before proposing changes.\\nFor phone actions, explain what will happen and request confirmation for sensitive actions."
   )
   "Character" -> AiCoreProfileEditor(
    title="Character",
    description="Set KayAI's communication style and personality. This is included in AI requests.",
    prefs=prefs,key="character_profile",
    defaultValue="Warm, natural, confident Hindi-English assistant. Speak clearly, be friendly and concise. Adapt to the user's language."
   )
   "Soul" -> AiCoreProfileEditor(
    title="Soul",
    description="Set KayAI's core values, boundaries and priorities. Safety and Android permission rules still apply.",
    prefs=prefs,key="soul_profile",
    defaultValue="Be honest and useful. Protect private data. Never claim an action succeeded unless verified. Ask before sending messages, spending money, deleting data or changing sensitive settings."
   )
   "Reminders" -> {
    Text("Create local reminders. KayAI schedules an Android alarm and displays a notification; reminders stay on this device.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(input,{input=it.take(120)},Modifier.fillMaxWidth(),label={Text("Reminder title")},singleLine=true)
    Text("Scheduled: "+dateFormat.format(java.util.Date(reminderAt)),color=MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
     OutlinedButton(onClick={
      val c=Calendar.getInstance().apply { timeInMillis=reminderAt }
      DatePickerDialog(context,{_,y,m,d->
       val updated=Calendar.getInstance().apply { timeInMillis=reminderAt; set(Calendar.YEAR,y);set(Calendar.MONTH,m);set(Calendar.DAY_OF_MONTH,d) }
       reminderAt=updated.timeInMillis
      },c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show()
     }) { Text("Choose date") }
     OutlinedButton(onClick={
      val c=Calendar.getInstance().apply { timeInMillis=reminderAt }
      TimePickerDialog(context,{_,h,m->
       val updated=Calendar.getInstance().apply { timeInMillis=reminderAt;set(Calendar.HOUR_OF_DAY,h);set(Calendar.MINUTE,m);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0) }
       reminderAt=updated.timeInMillis
      },c.get(Calendar.HOUR_OF_DAY),c.get(Calendar.MINUTE),false).show()
     }) { Text("Choose time") }
    }
    Button(onClick={
     if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
      notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
     }
     if(input.isNotBlank() && reminderAt>System.currentTimeMillis()) {
      runCatching { ReminderScheduler.schedule(context,input.trim(),reminderAt); reminderItems=ReminderScheduler.all(context).sortedBy{it.triggerAt};input="";output="Reminder scheduled." }
       .onFailure { output=it.message ?: "Could not schedule reminder." }
     } else output=if(input.isBlank()) "Enter a reminder title." else "Choose a future date and time."
    },enabled=input.isNotBlank() && reminderAt>System.currentTimeMillis()){Text("Save reminder")}
    if(reminderItems.isEmpty()) Text("No upcoming reminders.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    reminderItems.sortedBy{it.triggerAt}.forEach { reminder ->
     Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant),shape=RoundedCornerShape(16.dp)) {
      Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
       Column(Modifier.weight(1f)) { Text(reminder.title,fontWeight=FontWeight.SemiBold);Text(dateFormat.format(java.util.Date(reminder.triggerAt)),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall) }
       TextButton(onClick={ReminderScheduler.cancel(context,reminder.id);reminderItems=ReminderScheduler.all(context);output="Reminder cancelled."}){Text("Cancel")}
      }
     }
    }
   }
   "Markets" -> {
    Text("Live cryptocurrency prices from CoinGecko. INR and USD quotes; public API rate limits apply. Stocks are not supported in this view.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    Text("Supported: "+MarketDataClient.supportedSymbols().joinToString(", "),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
    OutlinedTextField(input,{input=it.uppercase().filter { ch -> ch.isLetter() }.take(8)},Modifier.fillMaxWidth(),label={Text("Crypto symbol (BTC, ETH, SOL…)")},singleLine=true)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
     Button(onClick={
      val symbol=input.trim().uppercase()
      if(symbol in MarketDataClient.supportedSymbols()) {
       val set=(prefs.getStringSet("watchlist",emptySet())?:emptySet()).toMutableSet()
       set.add(symbol);prefs.edit().putStringSet("watchlist",set).apply();input="";output="Added to watchlist."
      } else output="Unsupported symbol. Use one from the supported list."
     },enabled=input.isNotBlank()){Text("Add symbol")}
     OutlinedButton(onClick={
      val symbols=(prefs.getStringSet("watchlist",emptySet())?:emptySet()).ifEmpty { setOf("BTC","ETH") }
      scope.launch {
       marketLoading=true;output=""
       try { marketQuotes=MarketDataClient.fetch(symbols);output="Updated from CoinGecko." }
       catch(e:Exception){output=e.message ?: "Market request failed."}
       finally { marketLoading=false }
      }
     },enabled=!marketLoading){if(marketLoading) CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp) else Text("Refresh live prices")}
    }
    (prefs.getStringSet("watchlist",emptySet())?:emptySet()).sorted().forEach { symbol ->
     Row(verticalAlignment=Alignment.CenterVertically) {
      Text(symbol,Modifier.weight(1f))
      TextButton(onClick={val set=(prefs.getStringSet("watchlist",emptySet())?:emptySet()).toMutableSet();set.remove(symbol);prefs.edit().putStringSet("watchlist",set).apply();marketQuotes=marketQuotes.filterNot{it.symbol==symbol};output=symbol+" removed."}){Text("Remove")}
     }
    }
    marketQuotes.forEach { quote ->
     Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant),shape=RoundedCornerShape(16.dp)) {
      Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
       Row(verticalAlignment=Alignment.CenterVertically) {
        Text("${quote.name} (${quote.symbol})",Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
        Text(quote.change24h?.let { String.format(Locale.US,"%+.2f%%",it) } ?: "—",color=if((quote.change24h ?: 0.0)>=0) MaterialTheme.colorScheme.secondary else Color(0xFFFF9B9B))
       }
       Text("₹"+String.format(Locale.US,"%,.2f",quote.inr),style=MaterialTheme.typography.titleLarge)
       Text("$"+String.format(Locale.US,"%,.2f",quote.usd),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
      }
     }
    }
   }
   "Marketing" -> {
    Text("Generate campaign copy using your selected AI provider. Nothing is posted automatically; review before sharing.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),label={Text("Product, audience, facts and campaign goal")},minLines=4)
    Button(onClick={
     scope.launch {
      actionLoading=true;output=""
      try {
       output=FeatureAiService.generate(context,"Create a marketing campaign draft based only on these supplied facts. Include a short headline, concise body copy and call to action. Clearly mark any missing product details instead of inventing them.\\n\\n"+input)
      } catch(e:Exception) { output=e.message ?: "Campaign generation failed." }
      finally { actionLoading=false }
     }
    },enabled=input.isNotBlank()&&!actionLoading) {
     if(actionLoading) CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp) else Text("Generate with AI")
    }
    if(output.isNotBlank()&&!actionLoading) TextButton(onClick={share(output)}) { Text("Share draft") }
   }
   "Documents" -> {
    Text("Open a document with Android's system picker. KayAI does not upload it.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick={launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="*/*";addCategory(Intent.CATEGORY_OPENABLE)},"System document picker opened.")}){Text("Browse documents")}
   }
   "Meri photos" -> {
    Text("Choose images locally using Android's system picker.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick={launch(Intent(Intent.ACTION_GET_CONTENT).apply{type="image/*";addCategory(Intent.CATEGORY_OPENABLE)},"Photo picker opened.")}){Text("Choose photos")}
   }
   "Website / Coding" -> {
    Text("Private local scratchpad. Nothing is uploaded.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),label={Text("Code / notes")},minLines=8)
    Button(onClick={runCatching{context.openFileOutput("coding_scratchpad.txt",0).bufferedWriter().use{it.write(input)};output="Saved in app-private storage."}.onFailure{output=it.message?:"Save failed."}},enabled=input.isNotBlank()){Text("Save locally")}
    TextButton(onClick={share(input)},enabled=input.isNotBlank()){Text("Share code")}
   }
   "Terminal" -> {
    Text("Restricted helper terminal. Arbitrary shell execution is disabled.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),label={Text("Command: help, date, device, storage")},singleLine=true)
    Button(onClick={output=when(input.trim().lowercase()){"help"->"Available: help, date, device, storage";"date"->LocalDateTime.now().toString();"device"->"Android SDK "+android.os.Build.VERSION.SDK_INT+" • "+android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL;"storage"->"App data: "+context.filesDir.absolutePath;else->"Command not allowed. Type help."}}){Text("Run safe command")}
   }
   "Games" -> {
    Text("Quick tap game",color=MaterialTheme.colorScheme.onSurfaceVariant);Text("Score: "+score,style=MaterialTheme.typography.displaySmall)
    Button(onClick={score++}){Text("Tap!")};TextButton(onClick={score=0}){Text("Reset")}
   }
   "Browser" -> {
    Text("Open a website directly or search the web with DuckDuckGo in your installed browser.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),label={Text("Website URL or search query")},singleLine=true)
    Button(onClick={
     val value=input.trim()
     val isUrl=value.startsWith("https://")||value.startsWith("http://")
     val hasDomain=value.contains(".")&&!value.contains(" ")
     val url=when { isUrl -> value; hasDomain -> "https://$value"; else -> "https://duckduckgo.com/?q="+Uri.encode(value) }
     launch(Intent(Intent.ACTION_VIEW,Uri.parse(url)),"Browser/search opened.")
    },enabled=input.isNotBlank()){Text("Open / Search")}
   }
   "Accessibility" -> {
    Text("Accessibility controls are managed by Android. KayAI does not enable an accessibility service automatically.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick={launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),"Accessibility settings opened.")}){Text("Open Accessibility settings")}
   }
   "KayAI rules" -> {
    var rules by remember { mutableStateOf(prefs.getString("assistant_rules","Be helpful, honest, and protect my privacy.")?:"") }
    OutlinedTextField(rules,{rules=it},Modifier.fillMaxWidth(),label={Text("Assistant rules")},minLines=5)
    Button(onClick={prefs.edit().putString("assistant_rules",rules).apply();output="Rules saved locally and will be included in future AI requests."}){Text("Save rules")}
    Text("Saved rules and your manually added memories are included as context in AI requests. Review or delete memories any time.",color=MaterialTheme.colorScheme.onSurfaceVariant)
   }
   "PC ⇄ Phone" -> {
    Text("Send text or links through Android Share, including Nearby Share when available.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),label={Text("Text / link")},minLines=3)
    Button(onClick={share(input)},enabled=input.isNotBlank()){Text("Share to another device")}
   }
   "Privacy Policy" -> Text("• API key encrypted with Android Keystore.\n• Chat and memory stored locally encrypted.\n• Files open only after your selection.\n• No background microphone, contacts, SMS, or accessibility collection.\n• Chat and AI tool prompts are sent to the AI provider selected in Settings for processing.\n• Markets requests go to CoinGecko; web searches open DuckDuckGo in your chosen browser.",color=MaterialTheme.colorScheme.onSurfaceVariant)
   "About" -> {
    val packageInfo = remember { context.packageManager.getPackageInfo(context.packageName, 0) }
    Text("KayAI Android assistant\nPackage: "+context.packageName+"\nVersion: "+(packageInfo.versionName ?: "unknown")+" ("+packageInfo.versionCode+")",color=MaterialTheme.colorScheme.onSurfaceVariant)
   }
   "Upgrade" -> Text("KayAI is currently a free development build. No Play Billing or payment processing is configured; this page will not request payment.",color=MaterialTheme.colorScheme.onSurfaceVariant)
   "Notifications" -> {
    var events by remember { mutableStateOf(com.kayai.assistant.notifications.NotificationEventStore.all(context)) }
    val enabled = remember { mutableStateOf(com.kayai.assistant.notifications.NotificationEventStore.isAccessEnabled(context)) }
    Text("Maya-style notification awareness, implemented locally in KayAI. For privacy, KayAI records app name and time only; it does not save notification message text, OTPs or previews.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant),shape=RoundedCornerShape(18.dp)) {
     Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
      Text(if(enabled.value) "Notification access enabled" else "Notification access not enabled",fontWeight=FontWeight.SemiBold)
      Text(if(enabled.value) "KayAI can now observe notification events without storing their content." else "Enable KayAI in Android's Notification access screen. Android requires you to grant this manually.",color=MaterialTheme.colorScheme.onSurfaceVariant)
      Button(onClick={launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),"Android notification access settings opened.");enabled.value=com.kayai.assistant.notifications.NotificationEventStore.isAccessEnabled(context)}) { Text("Manage notification access") }
      OutlinedButton(onClick={enabled.value=com.kayai.assistant.notifications.NotificationEventStore.isAccessEnabled(context);events=com.kayai.assistant.notifications.NotificationEventStore.all(context)}) { Text("Refresh status") }
     }
    }
    Text("Recent notification activity",fontWeight=FontWeight.SemiBold)
    if(events.isEmpty()) Text("No notification events recorded yet.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    events.forEach { event ->
     Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) { Text(event.appLabel,fontWeight=FontWeight.Medium);Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(event.postedAt)),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
      Text(event.category,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
     }
     HorizontalDivider()
    }
    OutlinedButton(onClick={com.kayai.assistant.notifications.NotificationEventStore.clear(context);events=emptyList()}) { Text("Clear activity history") }
   }
   else -> Text("Select a menu item.",color=MaterialTheme.colorScheme.onSurfaceVariant)
  }
  if(output.isNotBlank()) Text(output,color=MaterialTheme.colorScheme.secondary,style=MaterialTheme.typography.bodySmall)
 }
}
