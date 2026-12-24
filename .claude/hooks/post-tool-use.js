const { readInput, append, time, cell, rel, rulesFor } = require('./lib');
readInput(j => {
  const tool = j.tool_name || '?';
  const ti = j.tool_input || {};
  let detail = '', rules = '';
  if (['Read', 'Write', 'Edit', 'MultiEdit'].includes(tool)) {
    detail = rel(ti.file_path);
    if (tool !== 'Read') rules = rulesFor(detail);
  } else if (tool === 'Bash') detail = ti.command;
  else if (tool === 'Task' || tool === 'Agent') detail = `${ti.subagent_type || ''}: ${ti.description || ''}`;
  else if (tool === 'Skill') detail = ti.skill || ti.command || ti.name || '';
  else detail = '';
  append(`| ${time()} | ${tool} | ${cell(detail, 110)} | ${cell(rules, 40)} |\n`);
});
