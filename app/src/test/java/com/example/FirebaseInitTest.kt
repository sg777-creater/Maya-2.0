package com.example

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.ai.MayaAiEngine
import com.example.ai.configureAppCheck
import com.example.ai.ensureFirebaseApp
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseInitTest {

    @Test
    fun `maya ai engine constructs safely without eager firebase crash`() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val engine = MayaAiEngine(ctx)
        assertNotNull(engine)
    }

    @Test
    fun `ensureFirebaseApp configureAppCheck and Firebase AI initialize when configured`() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val opts = FirebaseOptions.fromResource(ctx)
        // Skip cleanly on CI builds where app/google-services.json isn't committed yet.
        assumeNotNull("Skipping Firebase runtime init check: google-services.json not present in this build.", opts)

        val ensured = ensureFirebaseApp(ctx)
        assertNotNull("ensureFirebaseApp returned null!", ensured)

        configureAppCheck(ctx, Intent())
        val app = FirebaseApp.getInstance()
        assertNotNull("FirebaseApp.getInstance() returned null!", app)

        val model = Firebase.ai(app = app, backend = GenerativeBackend.googleAI())
            .generativeModel(modelName = "gemini-4-hydrogen")
        assertNotNull("Firebase.ai.generativeModel returned null!", model)
    }
}
