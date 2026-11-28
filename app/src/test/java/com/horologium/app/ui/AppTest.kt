package com.horologium.app.ui

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppTest {
    @get:Rule val rule = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).build()

    @After fun fecha() = db.close()

    // Início não tem título; prova-se a tela pelo botão de batida.
    private val telas = listOf("Início" to hasText("Iniciar expediente"), "Histórico" to (isHeading() and hasText("Histórico")),
        "Perfil" to (isHeading() and hasText("Perfil")))

    @Test
    fun trocaAsTresAbas() {
        rule.setContent { HorologiumApp(HorologiumViewModel(HorologiumRepository(db))) }
        for ((aba, tela) in telas.drop(1) + telas.first()) {
            rule.onNodeWithContentDescription(aba).performClick()
            // clearAndSetSemantics: a aba expõe só o rótulo, sem o Text filho (TalkBack não repete).
            rule.onNodeWithContentDescription(aba).assertIsSelected().assert(!hasText(aba))
            telas.map { it.first }.filter { it != aba }.forEach { rule.onNodeWithContentDescription(it).assertIsNotSelected() }
            rule.waitUntil(5_000) { rule.onAllNodes(tela).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(tela).assertIsDisplayed()
        }
    }
}
