package com.innova.drive.ui.phone.navigation

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent

@Module
@InstallIn(ViewModelComponent::class)
abstract class NavigationModule {
    @Binds abstract fun voiceGuide(impl: AndroidVoiceGuide): VoiceGuide
}
