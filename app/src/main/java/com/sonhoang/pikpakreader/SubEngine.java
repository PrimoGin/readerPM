package com.sonhoang.pikpakreader;

import androidx.media3.exoplayer.audio.TeeAudioProcessor;

/**
 * Something that turns the film's sound into subtitles while it plays: PikPak's AI Subtitle
 * ({@link AiSubtitle}) or the phone's own speech recognition ({@link AutoSub}).
 * The players hand it the sound (ExoPlayer through {@link #audioSink()}, VLC through {@link #feed})
 * and tell it where the film is.
 */
interface SubEngine {
    /** ExoPlayer's audio tap. */
    TeeAudioProcessor.AudioBufferSink audioSink();
    /** 16 kHz mono 16-bit sound decoded by someone else (VLC), with where it starts in the film. Any thread. */
    void feed(short[] pcm, int n, long positionMs);
    /** Where the film is now. Main thread. */
    void setPosition(long ms);
    void pause();
    void resume();
    /** The user jumped to {@code ms}. Main thread. */
    void seeked(long ms);
    /** Words later (positive) or earlier, in ms. Main thread. */
    void setOffset(long ms);
    void close();
    /** A line for the menu header (quota, progress), or "". */
    String statusText();
}
