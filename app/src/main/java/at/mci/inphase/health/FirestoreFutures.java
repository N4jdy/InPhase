package at.mci.inphase.health;

import com.google.android.gms.tasks.Task;

import java.util.concurrent.CompletableFuture;

/** Bridges Firebase Tasks to CompletableFuture, so they combine with the Health Connect calls. */
final class FirestoreFutures {

    private FirestoreFutures() {
    }

    static <T> CompletableFuture<T> of(Task<T> task) {
        CompletableFuture<T> future = new CompletableFuture<>();
        task.addOnCompleteListener(t -> {
            if (t.isSuccessful()) {
                future.complete(t.getResult());
            } else {
                future.completeExceptionally(t.getException() != null
                        ? t.getException() : new IllegalStateException("Firestore task failed"));
            }
        });
        return future;
    }
}
