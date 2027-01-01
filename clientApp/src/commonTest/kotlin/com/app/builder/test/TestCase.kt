package com.app.builder.test

import io.ktor.client.engine.mock.MockEngine
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.navigation3.runtime.NavBackStack
import app.cash.sqldelight.db.SqlDriver
import com.app.builder.App
import com.app.builder.Application.reset
import com.app.builder.Dependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.LazyData
import com.app.builder.data.database.createMockSqlDriver
import com.app.builder.data.http.MockServer
import com.app.builder.data.http.createMockHttpEngine
import com.app.builder.ui.AppTheme
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Navigator
import com.app.builder.ui.navigation.Router

/** Abstract class for defining test cases. It provides a hermetic testing environment. */
abstract class TestCase: PlatformTestCase() {

    init {
        App.setInfo(
            id = "${FakeData.APP_ID}.client",
            name = "${FakeData.APP_NAME} Client",
            version = FakeData.APP_VERSION,
            versionNumber = FakeData.APP_VERSION_NUMBER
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
        sqlDriver.get().close()
    }

    /** Resets push registration, provider state, dependency data, translation cache, and navigation back stack between tests. */
    private suspend fun resetData() {
        val dependency = dependency.get()
        dependency.reset()
        router.backStack.clear()
    }

    /**
     * Render a Composable within the test harness, with the test's router and the app theme.
     *
     * @param compositionValues The composition values to provide.
     * @param content The Composable to render.
     */
    protected fun ComposeUiTest.setUI(
        compositionValues: List<ProvidedValue<*>> = emptyList(),
        content: @Composable () -> Unit
    ) {
        setContent(compositionValues = compositionValues + (LocalRouter provides router)) {
            AppTheme {
                content()
            }
        }
    }
}
