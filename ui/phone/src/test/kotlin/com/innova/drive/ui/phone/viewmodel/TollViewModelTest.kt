package com.innova.drive.ui.phone.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.formatMoney
import com.innova.drive.ui.phone.common.formatNumericDate
import com.innova.drive.ui.phone.fakes.FakeTollRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.fakes.TollTestData
import com.innova.drive.ui.phone.settings.tollSourceDocs
import com.innova.drive.ui.phone.toll.TollPicker
import com.innova.drive.ui.phone.toll.TollRouteViewModel
import com.innova.drive.ui.phone.toll.TollViewModel
import com.innova.drive.ui.phone.toll.latestTariffDate
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TollViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    // ---------------- format

    @Test
    fun `money uses Turkish grouping and decimal comma`() {
        assertEquals("1.170,00", formatMoney(BigDecimal("1170")))
        assertEquals("85,25", formatMoney(BigDecimal("85.25")))
        assertEquals("12.345.678,90", formatMoney(BigDecimal("12345678.9")))
        assertEquals("0,01", formatMoney(BigDecimal("0.005")))
        assertEquals("01.07.2026", formatNumericDate(LocalDate.of(2026, 7, 1)))
    }

    @Test
    fun `tariff date is the latest effective date of the shown tariffs`() {
        assertEquals(TollTestData.jul, latestTariffDate(TollTestData.crossings))
        assertNull(latestTariffDate(listOf(TollTestData.tunnel)))
    }

    @Test
    fun `sources sharing one document are one row`() {
        val docs = tollSourceDocs(TollTestData.info)
        assertEquals(3, docs.size)
        assertEquals(listOf("Test Şehir Köprüsü", "Örnek Köprüsü"), docs[0].titles)
        assertEquals(TollTestData.jul, docs[0].effectiveDate)
        assertEquals("test.invalid", docs[0].host)
        assertNull(docs[2].effectiveDate)
    }

    // ---------------- overview

    @Test
    fun `overview shows crossings and every saved route with its total`() = runTest {
        val repo = FakeTollRepository(routes = listOf(TollTestData.savedRoute, TollTestData.outdatedRoute))
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        val s = vm.state.value
        assertEquals(TollTestData.crossings, (s.crossings as UiState.Ready).data)
        val routes = (s.routes as UiState.Ready).data
        assertEquals(listOf("route-1", "route-2"), routes.map { it.route.id })
        // 320,50 motorway + 1.170,00 bridge paid separately + 59,00 city bridge
        val first = (routes[0].estimate as UiState.Ready).data
        assertEquals(BigDecimal("1549.50"), first.totalTry)
        assertTrue(first.lines.single { it.tariff.id == TollTestData.bridge.id }.addedForRoute)
        // Nothing of the outdated route exists any more.
        assertEquals(UiState.Failed(AppError.NoData), routes[1].estimate)
    }

    @Test
    fun `routes saved elsewhere appear without reloading`() = runTest {
        val repo = FakeTollRepository()
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        assertEquals(emptyList<Any>(), (vm.state.value.routes as UiState.Ready).data)
        repo.saveRoute(TollTestData.savedRoute)
        assertEquals(listOf("route-1"), (vm.state.value.routes as UiState.Ready).data.map { it.route.id })
    }

    @Test
    fun `operator unreachable keeps the last price as stale, a broken table is an error`() = runTest {
        val stale = FakeTollRepository(crossingsResult = DataResult.Error(AppError.NoNetwork, TollTestData.crossings, TestData.provenance))
        val a = TollViewModel(stale).also { it.loadIfNeeded() }
        val ready = a.state.value.crossings as UiState.Ready
        assertEquals(AppError.NoNetwork, ready.staleError)

        val broken = FakeTollRepository(crossingsResult = DataResult.Error(AppError.Parse("x")))
        val b = TollViewModel(broken).also { it.loadIfNeeded() }
        assertEquals(UiState.Failed(AppError.Parse("x")), b.state.value.crossings)
    }

    @Test
    fun `refresh forces the operator price refresh`() = runTest {
        val repo = FakeTollRepository()
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        vm.refresh()
        assertEquals(listOf("crossings:false", "crossings:true"), repo.calls.filter { it.startsWith("crossings") })
    }

    @Test
    fun `delete removes the route and a failed delete is reported`() = runTest {
        val repo = FakeTollRepository(routes = listOf(TollTestData.savedRoute))
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        vm.delete("route-1")
        assertEquals(emptyList<Any>(), (vm.state.value.routes as UiState.Ready).data)

        repo.routesFlow.value = listOf(TollTestData.savedRoute)
        repo.failWrites = true
        vm.delete("route-1")
        assertTrue(vm.state.value.deleteFailed)
        vm.dismissDeleteFailure()
        assertFalse(vm.state.value.deleteFailed)
    }

    // ---------------- builder

    @Test
    fun `motorway picker walks motorway, entry, exit and adds the fare`() = runTest {
        val vm = TollRouteViewModel(FakeTollRepository(), SavedStateHandle())
        vm.openMotorwayPicker()
        assertEquals(TollPicker.Motorway, vm.state.value.picker)
        vm.pickMotorway(TollTestData.motorway)
        val entry = vm.state.value.picker as TollPicker.Entry
        assertEquals(listOf("Örnek Giriş", "Örnek Köprü Gişesi"), (entry.entries as UiState.Ready).data)
        vm.pickEntry("Örnek Giriş")
        val exit = vm.state.value.picker as TollPicker.Exit
        assertEquals(listOf("Test Kavşağı", "Test Çıkışı"), (exit.exits as UiState.Ready).data.map { it.exit })
        vm.pickExit(TollTestData.fareIncluded)
        val s = vm.state.value
        assertNull(s.picker)
        assertEquals(listOf(TollRouteItem.Motorway("test-mw", "Örnek Giriş", "Test Çıkışı")), s.items.map { it.item })
        assertEquals(BigDecimal("1500.00"), (s.estimate as UiState.Ready).data.totalTry)
    }

    @Test
    fun `picker back steps one level, then closes`() = runTest {
        val vm = TollRouteViewModel(FakeTollRepository(), SavedStateHandle())
        vm.openMotorwayPicker()
        vm.pickMotorway(TollTestData.motorway)
        vm.pickEntry("Örnek Giriş")
        vm.pickerBack()
        assertTrue(vm.state.value.picker is TollPicker.Entry)
        vm.pickerBack()
        assertEquals(TollPicker.Motorway, vm.state.value.picker)
        vm.pickerBack()
        assertNull(vm.state.value.picker)
    }

    @Test
    fun `an explicit bridge included in a fare is not charged twice and the total follows removals`() = runTest {
        val vm = TollRouteViewModel(FakeTollRepository(), SavedStateHandle())
        vm.openCrossingPicker()
        vm.pickCrossing(TollTestData.bridge)
        assertEquals(BigDecimal("1170.00"), (vm.state.value.estimate as UiState.Ready).data.totalTry)
        vm.openMotorwayPicker()
        vm.pickMotorway(TollTestData.motorway)
        vm.pickEntry("Örnek Giriş")
        vm.pickExit(TollTestData.fareIncluded)
        assertEquals(BigDecimal("1500.00"), (vm.state.value.estimate as UiState.Ready).data.totalTry)
        vm.remove(vm.state.value.items.last().key)
        assertEquals(BigDecimal("1170.00"), (vm.state.value.estimate as UiState.Ready).data.totalTry)
        vm.remove(vm.state.value.items.single().key)
        assertNull(vm.state.value.estimate)
    }

    @Test
    fun `save needs a name and at least one item, then stores the route`() = runTest {
        val repo = FakeTollRepository()
        val vm = TollRouteViewModel(repo, SavedStateHandle())
        assertFalse(vm.state.value.canSave)
        vm.openCrossingPicker()
        vm.pickCrossing(TollTestData.cityBridge)
        assertFalse(vm.state.value.canSave)
        vm.setName("   ")
        assertFalse(vm.state.value.canSave)
        vm.setName("  İşe gidiş ")
        assertTrue(vm.state.value.canSave)
        vm.save()
        assertEquals(ActionState.Done, vm.state.value.save)
        val saved = repo.routesFlow.value.single()
        assertEquals("İşe gidiş", saved.name)
        assertEquals(listOf(TollRouteItem.Crossing("test-city")), saved.items)
    }

    @Test
    fun `a failed save is shown and can be dismissed`() = runTest {
        val repo = FakeTollRepository().apply { failWrites = true }
        val vm = TollRouteViewModel(repo, SavedStateHandle())
        vm.setName("Test")
        vm.pickCrossing(TollTestData.cityBridge)
        vm.save()
        assertTrue(vm.state.value.save is ActionState.Failed)
        vm.dismissActionError()
        assertEquals(ActionState.Idle, vm.state.value.save)
    }

    @Test
    fun `editing loads the saved route, keeps its id and can delete it`() = runTest {
        val repo = FakeTollRepository(routes = listOf(TollTestData.savedRoute))
        val vm = TollRouteViewModel(repo, SavedStateHandle(mapOf(TollRouteViewModel.ARG_ID to "route-1")))
        val s = vm.state.value
        assertTrue(s.ready)
        assertEquals("Ev → İş (Test)", s.name)
        assertEquals(listOf(TollTestData.fareSeparate, TollTestData.cityBridge), s.items.map { it.tariff })
        assertEquals(BigDecimal("1549.50"), (s.estimate as UiState.Ready).data.totalTry)

        vm.setName("Ev → İş")
        vm.save()
        assertEquals(listOf("route-1"), repo.routesFlow.value.map { it.id })
        assertEquals("Ev → İş", repo.routesFlow.value.single().name)

        vm.deleteRoute()
        assertEquals(ActionState.Done, vm.state.value.delete)
        assertTrue(repo.routesFlow.value.isEmpty())
    }

    @Test
    fun `items missing from the current tariff are kept but marked`() = runTest {
        val repo = FakeTollRepository(routes = listOf(TollTestData.outdatedRoute))
        val vm = TollRouteViewModel(repo, SavedStateHandle(mapOf(TollRouteViewModel.ARG_ID to "route-2")))
        val item = vm.state.value.items.single()
        assertNull(item.tariff)
        assertEquals(UiState.Failed(AppError.NoData), vm.state.value.estimate)
    }

    @Test
    fun `a route deleted meanwhile is reported as missing`() = runTest {
        val vm = TollRouteViewModel(FakeTollRepository(), SavedStateHandle(mapOf(TollRouteViewModel.ARG_ID to "gone")))
        assertTrue(vm.state.value.missing)
        assertFalse(vm.state.value.canSave)
    }

    @Test
    fun `picker errors are shown and retried`() = runTest {
        val repo = FakeTollRepository(motorwaysResult = DataResult.Error(AppError.Parse("x")))
        val vm = TollRouteViewModel(repo, SavedStateHandle())
        vm.openMotorwayPicker()
        assertEquals(UiState.Failed(AppError.Parse("x")), vm.state.value.motorways)
        repo.motorwaysResult = DataResult.Success(listOf(TollTestData.motorway), TestData.provenance)
        vm.retryPicker()
        assertEquals(listOf(TollTestData.motorway), (vm.state.value.motorways as UiState.Ready).data)
    }
}
