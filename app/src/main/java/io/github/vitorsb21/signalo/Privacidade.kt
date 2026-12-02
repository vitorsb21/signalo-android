package io.github.vitorsb21.signalo

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat

/** Escudo com "i" (desenho "privacy_tip" do Material, contorno). */
val IconePrivacidade: ImageVector = ImageVector.Builder("Privacidade", 24.dp, 24.dp, 24f, 24f).addPath(
    pathData = addPathNodes("M12,3.19l7,3.11V11c0,4.52 -2.98,8.69 -7,9.93C7.98,19.69 5,15.52 5,11V6.3L12,3.19M12,1L3,5v6c0,5.55 3.84,10.74 9,12c5.16,-1.26 9,-6.45 9,-12V5L12,1L12,1zM11,7h2v2h-2V7zM11,11h2v6h-2V11z"),
    fill = SolidColor(Color.Black),
).build()

/** O mesmo escudo, cheio, pro topo do aviso. */
val IconePrivacidadeCheio: ImageVector = ImageVector.Builder("PrivacidadeCheio", 24.dp, 24.dp, 24f, 24f).addPath(
    pathData = addPathNodes("M12,1L3,5v6c0,5.55 3.84,10.74 9,12c5.16,-1.26 9,-6.45 9,-12V5L12,1zM11,7h2v2h-2V7zM11,11h2v6h-2V11z"),
    fill = SolidColor(Color.Black),
).build()

// Aviso de privacidade: aparece na primeira vez que o app abre, antes do Android pedir a
// Localização, e pode ser reaberto pelo escudo lá em cima. Igual ao do Signalo do Mac.

fun avisoJaVisto(contexto: Context) =
    contexto.getSharedPreferences("signalo", Context.MODE_PRIVATE).getBoolean("avisoPrivacidadeVisto", false)

fun marcarAvisoVisto(contexto: Context) =
    contexto.getSharedPreferences("signalo", Context.MODE_PRIVATE).edit().putBoolean("avisoPrivacidadeVisto", true).apply()

/** O Android só entrega o nome da rede com a Localização exata. */
fun temLocalizacaoExata(contexto: Context) =
    ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Além da permissão, a Localização do celular precisa estar ligada (Android 9+ dá pra saber). */
fun localizacaoLigada(contexto: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        contexto.getSystemService(LocationManager::class.java).isLocationEnabled
    else true

val permissoesDeLocalizacao = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

@Composable
fun AvisoPrivacidade(continuar: () -> Unit) {
    Dialog(onDismissRequest = continuar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.92f), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(52.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(IconePrivacidadeCheio, null, tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(stringResource(R.string.priv_titulo), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.priv_sub), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    }
                }
                Item(Icons.Filled.LocationOn, R.string.priv_local_t, R.string.priv_local)
                Item(Icons.Filled.Home, R.string.priv_dist_t, R.string.priv_dist)
                Item(Icons.Filled.CheckCircle, R.string.priv_dados_t, R.string.priv_dados)
                Item(Icons.Filled.Info, R.string.priv_net_t, R.string.priv_net)
                Button(onClick = continuar, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.continuar))
                }
            }
        }
    }
}

@Composable
private fun Item(icone: ImageVector, titulo: Int, texto: Int) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icone, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(titulo), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(stringResource(texto), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}
