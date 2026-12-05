package com.app.builder.test

import io.ktor.client.engine.mock.MockEngine
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavBackStack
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

    /** Owns the stores created with [store], cleared at the end of each test. */
    private val viewModelStore = ViewModelStore()

    /**
     * Creates a store owned by the test, cleared at the end of the test before its data is reset.
     *
     * @param T The type of the store.
     * @param create Creates the store.
     * @return The created store.
     */
    protected inline fun <T: ViewModel> store(create: () -> T): T = create().also { own(viewModel = it) }

    /**
     * Makes the test own [viewModel], so it is cleared at the end of the test, leaving a store the test already owns as it is.
     *
     * @param viewModel The store to own.
     */
    @PublishedApi
    internal fun own(viewModel: ViewModel) {
        if (viewModelStore.get(key = viewModel) == null) viewModelStore.put(key = viewModel, viewModel = viewModel)
    }

    override suspend fun beforeTest() {
        resetData()
        ClientFlags.off()
        mockServer.logins = mapOf(FakeData.adminCredentials to FakeData.adminAuthentication, FakeData.credentials to FakeData.authentication)
        mockServer.notification = FakeData.notification
    }

    override suspend fun afterTest() {
        viewModelStore.clear()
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
