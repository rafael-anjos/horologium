package com.horologium.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.horologium.app.domain.Paleta
import com.horologium.app.domain.Tema
import com.horologium.app.ui.HorologiumViewModel
import com.horologium.app.ui.HorologiumApp

class MainActivity : ComponentActivity() {
    private val vm: HorologiumViewModel by viewModels { HorologiumViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dados by vm.dados.collectAsStateWithLifecycle()
            HorologiumApp(vm, dados?.config?.tema ?: Tema.SISTEMA, dados?.config?.paleta ?: Paleta.LIMA)
        }
    }
}
