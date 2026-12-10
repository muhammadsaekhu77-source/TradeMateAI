package com.trademate.ai
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.os.Bundle
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.json.JSONArray
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.concurrent.TimeUnit
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay

private val bg=Color(0xFF101827); private val panel=Color(0xFF1B2738)
private val yellow=Color(0xFFFFD43B); private val muted=Color(0xFF9AA8BA)
data class LiveQuote(val status:String="Menghubungkan…", val last:String="—", val mark:String="—", val change:String="—", val eventTime:String="")
data class Candle(val time:Long,val open:Double,val high:Double,val low:Double,val close:Double,val volume:Double)
data class Indicators(val e7:Double?,val e25:Double?,val e50:Double?,val rsi:Double?,val volume:Double?,val avgVolume:Double?,val support:Double?,val resistance:Double?,val macd:Double?,
val macdSignal:Double?,val adx:Double?,val bbUpper:Double?,val bbMiddle:Double?,val bbLower:Double?,val atr:Double?,val trend:String,val setup:String,val signal:String)
private fun calcEma(v:List<Double>,n:Int):Double? { if(v.size<n)return null; val k=2.0/(n+1); var x=v.take(n).average(); for(a in v.drop(n))x=a*k+x*(1-k); return x }
private fun calcRsi(v:List<Double>,n:Int=14):Double? { if(v.size<n+1)return null; val d=v.zipWithNext{a,b->b-a}; var g=d.take(n).filter{it>0}.sum()/n; var l=d.take(n).filter{it<0}.sum().let{kotlin.math.abs(it)}/n; for(a in d.drop(n)){g=(g*(n-1)+maxOf(a,0.0))/n;l=(l*(n-1)+maxOf(-a,0.0))/n}; if(l==0.0)return 100.0; return 100.0-100.0/(1.0+g/l) }
private fun calcMacd(v:List<Double>):Pair<Double,Double>? {
    if(v.size<34)return null
    val macdLine=mutableListOf<Double>()
    for(i in 25 until v.size) {
        val part=v.take(i+1)
        val e12=calcEma(part,12) ?: continue
        val e26=calcEma(part,26) ?: continue
        macdLine.add(e12-e26)
    }
    val line=macdLine.lastOrNull() ?: return null
    val signal=calcEma(macdLine,9) ?: return null
    return Pair(line,signal)
}
private fun calcAdx(c:List<Candle>,n:Int=14):Double? {
    if(c.size<2*n+1)return null
    val tr=mutableListOf<Double>()
    val plus=mutableListOf<Double>()
    val minus=mutableListOf<Double>()

    for(i in 1 until c.size) {
        val up=c[i].high-c[i-1].high
        val down=c[i-1].low-c[i].low
        tr.add(maxOf(
            c[i].high-c[i].low,
            kotlin.math.abs(c[i].high-c[i-1].close),
            kotlin.math.abs(c[i].low-c[i-1].close)
        ))
        plus.add(if(up>down&&up>0)up else 0.0)
        minus.add(if(down>up&&down>0)down else 0.0)
    }

    var ts=tr.take(n).sum()
    var ps=plus.take(n).sum()
    var ms=minus.take(n).sum()
    val dx=mutableListOf<Double>()

    fun addDx() {
        if(ts<=0)return
        val pdi=100*ps/ts
        val mdi=100*ms/ts
        val total=pdi+mdi
        dx.add(if(total==0.0)0.0 else 100*kotlin.math.abs(pdi-mdi)/total)
    }

    addDx()
    for(i in n until tr.size) {
        ts=ts-ts/n+tr[i]
        ps=ps-ps/n+plus[i]
        ms=ms-ms/n+minus[i]
        addDx()
    }

    if(dx.size<n)return null
    var adx=dx.take(n).average()
    for(x in dx.drop(n)) {
        adx=(adx*(n-1)+x)/n
    }
    return adx
}

private fun calcBollinger(v:List<Double>):Triple<Double,Double,Double>? {
    if(v.size<20)return null
    val data=v.takeLast(20)
    val middle=data.average()
    val variance=data.sumOf{(it-middle)*(it-middle)}/20.0
    val sd=kotlin.math.sqrt(variance)
    val upper=middle+2*sd
    val lower=middle-2*sd
    return Triple(upper,middle,lower)
}


private fun calcAtr(c:List<Candle>,n:Int=14):Double? {
    if(c.size<n+1)return null
    val tr=c.drop(1).mapIndexed{i,x ->
        val prev=c[i]
        maxOf(
            x.high-x.low,
            kotlin.math.abs(x.high-prev.close),
            kotlin.math.abs(x.low-prev.close)
        )
    }
    return tr.takeLast(n).average()
}

private fun scan(c:List<Candle>,higher:String):Indicators {
 val v=c.map{it.close}; val vols=c.map{it.volume}; val a=calcEma(v,7); val b=calcEma(v,25); val d=calcEma(v,50); val r=calcRsi(v)
val macdData=calcMacd(v)
val macd=macdData?.first
val macdSignal=macdData?.second
 val adx=calcAdx(c)
  val bb=calcBollinger(v)
val atr=calcAtr(c)
    val trend=when{a!=null&&b!=null&&d!=null&&a>b&&b>d->"Bullish";a!=null&&b!=null&&d!=null&&a<b&&b<d->"Bearish";else->"Campuran/data belum cukup"}
 val last=c.lastOrNull(); val prior=c.dropLast(1).takeLast(20)
 val breakoutUp=last!=null&&prior.size>=10&&last.close>prior.maxOf{it.high}
 val breakoutDown=last!=null&&prior.size>=10&&last.close<prior.minOf{it.low}
 // Heuristic retest: a recent close broke a 20-candle level, then latest candle revisited and held it.
 var bullishRetest=false; var bearishRetest=false
 if(c.size>=23) {
  val start=(c.size-7).coerceAtLeast(20)
  for(i in start until c.size-1) {
   val before=c.subList(i-20,i)
   val levelUp=before.maxOf{it.high}; val levelDown=before.minOf{it.low}
   val brokenUp=c[i].close>levelUp; val brokenDown=c[i].close<levelDown
   if(brokenUp && last!=null && last.low<=levelUp*1.003 && last.close>=levelUp && last.close>last.open) bullishRetest=true
   if(brokenDown && last!=null && last.high>=levelDown*0.997 && last.close<=levelDown && last.close<last.open) bearishRetest=true
  }
 }
 val avg=if(vols.size>=20)vols.takeLast(20).average() else null
 val volOk=avg!=null&&last!=null&&last.volume>avg
 val near=last!=null&&b!=null&&kotlin.math.abs(last.close-b)/b<0.006
 val setup=when{bullishRetest->"Kandidat retest bullish: level breakout diuji dan candle bertahan";bearishRetest->"Kandidat retest bearish: level breakdown diuji dan candle tertahan";breakoutUp&&volOk->"Breakout bullish + volume meningkat";breakoutDown&&volOk->"Breakdown bearish + volume meningkat";near&&trend=="Bullish"->"Kandidat pullback ke EMA25 — tunggu candle bullish";near&&trend=="Bearish"->"Kandidat pullback ke EMA25 — tunggu candle bearish";else->"Belum ada breakout/pullback/retest yang terdeteksi"}
 val signal=when{
    trend=="Bullish" && higher=="Bullish" &&
    r!=null && r in 40.0..68.0 &&
    macd!=null && macdSignal!=null && macd>macdSignal && volOk ->
        "POTENSI LONG — konfirmasi RSI, MACD, volume"

    trend=="Bearish" && higher=="Bearish" &&
    r!=null && r in 32.0..60.0 &&
    macd!=null && macdSignal!=null && macd<macdSignal && volOk ->
        "POTENSI SHORT — konfirmasi RSI, MACD, volume"

    else -> "WAIT — konfirmasi belum lengkap"
 }
 return Indicators(
    a,b,d,r,
    last?.volume,avg,
    if(c.size>=20)c.takeLast(20).minOf{it.low}else null,
    if(c.size>=20)c.takeLast(20).maxOf{it.high}else null,
    macd,macdSignal,adx,bb?.first,bb?.second,bb?.third,atr,trend,setup,signal
)
}
private val liveClient = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{App()}}}
@Composable fun App(){
 var tab by remember{mutableIntStateOf(0)}
 var capital by remember{mutableStateOf("54")}; var lev by remember{mutableStateOf("10")}
 var risk by remember{mutableStateOf("3")}; var max by remember{mutableStateOf("5")}
 var pair by remember{mutableStateOf("WLFIUSDT")}; var side by remember{mutableStateOf("LONG")}
 var entry by remember{mutableStateOf("0.01400")}; var sl by remember{mutableStateOf("0.01350")}
 var tp by remember{mutableStateOf("0.01500")}; var trades by remember{mutableIntStateOf(0)}
 var journal by remember{mutableStateOf(true)}
 var live by remember{mutableStateOf(LiveQuote())}
 var candles15 by remember{mutableStateOf(listOf<Candle>())}; var candles1h by remember{mutableStateOf(listOf<Candle>())}
 val cleanPair = pair.uppercase().filter { it.isLetterOrDigit() }
 DisposableEffect(cleanPair) {
  live = LiveQuote()
var socket: WebSocket? = null
var reconnectJob: kotlinx.coroutines.Job? = null
  var disposed = false
  if(cleanPair.endsWith("USDT") && cleanPair.length in 5..20) {
val stream = "${cleanPair.lowercase()}@ticker/${cleanPair.lowercase()}@markPrice@1s/${cleanPair.lowercase()}@kline_15m/${cleanPair.lowercase()}@kline_1h"
val request = Request.Builder()
    .url("wss://fstream.binance.com/market/stream?streams=$stream")
    .build()

candles15 = emptyList()
candles1h = emptyList()

fun loadHistory(interval: String, setter: (List<Candle>) -> Unit) {
    val rq = Request.Builder()
        .url("https://fapi.binance.com/fapi/v1/klines?symbol=$cleanPair&interval=$interval&limit=100")
        .build()

    liveClient.newCall(rq).enqueue(object : okhttp3.Callback {
        override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {}

        override fun onResponse(call: okhttp3.Call, response: Response) {
            response.use { res ->
                try {
                    val arr = JSONArray(res.body?.string() ?: "[]")
                    val rows = (0 until (arr.length() - 1).coerceAtLeast(0)).map { i ->
                        val x = arr.getJSONArray(i)
                        Candle(
                            x.getLong(0),
                            x.getString(1).toDouble(),
                            x.getString(2).toDouble(),
                            x.getString(3).toDouble(),
                            x.getString(4).toDouble(),
                            x.getString(5).toDouble()
                        )
                    }
                    setter(rows)
                } catch (_: Exception) {}
            }
        }
    })
}

loadHistory("15m") { candles15 = it }
loadHistory("1h") { candles1h = it }


lateinit var listener: WebSocketListener

fun scheduleReconnect() {
    if (!disposed && reconnectJob?.isActive != true) {
        reconnectJob = CoroutineScope(Dispatchers.IO).launch {
            delay(5000)
            if (!disposed) {
                socket = liveClient.newWebSocket(request, listener)
            }
        }
    }
}

listener = object : WebSocketListener() {
    override fun onOpen(webSocket: WebSocket, response: Response) {
        reconnectJob?.cancel()
        reconnectJob = null
        live = live.copy(status = "Terhubung • Binance USDⓈ-M")
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        try {
            val root = JSONObject(text)
            val d = root.optJSONObject("data") ?: root

            when (d.optString("e")) {
                "24hrTicker" -> live = live.copy(
                    last = d.optString("c", live.last),
                    change = d.optString("P", live.change),
                    eventTime = d.optLong("E").toString()
                )

                "markPriceUpdate" -> live = live.copy(
                    mark = d.optString("p", live.mark),
                    status = "Terhubung • Binance USDⓈ-M",
                    eventTime = d.optLong("E").toString()
                )

                "kline" -> {
                    val k = d.optJSONObject("k")
                    if (k != null && k.optBoolean("x")) {
                        val q = Candle(
                            k.optLong("t"),
                            k.optString("o").toDoubleOrNull() ?: 0.0,
                            k.optString("h").toDoubleOrNull() ?: 0.0,
                            k.optString("l").toDoubleOrNull() ?: 0.0,
                            k.optString("c").toDoubleOrNull() ?: 0.0,
                            k.optString("v").toDoubleOrNull() ?: 0.0
                        )

                        when (k.optString("i")) {
                            "15m" -> candles15 =
                                (candles15.filterNot { it.time == q.time } + q).takeLast(200)

                            "1h" -> candles1h =
                                (candles1h.filterNot { it.time == q.time } + q).takeLast(200)
                        }
                    }
                }
            }
        } catch (_: Exception) {}
    }

    override fun onFailure(
        webSocket: WebSocket,
        t: Throwable,
        response: Response?
    ) {
        live = live.copy(
            status = "Koneksi terputus, mencoba menyambung ulang..."
        )
        scheduleReconnect()
    }

    override fun onClosed(
        webSocket: WebSocket,
        code: Int,
        reason: String
    ) {
        live = live.copy(status = "Koneksi terputus, mencoba menyambung ulang...")
        scheduleReconnect()
    }
}

socket = liveClient.newWebSocket(request, listener)

 } else live=LiveQuote(status="Masukkan simbol USDT Perpetual yang valid")
  onDispose {
    disposed = true
    reconnectJob?.cancel()
    socket?.close(1000, "screen disposed")
  }
 }
 val c=capital.toDoubleOrNull()?:0.0; val l=lev.toDoubleOrNull()?:1.0
 val r=risk.toDoubleOrNull()?:0.0; val e=entry.toDoubleOrNull()?:0.0
 val s=sl.toDoubleOrNull()?:0.0; val t=tp.toDoubleOrNull()?:0.0
 val riskUsd=c*r/100; val dist=if(e>0)abs(e-s)/e else 0.0
 val notional=if(dist>0)riskUsd/dist else 0.0; val margin=if(l>0)notional/l else 0.0
 val rr=if(dist>0)abs(t-e)/e/dist else 0.0
 val valid=if(side=="LONG")s<e&&t>e else s>e&&t<e
 val closes1h=candles1h.map{it.close}; val h7=calcEma(closes1h,7); val h25=calcEma(closes1h,25); val h50=calcEma(closes1h,50)
 val higher=when{h7!=null&&h25!=null&&h50!=null&&h7>h25&&h25>h50->"Bullish";h7!=null&&h25!=null&&h50!=null&&h7<h25&&h25<h50->"Bearish";else->"Campuran / data belum cukup"}
 val tech=scan(candles15,higher)
 MaterialTheme(colorScheme=darkColorScheme(primary=yellow,background=bg,surface=panel,onSurface=Color.White)){
 Scaffold(containerColor=bg,bottomBar={NavigationBar(containerColor=panel){listOf("Beranda","Analisis","Kalkulator","Jurnal","Setelan").forEachIndexed{i,n->NavigationBarItem(selected=tab==i,onClick={tab=i},icon={Text(listOf("⌂","⌁","∑","▤","⚙")[i])},label={Text(n,fontSize=10.sp)})}}}){pad->
 Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)){
 Text("TradeMate AI",fontSize=24.sp,fontWeight=FontWeight.Bold); Text("MANUAL TRADING ASSISTANT",color=muted,fontSize=10.sp)
 Spacer(Modifier.height(16.dp))
 when(tab){
 0->{CardUI{Text("Modal trading",color=muted);Text("$capital USDT",fontSize=30.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.height(8.dp));Text("Risiko per transaksi: ${"%.2f".format(riskUsd)} USDT");Text("Leverage: ${l}x");Text("Intraday • Manual execution")}
 CardUI{Text("BINANCE FUTURES • LIVE",fontWeight=FontWeight.Bold);Text(cleanPair,color=yellow,fontSize=18.sp,fontWeight=FontWeight.Bold);Text(live.status,color=if(live.status.startsWith("Terhubung"))Color(0xFF43D9A3) else yellow,fontSize=11.sp);Spacer(Modifier.height(8.dp));BigMetric("Last price",live.last);BigMetric("Mark price",live.mark);Text("Perubahan 24 jam: ${live.change}%",color=muted);Text("Harga diperbarui dari stream publik Binance. Bukan sinyal entry.",color=muted,fontSize=10.sp)}
 CardUI{Text("Aturan hari ini",fontWeight=FontWeight.Bold);Text("Transaksi: $trades / ${max.toIntOrNull()?:5}");Text("Risiko: $risk% per transaksi");Text("Trading Journal: ${if(journal)"Aktif" else "Nonaktif"}")}
 CardUI{Text("Checklist sebelum entry",fontWeight=FontWeight.Bold);Text("□ Cek tren TF 1H\n□ Cari setup TF 15m\n□ Tunggu pullback/retest dan candle konfirmasi\n□ Hitung ukuran posisi dari jarak SL\n□ Pastikan risk-reward minimal 1:2")}
 Text("Tidak ada harga live atau order otomatis. Verifikasi semua level pada exchange.",color=muted,fontSize=11.sp)}
 1->{Text("Rencana analisis",fontSize=19.sp,fontWeight=FontWeight.Bold);CardUI{Field("Pair",pair){pair=it};Text("Arah posisi");Row{FilterChip(side=="LONG",{side="LONG"},{Text("LONG")});Spacer(Modifier.width(8.dp));FilterChip(side=="SHORT",{side="SHORT"},{Text("SHORT")})};Field("Entry",entry){entry=it};Field("Stop loss",sl){sl=it};Field("Take profit",tp){tp=it}}
 Column {
    Row {
        listOf("BTCUSDT","ETHUSDT","BNBUSDT","SOLUSDT").forEach { coin ->
            FilterChip(
                selected = pair == coin,
                onClick = { pair = coin },
                label = { Text(coin.removeSuffix("USDT")) }
            )
        }
    }
    Row {
        listOf("XRPUSDT","DOGEUSDT","WLFIUSDT").forEach { coin ->
            FilterChip(
                selected = pair == coin,
                onClick = { pair = coin },
                label = { Text(coin.removeSuffix("USDT")) }
            )
        }
    }
 }
  CardUI{Text("Harga live ${cleanPair}: ${live.last} • Mark: ${live.mark}",color=yellow);Text("Alur analisis",fontWeight=FontWeight.Bold);Text("TF 1H untuk arah tren. TF 15m untuk mencari pullback ke support/resistance atau EMA. Tunggu candle konfirmasi. Hindari mengejar candle pump.",color=muted)}
 CardUI{
  Text("AI TECHNICAL SCANNER • RULE-BASED",fontWeight=FontWeight.Bold)
  Text("Histori candle: 15m ${candles15.size} • 1H ${candles1h.size}",color=muted,fontSize=10.sp)
  Text("Tren TF 1H: $higher",color=yellow,fontWeight=FontWeight.SemiBold)
  Text("EMA 7 / 25 / 50 (15m): ${tech.e7?.let{"%.6f".format(it)}?:"—"} / ${tech.e25?.let{"%.6f".format(it)}?:"—"} / ${tech.e50?.let{"%.6f".format(it)}?:"—"}",fontSize=11.sp)
  Text("RSI 14: ${tech.rsi?.let{"%.1f".format(it)}?:"menunggu data"}")
 Text("MACD: ${tech.macd?.let{"%.6f".format(it)}?:"menunggu data"}")
Text("MACD Signal: ${tech.macdSignal?.let{"%.6f".format(it)}?:"menunggu data"}")
   Text("ADX 14: ${tech.adx?.let{"%.2f".format(it)}?:"menunggu data"}")
   Text("BB Upper: ${tech.bbUpper?.let{"%.6f".format(it)}?:"menunggu data"}")
Text("BB Middle: ${tech.bbMiddle?.let{"%.6f".format(it)}?:"menunggu data"}")
Text("BB Lower: ${tech.bbLower?.let{"%.6f".format(it)}?:"menunggu data"}") 
  Text("ATR 14: ${tech.atr?.let{"%.6f".format(it)}?:"menunggu data"}") 
     Text("Volume terakhir / rata-rata 20: ${tech.volume?.let{"%.2f".format(it)}?:"—"} / ${tech.avgVolume?.let{"%.2f".format(it)}?:"—"}",color=muted,fontSize=11.sp)
  Text("Support 20 candle: ${tech.support?.let{"%.6f".format(it)}?:"—"}",color=muted,fontSize=11.sp)
  Text("Resistance 20 candle: ${tech.resistance?.let{"%.6f".format(it)}?:"—"}",color=muted,fontSize=11.sp)
  Spacer(Modifier.height(8.dp)); Text(tech.setup,color=yellow,fontWeight=FontWeight.SemiBold)
  Text(tech.signal,color=if(tech.signal.startsWith("POTENSI"))Color(0xFF43D9A3) else yellow,fontWeight=FontWeight.Bold)
  Text("Breakout/pullback ditandai sebagai kandidat. Retest tetap perlu konfirmasi candle; scanner tidak menjamin sinyal benar.",color=muted,fontSize=10.sp)
  Text("Ini pemindai berbasis aturan teknikal, bukan model AI prediktif. Eksekusi tetap manual.",color=muted,fontSize=10.sp)
Button(
    onClick = {
        
        val price = live.last.toDoubleOrNull()
        val recent = candles15.takeLast(10)
        val retest = tech.e25

        if (price != null && retest != null && recent.size >= 10) {
            if (tech.signal.startsWith("POTENSI LONG")) {
                val stop = recent.minOf { it.low }
                val entryPrice = retest
                val risk = entryPrice - stop

                if (entryPrice <= price && risk > 0) {
                    side = "LONG"
                    entry = entryPrice.toString()
                    sl = stop.toString()
                    tp = (entryPrice + risk * 2).toString()
                }
            } else if (tech.signal.startsWith("POTENSI SHORT")) {
                val stop = recent.maxOf { it.high }
                val entryPrice = retest
                val risk = stop - entryPrice

                if (entryPrice >= price && risk > 0) {
                    side = "SHORT"
                    entry = entryPrice.toString()
                    sl = stop.toString()
                    tp = (entryPrice - risk * 2).toString()
                }
            }
        }
    },
    enabled = tech.signal.startsWith("POTENSI") &&
        live.last.toDoubleOrNull() != null &&
        candles15.size >= 10,
    modifier = Modifier.fillMaxWidth()
) {
    Text("Gunakan Sinyal Otomatis")
}
 }}
 2->{Text("Kalkulator posisi",fontSize=19.sp,fontWeight=FontWeight.Bold);CardUI{Field("Modal (USDT)",capital){capital=it};Field("Leverage",lev){lev=it};Field("Risiko (%)",risk){risk=it};Field("Pair",pair){pair=it};Text("Arah");Row{FilterChip(side=="LONG",{side="LONG"},{Text("LONG")});Spacer(Modifier.width(8.dp));FilterChip(side=="SHORT",{side="SHORT"},{Text("SHORT")})};Field("Entry",entry){entry=it};Field("Stop loss",sl){sl=it};Field("Take profit",tp){tp=it}}
 Column {
    Row {
        listOf("BTCUSDT","ETHUSDT","BNBUSDT","SOLUSDT").forEach { coin ->
            FilterChip(
                selected = pair == coin,
                onClick = { pair = coin },
                label = { Text(coin.removeSuffix("USDT")) }
            )
        }
    }
    Row {
        listOf("XRPUSDT","DOGEUSDT","WLFIUSDT").forEach { coin ->
            FilterChip(
                selected = pair == coin,
                onClick = { pair = coin },
                label = { Text(coin.removeSuffix("USDT")) }
            )
        }
    }
 }
  CardUI{Text("Hasil perhitungan",fontWeight=FontWeight.Bold);BigMetric("Risiko maksimum","${"%.2f".format(riskUsd)} USDT");BigMetric("Nilai posisi / notional","${"%.2f".format(notional)} USDT");BigMetric("Estimasi margin","${"%.2f".format(margin)} USDT");BigMetric("Risk : Reward","1 : ${"%.2f".format(rr)}");Text(when{!valid->"Periksa arah Entry, SL, dan TP.";margin>c->"Margin melebihi modal.";rr<2->"RR di bawah 1:2, pertimbangkan skip.";else->"Angka valid secara matematis; tunggu konfirmasi chart."},color=yellow)}
 Button(onClick={if(trades<(max.toIntOrNull()?:5))trades++},enabled=trades<(max.toIntOrNull()?:5),modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=yellow,contentColor=bg)){Text("Tandai transaksi digunakan")}}
 3->{Text("Trading Journal",fontSize=19.sp,fontWeight=FontWeight.Bold);CardUI{Text(if(journal)"Jurnal aktif" else "Jurnal nonaktif");Text("Catatan transaksi belum disimpan permanen di prototipe ini.",color=muted)}}
 4->{Text("Pengaturan sistem",fontSize=19.sp,fontWeight=FontWeight.Bold);CardUI{Field("Modal default",capital){capital=it};Field("Leverage",lev){lev=it};Field("Risiko per trade (%)",risk){risk=it};Field("Maks transaksi per hari",max){max=it};Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Trading Journal");Switch(journal,{journal=it})};Button(onClick={trades=0}){Text("Reset penghitung harian")}}
 CardUI{Text("Koneksi Binance",fontWeight=FontWeight.Bold);Text("Menggunakan WebSocket publik Binance USDⓈ-M Futures untuk ticker 24 jam dan mark price. Tidak memerlukan API Key. Koneksi aktif saat aplikasi terbuka; belum ada eksekusi order, analisis indikator otomatis, atau jurnal permanen. Kalkulator belum memasukkan fee, funding, slippage, maintenance margin, atau minimum notional.",color=muted,fontSize=12.sp)}}
 }
 }
 }}
}
@Composable fun CardUI(content:@Composable ColumnScope.()->Unit){Card(Modifier.fillMaxWidth().padding(bottom=12.dp),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(16.dp),content=content)}}
@Composable fun Field(label:String,value:String,onChange:(String)->Unit){Column(Modifier.padding(bottom=8.dp)){Text(label,color=muted,fontSize=12.sp);OutlinedTextField(value,onChange,modifier=Modifier.fillMaxWidth(),singleLine=true)}}
@Composable fun BigMetric(label:String,value:String){Text(label,color=muted,fontSize=12.sp);Text(value,fontSize=21.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.height(8.dp))}
