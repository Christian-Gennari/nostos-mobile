package page.nostos.app

import android.app.Application
import android.content.Context
import page.nostos.app.data.wrapWithAppLanguage

class NostosApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.wrapWithAppLanguage())
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start()
    }
}
