package com.alphamonitor.service;

import com.alphamonitor.model.PredictionRecord;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;

/**
 * Pushes PredictionRecord objects to Firebase Firestore via the REST API.
 *
 * Setup:
 *  1. Create a Firebase project at https://console.firebase.google.com
 *  2. Enable Firestore (Native mode)
 *  3. Set Firestore rules to allow read/write (or use a service account key)
 *  4. Fill in PROJECT_ID below with your Firebase project ID
 *
 * Each prediction is stored as a Firestore document at:
 *   predictions/{record.id}
 *
 * The desktop app calls pushRecord() every time a new prediction is saved,
 * and pushUpdate() whenever a prediction's status changes (resolved/evaluated).
 *
 * For production use, replace the open rules with proper authentication.
 * Firestore REST rules for open access (dev only):
 *   rules_version = '2';
 *   service cloud.firestore {
 *     match /databases/{database}/documents {
 *       match /{document=**} {
 *         allow read, write: if true;
 *       }
 *     }
 *   }
 */
public class FirebaseSync {

    private static final Logger LOG = Logger.getLogger(FirebaseSync.class.getName());

    // ── CONFIGURE THIS ─────────────────────────────────────────────────────────
    private static final String PROJECT_ID = "alpha-monitor-25118";
    // ───────────────────────────────────────────────────────────────────────────

    private static final String BASE_URL =
            "https://firestore.googleapis.com/v1/projects/" + PROJECT_ID +
            "/databases/(default)/documents/predictions/";

    private static final int TIMEOUT_MS = 8_000;

    /**
     * Writes (or overwrites) a single PredictionRecord to Firestore.
     * Called immediately after addRecord() in PredictionTracker.
     * Runs on the calling thread — invoke from a background thread to avoid
     * blocking the UI.
     */
    public static void pushRecord(PredictionRecord r) {
        try {
            String url = BASE_URL + encode(r.getId());
            String body = toFirestoreDocument(r).toString();
            int status = patch(url, body);
            if (status < 200 || status >= 300) {
                LOG.warning("FirebaseSync: push failed for " + r.getId() + " (HTTP " + status + ")");
            }
        } catch (Exception e) {
            LOG.warning("FirebaseSync: push error for " + r.getId() + ": " + e.getMessage());
        }
    }

    /**
     * Updates only the mutable outcome fields of an existing document.
     * Called after evaluatePending() resolves a record.
     */
    public static void pushUpdate(PredictionRecord r) {
        // For simplicity, a full overwrite is fine — Firestore PATCH replaces
        // the whole document. A partial update (updateMask) would require
        // listing field paths, which adds complexity without meaningful savings.
        pushRecord(r);
    }

    /**
     * Bulk-pushes all records (useful for a one-time migration of existing
     * predictions.json data into Firestore). Throttled to avoid rate limits.
     */
    public static void pushAll(List<PredictionRecord> records) {
        for (PredictionRecord r : records) {
            pushRecord(r);
            try { Thread.sleep(100); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }
    }

    // ── Firestore REST helpers ─────────────────────────────────────────────────

    private static int patch(String urlStr, String jsonBody) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        // Java's HttpURLConnection blocks PATCH; use POST with method override header
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("X-HTTP-Method-Override", "PATCH");
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        conn.disconnect();
        return code;
    }

    /**
     * Converts a PredictionRecord to Firestore's typed-value JSON format.
     * Each field must be wrapped in a type descriptor:
     *   { "stringValue": "..." }  or  { "doubleValue": 1.23 }  etc.
     */
    private static JSONObject toFirestoreDocument(PredictionRecord r) {
        JSONObject fields = new JSONObject();

        fields.put("id",               strVal(r.getId()));
        fields.put("source",           strVal(r.getSource() != null ? r.getSource().name() : "MOMENTUM_ALERT"));
        fields.put("symbol",           strVal(r.getSymbol()));
        fields.put("pair",             strVal(r.getPair()));
        fields.put("timeframe",        strVal(r.getTimeframe()));
        fields.put("signalLabel",      strVal(r.getSignalLabel()));
        fields.put("direction",        strVal(r.getDirection() != null ? r.getDirection().name() : "BULLISH"));
        fields.put("holdHorizon",      strVal(r.getHoldHorizon()));
        fields.put("status",           strVal(r.getStatus() != null ? r.getStatus().name() : "PENDING"));

        fields.put("score",            intVal(r.getScore()));
        fields.put("bullishPoints",    intVal(r.getBullishPoints()));
        fields.put("bearishPoints",    intVal(r.getBearishPoints()));

        fields.put("entryPrice",       dblVal(r.getEntryPrice()));
        fields.put("stopLoss",         dblVal(r.getStopLoss()));
        fields.put("targetPrice",      dblVal(r.getTargetPrice()));
        fields.put("targetPrice2",     dblVal(r.getTargetPrice2()));
        fields.put("exitPrice",        dblVal(r.getExitPrice()));
        fields.put("outcomePercent",   dblVal(r.getOutcomePercent()));

        fields.put("createdAtMillis",  intVal(r.getCreatedAtMillis()));
        fields.put("dueAtMillis",      intVal(r.getDueAtMillis()));
        fields.put("resolvedAtMillis", intVal(r.getResolvedAtMillis()));

        JSONObject doc = new JSONObject();
        doc.put("fields", fields);
        return doc;
    }

    private static JSONObject strVal(String v) {
        JSONObject o = new JSONObject();
        o.put("stringValue", v != null ? v : "");
        return o;
    }

    private static JSONObject dblVal(double v) {
        JSONObject o = new JSONObject();
        o.put("doubleValue", v);
        return o;
    }

    private static JSONObject intVal(long v) {
        JSONObject o = new JSONObject();
        o.put("integerValue", v);
        return o;
    }

    private static String encode(String s) throws Exception {
        return java.net.URLEncoder.encode(s, "UTF-8");
    }
}