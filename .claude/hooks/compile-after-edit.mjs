// PostToolUse hook (Edit, Write), run with asyncRewake: after an edit to Java code, api.yml or the generator
// templates, compiles main and test code in the background. A compile takes about 35 seconds, so it never holds up
// the edit. On a compile error it exits 2, which wakes Claude with the errors on stderr.
// One build at a time: a lock in target/ stops a second build, and an edit made during a build makes it run once more.
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

const input = JSON.parse(await new Promise((resolve) => {
	let data = '';
	process.stdin.on('data', (chunk) => data += chunk);
	process.stdin.on('end', () => resolve(data || '{}'));
}));

const projectDir = process.env.CLAUDE_PROJECT_DIR || input.cwd || process.cwd();
const target = input.tool_input?.file_path;
if (!target) {
	process.exit(0);
}
const relative = path.relative(projectDir, path.resolve(input.cwd || projectDir, target)).split(path.sep).join('/');
const compiles = /^src\/.+\.java$/.test(relative) || relative === 'src/main/resources/api.yml'
		|| relative.startsWith('src/main/openapi-templates/');
if (!compiles) {
	process.exit(0);
}

const stateDir = path.join(projectDir, 'target', 'claude-hooks');
const lock = path.join(stateDir, 'compile.lock');
const requested = path.join(stateDir, 'compile.requested');
fs.mkdirSync(stateDir, { recursive: true });
fs.writeFileSync(requested, String(Date.now()));

function running(pid) {
	try {
		process.kill(pid, 0);
		return true;
	}
	catch {
		return false;
	}
}

try {
	fs.writeFileSync(lock, String(process.pid), { flag: 'wx' });
}
catch {
	const owner = Number(fs.readFileSync(lock, 'utf8'));
	if (running(owner)) {
		process.exit(0); // the running build sees this edit's request and compiles again
	}
	fs.writeFileSync(lock, String(process.pid));
}

function compile(offline) {
	const args = ['-q', '-B', ...(offline ? ['-o'] : []), 'test-compile'];
	const result = process.platform === 'win32'
		? spawnSync('cmd.exe', ['/d', '/c', path.join(projectDir, 'mvnw.cmd'), ...args], { cwd: projectDir, encoding: 'utf8' })
		: spawnSync('./mvnw', args, { cwd: projectDir, encoding: 'utf8' });
	return { status: result.status, output: `${result.stdout ?? ''}${result.stderr ?? ''}` };
}

let result;
try {
	let seen;
	do {
		seen = fs.readFileSync(requested, 'utf8');
		result = compile(true);
		if (result.status !== 0 && /offline mode/i.test(result.output)) {
			result = compile(false); // a dependency isn't in the local repository yet
		}
	} while (fs.readFileSync(requested, 'utf8') !== seen);
}
finally {
	fs.rmSync(lock, { force: true });
}

if (result.status !== 0) {
	const lines = result.output.split(/\r?\n/);
	const atSource = [...new Set(lines.filter((line) => /^\[ERROR\] .+\.java:\[\d+,\d+\]/.test(line)))];
	const errors = lines.filter((line) => line.startsWith('[ERROR]'));
	const shown = (atSource.length > 0 ? atSource : errors.length > 0 ? errors : lines).slice(0, 40).join('\n');
	process.stderr.write(`Compile failed after editing ${relative} (mvnw test-compile, .claude/hooks/compile-after-edit.mjs):\n${shown}\n`);
	process.exit(2);
}
process.exit(0);
