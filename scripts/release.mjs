#!/usr/bin/env node
// Publica una versión de Navigator en GitHub Releases.
//
//   pnpm release patch|minor|major|x.y.z [--notes-file cambios.md] [--dry-run]
//
// Pasos: valida el repo, sube la versión en version.properties, ejecuta las pruebas,
// compila el APK firmado, hace commit + tag anotado vX.Y.Z, empuja y crea el release
// con el APK adjunto. La app consulta /releases/latest para actualizarse.
// Si algo falla antes del commit, version.properties se restaura.

import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { copyFileSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { homedir, tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const VERSION_FILE = join(ROOT, 'version.properties');
const SIGNING_FILE = join(homedir(), '.navigator-signing', 'keystore.properties');
const APK_OUT = join(ROOT, 'app', 'build', 'outputs', 'apk', 'release', 'app-release.apk');
const DIST = join(ROOT, 'dist');
const BRANCH = 'main';
const isWindows = process.platform === 'win32';

// ---------- utilidades ----------

function fail(message) {
  console.error(`\n✖ ${message}`);
  process.exit(1);
}

function step(message) {
  console.log(`\n▸ ${message}`);
}

/** Ejecuta un binario sin shell (los argumentos no se interpretan). */
function run(cmd, args, { capture = false, allowFail = false } = {}) {
  const r = spawnSync(cmd, args, {
    cwd: ROOT,
    encoding: 'utf8',
    stdio: capture ? ['ignore', 'pipe', 'pipe'] : 'inherit',
  });
  if (r.error) {
    if (allowFail) return { ok: false, out: '', err: String(r.error) };
    fail(`No se pudo ejecutar ${cmd}: ${r.error.message}`);
  }
  const ok = r.status === 0;
  if (!ok && !allowFail) {
    fail(`${cmd} ${args.join(' ')} terminó con código ${r.status}\n${capture ? r.stderr : ''}`);
  }
  return { ok, out: (r.stdout ?? '').trim(), err: (r.stderr ?? '').trim() };
}

function gradle(tasks) {
  // Los .bat necesitan cmd.exe. Se usa la ruta absoluta porque cmd puede no buscar en el
  // directorio actual (NoDefaultCurrentDirectoryInExePath). Las tareas son constantes.
  const r = isWindows
    ? spawnSync('cmd.exe', ['/d', '/s', '/c', `""${join(ROOT, 'gradlew.bat')}" ${tasks.join(' ')}"`], {
        cwd: ROOT,
        stdio: 'inherit',
        windowsVerbatimArguments: true,
      })
    : spawnSync(join(ROOT, 'gradlew'), tasks, { cwd: ROOT, stdio: 'inherit' });
  return r.status === 0;
}

function readVersion() {
  const props = Object.fromEntries(
    readFileSync(VERSION_FILE, 'utf8')
      .split(/\r?\n/)
      .filter((l) => l.includes('='))
      .map((l) => l.split('=').map((s) => s.trim())),
  );
  const name = props.VERSION_NAME;
  const code = Number(props.VERSION_CODE);
  if (!/^\d+\.\d+\.\d+$/.test(name ?? '') || !Number.isInteger(code)) {
    fail('version.properties no tiene VERSION_NAME=x.y.z y VERSION_CODE=n válidos');
  }
  return { name, code };
}

function nextVersion(current, bump) {
  const [ma, mi, pa] = current.split('.').map(Number);
  switch (bump) {
    case 'major': return `${ma + 1}.0.0`;
    case 'minor': return `${ma}.${mi + 1}.0`;
    case 'patch': return `${ma}.${mi}.${pa + 1}`;
    default: {
      if (!/^\d+\.\d+\.\d+$/.test(bump ?? '')) fail('Uso: pnpm release patch|minor|major|x.y.z [--notes-file f] [--dry-run]');
      const cmp = (a, b) => a.split('.').map(Number).reduce((acc, n, i) => acc || n - b.split('.').map(Number)[i], 0);
      if (cmp(bump, current) <= 0) fail(`La versión ${bump} debe ser mayor que la actual (${current})`);
      return bump;
    }
  }
}

function sha256(file) {
  return createHash('sha256').update(readFileSync(file)).digest('hex');
}

// ---------- argumentos ----------

const args = process.argv.slice(2);
const dryRun = args.includes('--dry-run');
let notesFile = null;
const positional = [];
for (let i = 0; i < args.length; i++) {
  if (args[i] === '--notes-file') notesFile = args[++i] ?? fail('Falta la ruta después de --notes-file');
  else if (!args[i].startsWith('--')) positional.push(args[i]);
}
const bump = positional[0];
if (!bump) fail('Uso: pnpm release patch|minor|major|x.y.z [--notes-file f] [--dry-run]');

// ---------- comprobaciones previas ----------

step('Comprobando el repositorio');
const branch = run('git', ['rev-parse', '--abbrev-ref', 'HEAD'], { capture: true }).out;
if (branch !== BRANCH) fail(`Estás en la rama "${branch}"; publica desde "${BRANCH}".`);
const dirty = run('git', ['status', '--porcelain'], { capture: true }).out;
if (dirty) fail(`Hay cambios sin commit:\n${dirty}`);
run('git', ['fetch', '--tags', 'origin'], { capture: true });
const behind = run('git', ['rev-list', '--count', `HEAD..origin/${BRANCH}`], { capture: true, allowFail: true });
if (behind.ok && Number(behind.out) > 0) fail(`La rama local va ${behind.out} commits por detrás de origin/${BRANCH}.`);

if (!existsSync(SIGNING_FILE)) fail(`Falta la llave de firma: ${SIGNING_FILE}`);
if (!dryRun) {
  const auth = run('gh', ['auth', 'status'], { capture: true, allowFail: true });
  if (!auth.ok) fail('GitHub CLI no tiene sesión. Ejecuta: gh auth login');
}

const current = readVersion();
const version = nextVersion(current.name, bump);
const tag = `v${version}`;
const code = current.code + 1;
if (run('git', ['rev-parse', '-q', '--verify', `refs/tags/${tag}`], { capture: true, allowFail: true }).ok) {
  fail(`El tag ${tag} ya existe.`);
}
console.log(`  ${current.name} (${current.code}) → ${version} (${code})${dryRun ? '  [simulación]' : ''}`);

// ---------- notas ----------

let notes;
if (notesFile) {
  const p = resolve(process.cwd(), notesFile);
  if (!existsSync(p)) fail(`No existe el archivo de notas ${p}`);
  notes = readFileSync(p, 'utf8').trim();
} else {
  const last = run('git', ['describe', '--tags', '--abbrev=0', '--match', 'v*'], { capture: true, allowFail: true });
  const range = last.ok ? [`${last.out}..HEAD`] : [];
  const log = run('git', ['log', ...range, '--no-merges', '--pretty=format:- %s'], { capture: true }).out
    .split('\n')
    .filter((l) => l && !l.startsWith('- release:'))
    .join('\n');
  notes = log || '- Mantenimiento.';
}

// ---------- compilación ----------

const originalVersionFile = readFileSync(VERSION_FILE, 'utf8');
const restore = () => writeFileSync(VERSION_FILE, originalVersionFile);
writeFileSync(VERSION_FILE, `VERSION_NAME=${version}\nVERSION_CODE=${code}\n`);

step('Pruebas y APK firmado');
rmSync(APK_OUT, { force: true });
if (!gradle(['testDebugUnitTest', 'assembleRelease', '--console=plain'])) {
  restore();
  fail('La compilación o las pruebas fallaron; version.properties se restauró.');
}
if (!existsSync(APK_OUT)) {
  restore();
  fail(`No se generó ${APK_OUT}. ¿Está bien la llave de firma?`);
}

mkdirSync(DIST, { recursive: true });
const apkName = `navigator-${tag}.apk`;
const apkPath = join(DIST, apkName);
copyFileSync(APK_OUT, apkPath);
const hash = sha256(apkPath);
const body = `${notes}\n\n---\nAPK: \`${apkName}\`\nSHA-256: \`${hash}\`\n`;
console.log(`  ${apkPath}\n  SHA-256 ${hash}`);

if (dryRun) {
  restore();
  console.log('\n— Notas del release —\n' + body);
  console.log('Simulación terminada: no se hizo commit, tag, push ni release.');
  process.exit(0);
}

// ---------- publicación ----------

const notesTmp = join(tmpdir(), `navigator-${tag}-notes.md`);
writeFileSync(notesTmp, body);

step(`Commit y tag ${tag}`);
run('git', ['add', 'version.properties']);
run('git', ['commit', '-m', `release: ${tag}`]);
run('git', ['tag', '-a', tag, '-F', notesTmp]);

step('Push');
run('git', ['push', 'origin', BRANCH]);
run('git', ['push', 'origin', tag]);

step('Release en GitHub');
run('gh', ['release', 'create', tag, apkPath, '--verify-tag', '--title', `Navigator ${tag}`, '--notes-file', notesTmp]);
rmSync(notesTmp, { force: true });

console.log(`\n✔ Publicado ${tag}`);
