package at.mci.inphase.health;

import android.content.Context;

import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The athlete's own data: export as one JSON file (right of access, GDPR Art. 15/20) and
 * deletion of the account with everything stored about her (Art. 17). Health Connect data
 * stays on the phone and is not touched.
 */
public final class AccountData {

    /** Folder below the cache dir that the FileProvider shares (see res/xml/file_paths.xml). */
    public static final String EXPORT_DIR = "exports";
    private static final int MAX_BATCH = 450;

    private AccountData() {
    }

    /** Collects profile, privacy settings, check-ins, ratings and daily status into a file. */
    public static CompletableFuture<File> export(Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return failed(new IllegalStateException("Not logged in"));
        String uid = user.getUid();
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        File dir = new File(context.getCacheDir(), EXPORT_DIR);

        CompletableFuture<DocumentSnapshot> profile = FirestoreFutures.of(db.collection("users").document(uid).get());
        CompletableFuture<DocumentSnapshot> privacy = FirestoreFutures.of(db.collection("privacySettings").document(uid).get());
        CompletableFuture<QuerySnapshot> checkins = FirestoreFutures.of(db.collection("readiness").whereEqualTo("userID", uid).get());
        CompletableFuture<QuerySnapshot> ratings = FirestoreFutures.of(db.collection("workloads").whereEqualTo("userID", uid).get());
        CompletableFuture<QuerySnapshot> status = FirestoreFutures.of(db.collection("dailyStatus").whereEqualTo("userID", uid).get());

        return CompletableFuture.allOf(profile, privacy, checkins, ratings, status).thenApply(ignored -> {
            try {
                JSONObject root = new JSONObject();
                root.put("exportedAt", java.time.Instant.now().toString());
                root.put("app", "InPhase");
                root.put("profile", toJson(profile.join()));
                root.put("privacySettings", toJson(privacy.join()));
                root.put("checkins", toJson(checkins.join()));
                root.put("sessionRatings", toJson(ratings.join()));
                root.put("dailyStatusSharedWithCoach", toJson(status.join()));

                if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
                File file = new File(dir, "inphase-data-" + LocalDate.now() + ".json");
                try (Writer out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                    out.write(root.toString(2));
                }
                return file;
            } catch (JSONException | IOException e) {
                throw new CompletionException(e);
            }
        });
    }

    /**
     * Deletes check-ins, ratings, daily status, privacy settings, the profile and finally the
     * login. Firebase needs a recent sign-in for that, so the password is checked first.
     * Only for athletes (a coach's team would be left without a coach).
     */
    public static CompletableFuture<Void> deleteAccount(String password) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.getEmail() == null) return failed(new IllegalStateException("Not logged in"));
        String uid = user.getUid();
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        AuthCredential credential = EmailAuthProvider.getCredential(user.getEmail(), password);

        return FirestoreFutures.of(user.reauthenticate(credential))
                .thenCompose(ok -> {
                    CompletableFuture<QuerySnapshot> checkins = FirestoreFutures.of(db.collection("readiness").whereEqualTo("userID", uid).get());
                    CompletableFuture<QuerySnapshot> ratings = FirestoreFutures.of(db.collection("workloads").whereEqualTo("userID", uid).get());
                    CompletableFuture<QuerySnapshot> status = FirestoreFutures.of(db.collection("dailyStatus").whereEqualTo("userID", uid).get());
                    return CompletableFuture.allOf(checkins, ratings, status).thenCompose(all -> {
                        List<DocumentSnapshot> docs = new ArrayList<>();
                        docs.addAll(checkins.join().getDocuments());
                        docs.addAll(ratings.join().getDocuments());
                        docs.addAll(status.join().getDocuments());
                        return deleteAll(db, docs);
                    });
                })
                .thenCompose(ok -> FirestoreFutures.of(db.collection("privacySettings").document(uid).delete()))
                // The profile last: the rules for the other collections do not need it
                .thenCompose(ok -> FirestoreFutures.of(db.collection("users").document(uid).delete()))
                .thenCompose(ok -> FirestoreFutures.of(user.delete()))
                .thenApply(ok -> null);
    }

    private static CompletableFuture<Void> deleteAll(FirebaseFirestore db, List<DocumentSnapshot> docs) {
        List<CompletableFuture<Void>> commits = new ArrayList<>();
        WriteBatch batch = null;
        int inBatch = 0;
        for (DocumentSnapshot doc : docs) {
            if (batch == null || inBatch >= MAX_BATCH) {
                if (batch != null) commits.add(FirestoreFutures.of(batch.commit()));
                batch = db.batch();
                inBatch = 0;
            }
            batch.delete(doc.getReference());
            inBatch++;
        }
        if (batch != null) commits.add(FirestoreFutures.of(batch.commit()));
        return CompletableFuture.allOf(commits.toArray(new CompletableFuture[0]));
    }

    private static Object toJson(DocumentSnapshot doc) {
        Map<String, Object> data = doc == null ? null : doc.getData();
        return data == null ? JSONObject.NULL : new JSONObject(data);
    }

    private static JSONArray toJson(QuerySnapshot snapshot) {
        JSONArray array = new JSONArray();
        for (DocumentSnapshot doc : snapshot.getDocuments()) {
            Map<String, Object> data = doc.getData();
            if (data != null) array.put(new JSONObject(data));
        }
        return array;
    }

    private static <T> CompletableFuture<T> failed(Throwable error) {
        CompletableFuture<T> future = new CompletableFuture<>();
        future.completeExceptionally(error);
        return future;
    }
}
