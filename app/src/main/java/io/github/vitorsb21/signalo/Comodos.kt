package io.github.vitorsb21.signalo

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

// Nota por cômodo: a pessoa vai até um lugar da casa, salva com um nome e o app guarda o sinal dali.
// O app sabe a distância (pelo sinal), não a direção: no radar os pontos ficam espalhados em volta
// só pra não ficarem um em cima do outro.

/** Um lugar salvo. rssi é a média dos últimos 5 s na hora de salvar. */
data class Comodo(val nome: String, val rssi: Double, val hora: Long)

object ListaComodos {
    private const val CHAVE = "comodos"
    const val MAXIMO = 12
    val comodos = mutableStateListOf<Comodo>()
    private var carregado = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("signalo", Context.MODE_PRIVATE)

    fun carregar(c: Context) {
        if (carregado) return
        carregado = true
        val texto = prefs(c).getString(CHAVE, null) ?: return
        runCatching {
            val a = JSONArray(texto)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                comodos.add(Comodo(o.getString("nome"), o.getDouble("rssi"), o.getLong("hora")))
            }
        }
    }

    /** Salvar com um nome que já existe troca a medida antiga pela nova. */
    fun salvar(c: Context, novo: Comodo) {
        carregar(c)
        val i = comodos.indexOfFirst { it.nome.equals(novo.nome, ignoreCase = true) }
        if (i >= 0) comodos[i] = novo else comodos.add(novo)
        gravar(c)
    }

    fun apagar(c: Context, comodo: Comodo) { comodos.remove(comodo); gravar(c) }

    private fun gravar(c: Context) {
        val a = JSONArray()
        comodos.forEach { a.put(JSONObject().put("nome", it.nome).put("rssi", it.rssi).put("hora", it.hora)) }
        prefs(c).edit().putString(CHAVE, a.toString()).apply()
    }
}

@Composable
fun TelaComodos(leitura: LeituraWifi, historico: List<Amostra>) {
    val contexto = LocalContext.current
    val prefs = remember { Preferencias(contexto) }
    LaunchedEffect(Unit) { ListaComodos.carregar(contexto) }
    val b = banda(leitura.frequencia)
    // Mesma conta de distância (e mesma calibração) da aba Alcance
    val chave = leitura.rede?.let { "$it|$b" } ?: b
    val mod = ModeloAlcance(prefs.calibracao(chave) ?: prefs.calibracao(b) ?: sinalPadraoA1Metro(b))
    val raioTotal = mod.distancia(ModeloAlcance.zonas.last().first)
    val pes = prefs.pes

    val ultimos = historico.takeLast(5).map { it.rssi.toDouble() }
    val sinalAgora = if (ultimos.isEmpty()) leitura.rssi.toDouble() else ultimos.average()
    val ordenados = ListaComodos.comodos.sortedByDescending { it.rssi }
    var nomeando by remember { mutableStateOf(false) }
    var apagando by remember { mutableStateOf<Comodo?>(null) }
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.heightIn(min = ALTURA_TOPO), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.com_titulo), fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
            Text(stringResource(R.string.com_frase), color = cinza, fontSize = 16.sp, lineHeight = 22.sp)
        }

        RadarComodos(mod, raioTotal, ordenados, pes)

        // Botão de salvar, com o sinal de agora do lado pra pessoa saber o que vai ser guardado
        val qAgora = Qualidade.de(sinalAgora.roundToInt())
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.com_aqui), fontSize = 17.sp, color = cinza, modifier = Modifier.weight(1f))
                    Text(stringResource(qAgora.nome), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = qAgora.cor)
                    Text("  ${sinalAgora.roundToInt()} dBm", fontSize = 16.sp, color = cinza)
                }
                Button(onClick = { nomeando = true }, enabled = ordenados.size < ListaComodos.MAXIMO,
                    modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(stringResource(R.string.com_salvar), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(stringResource(if (ordenados.size < ListaComodos.MAXIMO) R.string.com_dica else R.string.com_cheio,
                    ListaComodos.MAXIMO), fontSize = 14.sp, lineHeight = 19.sp, color = cinza)
            }
        }

        if (ordenados.isNotEmpty()) {
            Text(stringResource(R.string.com_lista), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                    ordenados.forEachIndexed { i, c ->
                        if (i > 0) HorizontalDivider()
                        val q = Qualidade.de(c.rssi.roundToInt())
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).drawBehind { drawCircle(q.cor) })
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.nome, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${stringResource(q.nome)} · ${c.rssi.roundToInt()} dBm · ${distanciaTexto(mod.distancia(c.rssi), pes)}",
                                    fontSize = 15.sp, color = cinza)
                            }
                            TextButton(onClick = { apagando = c }) {
                                Text(stringResource(R.string.com_apagar), fontSize = 15.sp, color = cinza)
                            }
                        }
                    }
                }
            }
            Text(stringResource(R.string.com_rodape), fontSize = 14.sp, lineHeight = 19.sp, color = cinza)
        }
    }

    if (nomeando) {
        DialogoNome(
            salvar = { nome ->
                ListaComodos.salvar(contexto, Comodo(nome, sinalAgora, System.currentTimeMillis()))
                nomeando = false
            },
            fechar = { nomeando = false },
        )
    }
    apagando?.let { c ->
        AlertDialog(
            onDismissRequest = { apagando = null },
            title = { Text(stringResource(R.string.com_apagar_titulo, c.nome), fontSize = 22.sp, lineHeight = 28.sp) },
            confirmButton = {
                TextButton(onClick = { ListaComodos.apagar(contexto, c); apagando = null }) {
                    Text(stringResource(R.string.com_apagar), fontSize = 16.sp, color = Vermelho)
                }
            },
            dismissButton = {
                TextButton(onClick = { apagando = null }) { Text(stringResource(R.string.com_cancelar), fontSize = 16.sp) }
            },
        )
    }
}

/** Pede o nome do cômodo, com sugestões prontas pra não precisar digitar. */
@Composable
private fun DialogoNome(salvar: (String) -> Unit, fechar: () -> Unit) {
    var nome by remember { mutableStateOf("") }
    val sugestoes = stringResource(R.string.com_sugestoes).split("|")
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(stringResource(R.string.com_nome_titulo), fontSize = 24.sp, lineHeight = 28.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(nome, { nome = it.take(24) }, singleLine = true,
                    textStyle = TextStyle(fontSize = 18.sp),
                    placeholder = { Text(stringResource(R.string.com_nome_exemplo), fontSize = 18.sp) })
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    sugestoes.forEach { s ->
                        SuggestionChip(onClick = { nome = s }, label = { Text(s, fontSize = 15.sp) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { salvar(nome.trim()) }, enabled = nome.isNotBlank()) {
                Text(stringResource(R.string.com_ok), fontSize = 16.sp)
            }
        },
        dismissButton = { TextButton(onClick = fechar) { Text(stringResource(R.string.com_cancelar), fontSize = 16.sp) } },
    )
}

/** Cores dos anéis dos cômodos, da zona de dentro pra de fora. */
private val Aurora = listOf(Color(0xFF3CC8AA), Color(0xFF46A0F0), Color(0xFF966EE6), Color(0xFFE66EB4))

/** Os anéis do radar do Alcance, com o modem no meio e cada cômodo na distância do sinal dele. */
@Composable
private fun RadarComodos(mod: ModeloAlcance, raioTotal: Double, comodos: List<Comodo>, pes: Boolean) {
    val medidorTexto = rememberTextMeasurer()
    val fundo = MaterialTheme.colorScheme.background
    val texto = MaterialTheme.colorScheme.onSurface
    val destaque = MaterialTheme.colorScheme.primary

    Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val r = size.minDimension / 2 - 14.dp.toPx()
        val centro = center
        fun px(d: Double) = (sqrt(max(d, 0.0) / raioTotal) * r).toFloat()

        // Anéis "Aurora" (escolha do Vitor): verde-água, azul, lilás e rosa, de dentro pra fora.
        // Diferente do Alcance, e as bolinhas verdes, amarelas e vermelhas dos cômodos continuam aparecendo bem.
        ModeloAlcance.zonas.withIndex().reversed().forEach { (i, z) ->
            val raio = px(mod.distancia(z.first))
            drawCircle(fundo, raio, centro)
            drawCircle(Aurora[i].copy(alpha = 0.22f), raio, centro)
            drawCircle(Aurora[i].copy(alpha = 0.7f), raio, centro, style = Stroke(1.5.dp.toPx()))
        }
        ModeloAlcance.zonas.forEachIndexed { i, (limite, _, _) ->
            val cor = Aurora[i]
            val raio = px(mod.distancia(limite))
            val tx = medidorTexto.measure(distanciaTexto(mod.distancia(limite), pes),
                TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = texto.copy(alpha = 0.8f)))
            val w = tx.size.width + 14.dp.toPx(); val h = tx.size.height + 4.dp.toPx()
            val canto = Offset(centro.x - w / 2, centro.y - raio - h / 2)
            drawRoundRect(fundo, canto, Size(w, h), CornerRadius(h / 2))
            drawRoundRect(cor.copy(alpha = 0.7f), canto, Size(w, h), CornerRadius(h / 2), style = Stroke(1.2.dp.toPx()))
            drawText(tx, topLeft = Offset(centro.x - tx.size.width / 2f, centro.y - raio - tx.size.height / 2f))
        }

        // Modem no centro
        drawCircle(Color.Black.copy(alpha = 0.08f), 22.dp.toPx(), centro + Offset(0f, 2.dp.toPx()))
        drawCircle(fundo, 20.dp.toPx(), centro)
        val base = centro + Offset(0f, 6.dp.toPx())
        for (i in 1..2) {
            val rr = (4 + i * 4.5f).dp.toPx()
            drawArc(destaque, 225f, 90f, false, base - Offset(rr, rr), Size(rr * 2, rr * 2),
                style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawCircle(destaque, 2.4.dp.toPx(), base)

        // Cômodos: ângulos repartidos por igual, começando um pouco à direita do topo
        // (o topo tem as etiquetas de distância). A direção não quer dizer nada.
        comodos.forEachIndexed { i, c ->
            val ang = -PI / 2 + PI / 5 + i * 2 * PI / max(comodos.size, 1)
            val dist = px(min(mod.distancia(c.rssi), raioTotal)).coerceAtLeast(46.dp.toPx())
            val pos = Offset(centro.x + cos(ang).toFloat() * dist, centro.y + sin(ang).toFloat() * dist)
            val cor = Qualidade.de(c.rssi.roundToInt()).cor
            drawCircle(Color.White, 8.5.dp.toPx(), pos)
            drawCircle(cor, 7.dp.toPx(), pos)
            val tn = medidorTexto.measure(c.nome, TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = texto),
                maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = androidx.compose.ui.unit.Constraints(maxWidth = 120.dp.roundToPx()))
            val w = tn.size.width + 12.dp.toPx(); val h = tn.size.height + 4.dp.toPx()
            // A etiqueta fica do lado de fora (longe do modem): em cima na metade de cima, embaixo na de baixo
            val x = (pos.x - w / 2).coerceIn(0f, size.width - w)
            val y = (if (sin(ang) < 0) pos.y - 11.dp.toPx() - h else pos.y + 11.dp.toPx()).coerceIn(0f, size.height - h)
            drawRoundRect(fundo.copy(alpha = 0.92f), Offset(x, y), Size(w, h), CornerRadius(h / 2))
            drawText(tn, topLeft = Offset(x + 6.dp.toPx(), y + 2.dp.toPx()))
        }
    }
}

/** Ícone da aba Cômodos: uma casinha. */
@Composable
fun IconeComodos() {
    val cor = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val w = size.width; val h = size.height
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.12f, h * 0.48f); lineTo(w * 0.5f, h * 0.14f); lineTo(w * 0.88f, h * 0.48f)
            moveTo(w * 0.22f, h * 0.4f); lineTo(w * 0.22f, h * 0.86f); lineTo(w * 0.78f, h * 0.86f); lineTo(w * 0.78f, h * 0.4f)
            moveTo(w * 0.42f, h * 0.86f); lineTo(w * 0.42f, h * 0.62f); lineTo(w * 0.58f, h * 0.62f); lineTo(w * 0.58f, h * 0.86f)
        }
        drawPath(p, cor, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}
