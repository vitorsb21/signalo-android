package io.github.vitorsb21.signalo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.withLink
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlin.math.*

// Canais vizinhos: conta as redes Wi‑Fi em volta que usam o mesmo pedaço do ar que a sua.
// Só a quantidade, o canal e a força de cada uma. O nome das redes dos vizinhos nunca aparece
// nem fica guardado: ele só é usado, na memória, pra não contar a sua própria rede como vizinha.

/** Uma rede vizinha. `id` é só pra bolinha ficar sempre no mesmo lugar do radar. */
data class Vizinho(val id: String, val canal: Int, val rssi: Int, val inicio: Int, val fim: Int, val divide: Boolean)

/** Um canal que daria pra usar, com quantas redes ocupam ele e o "peso" delas (as fortes pesam mais). */
data class OpcaoCanal(val canal: Int, val inicio: Int, val fim: Int, val redes: Int, val carga: Int)

data class AnaliseVizinhos(
    val meuCanal: Int,
    val vizinhos: List<Vizinho>,      // só os da mesma banda que a sua
    val opcoes: List<OpcaoCanal>,     // os canais que valem a pena comparar
    val melhor: OpcaoCanal?,          // só quando é bem melhor que o seu
) {
    val noMeuCanal get() = vizinhos.filter { it.divide }
    val pertoNoMeuCanal get() = noMeuCanal.count { it.rssi >= -60 }
}

/** As fortes atrapalham mais: bem perto vale 3, médio 2, longe 1. */
private fun peso(rssi: Int) = when {
    rssi >= -60 -> 3
    rssi >= -75 -> 2
    else -> 1
}

/** Largura do canal em MHz, pelos números de ScanResult.CHANNEL_WIDTH_*. */
private fun largura(r: ScanResult) = when (r.channelWidth) {
    1 -> 40; 2 -> 80; 3, 4 -> 160; 5 -> 320; else -> 20
}

/** O pedaço do ar (em MHz) que a rede ocupa. */
private fun faixa(r: ScanResult): Pair<Int, Int> {
    val w = largura(r)
    val centro = if (w > 20 && r.centerFreq0 > 0) r.centerFreq0 else r.frequency
    return (centro - w / 2) to (centro + w / 2)
}

private fun cruza(a0: Int, a1: Int, b0: Int, b1: Int) = a0 < b1 && b0 < a1

/** Os 5 primeiros pedaços do endereço do aparelho: redes "convidado" do mesmo modem têm os mesmos. */
private fun aparelho(bssid: String?) = bssid?.lowercase()?.take(14) ?: ""

private fun canalNumero(freq: Int) = canal(freq).toIntOrNull() ?: 0

/** Canais que dá pra sugerir, do mesmo tamanho que o seu. Só os que todo modem aceita (sem DFS). */
private fun candidatos(banda: String, minhaLargura: Int): List<Triple<Int, Int, Int>> = when (banda) {
    "2.4 GHz" -> listOf(1, 6, 11).map { c -> val f = 2407 + c * 5; Triple(c, f - 10, f + 10) }
    "5 GHz" -> when {
        minhaLargura <= 20 -> listOf(36, 40, 44, 48, 149, 153, 157, 161).map { c -> val f = 5000 + c * 5; Triple(c, f - 10, f + 10) }
        minhaLargura == 40 -> listOf(36 to 5190, 44 to 5230, 149 to 5765, 157 to 5805).map { (c, f) -> Triple(c, f - 20, f + 20) }
        minhaLargura == 80 -> listOf(36 to 5210, 149 to 5775).map { (c, f) -> Triple(c, f - 40, f + 40) }
        else -> emptyList()
    }
    else -> emptyList()
}

fun analisar(resultados: List<ScanResult>, leitura: LeituraWifi, meuBssid: String?): AnaliseVizinhos {
    val minhaBanda = banda(leitura.frequencia)
    val daBanda = resultados.filter { banda(it.frequency) == minhaBanda }
    @Suppress("DEPRECATION")
    fun nome(r: ScanResult) = r.SSID ?: ""
    val bssidValido = meuBssid?.takeIf { it != "02:00:00:00:00:00" }?.lowercase()

    // A sua rede na lista: pelo endereço do modem, ou pelo nome + frequência
    val minha = daBanda.firstOrNull { bssidValido != null && it.BSSID?.lowercase() == bssidValido }
        ?: daBanda.filter { leitura.rede != null && nome(it) == leitura.rede && it.frequency == leitura.frequencia }
            .maxByOrNull { it.level }
    val (meuIni, meuFim) = minha?.let { faixa(it) } ?: ((leitura.frequencia - 10) to (leitura.frequencia + 10))
    val minhaLargura = meuFim - meuIni

    // Tira a sua rede (e as outras do mesmo modem, como a de convidados e o mesh) e junta repetidas
    val vizinhos = daBanda
        .filter { r ->
            val doMeuModem = (bssidValido != null && aparelho(r.BSSID) == aparelho(bssidValido)) ||
                (leitura.rede != null && nome(r) == leitura.rede) ||
                // Sem nome (escondido): conta como sua se está no seu canal com o sinal quase igual ao seu
                (nome(r).isEmpty() && r.frequency == leitura.frequencia && abs(r.level - leitura.rssi) <= 8)
            !doMeuModem
        }
        .groupBy { aparelho(it.BSSID) + "|" + it.frequency }
        .map { (chave, rs) ->
            val r = rs.maxBy { it.level }
            val (i, f) = faixa(r)
            Vizinho(chave, canalNumero(r.frequency), r.level, i, f, cruza(i, f, meuIni, meuFim))
        }

    fun opcao(c: Int, i: Int, f: Int): OpcaoCanal {
        val ali = vizinhos.filter { cruza(it.inicio, it.fim, i, f) }
        return OpcaoCanal(c, i, f, ali.size, ali.sumOf { peso(it.rssi) })
    }
    val meuCanal = canalNumero(leitura.frequencia)
    val atual = opcao(meuCanal, meuIni, meuFim)
    val outras = candidatos(minhaBanda, minhaLargura)
        .filter { (_, i, f) -> !cruza(i, f, meuIni, meuFim) }   // os que não são o seu
        .map { (c, i, f) -> opcao(c, i, f) }
    // Só sugere trocar quando a diferença é de verdade (pelo menos 2 "pesos" a menos)
    val melhor = outras.minByOrNull { it.carga }?.takeIf { atual.carga - it.carga >= 2 }
    val opcoes = (listOf(atual) + outras).sortedBy { it.canal }
    return AnaliseVizinhos(meuCanal, vizinhos, opcoes, melhor)
}

// MARK: o que fica guardado (só o seu canal e quantos vizinhos tinha, pro "antes e depois")

private fun chaveAntes(leitura: LeituraWifi) = "viz|" + (leitura.rede ?: banda(leitura.frequencia)) + "|" + banda(leitura.frequencia)

private fun lerAntes(contexto: Context, chave: String): Pair<Int, Int>? =
    contexto.getSharedPreferences("signalo", Context.MODE_PRIVATE).getString(chave, null)
        ?.split(";")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

private fun salvarAntes(contexto: Context, chave: String, canal: Int, redes: Int) =
    contexto.getSharedPreferences("signalo", Context.MODE_PRIVATE).edit().putString(chave, "$canal;$redes").apply()

// MARK: tela

@Composable
fun TelaVizinhos(leitura: LeituraWifi, permitido: Boolean, localLigada: Boolean, pedirPermissao: () -> Unit) {
    val contexto = LocalContext.current
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant

    if (!permitido || !localLigada) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.viz_titulo), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(stringResource(if (!permitido) R.string.viz_sem_permissao else R.string.viz_local_desligada),
                    color = cinza, fontSize = 17.sp, lineHeight = 23.sp)
                Button(onClick = {
                    if (!permitido) pedirPermissao()
                    else contexto.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }) {
                    Text(stringResource(if (!permitido) R.string.viz_permitir else R.string.viz_ligar_local))
                }
            }
        }
        return
    }

    val wifi = remember { contexto.applicationContext.getSystemService(WifiManager::class.java) }
    fun resultadosAtuais(): List<ScanResult> = try { wifi.scanResults ?: emptyList() } catch (_: SecurityException) { emptyList() }
    var resultados by remember { mutableStateOf(resultadosAtuais()) }
    var buscando by remember { mutableStateOf(false) }
    var esperar by remember { mutableStateOf(false) }
    var agora by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var mostrarComo by remember { mutableStateOf(false) }
    var mostrarExplicacao by remember { mutableStateOf(false) }

    @Suppress("DEPRECATION")
    fun procurar(daPessoa: Boolean) {
        val ok = try { wifi.startScan() } catch (_: SecurityException) { false }
        buscando = ok
        if (daPessoa) esperar = !ok
    }

    // Quando o Android termina uma busca, ele avisa; aí a lista é lida de novo
    DisposableEffect(Unit) {
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                resultados = resultadosAtuais()
                buscando = false
            }
        }
        ContextCompat.registerReceiver(contexto, receptor, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_EXPORTED)
        onDispose { contexto.unregisterReceiver(receptor) }
    }
    // Procura ao abrir e de novo a cada 40 s (o Android deixa umas 4 buscas a cada 2 minutos)
    LaunchedEffect(Unit) {
        var ultima = 0L
        while (true) {
            agora = SystemClock.elapsedRealtime()
            if (agora - ultima >= 40_000) { procurar(false); ultima = agora }
            delay(1000)
        }
    }

    @Suppress("DEPRECATION")
    val meuBssid = remember(leitura.rede) { wifi.connectionInfo?.bssid }
    val analise = remember(resultados, leitura.frequencia, leitura.rede) { analisar(resultados, leitura, meuBssid) }
    // Idade da última busca, pelo relógio do próprio Android (em microssegundos desde que ligou)
    val idade = resultados.maxOfOrNull { it.timestamp }?.let { (agora * 1000 - it) / 1_000_000 }
    val recente = idade != null && idade < 120

    // Antes e depois: se o seu canal mudou desde a última vez, mostra a comparação
    var antesDepois by remember { mutableStateOf<Pair<Pair<Int, Int>, Pair<Int, Int>>?>(null) }
    LaunchedEffect(analise, recente) {
        if (!recente || analise.meuCanal == 0) return@LaunchedEffect
        val chave = chaveAntes(leitura)
        val antes = lerAntes(contexto, chave)
        val hoje = analise.meuCanal to analise.noMeuCanal.size
        if (antes != null && antes.first != hoje.first) antesDepois = antes to hoje
        salvarAntes(contexto, chave, hoje.first, hoje.second)
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Título e, logo embaixo, a quantidade de redes com o "O que é isso?" no mesmo texto (fica alinhado)
        // Topo com a mesma altura do Alcance e dos Cômodos, pra o radar ficar no mesmo lugar nas três abas
        Column(Modifier.heightIn(min = ALTURA_TOPO), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.viz_titulo), fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
            val sub = if (analise.vizinhos.isEmpty()) stringResource(R.string.viz_sub2_0)
                else pluralStringResource(R.plurals.viz_sub2, analise.vizinhos.size, analise.vizinhos.size)
            val link = stringResource(R.string.viz_o_que_e)
            val corLink = MaterialTheme.colorScheme.primary
            Text(androidx.compose.ui.text.buildAnnotatedString {
                append("$sub · ")
                withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("explicacao",
                    androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = corLink, fontWeight = FontWeight.SemiBold))
                ) { mostrarExplicacao = true }) { append(link) }
            }, color = cinza, fontSize = 17.sp, lineHeight = 22.sp)
            // A resposta pra "preciso fazer alguma coisa?" vem primeiro (só o título; a explicação fica embaixo do radar)
            if (recente || resultados.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Veredito(analise, topo = true) { mostrarComo = true }
            }
        }


        var selecionado by remember { mutableStateOf<String?>(null) }
        RadarVizinhos(analise, selecionado) { selecionado = it }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Legenda(Vermelho, pluralStringResource(R.plurals.viz_no_seu, analise.noMeuCanal.size, analise.noMeuCanal.size))
                Legenda(cinza.copy(alpha = 0.6f), pluralStringResource(R.plurals.viz_outro, analise.vizinhos.size - analise.noMeuCanal.size,
                    analise.vizinhos.size - analise.noMeuCanal.size))
            }
            val sel = analise.vizinhos.firstOrNull { it.id == selecionado }
            Text(
                if (sel == null) stringResource(R.string.viz_toque)
                else stringResource(R.string.viz_detalhe, sel.canal, sel.rssi,
                    stringResource(when { sel.rssi >= -60 -> R.string.viz_perto; sel.rssi >= -75 -> R.string.viz_medio; else -> R.string.viz_longe }),
                    stringResource(if (sel.divide) R.string.viz_divide else R.string.viz_nao_divide)),
                color = cinza, fontSize = 15.sp, lineHeight = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }

        // A explicação da resposta e, se valer trocar, o canal novo e o botão
        if (recente || resultados.isNotEmpty()) Veredito(analise, topo = false) { mostrarComo = true }
        antesDepois?.let { (antes, hoje) ->
            Text("⟳  " + stringResource(R.string.viz_antes_depois_linha, antes.first, antes.second, hoje.first, hoje.second),
                color = Verde, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        }

        // Rodapé: quando foi a última busca e o link pra procurar de novo
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    esperar -> stringResource(R.string.viz_esperar)
                    buscando || idade == null -> stringResource(R.string.viz_procurando)
                    idade < 5 -> stringResource(R.string.viz_verificado_agora)
                    idade < 60 -> stringResource(R.string.viz_verificado_seg, idade.toInt())
                    else -> stringResource(R.string.viz_verificado_min, (idade / 60).toInt())
                },
                color = if (esperar) Laranja else cinza, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f, fill = false))
            if (!esperar) {
                Text("  ·  ", color = cinza, fontSize = 15.sp)
                Text(stringResource(R.string.viz_procurar), color = MaterialTheme.colorScheme.primary, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { procurar(true) }.padding(vertical = 8.dp))
            }
        }
        LaunchedEffect(esperar) { if (esperar) { delay(6000); esperar = false } }
    }

    if (mostrarComo) ComoMudarCanal(analise.melhor?.canal) { mostrarComo = false }
    if (mostrarExplicacao) ExplicacaoVizinhos { mostrarExplicacao = false }
}

@Composable
private fun Legenda(cor: Color, texto: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).drawBehind { drawCircle(cor) })
        Spacer(Modifier.width(7.dp))
        Text(texto, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A frase principal: está tudo bem, ou vale trocar de canal (aí mostra pra qual e o botão). */
@Composable
private fun Veredito(a: AnaliseVizinhos, topo: Boolean, comoMudar: () -> Unit) {
    val n = a.noMeuCanal.size
    val perto = a.pertoNoMeuCanal
    val c = a.meuCanal
    val melhor = a.melhor
    val (cor, simbolo) = when {
        n == 0 || (melhor == null && perto == 0) -> Verde to "✓"
        melhor != null && perto > 0 -> Vermelho to "!"
        else -> Laranja to "!"
    }
    val titulo = stringResource(when {
        n == 0 -> R.string.viz_v_livre
        melhor != null -> R.string.viz_v_cheio
        perto == 0 -> R.string.viz_v_ok
        else -> R.string.viz_v_ocupado
    })
    val frase = when {
        n == 0 -> stringResource(R.string.viz_livre_frase, c)
        melhor != null && perto > 0 -> pluralStringResource(R.plurals.viz_v_cheio_perto, perto, perto, c, melhor.canal)
        melhor != null -> pluralStringResource(R.plurals.viz_v_cheio_longe, n, n, c, melhor.canal)
        perto == 0 -> pluralStringResource(R.plurals.viz_v_ok_frase, n, n, c)
        else -> pluralStringResource(R.plurals.viz_v_ocupado_frase, perto, perto, c)
    }
    if (topo) {
        // Em cima do radar: símbolo e o título da resposta ("Está tudo bem")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).drawBehind { drawCircle(cor.copy(alpha = 0.15f)) }, contentAlignment = Alignment.Center) {
                Text(simbolo, color = cor, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
            Spacer(Modifier.width(10.dp))
            Text(titulo, color = cor, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 30.sp)
        }
        return
    }
    // Embaixo do radar: a explicação e, se valer trocar, o canal novo e o botão
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(frase, fontSize = 18.sp, lineHeight = 25.sp)
        if (melhor != null) {
            val atual = a.opcoes.firstOrNull { it.canal == c }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (atual != null) { EtiquetaCanal(atual, MaterialTheme.colorScheme.primary, false); Text("  →  ", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                EtiquetaCanal(melhor, Verde, true)
            }
            Button(onClick = comoMudar) { Text(stringResource(R.string.viz_como_mudar), fontSize = 17.sp) }
        }
    }
}

@Composable
private fun EtiquetaCanal(o: OpcaoCanal, cor: Color, fundo: Boolean) {
    Surface(shape = RoundedCornerShape(8.dp), color = if (fundo) cor.copy(alpha = 0.15f) else Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.5.dp, cor)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text("${o.canal}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(" · " + (if (o.redes == 0) stringResource(R.string.viz_redes_0) else pluralStringResource(R.plurals.viz_redes, o.redes, o.redes)),
                fontSize = 17.sp, color = if (fundo) cor else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Onde fica a bolinha de cada vizinho: a distância do meio vem do sinal, o ângulo é sempre o mesmo pra mesma rede. */
private fun posicao(v: Vizinho, centro: Offset, r: Float): Offset {
    val frac = ((-30f - v.rssi) / 60f).coerceIn(0.32f, 1f)
    val ang = ((v.id.hashCode().toLong() and 0xffffffffL) % 360L).toDouble() * PI / 180
    return Offset(centro.x + cos(ang).toFloat() * r * frac, centro.y + sin(ang).toFloat() * r * frac)
}

/** Cores dos anéis dos vizinhos, de bem perto pra longe. */
private val Oceano = listOf(Color(0xFF00B4C8), Color(0xFF2878E6), Color(0xFF5A5ADC))

/** O radar dos vizinhos: a sua rede no meio e as outras em volta. Mais perto do meio, sinal mais forte. */
@Composable
private fun RadarVizinhos(a: AnaliseVizinhos, selecionado: String?, tocar: (String?) -> Unit) {
    val medidorTexto = rememberTextMeasurer()
    val fundo = MaterialTheme.colorScheme.background
    val texto = MaterialTheme.colorScheme.onSurface
    val outro = MaterialTheme.colorScheme.onSurfaceVariant
    val destaque = MaterialTheme.colorScheme.primary
    val rotulos = listOf(R.string.viz_perto, R.string.viz_medio, R.string.viz_longe).map { stringResource(it) }
    val rotuloSua = stringResource(R.string.viz_sua_rede)
    // As bolinhas aparecem crescendo a cada busca nova
    val surgir = remember { Animatable(0f) }
    LaunchedEffect(a.vizinhos.map { it.id }.toSet()) { surgir.snapTo(0f); surgir.animateTo(1f, tween(700)) }

    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).pointerInput(a) {
        detectTapGestures { toque ->
            val r = size.width.coerceAtMost(size.height) / 2f - 14.dp.toPx()
            val centro = Offset(size.width / 2f, size.height / 2f)
            val perto = a.vizinhos.minByOrNull { (posicao(it, centro, r) - toque).getDistance() }
            tocar(perto?.takeIf { (posicao(it, centro, r) - toque).getDistance() < 28.dp.toPx() }?.id)
        }
    }) {
        val r = size.minDimension / 2 - 14.dp.toPx()
        val centro = center
        // Anéis: bem perto (até −60 dBm), médio (até −75) e longe (até −90)
        // Cores "Oceano" (pedido do Vitor: estavam lavadas): índigo longe, azul no médio, turquesa bem perto
        val aneis = listOf(1f to Oceano[2], 0.75f to Oceano[1], 0.5f to Oceano[0])
        for ((frac, cor) in aneis) {
            drawCircle(fundo, r * frac, centro)
            drawCircle(cor.copy(alpha = 0.24f), r * frac, centro)
            drawCircle(cor.copy(alpha = 0.7f), r * frac, centro, style = Stroke(1.5.dp.toPx()))
        }
        // Rede de cada vizinho: os do seu canal em vermelho (mais forte = maior), os outros em cinza
        for (v in a.vizinhos.sortedBy { it.divide }) {
            val p = posicao(v, centro, r)
            val tam = (if (v.divide) when { v.rssi >= -60 -> 9f; v.rssi >= -75 -> 8f; else -> 7f } else 6f).dp.toPx() * surgir.value
            val cor = if (v.divide) Vermelho.copy(alpha = when { v.rssi >= -60 -> 1f; v.rssi >= -75 -> 0.8f; else -> 0.55f })
                else outro.copy(alpha = 0.45f)
            if (v.id == selecionado) drawCircle(destaque, tam + 5.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
            drawCircle(cor, tam, p)
        }
        // Nome de cada anel, em cima da própria borda
        listOf(0.5f, 0.75f, 1f).forEachIndexed { i, frac ->
            val tx = medidorTexto.measure(rotulos[i], TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = texto.copy(alpha = 0.8f)))
            val w = tx.size.width + 14.dp.toPx(); val h = tx.size.height + 4.dp.toPx()
            val canto = Offset(centro.x - w / 2, centro.y - r * frac - h / 2)
            drawRoundRect(fundo, canto, Size(w, h), CornerRadius(h / 2))
            drawRoundRect(Oceano[i].copy(alpha = 0.8f), canto, Size(w, h), CornerRadius(h / 2), style = Stroke(1.2.dp.toPx()))
            drawText(tx, topLeft = Offset(centro.x - tx.size.width / 2f, centro.y - r * frac - tx.size.height / 2f))
        }
        // A sua rede no meio: bolinha azul com o símbolo do Wi‑Fi
        drawCircle(destaque.copy(alpha = 0.25f), 26.dp.toPx(), centro)
        drawCircle(destaque, 20.dp.toPx(), centro)
        val base = centro + Offset(0f, 6.dp.toPx())
        for (i in 1..2) {
            val rr = (4 + i * 4.5f).dp.toPx()
            drawArc(Color.White, 225f, 90f, false, base - Offset(rr, rr), Size(rr * 2, rr * 2),
                style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawCircle(Color.White, 2.4.dp.toPx(), base)
        val ts = medidorTexto.measure(rotuloSua, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = texto))
        val etiqueta = Offset(centro.x - ts.size.width / 2f - 6.dp.toPx(), centro.y + 30.dp.toPx())
        drawRoundRect(fundo, etiqueta, Size(ts.size.width + 12.dp.toPx(), ts.size.height + 4.dp.toPx()), CornerRadius(50f))
        drawText(ts, topLeft = etiqueta + Offset(6.dp.toPx(), 2.dp.toPx()))
    }
}

/** Passo a passo pra trocar o canal no modem, com o botão que abre a página dele. */
@Composable
private fun ComoMudarCanal(sugerido: Int?, fechar: () -> Unit) {
    val contexto = LocalContext.current
    val modem = remember { enderecoDoModem(contexto) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(stringResource(R.string.viz_como_titulo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.viz_passo1), fontSize = 17.sp, lineHeight = 23.sp)
                Text(stringResource(R.string.viz_passo2), fontSize = 17.sp, lineHeight = 23.sp)
                Text(if (sugerido != null) stringResource(R.string.viz_passo3, sugerido) else stringResource(R.string.viz_passo3_livre),
                    fontSize = 17.sp, lineHeight = 23.sp)
                Text(stringResource(R.string.viz_passo4), fontSize = 17.sp, lineHeight = 23.sp)
            }
        },
        confirmButton = {
            if (modem != null) {
                TextButton(onClick = { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://$modem"))) }) {
                    Text(stringResource(R.string.viz_abrir_modem))
                }
            }
        },
        dismissButton = { TextButton(onClick = fechar) { Text(stringResource(R.string.viz_fechar)) } },
    )
}

/** Ícone da aba: a sua rede no meio e bolinhas em volta. */
@Composable
fun IconeVizinhos() {
    val cor = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        drawCircle(cor, 3.dp.toPx())
        drawCircle(cor, 9.5.dp.toPx(), style = Stroke(1.6.dp.toPx()))
        for ((x, y) in listOf(-6.5f to -7f, 7.5f to -4f, 4f to 8f, -8f to 5f)) {
            drawCircle(cor, 1.9.dp.toPx(), center + Offset(x.dp.toPx(), y.dp.toPx()))
        }
    }
}

/** "O que é isso?": explica a aba pra quem não entende nada de tecnologia. */
@Composable
private fun ExplicacaoVizinhos(fechar: () -> Unit) {
    val itens = listOf(
        R.string.viz_exp1_t to R.string.viz_exp1, R.string.viz_exp2_t to R.string.viz_exp2,
        R.string.viz_exp3_t to R.string.viz_exp3, R.string.viz_exp4_t to R.string.viz_exp4,
        R.string.viz_exp5_t to R.string.viz_exp5,
    )
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(stringResource(R.string.viz_exp_titulo)) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itens.forEach { (t, x) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(t), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text(stringResource(x), fontSize = 17.sp, lineHeight = 23.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = fechar) { Text(stringResource(R.string.viz_entendi)) } },
    )
}
