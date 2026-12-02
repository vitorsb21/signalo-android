package io.github.vitorsb21.signalo

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Um teste de velocidade terminado. Hora em milissegundos; velocidades em Mbps. */
data class TesteFeito(val hora: Long, val download: Double, val upload: Double)

/** Os testes de velocidade já feitos, guardados só no celular (os 50 mais recentes, do mais novo pro mais velho). */
object HistoricoVelocidade {
    private const val CHAVE = "historicoVelocidade"
    val testes = mutableStateListOf<TesteFeito>()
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
                testes.add(TesteFeito(o.getLong("hora"), o.getDouble("download"), o.getDouble("upload")))
            }
        }
    }

    fun adicionar(c: Context, t: TesteFeito) {
        carregar(c)
        testes.add(0, t)
        while (testes.size > 50) testes.removeAt(testes.lastIndex)
        salvar(c)
    }

    fun apagar(c: Context) { testes.clear(); salvar(c) }

    private fun salvar(c: Context) {
        val a = JSONArray()
        testes.forEach { a.put(JSONObject().put("hora", it.hora).put("download", it.download).put("upload", it.upload)) }
        prefs(c).edit().putString(CHAVE, a.toString()).apply()
    }
}

/** Link "Histórico (n)" que fica no cartão do teste de velocidade. */
@Composable
fun LinkHistorico(abrir: () -> Unit) {
    val n = HistoricoVelocidade.testes.size
    if (n == 0) return
    Text(stringResource(R.string.hist_link, n), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp).clickable(onClick = abrir).padding(vertical = 4.dp))
}

/** Lista dos testes já feitos, com média e melhor. */
@Composable
fun ListaHistorico(apagar: () -> Unit, fechar: () -> Unit) {
    val testes = HistoricoVelocidade.testes
    var confirmar by remember { mutableStateOf(false) }
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant
    // "2 de dez., 14:05" ou "Dec 2, 2:05 PM", conforme a língua e o relógio do celular
    val formato = remember {
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMMjmm"), Locale.getDefault())
    }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(stringResource(R.string.hist_titulo), fontSize = 26.sp, lineHeight = 30.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (testes.size > 1) {
                    val media = testes.map { it.download }.average()
                    val melhor = testes.maxOf { it.download }
                    Text(stringResource(R.string.hist_media, mbpsTexto(media), mbpsTexto(melhor)),
                        fontSize = 16.sp, lineHeight = 22.sp, color = cinza)
                }
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    testes.forEachIndexed { i, t ->
                        if (i > 0) HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(formato.format(Date(t.hora)), fontSize = 15.sp, color = cinza, modifier = Modifier.weight(1f))
                            Text("↓ ${mbpsTexto(t.download)}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(76.dp))
                            Text("↑ ${mbpsTexto(t.upload)}", fontSize = 17.sp, modifier = Modifier.width(64.dp))
                        }
                    }
                }
                Text(stringResource(R.string.hist_rodape), fontSize = 14.sp, color = cinza)
            }
        },
        confirmButton = { TextButton(onClick = fechar) { Text(stringResource(R.string.viz_fechar), fontSize = 16.sp) } },
        dismissButton = {
            // Pede um segundo toque antes de apagar, pra não apagar sem querer
            TextButton(onClick = { if (confirmar) apagar() else confirmar = true }) {
                Text(stringResource(if (confirmar) R.string.hist_apagar_mesmo else R.string.hist_apagar),
                    fontSize = 16.sp, color = Vermelho)
            }
        },
    )
}
