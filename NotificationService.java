package com.alphamonitor.service;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.awt.AWTException;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;

/**
 * Handles desktop-level notifications (system tray popups) and
 * audible alert sounds when new high-value signals are found.
 *
 * Uses java.awt.SystemTray for cross-platform tray notifications since
 * JavaFX has no built-in equivalent. Falls back silently if the tray
 * is unavailable (e.g. some Linux desktop environments).
 *
 * Alert sounds are generated and played with javax.sound.sampled
 * (pure JDK, no javafx-media module required).
 */
public class NotificationService {

    private TrayIcon trayIcon;
    private boolean trayAvailable = false;

    public NotificationService() {
        initTray();
    }

    private void initTray() {
        if (!SystemTray.isSupported()) {
            trayAvailable = false;
            return;
        }
        try {
            SystemTray tray = SystemTray.getSystemTray();

            // Simple generated icon (16x16 colored circle) so we don't need an image asset.
            BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            g.setColor(new java.awt.Color(0x1D, 0x9E, 0x75));
            g.fillOval(0, 0, 16, 16);
            g.dispose();

            trayIcon = new TrayIcon(image, "Alpha Alert & Hedge Monitor");
            trayIcon.setImageAutoSize(true);
            tray.add(trayIcon);
            trayAvailable = true;
        } catch (AWTException e) {
            trayAvailable = false;
        }
    }

    /**
     * Shows a system tray notification balloon, if supported.
     * Safe to call from any thread.
     */
    public void showAlert(String title, String message) {
        if (trayAvailable && trayIcon != null) {
            trayIcon.displayMessage(title, message, TrayIcon.MessageType.INFO);
        }
    }

    /**
     * Plays a short alert tone (generated sine-wave beep) using
     * javax.sound.sampled. Runs on a background thread so it never
     * blocks the JavaFX Application Thread; playback failures are
     * silently ignored (e.g. headless environments with no mixer).
     */
    public void playAlertSound() {
        Thread t = new Thread(() -> {
            try {
                float sampleRate = 22050f;
                double durationSec = 0.18;
                double freq = 880.0;
                int numSamples = (int) (sampleRate * durationSec);

                byte[] pcm = new byte[numSamples * 2];
                for (int i = 0; i < numSamples; i++) {
                    double time = i / sampleRate;
                    double envelope = Math.exp(-4.0 * time); // decay
                    short sample = (short) (Math.sin(2 * Math.PI * freq * time) * envelope * Short.MAX_VALUE * 0.3);
                    pcm[i * 2] = (byte) (sample & 0xFF);
                    pcm[i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
                }

                AudioFormat format = new AudioFormat(sampleRate, 16, 1, true, false);
                try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                    line.open(format);
                    line.start();
                    line.write(pcm, 0, pcm.length);
                    line.drain();
                }
            } catch (Exception ignored) {
                // Audio playback is best-effort; ignore failures (e.g. no audio device).
            }
        }, "alert-sound");
        t.setDaemon(true);
        t.start();
    }

    public boolean isTrayAvailable() {
        return trayAvailable;
    }
}