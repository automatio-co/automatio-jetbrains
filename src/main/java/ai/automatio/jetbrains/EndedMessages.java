package ai.automatio.jetbrains;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import com.intellij.openapi.wm.IdeFocusManager;
import com.intellij.openapi.wm.IdeFrame;
import org.jetbrains.annotations.NotNull;

/** Tells the user once, in the window used last, that a task has ended. */
public final class EndedMessages implements TaskService.Listener {
    @Override
    public void tasksChanged() {}

    @Override
    public void taskEnded(@NotNull TaskService.Entry task) {
        IdeFrame frame = IdeFocusManager.getGlobalInstance().getLastFocusedFrame();
        Project project = frame == null ? null : frame.getProject();
        if (project == null || project.isDisposed()) {
            Project[] open = ProjectManager.getInstance().getOpenProjects();
            if (open.length == 0) return;
            project = open[0];
        }
        Screen.showEnded(project, task);
    }
}
