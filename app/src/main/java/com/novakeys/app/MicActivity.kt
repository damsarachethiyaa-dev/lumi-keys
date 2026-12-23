package com.novakeys.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast

/** Transparent helper: shows the system voice dialog and hands the text back to the keyboard. */
class MicActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        try { startActivityForResult(i, 1) } catch (e: Exception) {
            Toast.makeText(this, "Voice input not available on this phone", Toast.LENGTH_LONG).show(); finish()
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val t = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (res == RESULT_OK && t != null)
            sendBroadcast(Intent(NovaService.ACTION_VOICE).setPackage(packageName).putExtra("text", t))
        finish()
    }
}
