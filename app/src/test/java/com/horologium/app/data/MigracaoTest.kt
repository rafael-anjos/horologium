package com.horologium.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.domain.ConfigApp
import com.horologium.app.domain.Feriado
import com.horologium.app.domain.Paleta
import com.horologium.app.domain.PeriodoModo
import com.horologium.app.domain.Tema
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class MigracaoTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val nome = "migracao.db"

    @After fun apaga() { ctx.deleteDatabase(nome) }

    @Test fun v1ParaV4GanhaPaletaToleranciaEFeriadosEMantemDados() = runTest {
        // Sem schema exportado: cria o atual pelo Room e rebaixa à forma v1 (config_app sem paleta nem tolerância, sem escala_anterior nem feriado) com dados de quem já usa o app.
        Room.databaseBuilder(ctx, AppDatabase::class.java, nome).addCallback(AppDatabase.seed).build().apply { openHelper.writableDatabase; close() }
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(nome).path, null, SQLiteDatabase.OPEN_READWRITE).use { v1 ->
            v1.execSQL("DROP TABLE feriado")
            v1.execSQL("DROP TABLE escala_anterior")
            v1.execSQL("DROP TABLE config_app")
            v1.execSQL("CREATE TABLE config_app (id INTEGER NOT NULL, periodo_modo TEXT NOT NULL, dia_ini INTEGER NOT NULL, dia_fim INTEGER NOT NULL, tema TEXT NOT NULL, PRIMARY KEY(id))")
            v1.execSQL("INSERT INTO config_app (id, periodo_modo, dia_ini, dia_fim, tema) VALUES (1,'CUSTOM',5,4,'ESCURO')")
            v1.execSQL("INSERT INTO batida (id, data_jornada, tipo, horario, editada) VALUES ('b1','2026-11-23','INICIO','2026-11-23T08:00',0)")
            v1.version = 1
        }

        // O Room valida o schema migrado contra as entidades: coluna errada ou faltando derruba aqui.
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, nome).addMigrations(AppDatabase.MIGRACAO_1_2, AppDatabase.MIGRACAO_2_3, AppDatabase.MIGRACAO_3_4).build()
        try {
            val d = HorologiumRepository(db).dados.first()
            assertEquals(ConfigApp(PeriodoModo.CUSTOM, 5, 4, Tema.ESCURO, Paleta.LIMA), d.config)
            assertTrue(d.escalaAnterior.isEmpty() && d.feriados.isEmpty())
            assertEquals(listOf("b1"), d.batidas.map { it.id })
        } finally {
            db.close()
        }
    }

    @Test fun v3ParaV4GanhaFeriadosEMantemDadosEFila() = runTest {
        Room.databaseBuilder(ctx, AppDatabase::class.java, nome).addCallback(AppDatabase.seed).build().apply { openHelper.writableDatabase; close() }
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(nome).path, null, SQLiteDatabase.OPEN_READWRITE).use { v3 ->
            v3.execSQL("DROP TABLE feriado")
            v3.execSQL("INSERT INTO abono (data, motivo) VALUES ('2026-11-23','médico')")
            v3.execSQL("INSERT INTO fila_sync (tabela, chave, op) VALUES ('abono','2026-11-23','UPSERT')")
            v3.version = 3
        }
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, nome).addMigrations(AppDatabase.MIGRACAO_3_4).build()
        try {
            val repo = HorologiumRepository(db)
            assertEquals(listOf("médico"), repo.dados.first().abonos.map { it.motivo })
            assertEquals(listOf("abono"), db.dao().fila().map { it.tabela })
            val natal = Feriado(LocalDate.of(2026, 12, 25), "Natal")
            repo.salvarFeriado(natal)
            assertEquals(listOf(natal), repo.dados.first().feriados)
        } finally {
            db.close()
        }
    }
}
