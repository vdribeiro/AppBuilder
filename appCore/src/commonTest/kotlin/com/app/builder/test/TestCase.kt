package com.app.builder.test

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.navigation3.runtime.NavBackStack
import com.app.builder.App
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.locale.Language
import com.app.builder.core.nfc.NfcController
import com.app.builder.core.nfc.TagProvider
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.data.http.ServerAddress
import com.app.builder.data.storage.CoreFile
import com.app.builder.data.storage.TestFile
import com.app.builder.data.translation.TranslationCache
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.domain.push.PushProvider
import com.app.builder.ui.AppTheme
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Navigator
import com.app.builder.ui.navigation.Router

/** Abstract class for defining test cases. It provides a hermetic testing environment. */
abstract class TestCase: PlatformTestCase() {

    init {
        App.setInfo(
            id = FakeData.APP_ID,
            name = FakeData.APP_NAME,
            version = FakeData.APP_VERSION,
            versionNumber = FakeData.APP_VERSION_NUMBER
        )
    }

    /** Navigation router. */
    protected val router: Router = Navigator(backStack = NavBackStack())

    /** Resets shared state so each test runs in a hermetic environment. */
    private suspend fun resetData() {
        PushProvider.reset()
        TagProvider.reset()
        DeepLink.reset()
        RequiredUpdate.reset()
        ServerAddress.reset()
        CoreFile.all.forEach { it.reset() }
        TestFile.all.forEach { it.reset() }
        TranslationCache.reset()
        Language.reset()
        NfcController.Switch.reset()
        DeviceLocationProvider.Switch.reset()
        router.backStack.clear()
    }

    override suspend fun beforeTest() {
        resetData()
    }

    override suspend fun afterTest() {
        resetData()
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
