const fs = require('fs');
const path = require('path');
const dir = process.env.CLAUDE_PROJECT_DIR || process.cwd();
const log = path.join(dir, '.claude', 'context', 'TOOLS_USED.md');
function readInput(cb) {
  let s = '';
  process.stdin.on('data', d => (s += d));
  process.stdin.on('end', () => { let j = {}; try { j = JSON.parse(s || '{}'); } catch (e) {} try { cb(j); } catch (e) {} process.exit(0); });
}
function append(text) {
  try { fs.mkdirSync(path.dirname(log), { recursive: true }); fs.appendFileSync(log, text); } catch (e) {}
}
function time() { return new Date().toTimeString().slice(0, 8); }
function cell(s, n) { return String(s || '').replace(/\r?\n/g, ' ').replace(/\|/g, '\\|').slice(0, n || 100); }
function rel(p) { if (!p) return ''; return path.relative(dir, p).split(path.sep).join('/'); }
function rulesFor(file) {
  const out = [];
  try {
    const rdir = path.join(dir, '.claude', 'rules');
    for (const f of fs.readdirSync(rdir)) {
      const txt = fs.readFileSync(path.join(rdir, f), 'utf8');
      const fm = txt.match(/^---[\s\S]*?---/);
      if (!fm) continue;
      const globs = [...fm[0].matchAll(/-\s*"([^"]+)"/g)].map(m => m[1]);
      for (const g of globs) {
        const re = new RegExp('^' + g.replace(/[.+^${}()|[\]\\]/g, '\\$&').replace(/\*\*\//g, '\u0001').replace(/\*\*/g, '\u0002').replace(/\*/g, '[^/]*').replace(/\u0001/g, '(?:.*/)?').replace(/\u0002/g, '.*') + '$');
        if (re.test(file)) { out.push(f.replace(/\.md$/, '')); break; }
      }
    }
  } catch (e) {}
  return out.join(', ');
}
module.exports = { readInput, append, time, cell, rel, rulesFor };
