package io.github.vitorsb21.signalo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val escuro = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (escuro) darkColorScheme() else lightColorScheme()) {
                Signalo()
            }
        }
    }
}

const val JANELA = 5 * 60 * 1000L // o gráfico mostra só os últimos 5 minutos

/** O app: lê o Wi‑Fi uma vez por segundo e mostra a aba escolhida (Ao vivo ou Alcance). */
@Composable
fun Signalo() {
    val contexto = LocalContext.current
    val medidor = remember { MedidorWifi(contexto) }
    var leitura by remember { mutableStateOf(medidor.ler()) }
    val historico = remember { mutableStateListOf<Amostra>() }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var aba by rememberSaveable { mutableStateOf("live") }
    val versao = remember { contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName ?: "?" }

    // Privacidade: o aviso aparece na primeira vez; só depois dele o Android pede a Localização
    var mostrarAviso by remember { mutableStateOf(!avisoJaVisto(contexto)) }
    var permitido by remember { mutableStateOf(temLocalizacaoExata(contexto)) }
    var localLigada by remember { mutableStateOf(localizacaoLigada(contexto)) }
    val pedirLocalizacao = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitido = temLocalizacaoExata(contexto)
    }
    if (mostrarAviso) {
        AvisoPrivacidade {
            mostrarAviso = false
            marcarAvisoVisto(contexto)
            if (!temLocalizacaoExata(contexto)) pedirLocalizacao.launch(permissoesDeLocalizacao)
        }
    }

    // Lê uma vez por segundo, só enquanto o app está na tela (não gasta bateria escondido)
    LaunchedEffect(Unit) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var ultimoWidget = 0L
            while (true) {
                val l = medidor.ler()
                leitura = l
                // A pessoa pode mudar a permissão ou desligar a Localização com o app aberto
                permitido = temLocalizacaoExata(contexto)
                localLigada = localizacaoLigada(contexto)
                val agora = System.currentTimeMillis()
                // Se ficou muito tempo sem ler (app escondido), o gráfico recomeça
                if (historico.isNotEmpty() && agora - historico.last().hora > 10_000) historico.clear()
                if (l.conectado) historico.add(Amostra(agora, l.rssi))
                historico.removeAll { agora - it.hora > JANELA }
                // Com o app aberto, o widget da tela inicial também fica em dia (a cada 10 s)
                if (agora - ultimoWidget >= 10_000) { WidgetSignalo.atualizar(contexto); ultimoWidget = agora }
                delay(1000)
            }
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(aba == "live", { aba = "live" },
                    icon = { IconeAoVivo() }, label = { Text(stringResource(R.string.aba_ao_vivo)) })
                NavigationBarItem(aba == "range", { aba = "range" },
                    icon = { IconeAlcance() }, label = { Text(stringResource(R.string.aba_alcance)) })
                NavigationBarItem(aba == "neighbors", { aba = "neighbors" },
                    icon = { IconeVizinhos() }, label = { Text(stringResource(R.string.aba_vizinhos)) })
                NavigationBarItem(aba == "rooms", { aba = "rooms" },
                    icon = { IconeComodos() }, label = { Text(stringResource(R.string.aba_comodos)) })
            }
        },
    ) { margens ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(margens)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // O botão de privacidade fica centralizado na altura do nome "Signalo"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f)) {
                    Text("Signalo", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text("v$versao", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 5.dp))
                }
                IconButton(onClick = { mostrarAviso = true }) {
                    Icon(IconePrivacidade, stringResource(R.string.privacidade),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
                }
            }
            when {
                !leitura.conectado -> SemWifi()
                aba == "live" -> {
                    TelaAoVivo(leitura, historico)
                    DicaNomeDaRede(permitido, localLigada)
                    Cafe()
                }
                aba == "neighbors" -> TelaVizinhos(leitura, permitido, localLigada) {
                    pedirLocalizacao.launch(permissoesDeLocalizacao)
                }
                aba == "rooms" -> TelaComodos(leitura, historico)
                else -> TelaAlcance(leitura, historico)
            }
        }
    }
}

@Composable
fun TelaAoVivo(leitura: LeituraWifi, historico: List<Amostra>) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val q = Qualidade.de(leitura.rssi)
        CartaoRede(leitura.rede)
        // O arco é aberto embaixo; a nota sobe um pouco pra não ficar um buraco entre os dois
        Box(Modifier.fillMaxWidth().layout { m, c ->
            val p = m.measure(c)
            layout(p.width, p.height - 30.dp.roundToPx()) { p.place(0, 0) }
        }, contentAlignment = Alignment.Center) {
            Ponteiro(leitura.rssi)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(q.nome), color = q.cor, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(q.frase), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp,
                modifier = Modifier.padding(horizontal = 12.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }

        val (ger, tecnico) = geracao(leitura.padrao)
        val b = banda(leitura.frequencia)
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Cartao(stringResource(R.string.c_velocidade), "${leitura.velocidade} Mbps",
                stringResource(R.string.c_velocidade_frase), Modifier.weight(1f))
            Cartao(stringResource(R.string.c_tipo), ger, tecnico, Modifier.weight(1f))
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Cartao(stringResource(R.string.c_banda), b, stringResource(if (b == "2.4 GHz") R.string.banda_longe else R.string.banda_rapida),
                Modifier.weight(1f))
            Cartao(stringResource(R.string.c_canal), canal(leitura.frequencia), stringResource(R.string.c_canal_frase), Modifier.weight(1f))
        }

        SecaoConexao()

        Text(stringResource(R.string.grafico), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Grafico(historico, q.cor)
    }
}

/** Ícone da aba Ao vivo: uma linha de sinal subindo e descendo. */
@Composable
fun IconeAoVivo() {
    val cor = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.05f, h * 0.55f); lineTo(w * 0.3f, h * 0.55f); lineTo(w * 0.42f, h * 0.2f)
            lineTo(w * 0.58f, h * 0.85f); lineTo(w * 0.7f, h * 0.45f); lineTo(w * 0.95f, h * 0.45f)
        }
        drawPath(p, cor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** Ícone da aba Alcance: círculos em volta de um ponto. */
@Composable
fun IconeAlcance() {
    val cor = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        drawCircle(cor, 2.5.dp.toPx())
        drawCircle(cor, 6.5.dp.toPx(), style = Stroke(1.8.dp.toPx()))
        drawCircle(cor, 10.5.dp.toPx(), style = Stroke(1.8.dp.toPx()))
    }
}

@Composable
fun SemWifi() {
    Column(
        Modifier.fillMaxWidth().padding(top = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.sem_wifi), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.sem_wifi_frase),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** O medidor redondo: arco de 270°, do vermelho ao verde, com a % e os dBm no meio. */
@Composable
fun Ponteiro(rssi: Int) {
    val fracao by animateFloatAsState(fracaoDoSinal(rssi), tween(600), label = "ponteiro")
    val trilho = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(16.dp)) {
            val grossura = 26.dp.toPx()
            val lado = size.minDimension - grossura
            val canto = Offset((size.width - lado) / 2, (size.height - lado) / 2)
            val traco = Stroke(grossura, cap = StrokeCap.Round)
            rotate(135f) {
                drawArc(trilho, 0f, 270f, false, canto, Size(lado, lado), style = traco)
                // O degradê do sweep começa nas 3 horas; com o giro de 135° ele acompanha o arco
                val cores = Brush.sweepGradient(
                    0f to Vermelho, 0.19f to Laranja, 0.38f to Amarelo, 0.56f to Menta, 0.75f to Verde, 0.85f to Verde, 1f to Vermelho, // volta ao vermelho pra ponta arredondada do começo não ficar verde
                    center = center,
                )
                if (fracao > 0.005f) drawArc(cores, 0f, 270f * fracao, false, canto, Size(lado, lado), style = traco)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(fracao * 100).toInt()}%", fontSize = 48.sp, fontWeight = FontWeight.Bold)
            Text("$rssi dBm", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Cartao(titulo: String, valor: String, detalhe: String, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxHeight(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(titulo, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valor, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(detalhe, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 14.sp)
        }
    }
}

/** Gráfico dos últimos 5 minutos, de −95 a −25 dBm, com as faixas nomeadas na esquerda. */
@Composable
fun Grafico(historico: List<Amostra>, cor: androidx.compose.ui.graphics.Color) {
    val medidorTexto = rememberTextMeasurer()
    val corTexto = MaterialTheme.colorScheme.onSurfaceVariant
    val grade = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val faixas = listOf(-30 to R.string.f_perfeito, -50 to R.string.f_excelente, -67 to R.string.f_bom,
        -75 to R.string.f_fraco, -90 to R.string.f_ruim).map { (v, id) -> v to stringResource(id) }
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val esquerda = 62.dp.toPx()
        val largura = size.width - esquerda
        val agora = System.currentTimeMillis()
        fun y(rssi: Int) = size.height * (-25f - rssi) / 70f
        fun x(hora: Long) = esquerda + largura * (1f - (agora - hora).toFloat() / JANELA)

        for ((valor, nome) in faixas) {
            val yy = y(valor)
            drawLine(grade, Offset(esquerda, yy), Offset(size.width, yy), 1.dp.toPx())
            val t = medidorTexto.measure(nome, TextStyle(fontSize = 11.sp, color = corTexto))
            drawText(t, topLeft = Offset(0f, yy - t.size.height / 2f))
        }
        if (historico.size < 2) return@Canvas

        val linha = Path()
        historico.forEachIndexed { i, a ->
            if (i == 0) linha.moveTo(x(a.hora), y(a.rssi)) else linha.lineTo(x(a.hora), y(a.rssi))
        }
        val area = Path().apply {
            addPath(linha)
            lineTo(x(historico.last().hora), size.height)
            lineTo(x(historico.first().hora), size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(cor.copy(alpha = 0.35f), cor.copy(alpha = 0.02f))))
        drawPath(linha, cor, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}


/** Quando o nome da rede não aparece, explica o que falta (permissão ou Localização desligada). */
@Composable
fun DicaNomeDaRede(permitido: Boolean, localLigada: Boolean) {
    val contexto = LocalContext.current
    if (permitido && localLigada) return
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant
    if (!permitido) {
        Text(stringResource(R.string.dica_permissao), color = cinza, fontSize = 12.sp, lineHeight = 16.sp,
            modifier = Modifier.clickable {
                contexto.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", contexto.packageName, null)))
            })
    } else {
        Text(stringResource(R.string.dica_local_desligada), color = cinza, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

/** Link discreto pro Ko-fi. Só abre o navegador quando a pessoa toca. */
@Composable
fun Cafe() {
    val contexto = LocalContext.current
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = {
            contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ko-fi.com/vitorsb")))
        }) {
            Text(stringResource(R.string.cafe), fontSize = 13.sp)
        }
    }
}

/** Cartão no topo com o nome da rede em destaque. */
@Composable
fun CartaoRede(rede: String?) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) { IconeWifi(androidx.compose.ui.graphics.Color.White) }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(R.string.rede_titulo), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (rede != null) {
                    Text(rede, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                } else {
                    Text(stringResource(R.string.rede_oculta), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Símbolo do Wi‑Fi desenhado (dois arcos e um ponto). */
@Composable
fun IconeWifi(cor: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(22.dp)) {
        val base = Offset(size.width / 2, size.height * 0.78f)
        for (raio in listOf(size.width * 0.3f, size.width * 0.52f)) {
            drawArc(cor, 225f, 90f, false, base - Offset(raio, raio), Size(raio * 2, raio * 2),
                style = Stroke(size.width * 0.11f, cap = StrokeCap.Round))
        }
        drawCircle(cor, size.width * 0.08f, base)
    }
}
