# MCP setup

## Playwright MCP

The project uses the [Playwright MCP server](https://github.com/microsoft/playwright-mcp) so the QA agent can drive a real browser.

- **Configuration**: `.mcp.json` at the repository root (project scope, shared through git).
- **Windows**: the server is started with `cmd /c npx @playwright/mcp@latest` because native Windows needs the `cmd /c` wrapper to run `npx`.
- **Requirements**: Node.js 18 or newer. The first run downloads the package and a browser.

### Verify the connection

1. Start Claude Code in the repository root and approve the project MCP server when asked.
2. Run `/mcp`: `playwright` must show as **connected**, with its browser tools listed.
3. Last verified: /mcp showed playwright connected with 25 tools.

### Who uses it

Only the `qa` agent (`.claude/agents/qa.md`) lists the Playwright tools, explicitly, one by one. The other agents have no browser access (least privilege).

### Target

The application exposes Swagger UI at `http://localhost:8080/swagger-ui/index.html`, which the QA agent uses as the browser interface to the API.
