package com.madmax.player.activities

import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.ViewModelProvider
import com.madmax.player.R
import com.madmax.player.databinding.ActivityCrashBinding
import com.madmax.player.extensions.activities.BaseActivity
import com.madmax.player.factories.misc.ErrorViewModelFactory
import com.madmax.player.models.StackTrace
import com.madmax.player.preferences.CrashPreferences
import com.madmax.player.shared.utils.ConditionUtils.invert
import com.madmax.player.utils.DateUtils.toDate
import com.madmax.player.viewmodels.misc.ErrorViewModel

class CrashReporterActivity : BaseActivity() {

    private lateinit var binding: ActivityCrashBinding
    private lateinit var errorViewModel: ErrorViewModel

    private var isPreview = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCrashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        intent.getStringExtra(MODE_NORMAL)?.let { crash ->
            binding.warning.setText(R.string.the_app_has_crashed)
            binding.timestamp.text = CrashPreferences.getCrashLog().toDate()
            binding.cause.text = CrashPreferences.getCause()
                ?: getString(R.string.not_available)
            binding.message.text = CrashPreferences.getMessage()
                ?: getString(R.string.desc_not_available)
            showTrace(crash)
            isPreview = false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(MODE_PREVIEW, StackTrace::class.java)?.let { crash ->
                isPreview = true
                binding.warning.setText(R.string.crash_report)
                binding.timestamp.text = crash.timestamp.toDate()
                binding.cause.text = crash.cause ?: getString(R.string.not_available)
                binding.message.text = crash.message ?: getString(R.string.desc_not_available)
                showTrace(crash.trace)
            }
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<StackTrace>(MODE_PREVIEW)?.let { crash ->
                isPreview = true
                binding.warning.setText(R.string.crash_report)
                binding.timestamp.text = crash.timestamp.toDate()
                binding.cause.text = crash.cause ?: getString(R.string.not_available)
                binding.message.text = crash.message ?: getString(R.string.desc_not_available)
                showTrace(crash.trace)
            }
        }

        binding.close.setOnClickListener {
            close()
        }
    }

    private fun showTrace(crash: String) {
        errorViewModel =
            ViewModelProvider(this, ErrorViewModelFactory(crash))[ErrorViewModel::class.java]

        errorViewModel.getSpanned().observe(this) {
            binding.error.text = it
        }

        binding.copy.setOnClickListener {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("Crash Trace", crash)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
        }
    }

    private fun close() {
        if (isPreview.invert()) {
            if (CrashPreferences.getCrashLog() != CrashPreferences.crashTimestampEmptyDefault) {
                CrashPreferences.saveCrashLog(CrashPreferences.crashTimestampEmptyDefault)
                CrashPreferences.saveMessage(null)
                CrashPreferences.saveCause(null)
            }
        }
        finish()
    }

    companion object {
        const val MODE_PREVIEW = "crashLog_preview"
        const val MODE_NORMAL = "crashLog"
    }
}
