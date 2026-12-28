// PostToolUse hook (Edit, Write), run with asyncRewake: after an edit to Java code, api.yml or the generator
// templates, compiles main and test code in the background. A compile takes about 35 seconds, so it never holds up
// the edit. On a compile error, or a build that can't start or runs out of time, it exits 2, which wakes Claude with
// the reason on stderr.
// One build at a time: a lock in target/ stops a second build, and an edit made during a build makes it run once
// more. The whole hook stays within BUDGET_MS, below the 600 s timeout in settings.json, because Claude Code discards
// the output of a hook it has to cancel.
import { spawn, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

const BUDGET_MS = 480_000;
const STALE_MS = 660_000; // older than any hook can run (600 s), so its owner is gone even if its PID was reused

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

const started = Date.now();
const stateDir = path.join(projectDir, 'target', 'claude-hooks');
const lock = path.join(stateDir, 'compile.lock');
const requested = path.join(stateDir, 'compile.requested');

function readOrEmpty(file) {
	try {
		return fs.readFileSync(file, 'utf8');
	}
	catch (error) {
		if (error.code === 'ENOENT') {
			return ''; // deleted, for example by mvnw clean during a build
		}
		throw error;
	}
}

function request() {
	fs.mkdirSync(stateDir, { recursive: true });
	fs.writeFileSync(requested, `${Date.now()} ${process.pid}`);
}

function running(pid) {
	try {
		process.kill(pid, 0);
		return true;
	}
	catch (error) {
		return error.code === 'EPERM'; // it exists but belongs to someone else
	}
}

// Takes the lock, or returns false when another live hook holds it: that hook sees this edit's request and
// compiles again. A stale lock (its owner gone, or older than any hook can run) is deleted and taken with the same
// exclusive create, so two hooks can't both take it over.
function acquire() {
	for (let attempt = 0; attempt < 5; attempt++) {
		try {
			fs.mkdirSync(stateDir, { recursive: true });
			fs.writeFileSync(lock, JSON.stringify({ pid: process.pid, started: Date.now() }), { flag: 'wx' });
			return true;
		}
		catch (error) {
			if (error.code !== 'EEXIST') {
				throw error;
			}
		}
		let owner;
		try {
			owner = JSON.parse(readOrEmpty(lock) || 'null');
		}
		catch {
			owner = null; // half written or from an older version of this hook
		}
		if (owner && running(owner.pid) && Date.now() - owner.started < STALE_MS) {
			return false;
		}
		fs.rmSync(lock, { force: true });
	}
	return false;
}

function release() {
	fs.rmSync(lock, { force: true });
}

// Runs mvnw and kills its whole process tree if it outlives the budget (on Windows, killing cmd.exe alone would
// leave Maven's java running).
function compile(offline, deadline) {
	const args = ['-q', '-B', ...(offline ? ['-o'] : []), 'test-compile'];
	const child = process.platform === 'win32'
		? spawn('cmd.exe', ['/d', '/c', path.join(projectDir, 'mvnw.cmd'), ...args], { cwd: projectDir })
		: spawn('./mvnw', args, { cwd: projectDir, detached: true });
	let output = '';
	child.stdout.on('data', (chunk) => output += chunk);
	child.stderr.on('data', (chunk) => output += chunk);
	return new Promise((resolve) => {
		let timedOut = false;
		const timer = setTimeout(() => {
			timedOut = true;
			if (process.platform === 'win32') {
				spawnSync('taskkill', ['/pid', String(child.pid), '/t', '/f']);
			}
			else {
				process.kill(-child.pid, 'SIGKILL');
			}
		}, Math.max(deadline - Date.now(), 0));
		child.on('error', (error) => {
			clearTimeout(timer);
			resolve({ status: null, output, error: error.message, timedOut });
		});
		child.on('close', (status) => {
			clearTimeout(timer);
			resolve({ status, output, error: null, timedOut });
		});
	});
}

// The compiler's own lines for each error: the [ERROR] line naming the source line, and the lines javac prints
// under it without a prefix, such as "symbol:" and "location:".
function sourceErrors(lines) {
	const shown = [];
	let inError = false;
	for (const line of lines) {
		if (/^\[ERROR\] .+\.java:\[\d+,\d+\]/.test(line)) {
			inError = true;
			if (!shown.includes(line)) {
				shown.push(line);
			}
		}
		else if (inError && line.trim() !== '' && !line.startsWith('[')) {
			shown.push(line);
		}
		else {
			inError = false;
		}
	}
	return shown;
}

function fail(message) {
	process.stderr.write(`${message}\n(after editing ${relative}; .claude/hooks/compile-after-edit.mjs)\n`);
	process.exit(2);
}

request();
const deadline = started + BUDGET_MS;
let result = null;
while (acquire()) {
	let seen;
	try {
		do {
			seen = readOrEmpty(requested);
			result = await compile(true, deadline);
			if (result.status !== 0 && !result.timedOut && /offline mode/i.test(result.output)) {
				result = await compile(false, deadline); // a dependency isn't in the local repository yet
			}
		} while (!result.timedOut && readOrEmpty(requested) !== seen);
	}
	finally {
		release();
	}
	// An edit whose request landed after the last check but before the release found the lock taken and left its
	// compile to this hook: compile again for it.
	if (result.timedOut || readOrEmpty(requested) === seen) {
		break;
	}
}
if (result === null) {
	process.exit(0); // another hook holds the lock and compiles this edit
}

if (result.timedOut) {
	fail(`Compile stopped after ${Math.round((Date.now() - started) / 1000)} s without a result: run mvnw.cmd test-compile yourself`);
}
if (result.error) {
	fail(`Compile could not start: ${result.error}`);
}
if (result.status !== 0) {
	const lines = result.output.split(/\r?\n/);
	const atSource = sourceErrors(lines);
	const errors = lines.filter((line) => line.startsWith('[ERROR]'));
	const shown = (atSource.length > 0 ? atSource : errors.length > 0 ? errors : lines).slice(0, 60).join('\n');
	fail(`Compile failed (mvnw test-compile):\n${shown}`);
}
process.exit(0);
