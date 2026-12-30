package ai.automatio.jetbrains;

import ai.automatio.jetbrains.AutomatioApi.ApiException;
import ai.automatio.jetbrains.TaskService.Entry;
import com.intellij.ide.BrowserUtil;
import com.intellij.notification.Notification;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.testFramework.LightVirtualFile;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/** What the plugin shows: tabs, messages, and a progress bar for each call. */
final class Screen {
    interface Call<T> {
        T run() throws ApiException;
    }

    private Screen() {}

    /** Runs a call in the background and hands the answer to the drawing thread. A refused call becomes a message. */
    static <T> void inBackground(@NotNull Project project, @NotNull String title, @NotNull Call<T> call, @NotNull Consumer<T> onAnswer) {
        ProgressManager.getInstance().run(new Task.Backgroundable(project, title, false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    T answer = call.run();
                    ApplicationManager.getApplication().invokeLater(() -> onAnswer.accept(answer), project.getDisposed());
                } catch (ApiException error) {
                    showError(project, error);
                }
            }
        });
    }

    static void startTask(@NotNull Project project, @NotNull String goal, @NotNull String title, @NotNull String requestId, @NotNull Runnable onStarted) {
        if (goal.length() > AutomatioApi.LONGEST_GOAL) {
            show(project, "This is too long. A task holds up to 25,000 characters, the selection included.", NotificationType.WARNING);
            return;
        }
        inBackground(project, "Starting the Automatio task", () -> {
            TaskService.getInstance().start(goal, title, requestId);
            return title;
        }, started -> onStarted.run());
    }

    static void openResult(@NotNull Project project, @NotNull Entry entry) {
        inBackground(project, "Getting the result from Automatio", () -> ApiKey.api().getTask(entry.jobId),
            task -> openMarkdown(project, entry.title, Documents.result(task)));
    }

    static void openMarkdown(@NotNull Project project, @NotNull String title, @NotNull String text) {
        new OpenFileDescriptor(project, new LightVirtualFile(Documents.fileName(title), StringUtil.convertLineSeparators(text))).navigate(true);
    }

    static void showEnded(@NotNull Project project, @NotNull Entry entry) {
        boolean isDone = "completed".equals(entry.status);
        Notification message = message(entry.label() + ": " + entry.title, isDone ? NotificationType.INFORMATION : NotificationType.WARNING);
        if (isDone) {
            message.addAction(NotificationAction.createSimpleExpiring("Open result", () -> openResult(project, entry)));
        } else {
            message.addAction(NotificationAction.createSimpleExpiring("Open in Automatio", () -> BrowserUtil.browse(Documents.chatUrl(entry.jobId))));
        }
        message.notify(project);
    }

    static void show(@NotNull Project project, @NotNull String text, @NotNull NotificationType type) {
        message(text, type).notify(project);
    }

    private static void showError(@NotNull Project project, @NotNull ApiException error) {
        Notification message = message(error.getMessage(), NotificationType.ERROR);
        if (error.status == 401) message.addAction(NotificationAction.createSimpleExpiring("Set API key", () -> Actions.askForKey(project)));
        message.notify(project);
    }

    private static @NotNull Notification message(@NotNull String text, @NotNull NotificationType type) {
        return new Notification("Automatio", "Automatio", StringUtil.escapeXmlEntities(text), type);
    }
}
