// PostToolUse hook (Edit, Write), run with asyncRewake: after an edit to Java code, api.yml or the generator
// templates, compiles main and test code in the background. A compile takes about 35 seconds, so it never holds up
// the edit. On a compile error, or a build that can't start or runs out of time, it exits 2, which wakes Claude with
// the reason on stderr.
// One build at a time: a lock directory in target/ stops a second build, and an edit made during a build makes it
// run once more. The whole hook stays within BUDGET_MS, below the 600 s timeout in settings.json, because Claude Code
// discards the output of a hook it has to cancel.
import { spawn, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

const BUDGET_MS = 480_000;
const LAST_PASS_MS = 5_000; // with less time left than this, report the last result rather than start a new pass
const STALE_MS = 660_000; // older than any hook can run (600 s), so its owner is gone even if its PID was reused
const FRESH_MS = 10_000; // a lock this young with no owner file yet is being taken, not abandoned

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
const deadline = started + BUDGET_MS;
const myId = `${process.pid}-${started}-${Math.random().toString(36).slice(2)}`;
const stateDir = path.join(projectDir, 'target', 'claude-hooks');
const lockDir = path.join(stateDir, 'compile-lock');
const ownerFile = path.join(lockDir, 'owner.json');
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

function readOwner(dir = lockDir) {
	try {
		return JSON.parse(fs.readFileSync(path.join(dir, 'owner.json'), 'utf8'));
	}
	catch {
		return null; // not written yet, or gone
	}
}

function lockAge() {
	try {
		return Date.now() - fs.statSync(lockDir).mtimeMs;
	}
	catch {
		return null; // no lock
	}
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

function request() {
	fs.mkdirSync(stateDir, { recursive: true });
	fs.writeFileSync(requested, `${Date.now()} ${process.pid}`);
}

// Takes the lock, or returns false when another hook holds it: that hook sees this edit's request and compiles
// again. Creating a directory is atomic, so two hooks can't both create it. A stale lock (its owner gone, or older
// than any hook can run) is first renamed aside; only if the renamed lock is the stale one this hook read is it
// deleted, otherwise it is a new lock taken in between, and it goes back.
// Known limit, accepted (CHG-36): with a stale lock and three hooks within milliseconds, the put-back below can
// fail or replace a fresh lock, and two builds can run on target/ at once (whether two concurrent test-compiles on
// target/ interfere was not tested). With a stale lock that has no owner file yet, a hook can also delete a lock
// another hook created a moment ago, which then exits 1 with a stack trace instead of a report. The edit is
// still compiled by the other hook, unless the deletion came on its last attempt, when no hook compiles it (all of
// this from reading the code, not tested). Closing it would need a lock identity other than its path and owner file,
// which costs more than this convenience is worth; the rules are enforced by the guard and the deny rules, not this
// hook.
function acquire() {
	for (let attempt = 0; attempt < 5; attempt++) {
		fs.mkdirSync(stateDir, { recursive: true });
		try {
			fs.mkdirSync(lockDir);
			fs.writeFileSync(ownerFile, JSON.stringify({ id: myId, pid: process.pid, started }));
			return true;
		}
		catch (error) {
			if (error.code !== 'EEXIST') {
				throw error;
			}
		}
		const owner = readOwner();
		const age = lockAge();
		if (age === null) {
			continue; // released meanwhile
		}
		const live = owner === null ? age < FRESH_MS : running(owner.pid) && Date.now() - owner.started < STALE_MS;
		if (live) {
			return false;
		}
		const aside = `${lockDir}.stale-${myId}-${attempt}`;
		try {
			fs.renameSync(lockDir, aside);
		}
		catch {
			continue; // another hook moved it first
		}
		if ((readOwner(aside)?.id ?? null) !== (owner?.id ?? null)) {
			try {
				fs.renameSync(aside, lockDir);
			}
			catch {
				fs.rmSync(aside, { recursive: true, force: true }); // a third lock exists: the known limit above
			}
			return false;
		}
		fs.rmSync(aside, { recursive: true, force: true });
	}
	return false;
}

// 'mine', 'missing' (deleted, for example by mvnw clean) or 'other' (another hook holds it)
function holder() {
	if (readOwner()?.id === myId) {
		return 'mine';
	}
	return lockAge() === null ? 'missing' : 'other';
}

function stillMine() {
	const state = holder();
	return state === 'mine' || (state === 'missing' && acquire());
}

function release() {
	if (holder() === 'mine') {
		fs.rmSync(lockDir, { recursive: true, force: true });
	}
}

let current = null; // the running mvnw, killed with its children if the build outlives the budget or the hook ends

function killTree(child) {
	try {
		if (process.platform === 'win32') {
			spawnSync('taskkill', ['/pid', String(child.pid), '/t', '/f']);
		}
		else {
			process.kill(-child.pid, 'SIGKILL'); // the child leads its own process group (detached)
		}
	}
	catch (error) {
		if (error.code !== 'ESRCH') {
			throw error; // ESRCH: it ended before the kill
		}
	}
}

// Stopped from outside (where the platform sends a signal): end the build too, and free the lock. A hard kill, such
// as TerminateProcess on Windows, runs no handler; the build then ends on its own and the lock goes stale.
for (const signal of ['SIGTERM', 'SIGHUP', 'SIGINT']) {
	process.on(signal, () => {
		if (current) {
			killTree(current);
		}
		release();
		process.exit(1);
	});
}

function compile(offline) {
	const args = ['-q', '-B', ...(offline ? ['-o'] : []), 'test-compile'];
	const child = process.platform === 'win32'
		? spawn('cmd.exe', ['/d', '/c', path.join(projectDir, 'mvnw.cmd'), ...args], { cwd: projectDir })
		: spawn('./mvnw', args, { cwd: projectDir, detached: true });
	current = child;
	let output = '';
	child.stdout.on('data', (chunk) => output += chunk);
	child.stderr.on('data', (chunk) => output += chunk);
	return new Promise((resolve) => {
		let timedOut = false;
		const timer = setTimeout(() => {
			timedOut = true;
			killTree(child);
		}, Math.max(deadline - Date.now(), 0));
		const done = (status, error) => {
			clearTimeout(timer);
			current = null;
			resolve({ status, output, error, timedOut });
		};
		child.on('error', (error) => done(null, error.message));
		child.on('close', (status) => done(status, null));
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

function describe(result) {
	if (result.error) {
		return `Compile could not start: ${result.error}`;
	}
	const lines = result.output.split(/\r?\n/);
	const atSource = sourceErrors(lines);
	const errors = lines.filter((line) => line.startsWith('[ERROR]'));
	const shown = (atSource.length > 0 ? atSource : errors.length > 0 ? errors : lines).slice(0, 60).join('\n');
	return `Compile failed (mvnw test-compile):\n${shown}`;
}

function fail(message) {
	process.stderr.write(`${message}\n(after editing ${relative}; .claude/hooks/compile-after-edit.mjs)\n`);
	process.exit(2);
}

request();
if (!acquire()) {
	process.exit(0); // another hook holds the lock and compiles this edit
}
let result = null; // the last pass that finished
let timedOut = false;
let skipped = false; // an edit is waiting, but there was no time left to compile it
try {
	for (;;) {
		// The loop comes back here only when an edit came after the last pass started, so stopping now leaves that
		// edit uncompiled, and it is reported.
		if (result !== null && deadline - Date.now() < LAST_PASS_MS) {
			skipped = true;
			break;
		}
		const seen = readOrEmpty(requested);
		let pass = await compile(true);
		if (!pass.timedOut && pass.status !== 0 && /offline mode/i.test(pass.output)) {
			pass = await compile(false); // a dependency isn't in the local repository yet
		}
		if (pass.timedOut) {
			timedOut = true;
			break;
		}
		result = pass;
		if (readOrEmpty(requested) !== seen) {
			if (!stillMine()) {
				process.exit(0); // another hook took the lock; it compiles the newer edit and reports
			}
			continue; // an edit came during this pass
		}
		release();
		// An edit whose request landed after the last check found the lock taken: compile again for it, unless a
		// newer hook has taken the lock and does so.
		if (readOrEmpty(requested) === seen) {
			break;
		}
		if (!acquire()) {
			process.exit(0);
		}
	}
}
finally {
	release();
}

const before = result !== null && result.status !== 0 ? `\nThe compile before it:\n${describe(result)}` : '';
if (timedOut) {
	fail(`Compile stopped after ${Math.round((Date.now() - started) / 1000)} s without a result: run mvnw.cmd`
			+ ` test-compile yourself${before}`);
}
if (skipped) {
	fail(`Compile time ran out after ${Math.round((Date.now() - started) / 1000)} s with an edit not yet compiled:`
			+ ` run mvnw.cmd test-compile yourself${before}`);
}
if (result.status !== 0) {
	fail(describe(result));
}
process.exit(0);
