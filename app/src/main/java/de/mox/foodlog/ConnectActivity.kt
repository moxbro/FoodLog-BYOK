package de.mox.foodlog

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Receives the link back from the OpenRouter sign-in, then brings the app to the front where the user left it. */
class ConnectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent?.data
        (application as FoodLogApp).container.connect.finish(data?.getQueryParameter("code"), data?.getQueryParameter("state"))
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
