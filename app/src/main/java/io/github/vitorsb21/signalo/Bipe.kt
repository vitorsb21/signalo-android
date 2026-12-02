package io.github.vitorsb21.signalo

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

// Bipe tipo detector de metal: quanto mais forte o sinal, mais rápido e mais agudo.
// Sinal fraco (-85 dBm) → um bipe grave a cada 1,4 s; sinal muito forte (-40 dBm) → bipes agudos colados.

private const val TAXA = 44_100

/** 0 = sinal fraco, 1 = sinal muito forte. */
private fun forca(rssi: Int) = ((rssi + 85) / 45f).coerceIn(0f, 1f)

private fun intervaloMs(rssi: Int) = (1400 - forca(rssi) * 1280).toInt()   // 1400 ms até 120 ms
private fun tom(rssi: Int) = 520.0 + forca(rssi) * 780.0                     // 520 Hz até 1300 Hz

/** Um bipe de 60 ms com entrada e saída suaves (sem estalo), seguido de silêncio até completar o intervalo. */
private fun som(rssi: Int): ShortArray {
    val total = TAXA * intervaloMs(rssi) / 1000
    val bipe = TAXA * 60 / 1000
    val borda = TAXA * 6 / 1000
    val f = tom(rssi)
    return ShortArray(total) { i ->
        if (i >= bipe) 0 else {
            val env = min(1f, min(i, bipe - i).toFloat() / borda)
            (sin(2 * PI * f * i / TAXA) * env * 0.6 * Short.MAX_VALUE).toInt().toShort()
        }
    }
}

/** Toca os bipes enquanto a chave estiver ligada e o app estiver na tela. */
@Composable
fun TocarBipe(rssi: Int, ligado: Boolean) {
    val atual by rememberUpdatedState(rssi)
    val ciclo = LocalLifecycleOwner.current.lifecycle
    if (!ligado) return
    LaunchedEffect(Unit) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.IO) {
                val minimo = AudioTrack.getMinBufferSize(TAXA, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val faixa = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(TAXA)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(minimo)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                try {
                    faixa.play()
                    // write() espera o som tocar, então cada volta dura um intervalo e já pega o sinal novo
                    while (coroutineContext.isActive) { val s = som(atual); faixa.write(s, 0, s.size) }
                } finally {
                    runCatching { faixa.pause(); faixa.flush(); faixa.release() }
                }
            }
        }
    }
}

/** Cartão com a chave do bipe, que fica embaixo do radar. */
@Composable
fun CartaoBipe(ligado: Boolean, mudar: (Boolean) -> Unit) {
    val cinza = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.bipe_titulo), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(stringResource(if (ligado) R.string.bipe_ligado else R.string.bipe_frase),
                    color = cinza, fontSize = 15.sp, lineHeight = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = ligado, onCheckedChange = mudar)
        }
    }
}
