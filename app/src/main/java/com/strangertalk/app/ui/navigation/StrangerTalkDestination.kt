package com.strangertalk.app.ui.navigation

import com.strangertalk.app.domain.model.RoomSession

sealed interface StrangerTalkDestination {
    data object Home : StrangerTalkDestination
    data object Join : StrangerTalkDestination
    data class Room(val session: RoomSession) : StrangerTalkDestination
}
