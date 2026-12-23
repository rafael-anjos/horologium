package com.horologium.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.horologium.app.HorologiumApplication
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime

class HorologiumViewModel(private val repo: HorologiumRepository) : ViewModel() {
    val dados: StateFlow<Dados?> = repo.dados.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _mensagem = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val mensagem: SharedFlow<String> = _mensagem

    private fun rodar(bloco: suspend () -> Unit) {
        viewModelScope.launch {
            try { bloco() } catch (e: IllegalArgumentException) { _mensagem.emit(e.message ?: "Não foi possível salvar") }
        }
    }

    /** D36: grava no escopo do ViewModel, para girar a tela não cancelar nem perder o aviso. [gravar] devolve false se falhar. */
    fun exportar(gravar: () -> Boolean) {
        viewModelScope.launch { if (!withContext(Dispatchers.IO) { gravar() }) _mensagem.emit("Não foi possível salvar o arquivo.") }
    }

    private var batendo = false

    /** [aoBater] recebe a batida gravada (para o "Desfazer" via [excluirBatida]). Toque durante a gravação é ignorado, como `gravando` na web. */
    fun baterPonto(tipo: TipoBatida, aoBater: (Batida) -> Unit = {}) {
        if (batendo) return
        batendo = true
        rodar {
            try {
                val b = repo.baterPonto(tipo)
                // Até a tela trocar o botão, outro toque ainda seria repetido. O limite evita travar o ponto se a batida sumir antes (Sair).
                withTimeoutOrNull(2_000) { dados.first { d -> d?.batidas.orEmpty().any { it.id == b.id } } }
                aoBater(b)
            } finally { batendo = false }
        }
    }
    fun lancarBatida(data: LocalDate, tipo: TipoBatida, horario: LocalDateTime) = rodar { repo.lancarBatida(data, tipo, horario) }
    fun corrigirBatida(id: String, horario: LocalDateTime) = rodar { repo.corrigirBatida(id, horario) }
    fun excluirBatida(id: String) = rodar { repo.excluirBatida(id) }
    fun abonar(data: LocalDate, motivo: String) = rodar { repo.abonar(data, motivo) }
    fun removerAbono(data: LocalDate) = rodar { repo.removerAbono(data) }
    fun salvarFeriado(f: Feriado) = rodar {
        repo.salvarFeriado(f)
        _mensagem.emit("Feriado de ${"%02d/%02d".format(f.data.dayOfMonth, f.data.monthValue)} salvo")
    }
    fun adicionarFeriados(novos: List<Feriado>) = rodar {
        val n = repo.adicionarFeriados(novos)
        _mensagem.emit(if (n == 1) "1 feriado adicionado" else "$n feriados adicionados")
    }
    fun removerFeriado(data: LocalDate) = rodar { repo.removerFeriado(data) }
    fun salvarEscala(dia: EscalaDia) = rodar { repo.salvarEscala(dia) }
    fun salvarViolacao(c: ConfigViolacao) = rodar { repo.salvarViolacao(c) }
    fun salvarConfig(c: ConfigApp) = rodar { repo.salvarConfig(c) }
    fun marcarLidos(avisos: List<AvisoLido>) = rodar { repo.marcarLidos(avisos) }

    companion object {
        val Factory = viewModelFactory {
            initializer { HorologiumViewModel((this[APPLICATION_KEY] as HorologiumApplication).repo) }
        }
    }
}
