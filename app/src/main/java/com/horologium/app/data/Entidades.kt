package com.horologium.app.data

import androidx.room.*
import com.horologium.app.domain.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

// Nomes de tabela/coluna iguais aos do Postgres (supabase/migrations/0001_init.sql), sem user_id. Enums: Room grava .name.

@Entity(tableName = "escala_dia")
data class EscalaDiaE(
    @PrimaryKey @ColumnInfo(name = "dia_semana") val diaSemana: Int, // ISO: 1 = segunda
    @ColumnInfo(name = "minutos_min") val minutosMin: Int,
    val folga: Boolean,
)

// D34: regra que valeu até `ate`, inclusive.
@Entity(tableName = "escala_anterior", primaryKeys = ["dia_semana", "ate"])
data class EscalaAnteriorE(
    @ColumnInfo(name = "dia_semana") val diaSemana: Int,
    val ate: LocalDate,
    @ColumnInfo(name = "minutos_min") val minutosMin: Int,
    val folga: Boolean,
    @ColumnInfo(name = "tolerancia_min") val toleranciaMin: Int,
)

@Entity(tableName = "batida", indices = [Index("data_jornada")])
data class BatidaE(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "data_jornada") val dataJornada: LocalDate,
    val tipo: TipoBatida,
    val horario: LocalDateTime,
    val editada: Boolean,
)

@Entity(tableName = "abono")
data class AbonoE(@PrimaryKey val data: LocalDate, val motivo: String)

// D37
@Entity(tableName = "feriado")
data class FeriadoE(@PrimaryKey val data: LocalDate, val nome: String)

@Entity(tableName = "config_violacao")
data class ConfigViolacaoE(@PrimaryKey val tipo: TipoViolacao, @ColumnInfo(name = "limite_min") val limiteMin: Int, val ativa: Boolean)

@Entity(tableName = "aviso_lido", primaryKeys = ["tipo", "data_jornada"])
data class AvisoLidoE(val tipo: TipoAviso, @ColumnInfo(name = "data_jornada") val dataJornada: LocalDate)

// Linha única; no Postgres a PK é user_id.
@Entity(tableName = "config_app")
data class ConfigAppE(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "periodo_modo") val periodoModo: PeriodoModo,
    @ColumnInfo(name = "dia_ini") val diaIni: Int,
    @ColumnInfo(name = "dia_fim") val diaFim: Int,
    val tema: Tema,
    val paleta: Paleta,
    @ColumnInfo(name = "tolerancia_min") val toleranciaMin: Int,
)

enum class OpSync { UPSERT, DELETE }

@Entity(tableName = "fila_sync")
data class FilaSync(@PrimaryKey(autoGenerate = true) val id: Long = 0, val tabela: String, val chave: String, val op: OpSync)

class Conversores {
    @TypeConverter fun data(s: String?): LocalDate? = s?.let(LocalDate::parse)
    @TypeConverter fun texto(d: LocalDate?): String? = d?.toString()
    @TypeConverter fun dataHora(s: String?): LocalDateTime? = s?.let(LocalDateTime::parse)
    @TypeConverter fun texto(d: LocalDateTime?): String? = d?.toString()
}

fun EscalaDiaE.toDomain() = EscalaDia(DayOfWeek.of(diaSemana), minutosMin, folga)
fun EscalaDia.toEntity() = EscalaDiaE(diaSemana.value, minutosMin, folga)
fun EscalaAnteriorE.toDomain() = RegraEscala(EscalaDia(DayOfWeek.of(diaSemana), minutosMin, folga), ate, toleranciaMin)
fun BatidaE.toDomain() = Batida(id, dataJornada, tipo, horario, editada)
fun Batida.toEntity() = BatidaE(id, dataJornada, tipo, horario, editada)
fun ConfigViolacaoE.toDomain() = ConfigViolacao(tipo, limiteMin, ativa)
fun ConfigAppE.toDomain() = ConfigApp(periodoModo, diaIni, diaFim, tema, paleta, toleranciaMin)
fun ConfigApp.toEntity() = ConfigAppE(periodoModo = periodoModo, diaIni = diaIni, diaFim = diaFim, tema = tema, paleta = paleta, toleranciaMin = toleranciaMin)
