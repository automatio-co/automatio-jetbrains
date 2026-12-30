package ai.automatio.jetbrains;

import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.UUID;

/** The commands in the menu Tools, Automatio. */
public final class Actions {
    private Actions() {}

    /** A command that needs an open project. */
    private abstract static class ProjectAction extends DumbAwareAction {
        abstract void run(@NotNull Project project, @NotNull AnActionEvent event);

        @Override
        public final void actionPerformed(@NotNull AnActionEvent event) {
            Project project = event.getProject();
            if (project != null) run(project, event);
        }

        @Override
        public void update(@NotNull AnActionEvent event) {
            event.getPresentation().setEnabledAndVisible(event.getProject() != null);
        }

        @Override
        public @NotNull ActionUpdateThread getActionUpdateThread() {
            return ActionUpdateThread.BGT;
        }
    }

    public static final class RunTask extends ProjectAction {
        @Override
        void run(@NotNull Project project, @NotNull AnActionEvent event) {
            openWindow(project);
        }
    }

    public static final class RunTaskWithSelection extends ProjectAction {
        @Override
        public void update(@NotNull AnActionEvent event) {
            Editor editor = event.getData(CommonDataKeys.EDITOR);
            event.getPresentation().setEnabledAndVisible(event.getProject() != null && editor != null && editor.getSelectionModel().hasSelection());
        }

        @Override
        void run(@NotNull Project project, @NotNull AnActionEvent event) {
            Editor editor = event.getData(CommonDataKeys.EDITOR);
            String selection = editor == null ? null : editor.getSelectionModel().getSelectedText();
            if (selection == null) return;
            VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
            String fileName = file == null ? "without a name" : file.getName();
            String typed = ask(project, "Run Automatio Task with Selection",
                "What should the agent do with this text?\nThe selected text (" + String.format(Locale.US, "%,d", selection.length()) + " characters) and the name of its file are sent to automatio.ai.");
            if (typed == null) return;
            Screen.startTask(project, Documents.goalWithSelection(typed, fileName, selection), Documents.title(typed), UUID.randomUUID().toString(), () -> openWindow(project));
        }
    }

    public static final class ReadPage extends ProjectAction {
        @Override
        void run(@NotNull Project project, @NotNull AnActionEvent event) {
            String typed = ask(project, "Read Web Page with Automatio", "Address of a public page:");
            if (typed == null) return;
            String url = Documents.webAddress(typed);
            if (url == null) {
                Screen.show(project, "This is not a web address: " + typed, NotificationType.WARNING);
                return;
            }
            Screen.inBackground(project, "Reading " + url, () -> ApiKey.api().readPage(url),
                page -> Screen.openMarkdown(project, page.title() == null ? url : page.title(), Documents.page(page)));
        }
    }

    public static final class Search extends ProjectAction {
        @Override
        void run(@NotNull Project project, @NotNull AnActionEvent event) {
            String query = ask(project, "Search the Web with Automatio", "What are you looking for?");
            if (query == null) return;
            Screen.inBackground(project, "Searching the web", () -> ApiKey.api().search(query),
                hits -> Screen.openMarkdown(project, query, Documents.hits(query, hits)));
        }
    }

    public static final class SetKey extends ProjectAction {
        @Override
        void run(@NotNull Project project, @NotNull AnActionEvent event) {
            askForKey(project);
        }
    }

    static void askForKey(@NotNull Project project) {
        String typed = Messages.showPasswordDialog(project,
            "Make a key at " + AutomatioApi.KEYS_URL + "\nTick Agent runs for tasks, and Data tools for search and pages.", "Automatio API Key", null);
        if (typed == null || typed.isBlank()) return;
        String key = typed.strip();
        Screen.inBackground(project, "Checking the API key", () -> {
            new AutomatioApi(key).testKey();
            ApiKey.save(key);
            return key;
        }, saved -> Screen.show(project, "Your API key works and is saved.", NotificationType.INFORMATION));
    }

    private static void openWindow(@NotNull Project project) {
        ToolWindow window = ToolWindowManager.getInstance(project).getToolWindow(TaskWindow.ID);
        if (window != null) window.activate(null);
    }

    private static String ask(@NotNull Project project, @NotNull String title, @NotNull String question) {
        String typed = Messages.showInputDialog(project, question, title, null);
        return typed == null || typed.isBlank() ? null : typed.strip();
    }
}
