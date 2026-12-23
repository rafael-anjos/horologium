package com.horologium.app.ui.history

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.domain.Abono
import com.horologium.app.domain.Batida
import com.horologium.app.domain.ConfigApp
import com.horologium.app.domain.Dados
import com.horologium.app.domain.Periodo
import com.horologium.app.domain.TipoBatida
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileNotFoundException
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

    /** D38: "06:00 (+1)" cabe na coluna sem encostar na seguinte. */
    @Test fun horaDoDiaSeguinte_cabeNaColuna() {
        val dia = ano.inicio
        val horas = listOf(dia.atTime(20, 0)) + listOf(0, 4, 8).map { dia.plusDays(1).atTime(it, 0) }
        val batidas = TipoBatida.entries.zip(horas) { t, h -> Batida(t.name, dia, t, h) }
        val linhas = mutableListOf<MutableList<Triple<String, Float, Float>>>()
        desenharRelatorio(Periodo(dia, dia), dia.plusDays(2), dados.copy(batidas = batidas)) {
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    if (linhas.lastOrNull()?.last()?.let { it.second < x } != true) linhas += mutableListOf<Triple<String, Float, Float>>()
                    linhas.last() += Triple(text, x, x + paint.measureText(text))
                }
                override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) = Unit
            }
        }
        assertEquals(3, linhas.flatten().count { it.first.endsWith(" (+1)") })
        linhas.forEach { l -> l.zipWithNext { a, b -> assertTrue("${a.first} encosta em ${b.first}", a.third + 1f < b.second) } }
    }

    @Test fun salvar_uriInvalidaOuErroNaEscrita_falhaSemLancarExcecao() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        assertFalse(salvar(resolver, Uri.parse("file:///pasta/que/nao/existe/relatorio.csv")) { it.write(1) })
        assertFalse(salvar(resolver, Uri.parse("content://provedor.inexistente/doc/1")) { throw IOException("disco cheio") })
    }

    /** Abriu ("wt" já esvaziou o arquivo) e falhou: apaga. Não abriu: pode ser um arquivo antigo intacto, fica. */
    @Test fun salvar_soApagaODocumentoQueChegouAAbrir() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        val provedor = Robolectric.buildContentProvider(Documentos::class.java).create("documentos").get()
        val uri = DocumentsContract.buildDocumentUri("documentos", "1")
        provedor.abre = false
        assertFalse(salvar(resolver, uri) { it.write(1) })
        assertEquals(emptyList<String>(), provedor.chamadas)
        provedor.abre = true
        assertFalse(salvar(resolver, uri) { throw IOException("disco cheio") })
        assertEquals(listOf("android:deleteDocument"), provedor.chamadas)
    }

    class Documentos : ContentProvider() {
        var abre = true
        val chamadas = mutableListOf<String>()
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            if (abre) ParcelFileDescriptor.open(File.createTempFile("relatorio", null), ParcelFileDescriptor.MODE_READ_WRITE) else throw FileNotFoundException()
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle { chamadas += method; return Bundle() }
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }
}
