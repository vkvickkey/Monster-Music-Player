package com.madmax.player.ui.preferences.sub

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.madmax.player.adapters.ui.lists.AdapterArtistWhitelist
import com.madmax.player.databinding.DialogAddWhitelistedArtistBinding
import com.madmax.player.databinding.FragmentGenericRecyclerViewBinding
import com.madmax.player.decorations.popups.SimpleDialog
import com.madmax.player.extensions.fragments.MediaFragment
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.repository.repositories.ArtistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ArtistWhitelist : MediaFragment() {

    private lateinit var binding: FragmentGenericRecyclerViewBinding
    private val allArtists = mutableListOf<String>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentGenericRecyclerViewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireHiddenMiniPlayer()

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val artists = ArtistRepository(requireContext())
                .fetchArtists()
                .mapNotNull {
                    it.name
                }.distinct()

            allArtists.clear()
            allArtists.addAll(artists)
        }

        val adapter = buildAdapter()
        binding.recyclerView.adapter = adapter
    }

    private fun buildAdapter(): AdapterArtistWhitelist {
        val adapter = AdapterArtistWhitelist(
                onAdd = {
                    showAddDialog()
                },
                onRemove = { artist ->
                    LibraryPreferences.removeWhitelistedArtist(artist)
                    refreshList()
                }
        )

        adapter.submitList(LibraryPreferences.getArtistWhitelist().toList().sorted())
        return adapter
    }

    private fun showAddDialog() {
        SimpleDialog.Builder(
                container = requireContainerView(),
                inflateBinding = DialogAddWhitelistedArtistBinding::inflate)
            .onViewCreated { _ ->
                /* no-op */
            }.onDialogInflated { dialogBinding, dismiss, _ ->
                dialogBinding.editText.showInput()

                dialogBinding.editText.doAfterTextChanged { s ->
                    val input = s?.toString() ?: ""

                    if (input.isBlank()) {
                        dialogBinding.editText.clearHint()
                        return@doAfterTextChanged
                    }

                    val match = allArtists.firstOrNull {
                        it.startsWith(input, ignoreCase = true)
                    }

                    if (match != null) {
                        val remaining = match.substring(input.length)
                        dialogBinding.editText.finalVerificationHint = match
                        dialogBinding.editText.drawHint(input, remaining)
                    } else {
                        dialogBinding.editText.clearHint()
                    }
                }

                dialogBinding.save.setOnClickListener {
                    val label = dialogBinding.editText.text.toString().trim()

                    if (label.isNotEmpty()) {
                        LibraryPreferences.addWhitelistedArtist(label)
                        refreshList()
                        dismiss()
                    }
                }

                dialogBinding.cancel.setOnClickListener {
                    dismiss()
                }
            }.onDismiss {
                /* no-op */
            }
            .build()
            .show()
    }

    private fun refreshList() {
        (binding.recyclerView.adapter as? AdapterArtistWhitelist)?.submitList(
                LibraryPreferences.getArtistWhitelist().toList().sorted()
        )
    }

    override fun getTransitionType(): TransitionType {
        return TransitionType.DRIFT
    }

    override val wantsMiniPlayerVisible: Boolean
        get() = false

    companion object {
        fun newInstance(): ArtistWhitelist {
            return ArtistWhitelist()
        }

        const val TAG = "ArtistWhitelist"
    }
}
