package ai.automatio.jetbrains;

import ai.automatio.jetbrains.AutomatioApi.ApiException;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;

/** The plugin inside a real IDE platform, with a stand-in for the API. */
public class PluginTest extends BasePlatformTestCase {
    private static final String STARTED = "{\"jobId\":\"job-1\",\"status\":\"running\"}";
    private static final String DONE = "{\"jobId\":\"job-1\",\"status\":\"completed\",\"result\":\"# Three desks\\n\\nThe answer.\"}";

    private StandIn standIn;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        standIn = new StandIn();
        System.setProperty("automatio.api.url", standIn.url());
        ApiKey.save("test-key");
        TaskService.getInstance().loadState(new TaskService.Tasks());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            TaskService.getInstance().loadState(new TaskService.Tasks());
            standIn.close();
            System.clearProperty("automatio.api.url");
        } finally {
            super.tearDown();
        }
    }

    private static <T> T inBackground(Callable<T> call) throws Exception {
        return ApplicationManager.getApplication().executeOnPooledThread(call).get();
    }

    private static ApiException refused(Callable<?> call) throws Exception {
        try {
            inBackground(call);
        } catch (java.util.concurrent.ExecutionException error) {
            return com.intellij.util.ExceptionUtil.findCause(error, ApiException.class);
        }
        throw new AssertionError("The call was not refused");
    }

    private static void waitUntil(BooleanSupplier condition) {
        long end = System.currentTimeMillis() + 20_000;
        while (!condition.getAsBoolean()) {
            assertTrue("Waited 20 seconds", System.currentTimeMillis() < end);
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            try {
                Thread.sleep(50);
            } catch (InterruptedException stop) {
                throw new AssertionError(stop);
            }
        }
    }

    public void testATaskFromTheWindowToTheOpenedResult() {
        standIn.answers(200, STARTED).answers(200, DONE);
        TaskWindow.TaskPanel panel = new TaskWindow.TaskPanel(getProject());
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(TaskService.CHANGED, panel);
        panel.goal.setText("Compare three desks");
        panel.run.doClick();
        waitUntil(() -> !TaskService.getInstance().all().isEmpty() && panel.goal.getText().isEmpty());

        assertEquals("POST", standIn.requests.get(0).method());
        assertEquals("/api/v1/agent", standIn.requests.get(0).path());
        assertEquals("Bearer test-key", standIn.requests.get(0).key());
        assertTrue(standIn.requests.get(0).body().contains("\"goal\":\"Compare three desks\""));

        waitUntil(() -> "completed".equals(TaskService.getInstance().all().get(0).status));
        Screen.openResult(getProject(), TaskService.getInstance().all().get(0));
        FileEditorManager editors = FileEditorManager.getInstance(getProject());
        waitUntil(() -> editors.getOpenFiles().length == 1);
        assertEquals("Compare three desks.md", editors.getOpenFiles()[0].getName());
        assertTrue(editors.getSelectedTextEditor().getDocument().getText().startsWith("# Three desks"));
    }

    public void testALostAnswerNeverStartsASecondTask() throws Exception {
        standIn.answers(502, "").answers(200, STARTED);
        inBackground(() -> {
            TaskService.getInstance().start("goal", "title", "request-1");
            return null;
        });
        assertEquals(2, standIn.requests.stream().filter(request -> request.body().contains("\"idempotencyKey\":\"request-1\"")).count());
        assertSize(1, TaskService.getInstance().all());
    }

    public void testARefusalSaysWhatToDo() throws Exception {
        standIn.answers(402, "{\"error\":\"No credits left\",\"remedy\":{\"action\":\"Add credits.\"}}");
        ApiException error = refused(() -> {
            TaskService.getInstance().start("goal", "title", "request-1");
            return null;
        });
        assertEquals("No credits left. Add credits.", error.getMessage());
        assertEquals(1, standIn.requests.size());
        assertEmpty(TaskService.getInstance().all());
    }

    public void testPagesAndSearches() throws Exception {
        standIn.answers(200, "{\"data\":{\"title\":\"Example\",\"content\":\"Text\"}}")
            .answers(200, "{\"_storedFull\":{\"rows\":1},\"preview\":\"T\"}")
            .answers(200, "{\"data\":{\"results\":[{\"url\":\"https://example.com\",\"title\":\"Example\"}]}}");
        AutomatioApi api = new AutomatioApi("test-key", standIn.url());
        assertEquals("Text", inBackground(() -> api.readPage("https://example.com")).content());
        assertTrue(refused(() -> api.readPage("https://example.com")).getMessage().startsWith("This page is too long"));
        assertEquals("https://example.com", inBackground(() -> api.search("example")).get(0).url());
    }

    public void testNoAnswer() throws Exception {
        AutomatioApi api = new AutomatioApi("test-key", "http://127.0.0.1:1");
        assertTrue(refused(() -> {
            api.testKey();
            return null;
        }).isPassing());
    }

    public void testTheListSurvivesARestart() {
        TaskService.Tasks saved = new TaskService.Tasks();
        TaskService.Entry entry = new TaskService.Entry();
        entry.jobId = "job-9";
        entry.title = "Old task";
        entry.status = "completed";
        saved.entries.add(entry);
        TaskService.getInstance().loadState(saved);
        assertEquals("Old task", TaskService.getInstance().getState().entries.get(0).title);
    }
}
