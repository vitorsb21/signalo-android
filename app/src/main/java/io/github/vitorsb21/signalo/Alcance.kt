package io.github.vitorsb21.signalo

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.*

// MARK: conta da distância (igual à do Mac)
//
// O sinal perde força de um jeito previsível conforme se afasta do modem:
//   sinal = sinalA1Metro - 10 × perda × log10(distância)
// "perda" vale ~2 no ar livre e ~3 dentro de casa (paredes, móveis).
// Invertendo a conta, dá pra estimar a distância a partir do sinal.

data class ModeloAlcance(val sinalA1Metro: Double, val perda: Double = 3.0) {
    fun distancia(rssi: Double, perda: Double = this.perda): Double =
        10.0.pow((sinalA1Metro - rssi) / (10 * perda))

    companion object {
        /** Zonas: até onde cada nível de sinal chega. Nome em R.string. */
        val zonas = listOf(
            Triple(-60.0, R.string.z1, Verde),
            Triple(-67.0, R.string.z2, Menta),
            Triple(-75.0, R.string.z3, Laranja),
            Triple(-82.0, R.string.z4, Vermelho),
        )
    }
}

fun sinalPadraoA1Metro(banda: String): Double = when (banda) {
    "2.4 GHz" -> -30.0
    "6 GHz" -> -40.0
    else -> -36.0
}

/** Metros ou pés. Pés só nos países que usam (EUA, Reino Unido, Libéria, Mianmar), a não ser que a pessoa escolha. */
fun pesPorPadrao(): Boolean = Locale.getDefault().country in setOf("US", "GB", "LR", "MM")

fun distanciaTexto(d: Double, pes: Boolean): String {
    val v = if (pes) d * 3.28084 else d
    val u = if (pes) "ft" else "m"
    return if (v < 10) String.format(Locale.getDefault(), "%.1f %s", v, u) else "${v.roundToInt()} $u"
}

// MARK: o que fica guardado no celular (calibração e unidade)

class Preferencias(contexto: Context) {
    private val p = contexto.applicationContext.getSharedPreferences("signalo", Context.MODE_PRIVATE)
    var pes: Boolean
        get() = p.getString("unidade", null)?.let { it == "ft" } ?: pesPorPadrao()
        set(v) = p.edit().putString("unidade", if (v) "ft" else "m").apply()
    fun calibracao(chave: String): Double? =
        if (p.contains("cal|$chave")) p.getFloat("cal|$chave", 0f).toDouble() else null
    fun salvarCalibracao(chave: String, valor: Double?) {
        if (valor == null) p.edit().remove("cal|$chave").apply()
        else p.edit().putFloat("cal|$chave", valor.toFloat()).apply()
    }
}

// MARK: tela

/** Altura do que fica em cima do radar nas abas Alcance, Vizinhos e Cômodos. Igual nas três pra o radar
 *  não pular quando a pessoa troca de aba. É altura mínima: com letra grande no celular, o topo cresce em vez de cortar. */
val ALTURA_TOPO = 123.dp

@Composable
fun TelaAlcance(leitura: LeituraWifi, historico: List<Amostra>) {
    val contexto = LocalContext.current
    val prefs = remember { Preferencias(contexto) }
    var pes by remember { mutableStateOf(prefs.pes) }
    val b = banda(leitura.frequencia)
    // A calibração vale por rede + banda, como no Mac. Sem o nome da rede (Localização negada), vale só por banda.
    val chave = leitura.rede?.let { "$it|$b" } ?: b
    var calibrado by remember(chave) { mutableStateOf(prefs.calibracao(chave) ?: prefs.calibracao(b)) }
    var pertoDemais by remember { mutableStateOf(false) }
    // Bipe começa sempre desligado, pra o app nunca abrir fazendo barulho
    var bipe by remember { mutableStateOf(false) }
    TocarBipe(leitura.rssi, bipe)

    // Média dos últimos 5 segundos, pra bolinha não ficar pulando
    val ultimos = historico.takeLast(5).map { it.rssi.toDouble() }
    val sinalSuave = if (ultimos.isEmpty()) leitura.rssi.toDouble() else ultimos.average()

    val mod = ModeloAlcance(calibrado ?: sinalPadraoA1Metro(b))
    val raioTotal = mod.distancia(ModeloAlcance.zonas.last().first)
    val raioBom = mod.distancia(-67.0)
    val voce = min(mod.distancia(sinalSuave), raioTotal)
    val perto = mod.distancia(sinalSuave, 3.5)
    val longe = mod.distancia(sinalSuave, 2.6)
    val fracao = voce / raioTotal
    fun t(d: Double) = distanciaTexto(d, pes)
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.heightIn(min = ALTURA_TOPO), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.voce_esta), color = cinza, fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                EscolhaUnidade(pes) { pes = it; prefs.pes = it }
            }
            Text("${t(perto)} – ${t(longe)}", fontSize = 38.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.do_modem), color = cinza, fontSize = 14.sp, lineHeight = 19.sp)
        }

        Radar(mod, raioTotal, voce, pes)

        CartaoBipe(bipe) { bipe = it }

        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.alcance_titulo), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                ModeloAlcance.zonas.forEachIndexed { i, (limite, nome, cor) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).drawBehind { drawCircle(cor) })
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(nome), fontSize = 15.sp, modifier = Modifier.width(110.dp))
                        Text(
                            if (i == 0) stringResource(R.string.ate, t(mod.distancia(limite)))
                            else "${t(mod.distancia(ModeloAlcance.zonas[i - 1].first))} – ${t(mod.distancia(limite))}",
                            color = cinza, fontSize = 15.sp)
                    }
                }
            }
        }

        val resumo = when {
            fracao < 0.35 -> R.string.r1
            fracao < 0.6 -> R.string.r2
            fracao < 0.8 -> R.string.r3
            else -> R.string.r4
        }
        Text(stringResource(resumo, t(raioBom)), fontSize = 15.sp, lineHeight = 20.sp)

        if (b == "5 GHz" || b == "6 GHz") {
            val mod24 = ModeloAlcance(mod.sinalA1Metro + if (b == "5 GHz") 6 else 10)
            Text("ⓘ  " + stringResource(R.string.dica_24, t(mod24.distancia(-67.0))),
                color = cinza, fontSize = 13.sp, lineHeight = 17.sp)
        }

        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(if (calibrado != null) R.string.calibrado else R.string.quer_precisao),
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(stringResource(R.string.calibrar_frase, if (pes) "3 ft" else "1 m"),
                    color = cinza, fontSize = 13.sp, lineHeight = 17.sp)
                if (pertoDemais) {
                    Text(stringResource(R.string.aviso_perto, if (pes) "3 ft" else "1 m"),
                        color = Laranja, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        // A 1 m o sinal fica perto do padrão da banda. Bem mais forte que isso (8 dB ou mais)
                        // quer dizer celular quase encostado no modem, e a calibração deixaria as distâncias grandes demais.
                        pertoDemais = sinalSuave > sinalPadraoA1Metro(b) + 8
                        if (!pertoDemais) { calibrado = sinalSuave; prefs.salvarCalibracao(chave, sinalSuave) }
                    }) {
                        Text(stringResource(R.string.botao_calibrar))
                    }
                    if (calibrado != null) {
                        OutlinedButton(onClick = { calibrado = null; pertoDemais = false; prefs.salvarCalibracao(chave, null); prefs.salvarCalibracao(b, null) }) {
                            Text(stringResource(R.string.zerar))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EscolhaUnidade(pes: Boolean, mudar: (Boolean) -> Unit) {
    // Trilho cinza com 3 dp de folga por dentro; os dois lados têm a mesma largura e o texto fica no centro
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
        Row(Modifier.padding(3.dp)) {
            for ((rotulo, valor) in listOf(stringResource(R.string.metros) to false, stringResource(R.string.pes) to true)) {
                val ativo = pes == valor
                Surface(onClick = { mudar(valor) }, shape = RoundedCornerShape(50),
                    color = if (ativo) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier.width(68.dp).height(30.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(rotulo, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = if (ativo) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** O radar: o modem no centro, as zonas em volta e você na distância estimada. */
@Composable
private fun Radar(mod: ModeloAlcance, raioTotal: Double, voce: Double, pes: Boolean) {
    val medidorTexto = rememberTextMeasurer()
    val fundo = MaterialTheme.colorScheme.background
    val texto = MaterialTheme.colorScheme.onSurface
    val destaque = MaterialTheme.colorScheme.primary
    val rotuloVoce = stringResource(R.string.voce_marca)
    val voceAnimado by animateFloatAsState(voce.toFloat(), tween(800), label = "voce")

    Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val r = size.minDimension / 2 - 14.dp.toPx()
        val centro = center
        // Escala de raiz: a parte perto do modem fica maior, onde a gente mais anda
        fun px(d: Double) = (sqrt(max(d, 0.0) / raioTotal) * r).toFloat()

        // Zonas, da maior pra menor
        for ((limite, _, cor) in ModeloAlcance.zonas.reversed()) {
            val raio = px(mod.distancia(limite))
            drawCircle(fundo, raio, centro)
            drawCircle(cor.copy(alpha = 0.2f), raio, centro)
            drawCircle(cor.copy(alpha = 0.55f), raio, centro, style = Stroke(1.5.dp.toPx()))
        }

        // Você (linha tracejada do modem até a bolinha)
        val ang = -PI / 4
        val dist = max(px(voceAnimado.toDouble()), 34.dp.toPx())
        val pos = Offset(centro.x + cos(ang).toFloat() * dist, centro.y + sin(ang).toFloat() * dist)
        drawLine(texto.copy(alpha = 0.35f), centro, pos, 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))

        // A distância de cada zona, em cima da própria borda
        for ((limite, _, cor) in ModeloAlcance.zonas) {
            val raio = px(mod.distancia(limite))
            val tx = medidorTexto.measure(distanciaTexto(mod.distancia(limite), pes),
                TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = texto.copy(alpha = 0.8f)))
            val w = tx.size.width + 14.dp.toPx(); val h = tx.size.height + 4.dp.toPx()
            val canto = Offset(centro.x - w / 2, centro.y - raio - h / 2)
            drawRoundRect(fundo, canto, Size(w, h), CornerRadius(h / 2))
            drawRoundRect(cor.copy(alpha = 0.7f), canto, Size(w, h), CornerRadius(h / 2), style = Stroke(1.2.dp.toPx()))
            drawText(tx, topLeft = Offset(centro.x - tx.size.width / 2f, centro.y - raio - tx.size.height / 2f))
        }

        // Modem no centro: círculo branco com o símbolo do Wi‑Fi
        drawCircle(Color.Black.copy(alpha = 0.08f), 22.dp.toPx(), centro + Offset(0f, 2.dp.toPx()))
        drawCircle(fundo, 20.dp.toPx(), centro)
        val base = centro + Offset(0f, 6.dp.toPx())
        for (i in 1..2) {
            val rr = (4 + i * 4.5f).dp.toPx()
            drawArc(destaque, 225f, 90f, false, base - Offset(rr, rr), Size(rr * 2, rr * 2),
                style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawCircle(destaque, 2.4.dp.toPx(), base)

        // A bolinha da pessoa
        drawCircle(destaque.copy(alpha = 0.25f), 17.dp.toPx(), pos)
        drawCircle(Color.White, 9.5.dp.toPx(), pos)
        drawCircle(destaque, 8.dp.toPx(), pos)
        val tv = medidorTexto.measure(rotuloVoce, TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = texto))
        val etiqueta = pos + Offset(14.dp.toPx(), -30.dp.toPx())
        drawRoundRect(fundo, etiqueta, Size(tv.size.width + 12.dp.toPx(), tv.size.height + 4.dp.toPx()),
            CornerRadius(50f))
        drawText(tv, topLeft = etiqueta + Offset(6.dp.toPx(), 2.dp.toPx()))
    }
}
