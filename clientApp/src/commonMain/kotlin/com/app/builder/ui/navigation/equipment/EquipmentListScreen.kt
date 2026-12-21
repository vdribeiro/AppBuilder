package com.app.builder.ui.navigation.equipment

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.equipment.EquipmentList
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Equipment List Screen, showing the list of equipments.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The equipment filters shared by every equipment screen.
 * @param store Provides the equipment list state and receives its actions.
 */
@Composable
fun EquipmentListScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<EquipmentListScreenState, EquipmentListScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    LaunchedEffect(Unit) { store.send(action = EquipmentListScreenAction.SyncEquipments) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                entityType = EntityType.EQUIPMENT,
                onAddClick = { router.navigate(screen = Screen.EquipmentDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST) },
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.EQUIPMENT) },
    ) {
        EquipmentList(
            items = state.equipments,
            visibleProperties = state.visibleProperties,
            selectedUuid = state.openEquipmentUuid,
            scrollToUuid = state.selectedEquipmentUuid,
            onClick = { store.send(action = EquipmentListScreenAction.SelectEquipment(equipmentUuid = it.equipment.uuid.toString())) }
        )
    }
}

@PreviewLightDark
@Composable
private fun EquipmentListScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "equipment_name" to "Name",
            "equipment_description" to "Description"
        )
    )
    EquipmentListScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(initialState = EquipmentListScreenState())
    )
}
