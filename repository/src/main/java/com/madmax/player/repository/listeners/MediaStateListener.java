package com.madmax.player.repository.listeners;

import com.madmax.player.repository.models.Audio;

public interface MediaStateListener {
    void onAudioChange(Audio audio);
}
