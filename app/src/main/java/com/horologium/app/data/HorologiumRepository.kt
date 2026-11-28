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

    suspend fun baterPonto(tipo: TipoBatida, agora: LocalDateTime = LocalDateTime.now()): Batida = db.withTransaction {
        val data = agora.toLocalDate() // shortcut: D11, jornada que cruza meia-noite só por lançamento retroativo; usar a jornada aberta mais recente se houver turno noturno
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

    suspend fun salvarEscala(dia: EscalaDia) = db.withTransaction {
        require(dia.minutosMin in 0..1440) { "Minutos devem ficar entre 0 e 1440" }
        dao.upsert(dia.toEntity())
        dao.enfileirar(FilaSync(tabela = "escala_dia", chave = dia.diaSemana.value.toString(), op = OpSync.UPSERT))
    }

    suspend fun salvarViolacao(c: ConfigViolacao) = db.withTransaction {
        require(c.limiteMin in 0..1440) { "Limite deve ficar entre 0 e 1440 minutos" }
        dao.upsert(ConfigViolacaoE(c.tipo, c.limiteMin, c.ativa))
        dao.enfileirar(FilaSync(tabela = "config_violacao", chave = c.tipo.name, op = OpSync.UPSERT))
    }

    suspend fun salvarConfig(c: ConfigApp) = db.withTransaction {
        require(c.diaIni in 1..31 && c.diaFim in 1..31) { "Dia do período deve ficar entre 1 e 31" }
        dao.upsert(c.toEntity())
        dao.enfileirar(FilaSync(tabela = "config_app", chave = "1", op = OpSync.UPSERT))
    }

    suspend fun marcarLidos(avisos: List<AvisoLido>) = db.withTransaction {
        avisos.forEach {
            dao.upsert(AvisoLidoE(it.tipo, it.dataJornada))
            dao.enfileirar(FilaSync(tabela = "aviso_lido", chave = "${it.tipo.name}|${it.dataJornada}", op = OpSync.UPSERT))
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
        validarDia(b.dataJornada, semId = b.id, com = b)
        dao.upsert(b.toEntity())
        dao.enfileirar(FilaSync(tabela = "batida", chave = b.id, op = OpSync.UPSERT))
        return b
    }
}
