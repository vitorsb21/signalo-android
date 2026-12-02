package io.github.vitorsb21.signalo

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource

/** Uma leitura do Wi‑Fi. Sem Wi‑Fi, só `conectado = false`. */
data class LeituraWifi(
    val conectado: Boolean,
    val rssi: Int = 0,          // força do sinal em dBm
    val velocidade: Int = 0,    // Mbps entre o celular e o modem
    val frequencia: Int = 0,    // MHz
    val padrao: Int = 0,        // geração do Wi‑Fi (4, 5, 6, 7...)
    val rede: String? = null,   // nome da rede; só vem com a Localização exata permitida e ligada
)

data class Amostra(val hora: Long, val rssi: Int)

/** Lê o Wi‑Fi do celular. Não precisa de nenhuma permissão que a pessoa tenha de aceitar. */
class MedidorWifi(contexto: Context) {
    private val wifi = contexto.applicationContext.getSystemService(WifiManager::class.java)
    private val conexoes = contexto.applicationContext.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION")
    fun ler(): LeituraWifi {
        val temWifi = conexoes.allNetworks.any {
            conexoes.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        val info = wifi.connectionInfo
        if (!temWifi || info == null || info.rssi <= -127 || info.rssi >= 0) return LeituraWifi(false)
        val padrao = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) info.wifiStandard else 0
        return LeituraWifi(
            conectado = true,
            rssi = info.rssi,
            velocidade = info.linkSpeed,
            frequencia = info.frequency,
            padrao = padrao,
            rede = info.ssid?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" },
        )
    }
}

// MARK: textos simples (iguais aos do Signalo do Mac)

val Verde = Color(0xFF34C759)
val Menta = Color(0xFF00C7BE)
val Amarelo = Color(0xFFFFCC00)
val Laranja = Color(0xFFFF9500)
val Vermelho = Color(0xFFFF3B30)

/** Nome e frase são textos traduzidos (R.string), em inglês ou português. */
data class Qualidade(val nome: Int, val frase: Int, val cor: Color) {
    companion object {
        fun de(rssi: Int): Qualidade = when {
            rssi >= -50 -> Qualidade(R.string.q1, R.string.q1_frase, Verde)
            rssi >= -60 -> Qualidade(R.string.q2, R.string.q2_frase, Menta)
            rssi >= -67 -> Qualidade(R.string.q3, R.string.q3_frase, Amarelo)
            rssi >= -75 -> Qualidade(R.string.q4, R.string.q4_frase, Laranja)
            else -> Qualidade(R.string.q5, R.string.q5_frase, Vermelho)
        }
    }
}

/** De −90 dBm (péssimo) a −30 dBm (perfeito), em 0..1. */
fun fracaoDoSinal(rssi: Int): Float = ((rssi + 90) / 60f).coerceIn(0f, 1f)

fun banda(freq: Int): String = when {
    freq <= 0 -> "—"
    freq < 2500 -> "2.4 GHz"
    freq < 5925 -> "5 GHz"
    else -> "6 GHz"
}

fun canal(freq: Int): String = when {
    freq <= 0 -> "—"
    freq == 2484 -> "14"
    freq < 2500 -> "${(freq - 2407) / 5}"
    freq < 5925 -> "${(freq - 5000) / 5}"
    freq == 5935 -> "2"
    else -> "${(freq - 5950) / 5}"
}

/** Nome da geração do Wi‑Fi e o nome técnico. Números de ScanResult.WIFI_STANDARD_*. */
@Composable
fun geracao(padrao: Int): Pair<String, String> = when (padrao) {
    1 -> stringResource(R.string.ger_antigo) to "802.11a/b/g"
    4 -> "Wi‑Fi 4" to "802.11n"
    5 -> "Wi‑Fi 5" to "802.11ac"
    6 -> "Wi‑Fi 6" to "802.11ax"
    7 -> "WiGig" to "802.11ad"
    8 -> "Wi‑Fi 7" to "802.11be"
    else -> "—" to stringResource(R.string.ger_nao_informado)
}
