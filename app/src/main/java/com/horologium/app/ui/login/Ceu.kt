package com.horologium.app.ui.login

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.horologium.app.ui.faseInfinita
import com.horologium.app.ui.theme.Horologium
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** D32: as mesmas 6 estrelas da constelação do Relógio viram relógio, chave ou carta. Quadro de 100×100; a estrela 0 é a principal. Espelha web/ceu.js. */
internal enum class Forma(val centro: Offset, val raio: Float, val p: List<Offset>) {
    RELOGIO(Offset(50f, 50f), 36f, listOf(Offset(50f, 14f), Offset(50f, 50f), Offset(45.4f, 55f), Offset(40f, 57.6f), Offset(32.8f, 58.3f), Offset(27.5f, 63f))),
    CHAVE(Offset(35.9f, 35.9f), 15f, listOf(Offset(62.7f, 82.5f), Offset(72.6f, 72.6f), Offset(62.7f, 62.7f), Offset(54.9f, 70.5f), Offset(62.7f, 62.7f), Offset(46.5f, 46.5f))),
    CARTA(Offset(50f, 50f), 42f, listOf(Offset(50f, 55f), Offset(78f, 34f), Offset(78f, 68f), Offset(22f, 68f), Offset(22f, 34f), Offset(50f, 55f))),
}

internal const val ESTRELAS = 6

/** Pontos da linha com [n] estrelas acesas; a fração avança até a próxima. */
internal fun trilha(p: List<Offset>, n: Float): List<Offset> {
    val k = n.toInt().coerceAtMost(p.size)
    return p.take(k) + if (k > 0 && k < p.size && n > k) listOf(lerp(p[k - 1], p[k], n - k)) else emptyList()
}

private val Estrela = Path().apply {
    moveTo(0f, -1f)
    quadraticTo(.16f, -.16f, 1f, 0f); quadraticTo(.16f, .16f, 0f, 1f)
    quadraticTo(-.16f, .16f, -1f, 0f); quadraticTo(-.16f, -.16f, 0f, -1f)
    close()
}

/** Estrela de quatro pontas; [contorno] recorta o que passa por baixo dela. */
internal fun DrawScope.estrela(centro: Offset, raio: Float, cor: Color, contorno: Color? = null) {
    if (raio > 0f) withTransform({ translate(centro.x, centro.y); scale(raio, raio, Offset.Zero) }) {
        contorno?.let { drawPath(Estrela, it, style = Stroke(.3f)) }
        drawPath(Estrela, cor)
    }
}

/** Decorativo: o título da tela já diz o que está acontecendo. */
@Composable
internal fun Ceu(forma: Forma, acesas: Int, correndo: Boolean, modifier: Modifier) {
    val c = Horologium.colors
    val pontos = List(ESTRELAS) { animateOffsetAsState(forma.p[it], tween(800), label = "estrela$it") }
    val centro by animateOffsetAsState(forma.centro, tween(800), label = "centro")
    val raio by animateFloatAsState(forma.raio, tween(800), label = "raio")
    val luz = remember { Animatable(0f) }
    LaunchedEffect(acesas) { luz.animateTo(acesas.toFloat(), tween(if (luz.value == 0f && acesas == ESTRELAS) 1_600 else 600, easing = FastOutSlowInEasing)) }
    val noite = faseInfinita(240_000)
    val volta = if (correndo) faseInfinita(1_300) else null // o relógio corre enquanto a rede responde
    Canvas(modifier) {
        val lado = size.height * .62f
        withTransform({ translate((size.width - lado) / 2, size.height * .42f - lado / 2); scale(lado / 100, lado / 100, Offset.Zero) }) {
            val meio = Offset(50f, 50f)
            rotate(noite.value * 360, meio) {
                for (k in 0 until 90) { // ângulo áureo: espalha sem sorteio e sem formar linhas
                    val a = k * 2.39996f
                    val d = 44 + k * 2.2f
                    drawCircle(c.onhero, .35f + (k * 7 % 5) * .13f, meio + Offset(cos(a), sin(a)) * d, alpha = .25f + (k * 3 % 4) * .15f)
                }
            }
            rotate((volta?.value ?: 0f) * 360, meio) {
                val p = pontos.map { it.value }
                val n = luz.value
                val quadro = centro - Offset(raio, raio)
                drawCircle(c.onhero, raio, centro, alpha = .28f, style = Stroke(.8f))
                drawArc(c.onhero, -90f, 360f * n / ESTRELAS, false, quadro, Size(raio * 2, raio * 2), style = Stroke(2.6f, cap = StrokeCap.Round))
                p.forEach { drawCircle(c.onhero, 1.3f, it, alpha = .55f) }
                fun tamanho(k: Int): Float {
                    val brilho = (n - k).coerceIn(0f, 1f)
                    return (if (k == 0) 13f else 4.6f) * (brilho + sin(brilho * PI.toFloat()) * .6f) // passa do tamanho e volta
                }
                estrela(p[0], tamanho(0), c.hacc, c.hero) // antes da linha: o contorno dela corta só o aro
                val linha = Path().apply { trilha(p, n).forEachIndexed { k, o -> if (k == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                drawPath(linha, c.hacc, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (k in 1 until ESTRELAS) estrela(p[k], tamanho(k), c.hacc)
            }
        }
    }
}
