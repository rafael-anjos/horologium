package com.horologium.app.ui.history

import android.content.ContentResolver
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import com.horologium.app.domain.Dados
import com.horologium.app.domain.Periodo
import com.horologium.app.domain.ResumoPeriodo
import com.horologium.app.domain.relatorio
import com.horologium.app.ui.sg
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal fun textosResumo(r: ResumoPeriodo) = listOf(
    if (r.diasTrabalhados == 1) "1 dia trabalhado" else "${r.diasTrabalhados} dias trabalhados",
    "${sg(r.saldoMin)} de saldo",
    if (r.violacoes == 1) "1 violação" else "${r.violacoes} violações",
)

// A4 em pontos; a última coluna (motivo) fica com o que sobra da largura.
private const val LARGURA = 595
private const val ALTURA = 842
private const val MARGEM = 28f
private const val ENTRELINHA = 11f
private const val POR_PAGINA = 64
private val COLUNAS = floatArrayOf(48f, 56f, 28f, 52f, 34f, 28f, 44f, 28f, 32f, 66f)
private val LARGURA_MOTIVO = LARGURA - 2 * MARGEM - COLUNAS.sum()

private fun fonte(tamanho: Float, negrito: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = tamanho
    if (negrito) typeface = Typeface.DEFAULT_BOLD
}

private fun quebrar(texto: String, p: Paint): List<String> = texto.lines().flatMap { linha ->
    buildList {
        var resto = linha
        while (true) {
            val cabe = p.breakText(resto, true, LARGURA_MOTIVO, null)
            if (cabe >= resto.length) break
            val corte = resto.lastIndexOf(' ', cabe).takeIf { it > 0 } ?: cabe.coerceAtLeast(1)
            add(resto.take(corte))
            resto = resto.drop(corte).trimStart()
        }
        add(resto)
    }
}

/** Linhas impressas por página, sem o cabeçalho: motivo comprido continua nas linhas de baixo. */
internal fun paginasPdf(linhas: List<List<String>>): List<List<List<String>>> {
    val p = fonte(7f)
    return linhas.drop(1).flatMap { l ->
        quebrar(l.last(), p).mapIndexed { i, parte -> (if (i == 0) l.dropLast(1) else List(COLUNAS.size) { "" }) + parte }
    }.chunked(POR_PAGINA)
}

/** D36: A4 preto no branco, cabeçalho em cada página; [novaPagina] devolve a tela de cada uma. */
internal fun desenharRelatorio(periodo: Periodo, hoje: LocalDate, d: Dados, novaPagina: (numero: Int) -> Canvas) {
    val r = relatorio(periodo, hoje, d)
    val data = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    val normal = fonte(7f)
    val negrito = fonte(7f, true)
    paginasPdf(r.linhas).forEachIndexed { n, linhas ->
        val tela = novaPagina(n + 1)
        var y = MARGEM + 16f
        if (n == 0) {
            tela.drawText("Relatório de ponto", MARGEM, y, fonte(16f, true))
            tela.drawText("${periodo.inicio.format(data)} a ${periodo.fim.format(data)}", MARGEM, y + 16f, fonte(9f))
            tela.drawText(textosResumo(r.resumo).joinToString(" · "), MARGEM, y + 28f, fonte(9f))
            y += 48f
        }
        fun escrever(celulas: List<String>, p: Paint) {
            var x = MARGEM
            celulas.forEachIndexed { i, t ->
                tela.drawText(t, x, y, p)
                x += COLUNAS.getOrElse(i) { 0f }
            }
        }
        escrever(r.linhas.first(), negrito)
        tela.drawLine(MARGEM, y + 3f, LARGURA - MARGEM, y + 3f, normal)
        linhas.forEach { y += ENTRELINHA; escrever(it, normal) }
    }
}

internal fun escreverPdf(periodo: Periodo, hoje: LocalDate, d: Dados, saida: OutputStream) {
    val doc = PdfDocument()
    try {
        var pagina: PdfDocument.Page? = null
        desenharRelatorio(periodo, hoje, d) { n ->
            pagina?.let(doc::finishPage)
            doc.startPage(PdfDocument.PageInfo.Builder(LARGURA, ALTURA, n).create()).also { pagina = it }.canvas
        }
        pagina?.let(doc::finishPage)
        doc.writeTo(saida)
    } finally {
        doc.close()
    }
}

/** false se o arquivo não pôde ser gravado; o que ficou pela metade é apagado. Chamar fora da thread principal. */
internal fun salvar(resolver: ContentResolver, uri: Uri, escrever: (OutputStream) -> Unit): Boolean {
    var abriu = false // sem abrir, pode ser um arquivo antigo ainda intacto que a pessoa escolheu sobrescrever
    val gravou = runCatching { resolver.openOutputStream(uri, "wt")!!.also { abriu = true }.use(escrever) }.isSuccess
    if (!gravou && abriu) runCatching { DocumentsContract.deleteDocument(resolver, uri) } // nem todo provedor deixa apagar
    return gravou
}
