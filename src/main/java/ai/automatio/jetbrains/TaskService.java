package ai.automatio.jetbrains;

import ai.automatio.jetbrains.AutomatioApi.ApiException;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.components.RoamingType;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.messages.Topic;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Starts tasks, keeps the list of them over a restart, and asks how the running ones are doing. */
@Service(Service.Level.APP)
@State(name = "AutomatioTasks", storages = @Storage(value = "automatio-tasks.xml", roamingType = RoamingType.DISABLED))
public final class TaskService implements PersistentStateComponent<TaskService.Tasks>, Disposable {
    static final Topic<Listener> CHANGED = Topic.create("Automatio tasks", Listener.class);

    private static final int MOST_KEPT = 50;
    private static final int POLL_SECONDS = 4;
    private static final int LONGEST_PAUSE_SECONDS = 60;
    private static final int START_ATTEMPTS = 3;

    public interface Listener {
        void tasksChanged();

        /** Called once, when a task has ended or needs an answer. */
        default void taskEnded(@NotNull Entry task) {}
    }

    /** One row of the list. The words of the selection and the result are not kept here. */
    public static final class Entry {
        public String jobId = "";
        public String title = "";
        public String status = "running";
        public long startedAt;

        boolean isRunning() {
            return "running".equals(status);
        }

        @NotNull String label() {
            return switch (status) {
                case "running" -> "Working";
                case "awaiting_input" -> "Needs an answer from you";
                case "completed" -> "Done";
                case "failed" -> "Failed";
                case "cancelled" -> "Stopped";
                default -> status;
            };
        }
    }

    public static final class Tasks {
        public List<Entry> entries = new ArrayList<>();
    }

    private final List<Entry> entries = new ArrayList<>();
    private ScheduledFuture<?> nextPoll;
    private int failures;

    static TaskService getInstance() {
        return ApplicationManager.getApplication().getService(TaskService.class);
    }

    @Override
    public synchronized @NotNull Tasks getState() {
        Tasks state = new Tasks();
        state.entries = new ArrayList<>(entries);
        return state;
    }

    @Override
    public synchronized void loadState(@NotNull Tasks state) {
        entries.clear();
        entries.addAll(state.entries);
        pollLater(1);
    }

    synchronized @NotNull List<Entry> all() {
        return List.copyOf(entries);
    }

    /** Blocks until the task has a number. After a lost connection it asks again for the same task, not for a second one. */
    void start(@NotNull String goal, @NotNull String title, @NotNull String requestId) throws ApiException {
        AutomatioApi api = ApiKey.api();
        AutomatioApi.Task started = null;
        for (int attempt = 1; started == null; attempt++) {
            try {
                started = api.startTask(goal, requestId);
            } catch (ApiException error) {
                if (!error.isPassing() || attempt == START_ATTEMPTS) throw error;
            }
        }
        Entry entry = new Entry();
        entry.jobId = started.jobId();
        entry.title = title;
        entry.startedAt = System.currentTimeMillis();
        synchronized (this) {
            entries.removeIf(other -> other.jobId.equals(entry.jobId));
            entries.add(0, entry);
            while (entries.size() > MOST_KEPT) entries.remove(entries.size() - 1);
            failures = 0;
            pollLater(POLL_SECONDS);
        }
        tell(Listener::tasksChanged);
    }

    /** Removes a row from the list. The task itself stays in the account. */
    void forget(@NotNull Entry entry) {
        synchronized (this) {
            entries.remove(entry);
        }
        tell(Listener::tasksChanged);
    }

    private synchronized void pollLater(int seconds) {
        if (nextPoll != null) nextPoll.cancel(false);
        nextPoll = entries.stream().anyMatch(Entry::isRunning)
            ? AppExecutorUtil.getAppScheduledExecutorService().schedule(this::poll, seconds, TimeUnit.SECONDS)
            : null;
    }

    private void poll() {
        List<Entry> ended = new ArrayList<>();
        boolean isUnreachable = false;
        for (Entry entry : all()) {
            if (!entry.isRunning()) continue;
            try {
                String status = ApiKey.api().getTask(entry.jobId).status();
                if (!"running".equals(status)) {
                    synchronized (this) {
                        entry.status = status;
                    }
                    ended.add(entry);
                }
            } catch (ApiException error) {
                // Offline, busy, or a key that was changed: the task goes on, so it is asked again later.
                isUnreachable = true;
                break;
            }
        }
        synchronized (this) {
            failures = isUnreachable ? failures + 1 : 0;
            pollLater(Math.min(POLL_SECONDS << Math.min(failures, 5), LONGEST_PAUSE_SECONDS));
        }
        if (ended.isEmpty()) return;
        tell(Listener::tasksChanged);
        for (Entry entry : ended) tell(listener -> listener.taskEnded(entry));
    }

    private static void tell(@NotNull Consumer<Listener> message) {
        message.accept(ApplicationManager.getApplication().getMessageBus().syncPublisher(CHANGED));
    }

    @Override
    public synchronized void dispose() {
        if (nextPoll != null) nextPoll.cancel(false);
    }
}
