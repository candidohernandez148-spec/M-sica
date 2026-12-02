package com.musicaplayer.services.di

import android.content.Context
import com.musicaplayer.LocalMusicLibrary
import com.musicaplayer.multisource.CloudProvider
import com.musicaplayer.multisource.CloudService
import com.musicaplayer.multisource.JellyfinProvider
import com.musicaplayer.multisource.LocalProvider
import com.musicaplayer.multisource.MediaProvider
import com.musicaplayer.multisource.PlexProvider
import com.musicaplayer.multisource.SmbProvider
import com.musicaplayer.multisource.SubsonicProvider
import com.musicaplayer.multisource.WebDavProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MultiSourceServicesModule {
    @Provides
    @Singleton
    fun provideLocalMusicLibrary(@ApplicationContext context: Context): LocalMusicLibrary =
        LocalMusicLibrary(context)

    @Provides
    @Singleton
    fun provideMediaProviders(localLibrary: LocalMusicLibrary): List<MediaProvider> = listOf(
        LocalProvider(localLibrary),
        PlexProvider(),
        JellyfinProvider(),
        SubsonicProvider(),
        SmbProvider(),
        WebDavProvider(),
        CloudProvider(CloudService.GOOGLE_DRIVE),
        CloudProvider(CloudService.ONEDRIVE),
        CloudProvider(CloudService.DROPBOX)
    )
}
