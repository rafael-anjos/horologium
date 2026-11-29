package com.horologium.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [EscalaDiaE::class, BatidaE::class, AbonoE::class, ConfigViolacaoE::class, AvisoLidoE::class, ConfigAppE::class, FilaSync::class],
    version = 1,
    exportSchema = false,
)
@TypeConverters(Conversores::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): HorologiumDao

    companion object {
        // Padrões do doc §5.4; não entram na fila_sync (o T7 decide o que sobe no login).
        val seed = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) = semear(db)
        }

        /** Grava os padrões; usada no onCreate e na limpeza do aparelho (D15). */
        fun semear(db: SupportSQLiteDatabase) {
            db.execSQL(
                "INSERT INTO escala_dia (dia_semana, minutos_min, folga) VALUES " +
                    "(1,480,0),(2,480,0),(3,480,0),(4,480,0),(5,480,0),(6,240,0),(7,0,1)"
            )
            db.execSQL(
                "INSERT INTO config_violacao (tipo, limite_min, ativa) VALUES " +
                    "('ALMOCO_ACIMA',120,1),('ALMOCO_ABAIXO',60,1),('EXTRA_ACIMA',120,1)"
            )
            db.execSQL("INSERT INTO config_app (id, periodo_modo, dia_ini, dia_fim, tema) VALUES (1,'ULTIMOS_30',21,20,'SISTEMA')")
        }
    }
}
