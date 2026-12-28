// PreToolUse hook (Edit, Write, NotebookEdit): refuses edits to files no agent may change by hand (AGENTS.md).
// Reads the hook's JSON on stdin; exit 2 blocks the edit, and stderr tells Claude why and what to change instead.
// Covers only the edit tools: a shell command that writes a file is not seen here (the deny rules in settings.json
// cover the shell for .env). settings.json sets "onFailure": "block", so if this script crashes, times out or can't
// start, the edit is blocked rather than let through.
// Rules are matched on the file's real path, as the file system resolves it, not on the text Claude passed: Windows
// reaches the same file through 8.3 short names (ENV~1 for .env), a \\?\ prefix, a data stream suffix (.env::$DATA)
// and trailing dots or spaces (.env.). A path that can't be resolved, and a network or device path, is blocked.
import fs from 'node:fs';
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
const given = path.resolve(input.cwd || projectDir, target);

function block(shown, reason) {
	process.stderr.write(`Blocked by .claude/hooks/guard-edits.mjs: ${shown}: ${reason}\n`);
	process.exit(2);
}

// \\server\share\… and \\.\device\… can name a project file by another route; \\?\C:\… is a local path.
if (/^[\\/]{2}(?![?][\\/][a-z]:)/i.test(given)) {
	block(given, 'it is a network or device path. Edit the file through its path in the project instead.');
}
const local = given.replace(/^[\\/]{2}[?][\\/](?=[a-z]:)/i, '');

// Each part without a data stream suffix and without trailing dots and spaces, as Windows reads it; then the real
// path of the longest part that exists (which resolves short names and the case of each name), plus the rest.
const { root } = path.parse(local);
const parts = local.slice(root.length).split(/[\\/]/).filter(Boolean)
		.map((part) => part.replace(/:.*$/, '').replace(/[. ]+$/, ''));
let existing = parts.length;
while (existing > 0 && !fs.existsSync(path.join(root, ...parts.slice(0, existing)))) {
	existing--;
}
let real;
try {
	real = path.join(fs.realpathSync.native(path.join(root, ...parts.slice(0, existing))), ...parts.slice(existing));
}
catch {
	block(given, 'its real path could not be resolved, so the edit rules cannot be checked.');
}
const relative = path.relative(fs.realpathSync.native(projectDir), real).split(path.sep).join('/');
const inProject = relative !== '' && !relative.startsWith('../') && relative !== '..' && !path.isAbsolute(relative);
const segments = relative.split('/');
const name = segments.at(-1);
const shown = inProject ? relative : real;

// Names are compared ignoring case, as Windows and macOS file systems resolve them.
if (/^\.env(\..+)?$/i.test(name) && name.toLowerCase() !== '.env.example') {
	block(shown, 'it holds secrets, which no agent reads or writes (AGENTS.md). '
			+ 'Add a variable name to .env.example instead.');
}
if (/MapperImpl\.java$/i.test(name)) {
	block(shown, 'MapStruct generates it. Change the mapper interface instead.');
}
// Only the build output in the project's own target/: a source package or folder named target stays editable
// (.gitignore keeps src/main/**/target/ tracked).
if (inProject && segments[0].toLowerCase() === 'target') {
	block(shown, 'it is build output, regenerated on every build; '
			+ 'generated code comes from api.yml or the mapper interface.');
}
process.exit(0);
