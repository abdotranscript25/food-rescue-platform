// Vérifie que TOUT ce que le code importe est déclaré dans package.json (et que rien ne « triche » depuis un dossier parent).
// Lancé en CI avant l'installation : si une dépendance manque, l'échec est immédiat et lisible (au lieu de dizaines d'erreurs TypeScript).
// Usage (depuis le dossier du frontend) :  node scripts/check-dependencies.mjs
import { execSync } from 'node:child_process';
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs';
import { builtinModules } from 'node:module';
import { dirname, extname, join, resolve } from 'node:path';

const root = process.cwd();
const pkg = JSON.parse(readFileSync(join(root, 'package.json'), 'utf8'));
const declared = new Set([
  ...Object.keys(pkg.dependencies ?? {}),
  ...Object.keys(pkg.devDependencies ?? {}),
  ...Object.keys(pkg.optionalDependencies ?? {}),
]);
const problems = [];
const warnings = [];

// ---------- 1. Fichiers à analyser : src/ + fichiers de configuration à la racine ----------
const CODE = new Set(['.ts', '.tsx', '.js', '.jsx', '.mjs', '.cjs']);
const files = [];
function walk(dir) {
  for (const name of readdirSync(dir)) {
    if (name === 'node_modules' || name === 'dist' || name.startsWith('.')) continue;
    const full = join(dir, name);
    if (statSync(full).isDirectory()) walk(full);
    else if (CODE.has(extname(name)) || extname(name) === '.css') files.push(full);
  }
}
if (existsSync(join(root, 'src'))) walk(join(root, 'src'));
for (const name of readdirSync(root)) {
  if (/^(vite|vitest|eslint|tailwind|postcss)\.config\.(ts|js|mjs|cjs)$/.test(name)) files.push(join(root, name));
}

// ---------- 2. Imports « paquet » trouvés dans le code ----------
const builtins = new Set([...builtinModules, ...builtinModules.map((m) => `node:${m}`)]);
const importRes = [
  /\bfrom\s+['"]([^'"\n]+)['"]/g, // import x from 'y' / export ... from 'y'
  /\bimport\s+['"]([^'"\n]+)['"]/g, // import 'y'
  /\bimport\(\s*['"]([^'"\n]+)['"]\s*\)/g, // import('y')
  /\brequire\(\s*['"]([^'"\n]+)['"]\s*\)/g, // require('y')
  /@import\s+(?:url\()?['"]([^'"\n]+)['"]/g, // CSS : @import "tailwindcss"
  /@plugin\s+['"]([^'"\n]+)['"]/g, // CSS Tailwind : @plugin "..."
];
const packageOf = (spec) => {
  if (spec.startsWith('.') || spec.startsWith('/') || spec.startsWith('@/') || spec.startsWith('~/')) return null; // fichiers locaux / alias
  if (/^(https?:|data:|virtual:)/.test(spec) || builtins.has(spec)) return null;
  const parts = spec.split('/');
  return spec.startsWith('@') ? parts.slice(0, 2).join('/') : parts[0];
};
const usedBy = new Map(); // paquet -> fichiers
for (const file of files) {
  const source = readFileSync(file, 'utf8');
  for (const re of importRes) {
    for (const match of source.matchAll(re)) {
      const name = packageOf(match[1]);
      if (!name) continue;
      if (!usedBy.has(name)) usedBy.set(name, new Set());
      usedBy.get(name).add(file.replace(root + '/', '').replace(root + '\\', ''));
    }
  }
}

const missing = [...usedBy.keys()].filter((name) => !declared.has(name)).sort();
if (missing.length > 0) {
  const onlyConfig = (name) => [...usedBy.get(name)].every((f) => !f.startsWith('src'));
  const runtime = missing.filter((m) => !onlyConfig(m));
  const dev = missing.filter(onlyConfig);
  const lines = missing.map((m) => `   - ${m}   (utilisé dans : ${[...usedBy.get(m)].slice(0, 3).join(', ')}${usedBy.get(m).size > 3 ? ', …' : ''})`);
  problems.push(
    `Dépendances importées mais NON déclarées dans package.json :\n${lines.join('\n')}\n` +
      `   Correction (dans CE dossier) :\n` +
      (runtime.length ? `     npm install ${runtime.join(' ')}\n` : '') +
      (dev.length ? `     npm install -D ${dev.join(' ')}\n` : '') +
      `   puis committez package.json ET package-lock.json.`
  );
}

// ---------- 3. Un dossier parent ne doit pas fournir des dépendances « par accident » ----------
// Node remonte les dossiers pour trouver node_modules : un « npm install » lancé par erreur à la racine du dépôt masque les
// dépendances manquantes en local, mais la CI (qui part d'un dépôt propre) échoue.
let parent = dirname(resolve(root));
for (let i = 0; i < 3 && parent !== dirname(parent); i += 1, parent = dirname(parent)) {
  if (existsSync(join(parent, 'node_modules')) || existsSync(join(parent, 'package.json'))) {
    const msg =
      `Un projet npm existe dans un dossier PARENT (${parent}) : package.json et/ou node_modules.\n` +
      `   Il peut fournir des paquets que ce dossier ne déclare pas (ça « marche chez vous », pas en CI).\n` +
      `   Supprimez-les s'ils ont été créés par erreur (npm install lancé au mauvais endroit).`;
    (process.env.CI ? problems : warnings).push(msg);
    break;
  }
}

// ---------- 4. Rien de généré ne doit être versionné ----------
try {
  const tracked = execSync('git ls-files', { cwd: root, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'], maxBuffer: 64 * 1024 * 1024 }).split('\n');
  const bad = tracked.filter((f) => /(^|\/)node_modules\//.test(f) || /(^|\/)dist\//.test(f));
  if (bad.length > 0) {
    problems.push(
      `${bad.length} fichier(s) généré(s) sont versionnés dans Git (ex. ${bad[0]}).\n` +
        `   Les binaires de node_modules sont propres à UN système (Windows ≠ Linux) : c'est la cause de l'erreur\n` +
        `   « Cannot find module '../lightningcss.linux-x64-gnu.node' ». Correction :\n` +
        `     git rm -r --cached node_modules dist   (depuis le dossier concerné) puis ajoutez-les à .gitignore.`
    );
  }
} catch {
  // pas de dépôt Git ou git absent : contrôle ignoré
}

// ---------- Résultat ----------
for (const w of warnings) console.warn(`⚠️  ${w}\n`);
if (problems.length > 0) {
  for (const p of problems) console.error(`❌ ${p}\n`);
  process.exit(1);
}
console.log(`✅ Dépendances cohérentes : ${usedBy.size} paquets utilisés, tous déclarés dans package.json.`);
