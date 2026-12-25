package com.pxl.txt2voice

import android.app.Application
import android.content.Context
import com.pxl.txt2voice.data.BookRepository
import com.pxl.txt2voice.data.SettingsStore
import com.pxl.txt2voice.narrator.NarratorEngine
import com.pxl.txt2voice.tts.LocalTts
import com.pxl.txt2voice.tts.ModelStore
import com.pxl.txt2voice.tts.SystemTtsPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object AppContainer {
    lateinit var books: BookRepository
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var models: ModelStore
        private set
    lateinit var tts: LocalTts
        private set
    lateinit var systemTts: SystemTtsPlayer
        private set
    lateinit var narrator: NarratorEngine
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun init(ctx: Context) {
        val repo = BookRepository(ctx)
        val store = SettingsStore(ctx)
        val sync = ModelStore(ctx)
        val engine = LocalTts()
        val system = SystemTtsPlayer(ctx.applicationContext)
        books = repo
        settings = store
        models = sync
        tts = engine
        systemTts = system
        narrator = NarratorEngine(ctx, repo, store, engine, sync, system)
        // 常驻收集，保证 NarratorEngine 能同步读到最新配置
        scope.launch { store.settings.collect { } }
    }
}

class Txt2VoiceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }
}
