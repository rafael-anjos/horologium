package com.horologium.app.data

import androidx.room.withTransaction
import com.horologium.app.domain.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

class HorologiumRepository(private val db: AppDatabase) {
    private val dao = db.dao()

    // shortcut: carrega todas as batidas (~1,5 mil/ano); paginar por período se passar de 5 anos
    val dados: Flow<Dados> =
        combine(dao.escala(), dao.batidas(), dao.abonos(), dao.violacoes(), dao.lidos()) { e, b, a, v, l ->
            Dados(e.map { it.toDomain() }, b.map { it.toDomain() }, a.map { Abono(it.data, it.motivo) },
                v.map { it.toDomain() }, l.map { AvisoLido(it.tipo, it.dataJornada) }.toSet(), ConfigApp())
        }.combine(dao.config()) { d, c -> d.copy(config = c?.toDomain() ?: ConfigApp()) }
            .combine(dao.escalaAnterior()) { d, r -> d.copy(escalaAnterior = r.map { it.toDomain() }) }
            .combine(dao.feriados()) { d, f -> d.copy(feriados = f.map { Feriado(it.data, it.nome) }) }

    suspend fun baterPonto(tipo: TipoBatida, agora: LocalDateTime = LocalDateTime.now()): Batida = db.withTransaction {
        // D38: início é sempre no dia do toque ("Iniciar novo dia"); as outras seguem a jornada em andamento.
        val data = if (tipo == TipoBatida.INICIO) agora.toLocalDate() else jornadaEm(agora)
        require(tipo in proximasBatidas(dao.batidasDoDia(data).map { it.toDomain() })) { "Essa batida não é a próxima do dia" }
        gravar(Batida(UUID.randomUUID().toString(), data, tipo, agora))
    }

    suspend fun lancarBatida(data: LocalDate, tipo: TipoBatida, horario: LocalDateTime) {
        db.withTransaction { gravar(Batida(UUID.randomUUID().toString(), data, tipo, horario, editada = true)) }
    }

    suspend fun corrigirBatida(id: String, horario: LocalDateTime) {
        db.withTransaction { gravar(buscar(id).copy(horario = horario, editada = true)) }
    }

    suspend fun excluirBatida(id: String) = db.withTransaction {
        val b = buscar(id)
        // Dia já inválido (ex.: união na restauração do T7) pode ser limpo mesmo que continue inválido.
        if (sequenciaValida(dao.batidasDoDia(b.dataJornada).map { it.toDomain() })) validarDia(b.dataJornada, semId = id)
        dao.excluirBatida(id)
        dao.enfileirar(FilaSync(tabela = "batida", chave = id, op = OpSync.DELETE))
    }

    suspend fun abonar(data: LocalDate, motivo: String) = db.withTransaction {
        require(motivo.isNotBlank()) { "Informe o motivo do abono" }
        dao.upsert(AbonoE(data, motivo))
        dao.enfileirar(FilaSync(tabela = "abono", chave = data.toString(), op = OpSync.UPSERT))
    }

    suspend fun removerAbono(data: LocalDate) = db.withTransaction {
        dao.excluirAbono(data)
        dao.enfileirar(FilaSync(tabela = "abono", chave = data.toString(), op = OpSync.DELETE))
    }

    /** D37: um por data; gravar de novo a mesma data troca o nome. */
    suspend fun salvarFeriado(f: Feriado) = db.withTransaction {
        require(f.nome.isNotBlank()) { "Informe o nome do feriado" }
        require(f.nome.length <= 60) { "O nome do feriado deve ter até 60 caracteres" }
        dao.upsert(FeriadoE(f.data, f.nome))
        dao.enfileirar(FilaSync(tabela = "feriado", chave = f.data.toString(), op = OpSync.UPSERT))
    }

    /** D37: "Adicionar nacionais" grava tudo ou nada e não troca o nome de uma data já gravada. Devolve quantos entraram. */
    // shortcut: a fila envia upsert, que troca o nome gravado em outro aparelho e ainda não puxado; enviar ignorando repetidos se isso incomodar.
    suspend fun adicionarFeriados(novos: List<Feriado>) = db.withTransaction {
        novos.filter { dao.inserirSeNovo(FeriadoE(it.data, it.nome)) != -1L }
            .onEach { dao.enfileirar(FilaSync(tabela = "feriado", chave = it.data.toString(), op = OpSync.UPSERT)) }.size
    }

    suspend fun removerFeriado(data: LocalDate) = db.withTransaction {
        dao.excluirFeriado(data)
        dao.enfileirar(FilaSync(tabela = "feriado", chave = data.toString(), op = OpSync.DELETE))
    }

    suspend fun salvarEscala(dia: EscalaDia, agora: LocalDateTime = LocalDateTime.now()) = db.withTransaction {
        require(dia.minutosMin in 0..1440) { "Minutos devem ficar entre 0 e 1440" }
        guardarRegras(listOf(dia.diaSemana.value), jornadaEm(agora))
        dao.upsert(dia.toEntity())
        dao.enfileirar(FilaSync(tabela = "escala_dia", chave = dia.diaSemana.value.toString(), op = OpSync.UPSERT))
    }

    suspend fun salvarViolacao(c: ConfigViolacao) = db.withTransaction {
        require(c.limiteMin in 0..1440) { "Limite deve ficar entre 0 e 1440 minutos" }
        dao.upsert(ConfigViolacaoE(c.tipo, c.limiteMin, c.ativa))
        dao.enfileirar(FilaSync(tabela = "config_violacao", chave = c.tipo.name, op = OpSync.UPSERT))
    }

    suspend fun salvarConfig(c: ConfigApp, agora: LocalDateTime = LocalDateTime.now()) = db.withTransaction {
        require(c.diaIni in 1..31 && c.diaFim in 1..31) { "Dia do período deve ficar entre 1 e 31" }
        require(c.toleranciaMin in 0..60) { "Tolerância deve ficar entre 0 e 60 minutos" }
        if (c.toleranciaMin != toleranciaAtual()) guardarRegras((1..7).toList(), jornadaEm(agora))
        dao.upsert(c.toEntity())
        dao.enfileirar(FilaSync(tabela = "config_app", chave = "1", op = OpSync.UPSERT))
    }

    suspend fun marcarLidos(avisos: List<AvisoLido>) = db.withTransaction {
        avisos.forEach {
            dao.upsert(AvisoLidoE(it.tipo, it.dataJornada))
            dao.enfileirar(FilaSync(tabela = "aviso_lido", chave = "${it.tipo.name}|${it.dataJornada}", op = OpSync.UPSERT))
        }
    }

    private suspend fun jornadaEm(agora: LocalDateTime) =
        jornadaAtual(agora, agora.toLocalDate().let { dao.batidasDoDia(it.minusDays(1)) + dao.batidasDoDia(it) }.map { it.toDomain() })

    private suspend fun toleranciaAtual() = dao.configApp()?.toleranciaMin ?: 0

    /** D34: antes de mudar a escala ou a tolerância, guarda a regra atual para os dias já realizados. Só a primeira mudança do dia guarda. */
    private suspend fun guardarRegras(dias: List<Int>, hoje: LocalDate) {
        val ate = if (dao.batidasDoDia(hoje).any { it.tipo == TipoBatida.FIM }) hoje else hoje.minusDays(1)
        if (!dao.temUsoAte(ate)) return
        val tolerancia = toleranciaAtual()
        dias.mapNotNull { dao.escalaDia(it) }.forEach {
            if (dao.inserirSeNovo(EscalaAnteriorE(it.diaSemana, ate, it.minutosMin, it.folga, tolerancia)) != -1L)
                dao.enfileirar(FilaSync(tabela = "escala_anterior", chave = "${it.diaSemana}|$ate", op = OpSync.UPSERT))
        }
    }

    private suspend fun buscar(id: String) = requireNotNull(dao.batida(id)) { "Batida não encontrada" }.toDomain()

    // Valida as batidas do dia como ficariam após a mudança (sem `semId`, mais `com`).
    private suspend fun validarDia(data: LocalDate, semId: String, com: Batida? = null) {
        val dia = dao.batidasDoDia(data).map { it.toDomain() }.filter { it.id != semId } + listOfNotNull(com)
        require(sequenciaValida(dia)) { "Ordem de batidas inválida para este dia" }
    }

    // Segundos inteiros: o Postgres guarda microssegundos e a restauração voltaria diferente.
    private suspend fun gravar(nova: Batida): Batida {
        val b = nova.copy(horario = nova.horario.truncatedTo(ChronoUnit.SECONDS))
        // D38: o limite de 16 h e a jornada vizinha só contam ao lançar ou corrigir.
        if (b.editada) erroAoLancar(b, (-1L..1L).flatMap { dao.batidasDoDia(b.dataJornada.plusDays(it)) }.map { it.toDomain() })?.let { throw IllegalArgumentException(it) }
        else validarDia(b.dataJornada, semId = b.id, com = b)
        dao.upsert(b.toEntity())
        dao.enfileirar(FilaSync(tabela = "batida", chave = b.id, op = OpSync.UPSERT))
        return b
    }
}
