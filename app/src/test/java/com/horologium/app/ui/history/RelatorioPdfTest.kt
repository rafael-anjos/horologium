package com.horologium.app.ui.history

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.domain.Abono
import com.horologium.app.domain.ConfigApp
import com.horologium.app.domain.Dados
import com.horologium.app.domain.Periodo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RelatorioPdfTest {
    private val ano = Periodo(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
    private val motivo = "atestado médico entregue ao setor de pessoal ".repeat(4).trim() + "\nsegunda linha"
    private val dados = Dados(emptyList(), emptyList(), listOf(Abono(ano.inicio, motivo)), emptyList(), emptySet(), ConfigApp())

    // O Robolectric não implementa PdfDocument; o teste desenha as páginas em telas que anotam o texto.
    @Test fun umAno_maisDeUmaPagina_semLinhaPerdida() {
        val paginas = mutableListOf<MutableList<Pair<String, Float>>>()
        desenharRelatorio(ano, ano.fim, dados) {
            val textos = mutableListOf<Pair<String, Float>>().also(paginas::add)
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) { textos.add(text to y) }
                override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) = Unit
            }
        }
        assertTrue(paginas.size > 1)
        assertTrue(paginas.all { p -> p.any { it.first == "Saída almoço" } }) // cabeçalho em cada página
        assertTrue(paginas.flatten().all { it.second < 842 - 20 }) // nada desenhado fora da folha
        val desenhado = paginas.flatten().map { it.first }
        val data = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        assertEquals(
            generateSequence(ano.inicio) { it.plusDays(1) }.takeWhile { it <= ano.fim }.map { it.format(data) }.toList(),
            desenhado.filter { Regex("\\d{2}/\\d{2}/\\d{4}").matches(it) },
        )
        assertEquals(1, desenhado.count { it == "Total" })
        // as partes do motivo comprido aparecem todas, em ordem
        val palavras = motivo.split(Regex("\\s+"))
        val doMotivo = desenhado.filter { t -> t.isNotEmpty() && t.split(' ').all { it in palavras } }
        assertEquals(palavras, doMotivo.flatMap { it.split(' ') })
    }

    @Test fun salvar_uriInvalidaOuErroNaEscrita_falhaSemLancarExcecao() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        assertFalse(salvar(resolver, Uri.parse("file:///pasta/que/nao/existe/relatorio.csv")) { it.write(1) })
        assertFalse(salvar(resolver, Uri.parse("content://provedor.inexistente/doc/1")) { throw IOException("disco cheio") })
    }
}
