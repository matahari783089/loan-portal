// PreToolUse hook (Edit, Write, NotebookEdit): refuses edits to files no agent may change by hand (AGENTS.md).
// Reads the hook's JSON on stdin; exit 2 blocks the edit, and stderr tells Claude why and what to change instead.
// Covers only the edit tools: a shell command that writes a file is not seen here (the deny rules in settings.json
// cover the shell for .env). settings.json sets "onFailure": "block", so if this script crashes, times out or can't
// start, the edit is blocked rather than let through.
import path from 'node:path';

const input = JSON.parse(await new Promise((resolve) => {
	let data = '';
	process.stdin.on('data', (chunk) => data += chunk);
	process.stdin.on('end', () => resolve(data || '{}'));
}));

const target = input.tool_input?.file_path ?? input.tool_input?.notebook_path;
if (!target) {
	process.exit(0);
}

const projectDir = process.env.CLAUDE_PROJECT_DIR || input.cwd || process.cwd();
const relative = path.relative(projectDir, path.resolve(input.cwd || projectDir, target)).split(path.sep).join('/');
// Each part as Windows resolves it: without a data stream suffix (".env::$DATA" is .env) and without trailing dots
// and spaces (".env." and "target " are .env and target). Names are then compared ignoring case.
const segments = relative.split('/').map((part) => part.replace(/:.*$/, '').replace(/[. ]+$/, ''));
const name = segments.at(-1);

function block(reason) {
	process.stderr.write(`Blocked by .claude/hooks/guard-edits.mjs: ${relative}: ${reason}\n`);
	process.exit(2);
}

if (/^\.env(\..+)?$/i.test(name) && name.toLowerCase() !== '.env.example') {
	block('it holds secrets, which no agent reads or writes (AGENTS.md). Add a variable name to .env.example instead.');
}
// Names are compared ignoring case, as Windows and macOS file systems resolve them.
if (/MapperImpl\.java$/i.test(name)) {
	block('MapStruct generates it. Change the mapper interface instead.');
}
// Only the build output in the project's own target/: a source package or folder named target stays editable
// (.gitignore keeps src/main/**/target/ tracked).
if (segments[0].toLowerCase() === 'target') {
	block('it is build output, regenerated on every build; generated code comes from api.yml or the mapper interface.');
}
process.exit(0);
