const { readInput, append, time, cell } = require('./lib');
readInput(j => {
  append(`\n## Task start (${time()})\n\n> ${cell(j.prompt, 300)}\n\n| Time | Tool | Detail | Rules matched |\n|---|---|---|---|\n`);
});
