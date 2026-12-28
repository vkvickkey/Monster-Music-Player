package com.madmax.player.ui.preferences.sub

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.madmax.player.extensions.fragments.ScopedFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.madmax.player.R
import com.madmax.player.core.testing.DeviceChecklistParser
import com.madmax.player.core.testing.DeviceTestCase
import com.madmax.player.core.testing.DeviceTestReportExporter
import com.madmax.player.core.testing.DeviceTestResult
import com.madmax.player.core.testing.DeviceTestStatus
import com.madmax.player.core.testing.DeviceTestSummary
import com.madmax.player.engine.diagnostics.SignalTest
import com.madmax.player.testing.DeviceInfoCollector
import com.madmax.player.testing.DeviceTestStore
import com.madmax.player.theme.managers.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app Device Testing & Validation Center loading all sections and checkboxes from
 * `assets/device_testing_checklist.md`. Unit tests never mark items PASS here; every status is
 * explicitly recorded on this physical device and stored persistently per device fingerprint.
 */
class DeviceTestingFragment : ScopedFragment() {

    private var catalog = DeviceChecklistParser.Catalog(emptyList(), emptyList())
    private var results: Map<String, DeviceTestResult> = emptyMap()
    private var deviceInfo: Map<String, String> = emptyMap()
    private var filterStatus: DeviceTestStatus? = null
    private var searchQuery: String = ""

    private lateinit var summaryText: TextView
    private lateinit var deviceText: TextView
    private lateinit var recycler: RecyclerView
    private val adapter = TestCaseAdapter()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val pad = (16 * d).toInt()
        val bg = ThemeManager.theme.viewGroupTheme.backgroundColor
        val cardBg = ThemeManager.theme.viewGroupTheme.selectedBackgroundColor
        val textPrimary = ThemeManager.theme.textViewTheme.primaryTextColor
        val textSecondary = ThemeManager.theme.textViewTheme.secondaryTextColor
        val accent = ThemeManager.accent.primaryAccentColor

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(pad, pad, pad, pad)
        }

        val title = TextView(ctx).apply {
            text = getString(R.string.device_testing_title)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textPrimary)
        }
        root.addView(title)

        summaryText = TextView(ctx).apply {
            text = getString(R.string.device_testing_loading)
            textSize = 14f
            setTextColor(textSecondary)
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        root.addView(summaryText)

        deviceText = TextView(ctx).apply {
            textSize = 12f
            setTextColor(textSecondary)
            background = GradientDrawable().apply {
                cornerRadius = 12 * d
                setColor(cardBg)
            }
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
        }
        root.addView(deviceText)

        val actionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (8 * d).toInt(), 0, (6 * d).toInt())
        }
        fun actionBtn(label: String, onClick: () -> Unit) = Button(ctx).apply {
            text = label
            textSize = 11f
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(accent)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (4 * d).toInt()
            }
            setOnClickListener { onClick() }
        }
        actionRow.addView(actionBtn(getString(R.string.device_testing_run_signal)) { runSignalTest() })
        actionRow.addView(actionBtn(getString(R.string.device_testing_export)) { showExportDialog() })
        actionRow.addView(actionBtn(getString(R.string.device_testing_reset)) { confirmReset() })
        root.addView(actionRow)

        val searchInput = EditText(ctx).apply {
            hint = getString(R.string.device_testing_search_hint)
            setTextColor(textPrimary)
            setHintTextColor(textSecondary)
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString().orEmpty().trim()
                    refreshList()
                }
            })
        }
        root.addView(searchInput)

        val filterRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (2 * d).toInt(), 0, (6 * d).toInt())
        }
        val filters: List<Pair<String, DeviceTestStatus?>> = listOf(
                "All" to null,
                "Pending" to DeviceTestStatus.NOT_TESTED,
                "PASS" to DeviceTestStatus.PASS,
                "FAIL" to DeviceTestStatus.FAIL,
                "Blocked" to DeviceTestStatus.BLOCKED
        )
        for ((label, st) in filters) {
            filterRow.addView(Button(ctx).apply {
                text = label
                textSize = 10f
                setPadding(4, 0, 4, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    filterStatus = st
                    refreshList()
                }
            })
        }
        root.addView(filterRow)

        recycler = RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            adapter = this@DeviceTestingFragment.adapter
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(recycler)

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            val ctx = requireContext().applicationContext
            val loaded = withContext(Dispatchers.IO) {
                Triple(
                        DeviceTestStore.loadCatalog(ctx),
                        DeviceTestStore.loadResults(ctx),
                        DeviceInfoCollector.collect(ctx)
                )
            }
            if (!isAdded) return@launch
            catalog = loaded.first
            results = loaded.second
            deviceInfo = loaded.third
            deviceText.text = deviceInfo.entries.joinToString(" · ") { "${it.key}: ${it.value}" }
            refreshList()
        }
    }

    private fun refreshList() {
        val summary = DeviceTestSummary.compute(catalog.cases, results)
        val last = if (summary.lastTestedAtMs > 0) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(summary.lastTestedAtMs))
        } else "Never"
        summaryText.text = "${summary.verifiedPercent}% verified · ${summary.total} tests " +
                "(${catalog.sections.size} sections) · PASS ${summary.passed} · FAIL ${summary.failed} · " +
                "Blocked ${summary.blocked} · Pending ${summary.pending} · Last: $last"

        val q = searchQuery.lowercase(Locale.ROOT)
        val filtered = catalog.cases.filter { c ->
            val st = results[c.id]?.status ?: DeviceTestStatus.NOT_TESTED
            val statusOk = filterStatus == null || st == filterStatus
            val queryOk = q.isEmpty() ||
                    c.id.lowercase(Locale.ROOT).contains(q) ||
                    c.sectionTitle.lowercase(Locale.ROOT).contains(q) ||
                    c.instructions.lowercase(Locale.ROOT).contains(q)
            statusOk && queryOk
        }
        adapter.submit(filtered)
    }

    private fun openCaseDialog(tc: DeviceTestCase) {
        val ctx = requireContext()
        val existing = results[tc.id]
        val scroll = ScrollView(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        col.addView(TextView(ctx).apply {
            text = "${tc.id} · ${tc.sectionTitle}\nType: ${tc.testType.label}" +
                    if (tc.requiredHardware.isNotBlank()) " · Requires: ${tc.requiredHardware}" else ""
            textSize = 12f
        })
        if (tc.requiresSafetyWarning) {
            col.addView(TextView(ctx).apply {
                text = getString(R.string.device_testing_dsd_warning)
                setTextColor(Color.parseColor("#FF5252"))
                textSize = 13f
                setPadding(0, 12, 0, 12)
            })
        }
        col.addView(TextView(ctx).apply {
            text = tc.instructions
            textSize = 14f
            setPadding(0, 12, 0, 16)
        })
        val actualInput = EditText(ctx).apply {
            hint = getString(R.string.device_testing_actual_hint)
            setText(existing?.actualResult.orEmpty())
        }
        val notesInput = EditText(ctx).apply {
            hint = getString(R.string.device_testing_notes_hint)
            setText(existing?.notes.orEmpty())
        }
        col.addView(actualInput)
        col.addView(notesInput)
        scroll.addView(col)

        val dialog = AlertDialog.Builder(ctx)
                .setTitle(tc.title)
                .setView(scroll)
                .setPositiveButton("PASS") { _, _ ->
                    save(tc, DeviceTestStatus.PASS, actualInput.text.toString(), notesInput.text.toString())
                }
                .setNegativeButton("FAIL") { _, _ ->
                    save(tc, DeviceTestStatus.FAIL, actualInput.text.toString(), notesInput.text.toString())
                }
                .setNeutralButton("BLOCKED") { _, _ ->
                    save(tc, DeviceTestStatus.BLOCKED, actualInput.text.toString(), notesInput.text.toString())
                }
                .create()
        dialog.show()
    }

    private fun save(tc: DeviceTestCase, status: DeviceTestStatus, actual: String, notes: String) {
        results = DeviceTestStore.saveResult(requireContext(), tc.id, status, actual, notes)
        refreshList()
    }

    private fun runSignalTest() {
        Toast.makeText(requireContext(), R.string.signal_test_running, Toast.LENGTH_SHORT).show()
        viewLifecycleOwner.lifecycleScope.launch {
            val report = withContext(Dispatchers.Default) {
                runCatching { SignalTest.toText(SignalTest.runAll()) }
                        .getOrElse { "Signal test failed: ${it.message}" }
            }
            if (!isAdded) return@launch
            AlertDialog.Builder(requireContext())
                    .setTitle(R.string.signal_test)
                    .setMessage(report)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
        }
    }

    private fun showExportDialog() {
        val ctx = requireContext()
        val items = arrayOf("Share Markdown Report", "Share JSON Report")
        AlertDialog.Builder(ctx)
                .setTitle(R.string.device_testing_export)
                .setItems(items) { _, which ->
                    val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())
                    val body = if (which == 0) {
                        DeviceTestReportExporter.toMarkdown(deviceInfo, catalog.cases, results, iso)
                    } else {
                        DeviceTestReportExporter.toJson(deviceInfo, catalog.cases, results, iso)
                    }
                    val mime = if (which == 0) "text/plain" else "application/json"
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_SUBJECT, "MadMax Device Test Report")
                        putExtra(Intent.EXTRA_TEXT, body)
                    }
                    startActivity(Intent.createChooser(send, getString(R.string.device_testing_export)))
                }
                .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(requireContext())
                .setTitle(R.string.device_testing_reset)
                .setMessage(R.string.device_testing_reset_confirm)
                .setPositiveButton(R.string.device_testing_reset) { _, _ ->
                    DeviceTestStore.resetResults(requireContext())
                    results = emptyMap()
                    refreshList()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
    }

    private inner class TestCaseAdapter : RecyclerView.Adapter<TestCaseAdapter.VH>() {
        private var items: List<DeviceTestCase> = emptyList()

        fun submit(list: List<DeviceTestCase>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val d = ctx.resources.displayMetrics.density
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (6 * d).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 12 * d
                    setColor(ThemeManager.theme.viewGroupTheme.selectedBackgroundColor)
                }
                val p = (12 * d).toInt()
                setPadding(p, p, p, p)
            }
            val meta = TextView(ctx).apply { textSize = 11f }
            val title = TextView(ctx).apply { textSize = 14f; typeface = Typeface.DEFAULT_BOLD }
            box.addView(meta)
            box.addView(title)
            return VH(box, meta, title)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val tc = items[position]
            val st = results[tc.id]?.status ?: DeviceTestStatus.NOT_TESTED
            val statusColor = when (st) {
                DeviceTestStatus.PASS -> Color.parseColor("#4CAF50")
                DeviceTestStatus.FAIL -> Color.parseColor("#FF5252")
                DeviceTestStatus.BLOCKED -> Color.parseColor("#FFB74D")
                DeviceTestStatus.NOT_SUPPORTED -> Color.GRAY
                DeviceTestStatus.NOT_TESTED -> ThemeManager.theme.textViewTheme.secondaryTextColor
            }
            holder.meta.text = "${tc.id} · ${tc.sectionId} · ${tc.testType.label} · ${st.label}"
            holder.meta.setTextColor(statusColor)
            holder.title.text = tc.title
            holder.title.setTextColor(ThemeManager.theme.textViewTheme.primaryTextColor)
            holder.itemView.setOnClickListener { openCaseDialog(tc) }
        }

        override fun getItemCount(): Int = items.size

        inner class VH(view: View, val meta: TextView, val title: TextView) : RecyclerView.ViewHolder(view)
    }

    companion object {
        const val TAG = "DeviceTestingFragment"
        fun newInstance() = DeviceTestingFragment()
    }
}
