# Automatio AI Agent for JetBrains IDEs

Give an AI agent a task without leaving IntelliJ IDEA, PyCharm, WebStorm or another JetBrains IDE. It works on its own at [automatio.ai](https://automatio.ai), and the result opens in an editor tab.

![The task list and a result](docs/result.png)

## What you can do

Open the **Automatio** tool window on the right, or **Tools, Automatio**.

| Command | What it does |
| --- | --- |
| **Run Automatio Task** | Starts a task you describe in plain words. The agent does not see your files. |
| **Run Automatio Task with Selection** | The same, with the selected text as context. Also in the editor's context menu. |
| **Read Web Page with Automatio** | Opens the main text of a public page as Markdown. |
| **Search the Web with Automatio** | Opens the results as Markdown, with links. |

An example: select an error message, choose **Run Automatio Task with Selection**, and type `Find out what causes this and how others solved it, with links`.

The tool window keeps the last 50 tasks with their state. Double-click one to open its result. A task goes on when you close the IDE.

## Set up

1. Sign up at [automatio.ai](https://automatio.ai). It is free to start: 1,000 credits, no card.
2. Open [Integrations, API Keys](https://automatio.ai/integrations?tab=api-keys) and generate a key. Tick **Agent runs** for tasks, and **Data tools** for search and pages. **Max credits per job** limits what one task can spend.
3. Press **Set API key** in the tool window and paste the key.

A task costs what it uses. Paid plans start at $18 a month: [prices](https://automatio.ai/pricing).

## Limits

- The result is written by an AI and can be wrong or incomplete. Check it before you rely on it.
- A running task cannot be stopped from the IDE. Stop it in your chats at [automatio.ai](https://automatio.ai).
- A task holds up to 25,000 characters, the selection included.
- It needs version 2024.3 or newer.

## Your data

- The plugin talks to one service, `https://automatio.ai`: your API key with the task, search or address you gave. **Run Automatio Task with Selection** also sends the selected text and the name of its file. While a task runs, the plugin asks how it is doing.
- Tasks and results stay in your Automatio account until you delete them: [privacy policy](https://automatio.ai/privacy), [terms](https://automatio.ai/terms-of-service).
- The key is in the password storage of the IDE. The list of tasks holds the first words you typed, never the selection or the result.
- The plugin has no telemetry.

## Help

Write to [support@automatio.ai](mailto:support@automatio.ai) or open an issue here. The API is described at [automatio.ai/api-docs](https://automatio.ai/api-docs).

Build it yourself: `./gradlew buildPlugin`. Tests: `./gradlew check`. On every push, GitHub Actions also runs the JetBrains Plugin Verifier and opens the plugin in the real IDE.
