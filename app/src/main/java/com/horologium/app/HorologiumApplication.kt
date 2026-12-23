package com.horologium.app

import android.app.Application
import androidx.room.Room
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.sync.Nuvem
import com.horologium.app.sync.enfileirarSync
import com.horologium.app.sync.observarFila
import kotlinx.coroutines.MainScope

class HorologiumApplication : Application() {
    val db by lazy { Room.databaseBuilder(this, AppDatabase::class.java, "horologium.db").addCallback(AppDatabase.seed)
        .addMigrations(AppDatabase.MIGRACAO_1_2, AppDatabase.MIGRACAO_2_3, AppDatabase.MIGRACAO_3_4).build() }
    val prefsSync by lazy { getSharedPreferences("sync", MODE_PRIVATE) }
    val repo by lazy { HorologiumRepository(db) }

    /** null quando local.properties não tem SUPABASE_URL/ANON_KEY: sync desligado. */
    val nuvem: Nuvem? by lazy {
        if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_ANON_KEY.isBlank()) null
        else Nuvem(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY, db, prefsSync)
    }

    override fun onCreate() {
        super.onCreate()
        check(BuildConfig.DEBUG || nuvem != null) { "Release sem SUPABASE_URL/ANON_KEY" } // D14: nunca publicar APK sem nuvem
        if (nuvem != null) {
            observarFila(this, db.dao(), MainScope())
            enfileirarSync(this) // D18: puxa o que a web mudou a cada abertura do processo
        }
    }
}
