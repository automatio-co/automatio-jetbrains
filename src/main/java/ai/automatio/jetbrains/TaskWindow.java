package ai.automatio.jetbrains;

import ai.automatio.jetbrains.TaskService.Entry;
import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.CollectionListModel;
import com.intellij.ui.ColoredListCellRenderer;
import com.intellij.ui.DoubleClickListener;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBList;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.util.text.DateFormatUtil;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;

import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.UUID;
import java.util.function.Consumer;

/** The tool window: a field for the task, and the list of the tasks you started. */
public final class TaskWindow implements ToolWindowFactory, DumbAware {
    static final String ID = "Automatio";

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow window) {
        TaskPanel panel = new TaskPanel(project);
        Content content = ContentFactory.getInstance().createContent(panel, null, false);
        content.setPreferredFocusableComponent(panel.goal);
        window.getContentManager().addContent(content);
        project.getMessageBus().connect(content).subscribe(TaskService.CHANGED, panel);
    }

    static final class TaskPanel extends JPanel implements TaskService.Listener {
        final JBTextArea goal = new JBTextArea(4, 20);
        final JButton run = new JButton("Run Task");
        private final CollectionListModel<Entry> rows = new CollectionListModel<>();
        private final JBList<Entry> list = new JBList<>(rows);
        private final Project project;
        /** Goes with the words in the field: pressing the button twice, or again after an error, starts one task. */
        private String requestId = "";
        private String requested = "";

        TaskPanel(@NotNull Project project) {
            super(new BorderLayout(0, JBUI.scale(8)));
            this.project = project;
            setBorder(JBUI.Borders.empty(8));

            goal.setLineWrap(true);
            goal.setWrapStyleWord(true);
            goal.getEmptyText().setText("Describe a task in plain words");
            goal.getAccessibleContext().setAccessibleName("Task");
            goal.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "run");
            goal.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.META_DOWN_MASK), "run");
            goal.getActionMap().put("run", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    start();
                }
            });
            run.addActionListener(event -> start());

            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            buttons.add(run);
            ActionLink key = new ActionLink("Set API key", (ActionListener) event -> Actions.askForKey(project));
            key.setBorder(JBUI.Borders.emptyLeft(12));
            buttons.add(key);

            JPanel top = new JPanel(new BorderLayout(0, JBUI.scale(6)));
            top.add(new JBScrollPane(goal), BorderLayout.CENTER);
            top.add(buttons, BorderLayout.SOUTH);
            add(top, BorderLayout.NORTH);

            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.setCellRenderer(new Row());
            list.getEmptyText().setText("The tasks you start are listed here");
            list.getAccessibleContext().setAccessibleName("Tasks");
            new DoubleClickListener() {
                @Override
                protected boolean onDoubleClick(@NotNull MouseEvent event) {
                    openSelected();
                    return true;
                }
            }.installOn(list);
            list.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
            list.getActionMap().put("open", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    openSelected();
                }
            });
            add(new JBScrollPane(list), BorderLayout.CENTER);

            JPanel below = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(8), 0));
            below.add(link("Open result", () -> openSelected()));
            below.add(link("Open in Automatio", () -> withSelected(entry -> BrowserUtil.browse(Documents.chatUrl(entry.jobId)))));
            below.add(link("Remove from list", () -> withSelected(TaskService.getInstance()::forget)));
            add(below, BorderLayout.SOUTH);

            rows.replaceAll(TaskService.getInstance().all());
        }

        private @NotNull ActionLink link(@NotNull String text, @NotNull Runnable onClick) {
            ActionLink link = new ActionLink(text, (ActionListener) event -> onClick.run());
            link.setEnabled(false);
            list.addListSelectionListener(event -> link.setEnabled(list.getSelectedValue() != null));
            return link;
        }

        void start() {
            String typed = goal.getText().strip();
            if (typed.isEmpty()) return;
            if (!typed.equals(requested)) {
                requested = typed;
                requestId = UUID.randomUUID().toString();
            }
            Screen.startTask(project, typed, Documents.title(typed), requestId, () -> {
                goal.setText("");
                requested = "";
            });
        }

        private void openSelected() {
            withSelected(entry -> Screen.openResult(project, entry));
        }

        private void withSelected(@NotNull Consumer<Entry> action) {
            Entry entry = list.getSelectedValue();
            if (entry != null) action.accept(entry);
        }

        @Override
        public void tasksChanged() {
            ApplicationManager.getApplication().invokeLater(() -> {
                Entry selected = list.getSelectedValue();
                rows.replaceAll(TaskService.getInstance().all());
                if (selected != null) list.setSelectedValue(selected, false);
            }, project.getDisposed());
        }
    }

    private static final class Row extends ColoredListCellRenderer<Entry> {
        @Override
        protected void customizeCellRenderer(@NotNull JList<? extends Entry> list, Entry entry, int index, boolean selected, boolean hasFocus) {
            setBorder(JBUI.Borders.empty(4, 6));
            append(entry.label() + "  ", SimpleTextAttributes.GRAYED_ATTRIBUTES);
            append(entry.title);
            setToolTipText("Started " + DateFormatUtil.formatPrettyDateTime(entry.startedAt));
        }
    }
}
