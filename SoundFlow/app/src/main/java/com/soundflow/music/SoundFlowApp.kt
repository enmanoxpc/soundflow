package com.soundflow.music

import android.app.Application
import androidx.room.Room
import com.soundflow.music.data.local.AppDatabase
import com.soundflow.music.data.remote.SoundFlowDownloader
import org.schabi.newpipe.extractor.NewPipe

class SoundFlowApp : Application() {

    lateinit var database: AppDatabase
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this

        // Inisialisasi NewPipeExtractor untuk ekstraksi stream YouTube langsung dari HP
        try {
            NewPipe.init(SoundFlowDownloader())
        } catch (e: Exception) {
            e.printStackTrace()
        }

        database = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "soundflow.db"
        ).fallbackToDestructiveMigration().build()
    }

    companion object {
        lateinit var instance: SoundFlowApp
            private set
    }
}
