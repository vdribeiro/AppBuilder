package com.app.builder.test

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavBackStack
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.request.HttpRequestData
import app.cash.sqldelight.db.SqlDriver
import com.app.builder.App
import com.app.builder.Application.reset
import com.app.builder.Dependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.flow.LazyData
import com.app.builder.data.database.createMockSqlDriver
import com.app.builder.data.http.MockServer
import com.app.builder.data.http.createMockHttpEngine
import com.app.builder.ui.AppTheme
import com.app.builder.ui.lifecycle.OverridableLifecycleOwner
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Navigator
import com.app.builder.ui.navigation.Router

/** Abstract class for defining test cases. It provides a hermetic testing environment. */
abstract class TestCase: PlatformTestCase() {

    init {
        App.setInfo(
            id = FakeData.APP_ID,
            name = FakeData.APP_NAME,
            version = FakeData.APP_VERSION
        )
    }

    /** The data the mock http engine answers with, seeded with the logins and notification before each test. */
    protected val mockServer: MockServer by lazy { MockServer() }

    /** Mock http engine, answering from [mockServer]. */
    protected val httpClientEngine: MockEngine by lazy { createMockHttpEngine(mockServer = mockServer) }

    /** In memory database. */
    protected val sqlDriver: LazyData<SqlDriver> = LazyData { createMockSqlDriver() }

    /** Dependency index for test cases with in memory database and a mock http engine. */
    protected val dependency: LazyData<Dependency.AppGraph> = LazyData {
        Dependency.AppGraph(
            sqlDriver = sqlDriver.get(),
            httpClientEngine = httpClientEngine
        )
    }

    /** Navigation router. */
    protected val router: Router = Navigator(backStack = NavBackStack())

    override suspend fun beforeTest() {
        resetData()
        ClientFlags.off()
        mockServer.logins = mapOf(FakeData.adminCredentials to FakeData.adminAuthentication, FakeData.credentials to FakeData.authentication)
        mockServer.notification = FakeData.notification
    }

    override suspend fun afterTest() {
        resetData()
    }

    /** Resets push registration, provider state, dependency data, translation cache, and navigation back stack between tests. */
    private suspend fun resetData() {
        val dependency = dependency.get()
        dependency.reset()
        sqlDriver.get().close()
        router.backStack.clear()
    }

    /**
     * Render a Composable within the test harness.
     *
     * @param compositionValues The composition values to provide.
     * @param content The Composable to render.
     */
    protected fun ComposeUiTest.setUI(
        compositionValues: List<ProvidedValue<*>> = emptyList(),
        content: @Composable () -> Unit
    ) {
        setContent {
            val providers = remember {
                compositionValues + listOf(
                    LocalRouter provides router,
                    LocalLifecycleOwner provides OverridableLifecycleOwner()
                )
            }.toTypedArray()

            CompositionLocalProvider(values = providers) {
                AppTheme {
                    content()
                }
            }
        }
        waitForIdle()
    }
}
