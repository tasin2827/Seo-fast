package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppConfig
import com.example.data.SubscriptionPackage
import com.example.proxy.ProxyManager
import com.example.proxy.ProxyProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("SF AutoPro", appName)
  }

  @Test
  fun `target firebase app uses seo-fast-7afa7 config`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val app = AppConfig.getTargetFirebaseApp(context)
    assertEquals("seo-fast-7afa7", app.options.projectId)
    assertEquals("AIzaSyB7ZS1X8ccKknv2mxOlKqvPQ0LgIhgDOwE", app.options.apiKey)
    assertEquals("1:378899786510:web:f734ea4a7e57118f0f455f", app.options.applicationId)
    assertEquals("seo-fast-7afa7.firebasestorage.app", app.options.storageBucket)
    assertEquals("378899786510", app.options.gcmSenderId)
  }

  @Test
  fun `proxy quick paste and package pricing work`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = ProxyManager(context)
    val parsed = pm.parseQuickPaste("socks5://user1:pass2@10.0.0.1:1080", ProxyProtocol.HTTP)
    assertNotNull(parsed)
    assertEquals(ProxyProtocol.SOCKS5, parsed!!.protocol)
    assertEquals("10.0.0.1", parsed.host)
    assertEquals(1080, parsed.port)
    assertEquals("user1", parsed.username)
    assertEquals("pass2", parsed.password)

    val pkg = SubscriptionPackage(id = "p1", name = "Starter", price = 50.0, durationDays = 15, usdRate = 125.0)
    assertEquals(0.40, pkg.usdAmount, 0.001)
    assertEquals("50 ৳ • $0.40 (40 Cents)", pkg.formattedPriceLine())
  }
}
