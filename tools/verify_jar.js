#!/usr/bin/env node
/**
 * 验证 Fabric 成品的入口、分端、资源、Java 版本与可选符号。
 * 用法 node tools/verify_jar.js [版本或当前成品路径] [新增符号1,新增符号2] [应消失符号1]
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const ROOT = path.resolve(__dirname, '..');

// Read the central directory once. Entries written with data descriptors have no local sizes.
function indexJar(b) {
  const entries = new Map();
  let i = b.length - 22;
  while (i >= 0 && b.readUInt32LE(i) !== 0x06054b50) i--;
  if (i < 0) throw new Error('缺少 ZIP 中央目录');
  const count = b.readUInt16LE(i + 10);
  let off = b.readUInt32LE(i + 16);
  for (let k = 0; k < count; k++) {
    if (b.readUInt32LE(off) !== 0x02014b50) throw new Error('无效的 ZIP 条目');
    const nl = b.readUInt16LE(off + 28);
    const el = b.readUInt16LE(off + 30);
    const cl = b.readUInt16LE(off + 32);
    const entryName = b.toString('utf8', off + 46, off + 46 + nl);
    const method = b.readUInt16LE(off + 10);
    const size = b.readUInt32LE(off + 20);
    const local = b.readUInt32LE(off + 42);
    if (entries.has(entryName)) throw new Error('重复条目 ' + entryName);
    if (method !== 0 && method !== 8) throw new Error('未知压缩方式 ' + method);
    const start = local + 30 + b.readUInt16LE(local + 26) + b.readUInt16LE(local + 28);
    entries.set(entryName, {start, size, method});
    off += 46 + nl + el + cl;
  }
  return entries;
}

function readZipEntry(name) {
  const entry = entries.get(name);
  if (!entry) return null;
  const raw = bytes.subarray(entry.start, entry.start + entry.size);
  return entry.method === 0 ? raw : zlib.inflateRawSync(raw);
}

const properties = fs.readFileSync(path.join(ROOT, 'gradle.properties'), 'utf8');
const property = name => properties.split(/\r?\n/).find(line => line.startsWith(name + '=')).split('=')[1].trim();
const loader = 'fabric';
let releaseRoot = path.basename(path.dirname(ROOT)) === '.ai' ? path.resolve(ROOT, '../..') : ROOT;
if (fs.statSync(path.join(releaseRoot, '.git'), {throwIfNoEntry: false})?.isFile()) {
  releaseRoot = path.dirname(require('node:child_process').execFileSync('git',
    ['rev-parse', '--path-format=absolute', '--git-common-dir'], {cwd: releaseRoot, encoding: 'utf8'}).trim());
}
const libs = path.join(releaseRoot, 'build', 'libs');
const arg = process.argv[2] || property('mod_version');
const version = arg.endsWith('.jar') ? property('mod_version') : arg;
const fileName = `${property('archives_base_name')}-${version}-mc${property('minecraft_version')}-${loader}.jar`;
const jar = path.join(libs, fileName);
if (path.basename(fileName) !== fileName || (arg.endsWith('.jar') && path.resolve(arg) !== jar)) {
  console.error('请使用当前分支根目录下的正式成品：' + jar);
  process.exit(2);
}
const expectPresent = (process.argv[3] || '').split(',').filter(Boolean);
const expectAbsent = (process.argv[4] || '').split(',').filter(Boolean);

if (!fs.existsSync(jar)) {
  console.error(`❌ 找不到产物 ${jar}`);
  process.exit(1);
}

let fails = 0;
const check = (label, ok, detail) => {
  if (!ok) fails++;
  console.log(`  ${ok ? 'ok  ' : 'FAIL'}  ${label}${detail ? '   —— ' + detail : ''}`);
};

const bytes = fs.readFileSync(jar);
console.log(`=== 产物自检 ${path.basename(jar)}（${bytes.length} 字节）===`);

const entries = indexJar(bytes);
const names = [...entries.keys()];
const base = 'io/github/hiroaaaa/ballsports/';
const hasClass = fqcn => entries.has(fqcn.replaceAll('.', '/') + '.class');
const json = name => JSON.parse(readZipEntry(name).toString('utf8'));
const metadata = json('fabric.mod.json');
check('Fabric 模组标识与版本', metadata.id === property('mod_id') && metadata.id === 'ballsports-liequan'
  && metadata.version === version, metadata.id + ' ' + metadata.version);
check('拒绝与旧版同时加载且不声明旧版别名', metadata.breaks?.ballsports === '*'
  && !metadata.provides?.includes('ballsports'));
check('资源和数据沿用原命名空间', !names.some(name =>
  name.startsWith('assets/' + metadata.id + '/') || name.startsWith('data/' + metadata.id + '/')));
check('Minecraft 版本', metadata.depends.minecraft === property('minecraft_version'), metadata.depends.minecraft);
check('Fabric Loader 最低版本', metadata.depends.fabricloader === '>=' + property('loader_version'), metadata.depends.fabricloader);
check('Fabric API 最低版本', metadata.depends['fabric-api'] === '>=' + property('fabric_version').split('+')[0], metadata.depends['fabric-api']);
check('洌泉联动不锁版本', metadata.suggests?.['touhoulittlemaid-liequan'] === '*');
for (const id of ['touhoulittlemaid-liequan', 'openysm_showcase_client', 'openysm_showcase_server', 'openysm_showcase_core', 'hmi_animations', 'modmenu']) {
  check(id + ' 可选且不锁版本', !metadata.depends[id] && !metadata.breaks?.[id] &&
    (metadata.suggests?.[id] ?? '*') === '*' && (metadata.recommends?.[id] ?? '*') === '*');
}
for (const key of ['main', 'client', 'modmenu', 'little_maid_extension']) {
  const values = metadata.entrypoints[key];
  check('入口 ' + key, values?.length === 1 && hasClass(values[0]), values?.[0]);
}
for (const api of ['PlatformHelper', 'ClientPlatformHelper']) {
  const implementation = readZipEntry('META-INF/services/io.github.hiroaaaa.ballsports.core.platform.' + api)?.toString().trim();
  check('SPI ' + api, !!implementation && hasClass(implementation), implementation);
}
for (const config of ['ballsports.mixins.json', 'ballsports.maid.mixins.json']) {
  const mixins = json(config);
  const all = [...mixins.mixins, ...mixins.client];
  check(config, metadata.mixins.includes(config) && mixins.compatibilityLevel === 'JAVA_25'
    && all.every(cls => hasClass(mixins.package + '.' + cls)) && (!mixins.plugin || hasClass(mixins.plugin)));
}
const classes = names.filter(name => name.endsWith('.class'));
const unexpected = names.filter(name => name.endsWith('.jar') || name.endsWith('mods.toml') ||
  (name.endsWith('.class') && (!name.startsWith(base) || /\/(neo)?forge\//.test(name))));
check('未打入其他加载器、测试或外部依赖', !unexpected.length, unexpected.slice(0, 3).join(', '));
const wrongJava = classes.filter(name => {
  const cls = readZipEntry(name);
  return cls.readUInt32BE(0) !== 0xcafebabe || cls.readUInt16BE(6) !== 69;
});
check('全部类文件均为 Java 25', classes.length > 0 && !wrongJava.length && metadata.depends.java === '>=25',
      classes.length + ' classes ' + wrongJava.slice(0, 3).join(', '));
check('许可证与署名', entries.has('LICENSE_ballsports') && entries.has('CREDITS.md'));
const assets = 'assets/ballsports/';
const english = json(assets + 'lang/en_us.json');
const chinese = json(assets + 'lang/zh_cn.json');
const en = Object.keys(english).sort();
const zh = Object.keys(chinese).sort();
check('Mod Menu 按独立 ID 显示双语信息', ['name', 'summary', 'description'].every(field => {
  const key = 'modmenu.' + field + 'Translation.' + metadata.id;
  return english[key] && chinese[key];
}));
check('中英文键完全一致', en.length > 0 && JSON.stringify(en) === JSON.stringify(zh), en.length + ' keys');
const argumentsIn = text => (text.replace(/%%/g, '').match(/%(?:\d+\$)?[sdf]/g) || []).length;
const mismatchedLabels = en.filter(key =>
  ![chinese[key], english[key]].every(value => typeof value === 'string' && value.trim()) ||
  argumentsIn(chinese[key]) !== argumentsIn(english[key]));
check('双语文本非空且参数数量一致', !mismatchedLabels.length, mismatchedLabels.slice(0, 8).join(', '));
const audio = names.filter(n => n.startsWith(assets + 'sounds/') && n.endsWith('.ogg'));
const invalid = audio.filter(n => {
  const ogg = readZipEntry(n);
  const packet = 27 + ogg[26];
  return ogg.toString('ascii', 0, 4) !== 'OggS' || ogg[packet] !== 1 ||
    ogg.toString('ascii', packet + 1, packet + 7) !== 'vorbis' || ogg[packet + 11] !== 1;
});
check('3D 音效均为单声道 Ogg Vorbis', audio.length > 0 && !invalid.length, audio.length + ' sounds ' + invalid.slice(0, 3).join(', '));
const missing = [];
for (const def of Object.values(json(assets + 'sounds.json'))) {
  for (const effect of def.sounds) {
    const name = typeof effect === 'string' ? effect : effect.name;
    if (effect.type !== 'event' && name.startsWith('ballsports:') &&
        !entries.has(assets + 'sounds/' + name.slice('ballsports:'.length) + '.ogg')) missing.push(name);
  }
}
check('声音事件引用完整', !missing.length, missing.slice(0, 3).join(', '));
for (const folder of [assets + 'items/', 'data/ballsports/recipe/']) {
  const files = names.filter(n => n.startsWith(folder) && n.endsWith('.json'));
  const ok = files.every(n => {
    const value = json(n);
    return folder.endsWith('items/') ? value.model?.type : value.type;
  });
  check(folder, files.length > 0 && ok, files.length + ' files');
}

const recipes = names.filter(n => n.startsWith('data/ballsports/recipe/') && n.endsWith('.json')
  && json(n).type !== 'ballsports:paddle_assembly');
const missingUnlocks = recipes.filter(n => {
  const id = n.slice('data/ballsports/recipe/'.length, -5);
  const adv = 'data/ballsports/advancement/recipes/misc/' + id + '.json';
  return !entries.has(adv) || !json(adv).rewards?.recipes?.includes('ballsports:' + id);
});
check('配方书可展示的配方均有解锁进度', recipes.length > 0 && !missingUnlocks.length,
  recipes.length + ' recipes ' + missingUnlocks.slice(0, 3).join(', '));

const DEFAULT_CLASS = 'io/github/hiroaaaa/ballsports/sport/pingpong/entity/PingPongBallEntity.class';
const classCache = new Map();
function classOf(spec) {
  const at = spec.indexOf('@');
  const clsPath = at < 0 ? DEFAULT_CLASS : spec.slice(at + 1) + '.class';
  if (!classCache.has(clsPath)) {
    classCache.set(clsPath, readZipEntry(clsPath));
  }
  return { name: at < 0 ? spec : spec.slice(0, at), bytes: classCache.get(clsPath), clsPath };
}

const entityClass = readZipEntry(DEFAULT_CLASS);
check('核心实体字节码存在', !!entityClass);

/**
 * 检查一个"期望存在"的符号。
 *
 * 【语法扩展】除了 class 符号（`名字` 或 `名字@com/…/Class`），
 * 还支持**资源文件**：写成 `assets/pingpong/models/item/xxx.json` 这样带路径的，
 * 就直接在 jar 条目里找它 —— 模型/贴图这类资源没法用"类符号"校验，
 * 但"有没有打进产物"同样必须验（用户遇到过改了模型却没生效的情况）。
 */
function checkPresent(spec) {
  // 【判断顺序】先看有没有 @（class 符号），再看有没有 /（资源路径）。
  // 反过来会把 `符号@com/…/Class` 误判成资源路径 —— 第一版就是这么错的。
  const isResource = !spec.includes('@') && spec.includes('/');
  if (isResource) {
    const found = readZipEntry(spec) !== null;
    check(`产物含资源 ${spec}`, found);
    return;
  }
  const { name, bytes: cls, clsPath } = classOf(spec);
  if (!cls) {
    check(`含新增符号 ${name}`, false, `类不存在：${clsPath}`);
  } else {
    check(`含新增符号 ${name}`, cls.includes(Buffer.from(name)), clsPath);
  }
}

/** 检查一个"期望不存在"的符号（只支持 class 符号） */
function checkAbsent(spec) {
  const { name, bytes: cls, clsPath } = classOf(spec);
  if (!cls) {
    check(`已清除旧符号 ${name}`, false, `类不存在：${clsPath}`);
  } else {
    check(`已清除旧符号 ${name}`, !cls.includes(Buffer.from(name)), clsPath);
  }
}

for (const spec of expectPresent) {
  checkPresent(spec);
}
for (const spec of expectAbsent) {
  checkAbsent(spec);
}

console.log('SHA256 ' + require('node:crypto').createHash('sha256').update(bytes).digest('hex'));
console.log(`\n===== ${fails === 0 ? '产物自检通过 ✅' : fails + ' 项异常 ❌'} =====`);
process.exit(fails === 0 ? 0 : 1);
