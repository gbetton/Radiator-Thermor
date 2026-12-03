package com.gbetton.radiator.feature.addradiator

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.addradiator.data.PairingError
import com.gbetton.radiator.feature.addradiator.data.Room
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddRadiatorScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = composeRule.activity.getString(id, *args)

    private fun show(
        state: AddRadiatorUiState,
        actions: AddRadiatorActions = AddRadiatorActions(),
    ) {
        composeRule.setContent { RadiatorTheme { AddRadiatorScreen(state = state, actions = actions) } }
    }

    @Test
    fun thePreparationStepExplainsWhatToDoOnTheRadiatorAndStartsTheSearch() {
        var searches = 0
        show(AddRadiatorUiState(), AddRadiatorActions(onSearch = { searches++ }))

        composeRule.onNodeWithText(text(R.string.add_radiator_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.step_label, 1, 3)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_radiator_prepare)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_radiator_search)).performClick()

        assertEquals(1, searches)
    }

    @Test
    fun aFailedSearchShowsWhy() {
        show(AddRadiatorUiState(error = PairingError.SEVERAL_RADIATORS))

        composeRule.onNodeWithText(text(R.string.add_radiator_error_several_radiators)).assertIsDisplayed()
    }

    @Test
    fun theSearchShowsItsProgress() {
        show(AddRadiatorUiState(step = AddRadiatorStep.SEARCH, isLoading = true))

        composeRule.onNodeWithText(text(R.string.step_label, 2, 3)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_radiator_searching)).assertIsDisplayed()
    }

    @Test
    fun theRoomStepOffersTheFreeRoomsAndANewOne() {
        val selected = mutableListOf<String?>()
        var adds = 0
        show(
            AddRadiatorUiState(
                step = AddRadiatorStep.ROOM,
                rooms = listOf(Room("bureau", "Bureau"), Room("chambre", "Chambre")),
                selectedRoomOid = "bureau",
            ),
            AddRadiatorActions(onSelectRoom = { selected += it }, onAdd = { adds++ }),
        )

        composeRule.onNodeWithText(text(R.string.step_label, 3, 3)).assertIsDisplayed()
        composeRule.onNodeWithText("Bureau").assertIsSelected()
        composeRule.onNodeWithText("Chambre").assertIsNotSelected()
        // The name field only shows for a new room.
        composeRule.onNodeWithText(text(R.string.add_radiator_room_name)).assertDoesNotExist()

        composeRule.onNodeWithText("Chambre").performClick()
        composeRule.onNodeWithText(text(R.string.add_radiator_new_room)).performClick()
        composeRule.onNodeWithText(text(R.string.add_radiator_add)).performClick()

        assertEquals(listOf("chambre", null), selected)
        assertEquals(1, adds)
    }

    @Test
    fun aNewRoomIsNamedInItsField() {
        val names = mutableListOf<String>()
        show(
            AddRadiatorUiState(step = AddRadiatorStep.ROOM, selectedRoomOid = null, roomNameMissing = true),
            AddRadiatorActions(onNewRoomNameChange = { names += it }),
        )

        composeRule.onNodeWithText(text(R.string.add_radiator_room_name_missing)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_radiator_room_name)).performTextInput("Bureau")

        assertEquals(listOf("Bureau"), names)
    }

    @Test
    fun theBackArrowLeavesTheFlow() {
        var backs = 0
        show(AddRadiatorUiState(), AddRadiatorActions(onBack = { backs++ }))

        composeRule.onNodeWithContentDescription(text(R.string.back)).performClick()

        assertEquals(1, backs)
    }
}
