package com.nightly.app

import android.app.Application
import android.content.Context
import com.nightly.app.data.DemoRepository
import com.nightly.app.data.GarminClient
import com.nightly.app.data.HealthConnectSource
import com.nightly.app.data.NightlyRepository
import com.nightly.app.data.SettingsStore
import com.nightly.app.data.SleepSync
import com.nightly.app.data.SupabaseRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.AuthConfig
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout

class NightlyApp : Application() {
    val container by lazy { AppContainer(this) }
}

/** Everything that lives as long as the app does. */
class AppContainer(context: Context, val repository: NightlyRepository = createRepository()) {
    val settings = SettingsStore(context)
    val health = HealthConnectSource(context)
    val garmin = GarminClient(HttpClient(OkHttp) { install(HttpTimeout) { requestTimeoutMillis = 30_000 } })
    val sync = SleepSync(garmin, health, settings, repository)
}

private fun createRepository(): NightlyRepository {
    if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isBlank()) return DemoRepository()
    return SupabaseRepository(supabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY))
}

internal fun supabaseClient(url: String, key: String, auth: AuthConfig.() -> Unit = {}): SupabaseClient =
    createSupabaseClient(projectAddress(url), key) {
        install(Auth) {
            // Otherwise the session goes back to loading whenever the app is left. That would close the open
            // page and leave background sync waiting.
            enableLifecycleCallbacks = false
            // SupabaseRepository does this, because the library makes the app wait for a renewal first.
            autoLoadFromStorage = false
            auth()
        }
        install(Postgrest)
        install(Storage)
    }

/** Supabase shows the address with `/rest/v1` on the end in places, but its library wants it without. */
internal fun projectAddress(url: String): String =
    url.trim().trimEnd('/').removeSuffix("/rest/v1").trimEnd('/')
