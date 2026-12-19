package com.vexmotion.app

import android.content.Context
import com.vexmotion.project.ProjectRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun projectRepository(@ApplicationContext context: Context): ProjectRepository = ProjectRepository.from(context)
}
