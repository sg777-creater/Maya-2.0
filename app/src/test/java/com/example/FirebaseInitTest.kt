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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirebaseInitTest {

    @Test
    fun `ensureFirebaseApp configureAppCheck and Firebase AI initialize cleanly`() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val opts = FirebaseOptions.fromResource(ctx)
        assertNotNull("FirebaseOptions.fromResource returned null!", opts)

        val ensured = ensureFirebaseApp(ctx)
        assertNotNull("ensureFirebaseApp returned null!", ensured)

        configureAppCheck(ctx, Intent())
        val app = FirebaseApp.getInstance()
        assertNotNull("FirebaseApp.getInstance() returned null!", app)

        val engine = MayaAiEngine(ctx)
        assertNotNull(engine)

        val model = Firebase.ai(app = app, backend = GenerativeBackend.googleAI())
            .generativeModel(modelName = "gemini-4-hydrogen")
        assertNotNull("Firebase.ai.generativeModel returned null!", model)
    }
}
