package io.github.vitorsb21.signalo

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Cores do Signalo no Android. Antes o app usava o tema padrão do Google (Material 3), todo puxado
// pro roxo: fundo rosado, caixas lilás, botões roxos. Agora o fundo é branco (tom Apple, como no Mac)
// e as caixas são cinza neutro. As cores dos radares, das notas e do medidor ficam nos próprios arquivos.

/** Cor dos botões, da aba escolhida, das chaves e dos links: índigo (escolha do Vitor, 02/12), que fica entre
 *  o azul dos Vizinhos e o lilás dos Cômodos. Testados e recusados: azul-marinho, azul Android e verde-petróleo. */
val DESTAQUE = Color(0xFF4A55C8)
private val DESTAQUE_ESCURO = Color(0xFF959CF2)   // o mesmo índigo, mais claro pra ler no fundo preto

val temaClaro = lightColorScheme(
    primary = DESTAQUE,
    onPrimary = Color.White,
    secondaryContainer = DESTAQUE.copy(alpha = 0.14f).compositeOver(Color.White),
    onSecondaryContainer = Color(0xFF1D1D1F),
    background = Color.White,
    onBackground = Color(0xFF1D1D1F),
    surface = Color.White,
    onSurface = Color(0xFF1D1D1F),
    surfaceVariant = Color(0xFFE8E8ED),        // caixas (usadas com 60% de opacidade)
    onSurfaceVariant = Color(0xFF6E6E73),      // texto cinza, igual ao do Mac
    surfaceContainer = Color(0xFFF5F5F7),      // barra das abas
    surfaceContainerHigh = Color(0xFFF5F5F7),  // janelas (histórico, nome do cômodo)
    surfaceContainerHighest = Color(0xFFE8E8ED),
    surfaceContainerLow = Color(0xFFF9F9FB),
    outline = Color(0xFFC7C7CC),
    outlineVariant = Color(0xFFE5E5EA),
)

val temaEscuro = darkColorScheme(
    primary = DESTAQUE_ESCURO,
    onPrimary = Color(0xFF111111),
    secondaryContainer = DESTAQUE_ESCURO.copy(alpha = 0.22f).compositeOver(Color(0xFF1C1C1E)),
    onSecondaryContainer = Color.White,
    background = Color(0xFF000000),
    onBackground = Color.White,
    surface = Color(0xFF000000),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFF98989D),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF3A3A3C),
    surfaceContainerLow = Color(0xFF1C1C1E),
    outline = Color(0xFF545458),
    outlineVariant = Color(0xFF38383A),
)

private fun Color.compositeOver(fundo: Color) = Color(
    red = red * alpha + fundo.red * (1 - alpha),
    green = green * alpha + fundo.green * (1 - alpha),
    blue = blue * alpha + fundo.blue * (1 - alpha),
)
