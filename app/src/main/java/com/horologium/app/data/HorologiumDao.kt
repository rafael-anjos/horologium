package com.horologium.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface HorologiumDao {
    @Query("SELECT * FROM escala_dia ORDER BY dia_semana") fun escala(): Flow<List<EscalaDiaE>>
    @Query("SELECT * FROM escala_anterior") fun escalaAnterior(): Flow<List<EscalaAnteriorE>>
    @Query("SELECT * FROM batida ORDER BY horario") fun batidas(): Flow<List<BatidaE>>
    @Query("SELECT * FROM abono ORDER BY data") fun abonos(): Flow<List<AbonoE>>
    @Query("SELECT * FROM feriado ORDER BY data") fun feriados(): Flow<List<FeriadoE>>
    @Query("SELECT * FROM config_violacao") fun violacoes(): Flow<List<ConfigViolacaoE>>
    @Query("SELECT * FROM aviso_lido") fun lidos(): Flow<List<AvisoLidoE>>
    @Query("SELECT * FROM config_app WHERE id = 1") fun config(): Flow<ConfigAppE?>

    @Query("SELECT * FROM batida WHERE data_jornada = :data") suspend fun batidasDoDia(data: LocalDate): List<BatidaE>
    @Query("SELECT * FROM batida WHERE id = :id") suspend fun batida(id: String): BatidaE?
    @Query("DELETE FROM batida WHERE id = :id") suspend fun excluirBatida(id: String)
    @Query("DELETE FROM abono WHERE data = :data") suspend fun excluirAbono(data: LocalDate)
    @Query("DELETE FROM feriado WHERE data = :data") suspend fun excluirFeriado(data: LocalDate)

    @Upsert suspend fun upsert(e: EscalaDiaE)
    @Upsert suspend fun upsert(e: EscalaAnteriorE)
    @Upsert suspend fun upsert(b: BatidaE)
    @Upsert suspend fun upsert(a: AbonoE)
    @Upsert suspend fun upsert(f: FeriadoE)
    @Upsert suspend fun upsert(v: ConfigViolacaoE)
    @Upsert suspend fun upsert(l: AvisoLidoE)
    @Upsert suspend fun upsert(c: ConfigAppE)

    // D34: há dia realizado até [ate]? E a regra já guardada naquele dia não é trocada (devolve -1).
    @Query("SELECT EXISTS(SELECT 1 FROM batida WHERE data_jornada <= :ate) OR EXISTS(SELECT 1 FROM abono WHERE data <= :ate)") suspend fun temUsoAte(ate: LocalDate): Boolean
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirSeNovo(e: EscalaAnteriorE): Long

    @Insert suspend fun enfileirar(f: FilaSync)
    @Query("SELECT * FROM fila_sync ORDER BY id") suspend fun fila(): List<FilaSync>

    // Sync (T7): leitura por chave da fila, união na restauração, fila.
    @Query("SELECT * FROM escala_dia WHERE dia_semana = :dia") suspend fun escalaDia(dia: Int): EscalaDiaE?
    @Query("SELECT * FROM escala_anterior WHERE dia_semana = :dia AND ate = :ate") suspend fun escalaAnterior(dia: Int, ate: LocalDate): EscalaAnteriorE?
    @Query("SELECT * FROM abono WHERE data = :data") suspend fun abono(data: LocalDate): AbonoE?
    @Query("SELECT * FROM feriado WHERE data = :data") suspend fun feriado(data: LocalDate): FeriadoE?
    @Query("SELECT * FROM config_violacao WHERE tipo = :tipo") suspend fun violacao(tipo: String): ConfigViolacaoE?
    @Query("SELECT * FROM aviso_lido WHERE tipo = :tipo AND data_jornada = :data") suspend fun lido(tipo: String, data: LocalDate): AvisoLidoE?
    @Query("SELECT * FROM config_app WHERE id = 1") suspend fun configApp(): ConfigAppE?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirSeNovo(b: BatidaE)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirSeNovo(a: AbonoE)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirSeNovo(f: FeriadoE): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirSeNovo(l: AvisoLidoE)
    // Puxar (D18): chaves locais para apagar o que a web apagou.
    @Query("SELECT id FROM batida") suspend fun idsBatidas(): List<String>
    @Query("SELECT data FROM abono") suspend fun datasAbonos(): List<LocalDate>
    @Query("SELECT data FROM feriado") suspend fun datasFeriados(): List<LocalDate>
    @Query("SELECT * FROM aviso_lido") suspend fun todosLidos(): List<AvisoLidoE>
    @Delete suspend fun excluir(l: AvisoLidoE)
    @Query("DELETE FROM fila_sync WHERE id = :id") suspend fun removerDaFila(id: Long)
    @Query("DELETE FROM fila_sync") suspend fun limparFila()
    @Query("SELECT COUNT(*) FROM fila_sync") fun tamanhoFila(): Flow<Int>
    @Query(
        "INSERT INTO fila_sync (tabela, chave, op) " +
            "SELECT 'escala_dia', CAST(dia_semana AS TEXT), 'UPSERT' FROM escala_dia " +
            "UNION ALL SELECT 'escala_anterior', dia_semana || '|' || ate, 'UPSERT' FROM escala_anterior " +
            "UNION ALL SELECT 'batida', id, 'UPSERT' FROM batida " +
            "UNION ALL SELECT 'abono', data, 'UPSERT' FROM abono " +
            "UNION ALL SELECT 'feriado', data, 'UPSERT' FROM feriado " +
            "UNION ALL SELECT 'config_violacao', tipo, 'UPSERT' FROM config_violacao " +
            "UNION ALL SELECT 'aviso_lido', tipo || '|' || data_jornada, 'UPSERT' FROM aviso_lido " +
            "UNION ALL SELECT 'config_app', '1', 'UPSERT' FROM config_app"
    ) suspend fun enfileirarTudo()
}
