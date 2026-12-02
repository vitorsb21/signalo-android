package io.github.vitorsb21.signalo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import java.util.Date

/**
 * Widget da tela inicial (2×1, deitado): o mesmo medidor redondo do app, a nota ("Excelente") e os dBm.
 * O Android só deixa um widget se atualizar sozinho a cada 30 min; por isso ele também
 * atualiza a cada 10 s enquanto o app está aberto. Tocar nele abre o app (que já atualiza o widget).
 */
class WidgetSignalo : AppWidgetProvider() {

    override fun onUpdate(contexto: Context, gerenciador: AppWidgetManager, ids: IntArray) {
        desenhar(contexto, gerenciador, ids)
    }

    companion object {
        /** Atualiza todos os widgets que estão na tela inicial (não faz nada se não tiver nenhum). */
        fun atualizar(contexto: Context) {
            val g = AppWidgetManager.getInstance(contexto)
            val ids = g.getAppWidgetIds(ComponentName(contexto, WidgetSignalo::class.java))
            if (ids.isNotEmpty()) desenhar(contexto, g, ids)
        }

        private fun desenhar(contexto: Context, g: AppWidgetManager, ids: IntArray) {
            val l = MedidorWifi(contexto).ler()
            val v = RemoteViews(contexto.packageName, R.layout.widget_signalo)
            val hora = android.text.format.DateFormat.getTimeFormat(contexto).format(Date())
            v.setTextViewText(R.id.widget_hora, contexto.getString(R.string.widget_hora, hora))
            if (l.conectado) {
                val q = Qualidade.de(l.rssi)
                v.setImageViewBitmap(R.id.widget_medidor, medidor(fracaoDoSinal(l.rssi)))
                v.setTextViewText(R.id.widget_nota, contexto.getString(q.nome))
                v.setTextColor(R.id.widget_nota, q.cor.toArgb())
                v.setTextViewText(R.id.widget_detalhe, "${l.rssi} dBm")   // a banda não cabe no 2×1
            } else {
                v.setImageViewBitmap(R.id.widget_medidor, medidor(null))
                v.setTextViewText(R.id.widget_nota, contexto.getString(R.string.widget_sem_wifi))
                v.setTextColor(R.id.widget_nota, Color.argb(200, 255, 255, 255))
                v.setTextViewText(R.id.widget_detalhe, "")
            }
            // Tocar em qualquer lugar do widget abre o Signalo
            val abrir = PendingIntent.getActivity(contexto, 0,
                Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_raiz, abrir)
            g.updateAppWidget(ids, v)
        }

        /** O arco de 270° do app (vermelho → verde), com a % no meio. Sem Wi‑Fi: só o trilho e um traço. */
        private fun medidor(fracao: Float?): Bitmap {
            val lado = 240
            val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val grossura = 26f
            val caixa = RectF(grossura / 2 + 4, grossura / 2 + 4, lado - grossura / 2 - 4, lado - grossura / 2 - 4)
            val traco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = grossura; strokeCap = Paint.Cap.ROUND
            }
            traco.color = Color.argb(45, 255, 255, 255)
            c.drawArc(caixa, 135f, 270f, false, traco)
            if (fracao != null && fracao > 0.005f) {
                val cores = intArrayOf(Vermelho.toArgb(), Laranja.toArgb(), Amarelo.toArgb(), Menta.toArgb(),
                    Verde.toArgb(), Verde.toArgb(), Vermelho.toArgb())
                val pos = floatArrayOf(0f, 0.19f, 0.38f, 0.56f, 0.75f, 0.85f, 1f)
                traco.color = Color.WHITE   // a transparência da cor da tinta também apagaria o degradê
                traco.shader = SweepGradient(lado / 2f, lado / 2f, cores, pos).apply {
                    setLocalMatrix(Matrix().apply { setRotate(135f, lado / 2f, lado / 2f) })
                }
                c.drawArc(caixa, 135f, 270f * fracao, false, traco)
            }
            val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 62f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val rotulo = if (fracao == null) "—" else "${(fracao * 100).toInt()}%"
            c.drawText(rotulo, lado / 2f, lado / 2f - (texto.descent() + texto.ascent()) / 2, texto)
            return bmp
        }
    }
}
