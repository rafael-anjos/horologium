package com.horologium.app.domain
import java.time.*

enum class TipoBatida { INICIO, SAIDA_ALMOCO, RETORNO, FIM }
data class Batida(val id: String, val dataJornada: LocalDate, val tipo: TipoBatida, val horario: LocalDateTime, val editada: Boolean = false)
data class EscalaDia(val diaSemana: DayOfWeek, val minutosMin: Int, val folga: Boolean)
/** D34: regra que valeu até [ate], inclusive. A atual fica em [Dados.escala] e na config. */
data class RegraEscala(val escala: EscalaDia, val ate: LocalDate, val toleranciaMin: Int)
data class Abono(val data: LocalDate, val motivo: String)
/** D37: conta como folga naquela data. */
data class Feriado(val data: LocalDate, val nome: String)
enum class TipoViolacao { ALMOCO_ACIMA, ALMOCO_ABAIXO, EXTRA_ACIMA }
data class ConfigViolacao(val tipo: TipoViolacao, val limiteMin: Int, val ativa: Boolean = true)
enum class PeriodoModo { ULTIMOS_30, CUSTOM }
enum class Tema { SISTEMA, CLARO, ESCURO }
enum class Paleta { LIMA, MARINHO, FLORESTA, OCEANO, VINHO, COBALTO }
data class ConfigApp(val periodoModo: PeriodoModo = PeriodoModo.ULTIMOS_30, val diaIni: Int = 21, val diaFim: Int = 20, val tema: Tema = Tema.SISTEMA, val paleta: Paleta = Paleta.LIMA, val toleranciaMin: Int = 0)
enum class TipoAviso { ALMOCO_ACIMA, ALMOCO_ABAIXO, EXTRA_ACIMA, HORA_FALTA, SEM_FINALIZAR }
data class AvisoLido(val tipo: TipoAviso, val dataJornada: LocalDate)
data class Dados(val escala: List<EscalaDia>, val batidas: List<Batida>, val abonos: List<Abono>,
                 val violacoes: List<ConfigViolacao>, val lidos: Set<AvisoLido>, val config: ConfigApp,
                 val escalaAnterior: List<RegraEscala> = emptyList(), val feriados: List<Feriado> = emptyList())

enum class EstadoDia { FUTURO, ANTES_DO_USO, HOJE, FOLGA, FERIADO, ABONO, SEM_LANCAMENTO, POSITIVO, NEGATIVO, ZERO }
data class ResumoDia(val data: LocalDate, val estado: EstadoDia, val situacao: EstadoDia, val batidas: List<Batida>, val trabalhadoMin: Int,
                     val metaMin: Int, val saldoMin: Int, val violacoes: List<TipoViolacao>, val semFinalizar: Boolean)
data class Periodo(val inicio: LocalDate, val fim: LocalDate)
data class ResumoPeriodo(val diasTrabalhados: Int, val saldoMin: Int, val violacoes: Int)
data class Aviso(val tipo: TipoAviso, val dataJornada: LocalDate, val minutos: Int, val lido: Boolean)
