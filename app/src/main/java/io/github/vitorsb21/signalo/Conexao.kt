package io.github.vitorsb21.signalo

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

// MARK: rede Wi‑Fi e modem

@Suppress("DEPRECATION")
fun redeWifi(contexto: Context): Network? {
    val cm = contexto.getSystemService(ConnectivityManager::class.java)
    return cm.allNetworks.firstOrNull {
        cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }
}

/** Endereço do modem (o "gateway" da rede Wi‑Fi). */
fun enderecoDoModem(contexto: Context): String? {
    val cm = contexto.getSystemService(ConnectivityManager::class.java)
    val rede = redeWifi(contexto) ?: return null
    return cm.getLinkProperties(rede)?.routes
        ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
        ?.gateway?.hostAddress
}

// MARK: ping (o "tempo de resposta")

/** Um ping: devolve o tempo em ms, ou null se não voltou resposta. */
fun pingar(endereco: String): Double? = try {
    val p = ProcessBuilder("ping", "-c", "1", "-W", "2", "-n", endereco).redirectErrorStream(true).start()
    if (!p.waitFor(3, TimeUnit.SECONDS)) { p.destroy(); null } else {
        val texto = p.inputStream.bufferedReader().readText()
        Regex("""time=([0-9.]+)""").find(texto)?.groupValues?.get(1)?.toDoubleOrNull()
    }
} catch (e: Exception) { null }

data class HistoricoPing(val respostas: List<Double?> = emptyList()) {   // últimas 30 tentativas
    val ultimo: Double? get() = respostas.lastOrNull()
    fun mais(v: Double?) = HistoricoPing((respostas + listOf(v)).takeLast(30))
    val perda: Int get() =
        if (respostas.isEmpty()) 0 else (respostas.count { it == null } * 100.0 / respostas.size).roundToInt()
    /** Oscilação: o quanto o tempo de resposta fica pulando. */
    val oscilacao: Double? get() {
        val ok = respostas.filterNotNull()
        if (ok.size <= 2) return null
        return ok.zipWithNext { a, b -> abs(b - a) }.average()
    }
}

// MARK: teste de velocidade (Cloudflare, igual ao do Mac)

enum class Fase { PARADO, BAIXANDO, ENVIANDO, PRONTO, ERRO }

class TesteVelocidade {
    var fase by mutableStateOf(Fase.PARADO)
    var download by mutableStateOf<Double?>(null)   // Mbps
    var upload by mutableStateOf<Double?>(null)
    var aoVivo by mutableDoubleStateOf(0.0)         // velocidade no momento
    var erro by mutableIntStateOf(0)   // texto traduzido (R.string)

    private val servidor = "https://speed.cloudflare.com"
    val testando get() = fase == Fase.BAIXANDO || fase == Fase.ENVIANDO

    suspend fun rodar(rede: Network?) {
        if (testando) return
        download = null; upload = null; aoVivo = 0.0
        if (rede == null) { fase = Fase.ERRO; erro = R.string.erro_wifi; return }
        try {
            fase = Fase.BAIXANDO
            download = medirDownload(rede, 8.0)
            aoVivo = 0.0
            fase = Fase.ENVIANDO
            upload = medirUpload(rede, 6.0)
            aoVivo = 0.0
            fase = Fase.PRONTO
        } catch (e: Exception) {
            aoVivo = 0.0
            fase = Fase.ERRO
            erro = R.string.erro_servidor
        }
    }

    // Sempre pela rede Wi‑Fi, mesmo que o celular também esteja com dados móveis
    private fun abrir(rede: Network, caminho: String) =
        (rede.openConnection(URL(servidor + caminho)) as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 10_000; useCaches = false
        }

    private fun mbps(bytes: Long, desdeMs: Long) =
        bytes * 8 / ((System.currentTimeMillis() - desdeMs) / 1000.0) / 1_000_000

    /** Baixa por 4 "canos" ao mesmo tempo (como os sites de teste fazem) e conta os bytes que chegam. */
    private suspend fun medirDownload(rede: Network, segundos: Double): Double {
        val bytes = AtomicLong(0)
        val parar = AtomicBoolean(false)
        val falhou = AtomicBoolean(false)
        val abertas = java.util.Collections.synchronizedList(mutableListOf<HttpURLConnection>())
        repeat(4) {
            Thread {
                val buf = ByteArray(64 * 1024)
                while (!parar.get()) {
                    try {
                        val c = abrir(rede, "/__down?bytes=25000000")
                        abertas.add(c)
                        if (c.responseCode != 200) { falhou.set(true); break }
                        c.inputStream.use { s ->
                            while (!parar.get()) {
                                val n = s.read(buf)
                                if (n < 0) break
                                bytes.addAndGet(n.toLong())
                            }
                        }
                        c.disconnect(); abertas.remove(c)
                    } catch (e: Exception) {
                        if (!parar.get()) falhou.set(true)
                        break
                    }
                }
            }.start()
        }
        try {
            val inicio = System.currentTimeMillis()
            delay(1000) // o primeiro segundo é só aquecimento e não entra na conta
            val base = bytes.get()
            val inicioConta = System.currentTimeMillis()
            while (System.currentTimeMillis() - inicio < segundos * 1000) {
                delay(250)
                if (falhou.get() && bytes.get() == 0L) throw Exception("sem resposta")
                aoVivo = mbps(bytes.get() - base, inicioConta)
            }
            if (bytes.get() - base == 0L) throw Exception("nada chegou")
            return mbps(bytes.get() - base, inicioConta)
        } finally {
            parar.set(true)
            withContext(Dispatchers.IO) { synchronized(abertas) { abertas.toList() }.forEach { runCatching { it.disconnect() } } }
        }
    }

    private suspend fun medirUpload(rede: Network, segundos: Double): Double = withContext(Dispatchers.IO) {
        val pacote = 5_000_000
        val pedaco = ByteArray(64 * 1024)
        val inicio = System.currentTimeMillis()
        var bytes = 0L
        while (System.currentTimeMillis() - inicio < segundos * 1000) {
            val c = abrir(rede, "/__up")
            c.requestMethod = "POST"
            c.doOutput = true
            c.setFixedLengthStreamingMode(pacote)
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.outputStream.use { s ->
                var falta = pacote
                while (falta > 0) {
                    val n = minOf(falta, pedaco.size)
                    s.write(pedaco, 0, n)
                    falta -= n
                    bytes += n
                    aoVivo = mbps(bytes, inicio)
                }
            }
            val codigo = c.responseCode
            c.disconnect()
            if (codigo != 200) throw Exception("upload $codigo")
        }
        mbps(bytes, inicio)
    }
}

// MARK: textos simples

fun notaPingModem(ms: Double?): Pair<Int, Color> = when {
    ms == null -> R.string.pm0 to Vermelho
    ms < 5 -> R.string.pm1 to Verde
    ms < 20 -> R.string.pm2 to Menta
    ms < 60 -> R.string.pm3 to Laranja
    else -> R.string.pm4 to Vermelho
}

fun notaPingInternet(ms: Double?): Pair<Int, Color> = when {
    ms == null -> R.string.pi0 to Vermelho
    ms < 30 -> R.string.pi1 to Verde
    ms < 60 -> R.string.pi2 to Menta
    ms < 120 -> R.string.pi3 to Laranja
    else -> R.string.pi4 to Vermelho
}

fun notaVelocidade(mbps: Double): Int = when {
    mbps >= 200 -> R.string.v1
    mbps >= 50 -> R.string.v2
    mbps >= 20 -> R.string.v3
    mbps >= 5 -> R.string.v4
    else -> R.string.v5
}

private fun ms(v: Double?): String = when {
    v == null -> "—"
    v < 10 -> String.format(java.util.Locale.US, "%.1f ms", v)
    else -> "${v.roundToInt()} ms"
}

fun mbpsTexto(v: Double): String =
    if (v < 10) String.format(java.util.Locale.US, "%.1f", v) else "${v.roundToInt()}"

// MARK: tela

@Composable
fun SecaoConexao() {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var modem by remember { mutableStateOf<String?>(null) }
    var pingModem by remember { mutableStateOf(HistoricoPing()) }
    var pingInternet by remember { mutableStateOf(HistoricoPing()) }
    val teste = remember { TesteVelocidade() }
    val escopo = rememberCoroutineScope()
    var verHistorico by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { HistoricoVelocidade.carregar(contexto) }

    // A cada 2 s, só com o app na tela
    LaunchedEffect(Unit) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Ao voltar pro app, as respostas antigas não valem mais e o modem pode ter mudado
            pingModem = HistoricoPing(); pingInternet = HistoricoPing()
            var voltas = 0
            while (true) {
                // Durante o teste de velocidade a conexão fica cheia e o ping daria perda falsa
                if (teste.testando) { delay(500); continue }
                if (voltas % 15 == 0) modem = withContext(Dispatchers.IO) { enderecoDoModem(contexto) }
                val m = modem
                val (rm, ri) = coroutineScope {
                    val a = async(Dispatchers.IO) { m?.let { pingar(it) } }
                    val b = async(Dispatchers.IO) { pingar("1.1.1.1") }
                    a.await() to b.await()
                }
                if (m != null) pingModem = pingModem.mais(rm)
                pingInternet = pingInternet.mais(ri)
                voltas++
                delay(2000)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.conexao), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CartaoPing(stringResource(R.string.ping_modem), pingModem, notaPingModem(pingModem.ultimo),
                if (modem == null) stringResource(R.string.modem_nao_achado) else stringResource(R.string.celular_modem, modem!!), Modifier.weight(1f))
            CartaoPing(stringResource(R.string.ping_internet), pingInternet, notaPingInternet(pingInternet.ultimo),
                stringResource(R.string.celular_internet), Modifier.weight(1f))
        }
        CartaoVelocidade(teste, { verHistorico = true }) {
            escopo.launch {
                teste.rodar(redeWifi(contexto))
                val d = teste.download; val u = teste.upload
                if (teste.fase == Fase.PRONTO && d != null && u != null) {
                    HistoricoVelocidade.adicionar(contexto, TesteFeito(System.currentTimeMillis(), d, u))
                }
            }
        }
    }
    if (verHistorico) {
        ListaHistorico(apagar = { HistoricoVelocidade.apagar(contexto); verHistorico = false }) { verHistorico = false }
    }
}

@Composable
private fun Caixa(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxHeight(), shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp), content = conteudo)
    }
}

@Composable
private fun CartaoPing(titulo: String, h: HistoricoPing, nota: Pair<Int, Color>, explicacao: String,
                       modifier: Modifier = Modifier) {
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant
    Caixa(modifier) {
        Text(titulo, fontSize = 12.sp, color = cinza)
        Text(ms(h.ultimo), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(stringResource(nota.first), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = nota.second)
        Text(explicacao, fontSize = 11.sp, color = cinza, lineHeight = 14.sp)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text(stringResource(R.string.perda_oscilacao, h.perda, ms(h.oscilacao)), fontSize = 11.sp, lineHeight = 15.sp,
            color = if (h.perda > 2) Laranja else cinza)
    }
}

@Composable
private fun CartaoVelocidade(t: TesteVelocidade, abrirHistorico: () -> Unit, aoTocar: () -> Unit) {
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant
    Caixa(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.vel_titulo), fontSize = 12.sp, color = cinza, modifier = Modifier.weight(1f))
            Button(onClick = aoTocar, enabled = !t.testando, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)) {
                Text(stringResource(if (t.testando) R.string.vel_testando else if (t.fase == Fase.PRONTO) R.string.vel_de_novo else R.string.vel_testar), fontSize = 13.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            ValorVelocidade("↓ Download", if (t.fase == Fase.BAIXANDO) t.aoVivo else t.download, t.fase == Fase.BAIXANDO)
            ValorVelocidade("↑ Upload", if (t.fase == Fase.ENVIANDO) t.aoVivo else t.upload, t.fase == Fase.ENVIANDO)
        }
        val (texto, cor) = when (t.fase) {
            Fase.PARADO -> stringResource(R.string.vel_parado) to cinza
            Fase.BAIXANDO -> stringResource(R.string.vel_baixando) to cinza
            Fase.ENVIANDO -> stringResource(R.string.vel_enviando) to cinza
            Fase.PRONTO -> stringResource(notaVelocidade(t.download ?: 0.0)) to cinza
            Fase.ERRO -> stringResource(t.erro) to Vermelho
        }
        Text(texto, fontSize = 11.sp, color = cor, lineHeight = 14.sp)
        LinkHistorico(abrirHistorico)
    }
}

@Composable
private fun ValorVelocidade(nome: String, valor: Double?, ativo: Boolean) {
    Column {
        Text(nome, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            color = if (ativo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(valor?.let { mbpsTexto(it) } ?: "—", fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp))
            Text("Mbps", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}
