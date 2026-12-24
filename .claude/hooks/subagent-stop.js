const { readInput, append, time, cell } = require('./lib');
readInput(j => {
  const name = j.agent_type || j.subagent_type || j.agent_name || j.agent_id || 'subagent';
  const u = j.usage || {};
  const tokens = u.output_tokens || u.total_tokens ? `tokens: ${u.input_tokens || 0} in / ${u.output_tokens || 0} out` : 'tokens: n/a';
  append(`| ${time()} | Agent | ${cell(name, 40)} (done) | ${tokens} |\n`);
});
