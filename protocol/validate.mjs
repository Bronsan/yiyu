// 忆隅 场景描述协议 v1 校验脚本（零依赖，Node 18+）：node protocol/validate.mjs
// 1) 从 yiyu_prototype.html 取出协议核心（<script id="core">），在 vm 里执行；
// 2) 用 scene.schema.json / scene-diff.schema.json 做结构校验（内置 JSON Schema 子集校验器）；
// 3) 再用协议核心做语义校验（资产、槽位、容量、配色、记忆绑定）与 diff 应用测试。
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const dir = path.dirname(fileURLToPath(import.meta.url));
const html = readFileSync(path.join(dir, '..', 'yiyu_prototype.html'), 'utf8');
const core = html.match(/<script id="core">([\s\S]*?)<\/script>/)[1];
const Y = vm.runInNewContext(core + '\n;YIYU', { console });
const J = (f) => JSON.parse(readFileSync(path.join(dir, f), 'utf8'));
const schemas = { 'scene-v1.json': J('scene.schema.json'), 'scene-diff-v1.json': J('scene-diff.schema.json') };

// JSON Schema 子集：type/const/enum/pattern/required/additionalProperties/properties/items/min|maxItems/minimum/maximum/maxLength/oneOf/allOf/if-then/$ref
function check(schema, v, p, root, errs) {
  if (schema.$ref) { const [file, ptr] = schema.$ref.split('#'), r = file ? schemas[file] : root; return check(ptr.split('/').slice(1).reduce((o, k) => o[k], r), v, p, r, errs); }
  if (schema.const !== undefined && v !== schema.const) return errs.push(`${p}: 应为 ${JSON.stringify(schema.const)}`);
  if (schema.enum && !schema.enum.includes(v)) return errs.push(`${p}: 不在枚举 ${JSON.stringify(schema.enum)} 内`);
  if (schema.type) {
    const t = [].concat(schema.type), ok = t.some(x => x === 'null' ? v === null : x === 'array' ? Array.isArray(v) : x === 'integer' ? Number.isInteger(v) : x === 'number' ? typeof v === 'number' : typeof v === x && v !== null && !Array.isArray(v));
    if (!ok) return errs.push(`${p}: 类型应为 ${t.join('|')}`);
  }
  if (typeof v === 'string') {
    if (schema.maxLength !== undefined && [...v].length > schema.maxLength) errs.push(`${p}: 超过 ${schema.maxLength} 字`);
    if (schema.pattern && !new RegExp(schema.pattern).test(v)) errs.push(`${p}: 不匹配 ${schema.pattern}`);
  }
  if (typeof v === 'number') {
    if (schema.minimum !== undefined && v < schema.minimum) errs.push(`${p}: 小于 ${schema.minimum}`);
    if (schema.maximum !== undefined && v > schema.maximum) errs.push(`${p}: 大于 ${schema.maximum}`);
  }
  if (Array.isArray(v)) {
    if (schema.maxItems !== undefined && v.length > schema.maxItems) errs.push(`${p}: 超过 ${schema.maxItems} 项`);
    if (schema.minItems !== undefined && v.length < schema.minItems) errs.push(`${p}: 少于 ${schema.minItems} 项`);
    if (schema.items) v.forEach((x, i) => check(schema.items, x, `${p}[${i}]`, root, errs));
  }
  if (v && typeof v === 'object' && !Array.isArray(v)) {
    for (const k of schema.required || []) if (!(k in v)) errs.push(`${p}: 缺少必填字段 ${k}`);
    if (schema.additionalProperties === false) for (const k in v) if (!(schema.properties && k in schema.properties)) errs.push(`${p}: 多余字段 ${k}`);
    for (const k in schema.properties || {}) if (k in v) check(schema.properties[k], v[k], `${p}.${k}`, root, errs);
  }
  if (schema.allOf) schema.allOf.forEach(s => check(s, v, p, root, errs));
  if (schema.oneOf) { const n = schema.oneOf.filter(s => { const e = []; check(s, v, p, root, e); return !e.length; }).length; if (n !== 1) errs.push(`${p}: oneOf 命中 ${n} 个分支，应为 1 个`); }
  if (schema.if) { const e = []; check(schema.if, v, p, root, e); if (!e.length && schema.then) check(schema.then, v, p, root, errs); }
}

const profile = J('profile.json').objects, fixed = J('framework.json').objects;
const sceneFiles = ['scene_01_study.json', 'scene_02_task.json', 'scene_03_night.json'];
const diff = J('diff_example.json'), bad = J('bad_example.json');
const mem = new Set([...profile, ...fixed, ...sceneFiles.flatMap(f => J(f).objects), ...diff.ops.filter(o => o.object).map(o => o.object)].filter(o => o.memory).map(o => o.memory.id));
let fail = 0;
const ok = (cond, msg) => { console.log((cond ? '  ✓ ' : '  ✗ ') + msg); if (!cond) fail++; };
const detail = (list) => list.length ? '\n      ' + list.join('\n      ') : '';

for (const f of sceneFiles) {
  const s = J(f), r = Y.validateScene(Y.compose(s, profile, fixed), mem), fp = Y.fixPalette(s.palette, () => {});
  console.log(f);
  ok(r.scene && !r.report.length && ['main', 'secondary', 'accent', 'wall', 'floor'].every(k => fp[k] === s.palette[k]) && fp.light.kelvin === s.palette.light.kelvin && fp.light.window === s.palette.light.window,
    `结构与语义校验全部通过：合成后 ${r.scene.objects.length} 个物件（框架层 ${fixed.length} + 画像层 ${profile.length} + 话题层 ${s.objects.length}），配色无需钳制`);
  const schemaErrs = []; check(schemas['scene-v1.json'], s, f, schemas['scene-v1.json'], schemaErrs);
  ok(!schemaErrs.length, 'JSON Schema 校验通过' + detail(schemaErrs));
  if (r.report.length) console.log(detail(r.report.map(x => `${x.code} · ${x.msg}`)));
}

console.log('diff_example.json');
{
  const e = [], base = Y.validateScene(Y.compose(J('scene_01_study.json'), profile, fixed), mem).scene, d = Y.applyDiff(base, diff);
  check(schemas['scene-diff-v1.json'], diff, 'diff', schemas['scene-diff-v1.json'], e);
  ok(!e.length, 'JSON Schema 校验通过' + detail(e));
  ok(!d.error && d.scene.revision === base.revision + 1, `应用到 scene_01 后 revision = ${d.scene && d.scene.revision}` + (d.error ? '：' + d.error : ''));
  const r = Y.validateScene(d.scene, mem);
  ok(r.scene && !r.report.length, `应用后的场景仍通过语义校验（${r.scene.objects.length} 个物件）` + detail(r.report.map(x => `${x.code} · ${x.msg}`)));
  ok((Y.applyDiff(d.scene, diff).error || '').includes('base_revision'), '同一份 diff 再次应用被拒绝：' + Y.applyDiff(d.scene, diff).error);
  ok((Y.applyDiff(base, { ...diff, scene_id: 'scn_other' }).error || '').includes('scene_id'), 'scene_id 不符的 diff 被拒绝：' + Y.applyDiff(base, { ...diff, scene_id: 'scn_other' }).error);
  const half = Y.applyDiff(base, { ...diff, ops: [...diff.ops.slice(0, 2), { op: 'remove', id: 't_not_exist' }] });
  ok(!!half.error && half.scene === null, '中间一条 op 失败时整份 diff 不应用（原子性）：' + half.error);
}

console.log('bad_example.json（故意写错，预期被降级而不是崩溃）');
{
  const e = [], r = Y.validateScene(Y.compose(bad, profile, fixed), mem), box = r.scene.objects.find(o => o.asset === 'storage_box');
  check(schemas['scene-v1.json'], bad, 'bad', schemas['scene-v1.json'], e);
  ok(r.scene && r.report.length > 0, `Schema 报错 ${e.length} 条；语义降级 ${r.report.length} 条；仍渲染 ${r.scene.objects.length} 个物件，收纳箱 ${box.state.count} 条`);
  console.log(r.report.map(x => `      ${x.code} · ${x.msg}`).join('\n'));
  ok(Y.validateScene([], mem).scene === null, '顶层不是对象时返回 scene=null（框架保留上一场景）');
}
console.log(fail ? `\n有 ${fail} 项未通过` : '\n全部通过');
process.exit(fail ? 1 : 0);
