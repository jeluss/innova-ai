package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.fakes.FakeTollRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.fakes.TollTestData
import com.innova.drive.ui.phone.home.HomeLinks
import com.innova.drive.ui.phone.home.HomeScreen
import com.innova.drive.ui.phone.home.HomeUiState
import com.innova.drive.ui.phone.settings.DataSourcesScreen
import com.innova.drive.ui.phone.toll.TollRouteBuilderScreen
import com.innova.drive.ui.phone.toll.TollRouteViewModel
import com.innova.drive.ui.phone.toll.TollScreen
import com.innova.drive.ui.phone.toll.TollViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class TollScreensTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private class Recorder {
        var newRoute = 0
        val edited = mutableListOf<String>()
    }

    private fun overview(vm: TollViewModel, recorder: Recorder = Recorder()) {
        rule.setContent {
            PhoneTestTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                TollScreen(
                    state, onBack = {}, onRefresh = vm::refresh,
                    onNewRoute = { recorder.newRoute++ }, onEditRoute = { recorder.edited += it },
                    onDeleteRoute = vm::delete, onDismissDeleteFailure = vm::dismissDeleteFailure,
                )
            }
        }
    }

    @Test
    fun overview_showsTurkishPricesNightBandAndTariffDate() {
        val vm = TollViewModel(FakeTollRepository()).also { it.loadIfNeeded() }
        overview(vm)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_crossing_test-bridge"))
        rule.onNodeWithText("1.170,00 ₺").assertIsDisplayed()
        rule.onNodeWithText("Gece 00:00–04:59 • 140,00 ₺").assertExists()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_tariff_date"))
        rule.onNodeWithTag("toll_tariff_date").assertTextEquals("Tarife: 01.07.2026")
    }

    @Test
    fun overview_emptyRoutesOfferANewRoute() {
        val recorder = Recorder()
        val vm = TollViewModel(FakeTollRepository()).also { it.loadIfNeeded() }
        overview(vm, recorder)
        rule.onNodeWithTag("toll_routes_empty").assertIsDisplayed()
        rule.onNodeWithText("Yeni rota").performClick()
        assertEquals(1, recorder.newRoute)
    }

    @Test
    fun overview_savedRouteShowsTotalEditsAndDeletesAfterConfirm() {
        val recorder = Recorder()
        val repo = FakeTollRepository(routes = listOf(TollTestData.savedRoute, TollTestData.outdatedRoute))
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        overview(vm, recorder)
        rule.onNodeWithTag("toll_route_total_route-1", useUnmergedTree = true).assertTextEquals("1.549,50 ₺")
        rule.onNodeWithTag("toll_route_outdated_route-2", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("toll_route_route-1").performClick()
        assertEquals(listOf("route-1"), recorder.edited)
        rule.onNodeWithTag("toll_route_delete_route-1").performClick()
        rule.onNodeWithTag("confirm_delete").performClick()
        rule.waitForIdle()
        assertTrue(repo.calls.contains("delete:route-1"))
        rule.onNodeWithTag("toll_route_route-1").assertDoesNotExist()
    }

    @Test
    fun overview_brokenTableShowsErrorWithRetry() {
        val repo = FakeTollRepository(crossingsResult = DataResult.Error(AppError.NoNetwork))
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        overview(vm)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_crossings_error"))
        rule.onNodeWithText("Tekrar dene").performClick()
        rule.waitForIdle()
        assertEquals(listOf("crossings:false", "crossings:true"), repo.calls.filter { it.startsWith("crossings") })
    }

    @Test
    fun overview_staleOperatorPriceIsMarked() {
        val repo = FakeTollRepository(crossingsResult = DataResult.Error(AppError.NoNetwork, TollTestData.crossings, TestData.provenance))
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        overview(vm)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_stale"))
        rule.onNodeWithText("Son güncelleme 20.01.2026").assertIsDisplayed()
    }

    // ---------------- builder

    private fun builder(vm: TollRouteViewModel, onDone: () -> Unit = {}) {
        rule.setContent {
            PhoneTestTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                TollRouteBuilderScreen(state, vm, onDone)
            }
        }
    }

    @Test
    fun builder_addsCrossingAndMotorwayShowsLiveTotalAndSaves() {
        val repo = FakeTollRepository()
        val vm = TollRouteViewModel(repo, SavedStateHandle())
        var done = 0
        builder(vm) { done++ }
        rule.onNodeWithTag("toll_save").assertIsNotEnabled()
        rule.onNodeWithTag("toll_name").performTextInput("Ev → İş")

        rule.onNodeWithTag("toll_add_crossing").performClick()
        rule.onNodeWithTag("toll_pick_crossing_test-city").performClick()

        rule.onNodeWithTag("toll_add_motorway").performClick()
        rule.onNodeWithTag("toll_pick_motorway_test-mw").performClick()
        rule.onNodeWithTag("toll_pick_entry_Örnek Köprü Gişesi").performClick()
        rule.onNodeWithTag("toll_separate_exit_Test Çıkışı", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("toll_pick_exit_Test Çıkışı").performClick()

        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_total"))
        rule.onNodeWithTag("toll_total").assertTextEquals("1.549,50 ₺")
        rule.onNodeWithTag("toll_line_auto_test-bridge").assertExists()

        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_save"))
        rule.onNodeWithTag("toll_save").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(1, done)
        assertEquals("Ev → İş", repo.routesFlow.value.single().name)
        assertEquals(2, repo.routesFlow.value.single().items.size)
    }

    @Test
    fun builder_bridgeIncludedInFareIsMarked() {
        val vm = TollRouteViewModel(FakeTollRepository(), SavedStateHandle())
        vm.pickCrossing(TollTestData.bridge)
        vm.openMotorwayPicker()
        vm.pickMotorway(TollTestData.motorway)
        vm.pickEntry("Örnek Giriş")
        vm.pickExit(TollTestData.fareIncluded)
        builder(vm)
        val (crossing, motorway) = vm.state.value.items
        rule.onNodeWithTag("toll_absorbed_${crossing.key}").assertIsDisplayed()
        rule.onNodeWithTag("toll_included_${motorway.key}").assertIsDisplayed()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_total"))
        rule.onNodeWithTag("toll_total").assertTextEquals("1.500,00 ₺")
    }

    @Test
    fun builder_systemBackLeavesThePickerFirst() {
        val vm = TollRouteViewModel(FakeTollRepository(), SavedStateHandle())
        builder(vm)
        rule.onNodeWithTag("toll_add_motorway").performClick()
        rule.onNodeWithTag("toll_pick_motorway_test-mw").assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag("toll_add_motorway").assertIsDisplayed()
    }

    @Test
    fun builder_editShowsDeleteWhichAsksFirst() {
        val repo = FakeTollRepository(routes = listOf(TollTestData.savedRoute))
        val vm = TollRouteViewModel(repo, SavedStateHandle(mapOf(TollRouteViewModel.ARG_ID to "route-1")))
        var done = 0
        builder(vm) { done++ }
        rule.onNodeWithText("Rotayı düzenle").assertIsDisplayed()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_delete_route"))
        rule.onNodeWithTag("toll_delete_route").performClick()
        assertTrue(repo.routesFlow.value.isNotEmpty())
        rule.onNodeWithTag("confirm_delete").performClick()
        rule.waitForIdle()
        assertTrue(repo.routesFlow.value.isEmpty())
        assertEquals(1, done)
    }

    // ---------------- entry points

    @Test
    fun allFeatures_tollTileOpensTollScreen() {
        val opened = mutableListOf<String>()
        rule.setContent { PhoneTestTheme { com.innova.drive.ui.phone.home.AllFeaturesScreen(onBack = {}, onNavigate = { opened += it }) } }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("tile_toll"))
        rule.onNodeWithTag("tile_toll").performClick()
        assertEquals(listOf(HomeLinks.TOLL), opened)
    }

    @Test
    fun dataSources_listTollTariffDocuments() {
        val opened = mutableListOf<String>()
        rule.setContent {
            PhoneTestTheme { DataSourcesScreen(onBack = {}, toll = UiState.Ready(TollTestData.info), onOpenUrl = { opened += it; true }) }
        }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_source_2"))
        rule.onNodeWithText("Test Tüneli").assertIsDisplayed()
        rule.onNodeWithTag("toll_source_2").performClick()
        assertEquals(listOf(TollTestData.OPERATOR_URL), opened)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("toll_retrieved"))
        rule.onNodeWithText("10.12.2026").assertExists()
    }
}
