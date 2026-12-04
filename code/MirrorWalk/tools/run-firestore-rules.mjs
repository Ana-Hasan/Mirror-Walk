import { spawn } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const firebaseCli = path.join(root, 'node_modules', 'firebase-tools', 'lib', 'bin', 'firebase.js');
const command = spawn(
  process.execPath,
  [firebaseCli, 'emulators:exec', '--only', 'firestore', '--project', 'demo-mirrorwalk', 'node tools/firestore-rules.test.mjs'],
  {
    cwd: root,
    env: { ...process.env, CI: 'true' },
    stdio: ['inherit', 'pipe', 'pipe']
  }
);

let transcript = '';
let testCompleted = false;

for (const stream of [command.stdout, command.stderr]) {
  stream.on('data', chunk => {
    const text = chunk.toString();
    transcript += text;
    if (transcript.includes('RULES_TESTS_PASSED')) testCompleted = true;
    (stream === command.stdout ? process.stdout : process.stderr).write(chunk);
  });
}

command.on('error', error => {
  console.error(`Could not start Firebase CLI: ${error.message}`);
  process.exitCode = 1;
});

command.on('close', (code, signal) => {
  if (code === 0) return;
  if (testCompleted) {
    console.warn(
      `Firebase CLI returned ${code ?? signal} during emulator shutdown after all Firestore rule assertions passed.`
    );
    return;
  }
  process.exitCode = code ?? 1;
});
