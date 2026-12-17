const assert = require('node:assert/strict')
const fs = require('node:fs')
const yaml = require('js-yaml')
const {generate, services} = require('./promote-apps.cjs')
const read = file => fs.readFileSync(file, 'utf8')
const [release, rendered] = process.argv.slice(2)
if (!release) {
  // Synthetic references stay in memory.
  const input = {origin: 'https://app.example.org', smtp: 'smtp.example.org',
    images: Object.fromEntries(services.map(s => [s, 'docker.io/abdo202/' + s + '@sha256:' + 'a'.repeat(64)]))}
  const k = generate(input)
  assert.equal(k.images.length, 11)
  assert.equal(k.patches.length, 3)
  assert(k.replicas.some(r => r.name === 'eureka-server' && r.count === 1))
  for (const change of [
    x => delete x.images.frontend,
    x => { x.images.frontend = 'docker.io/abdo202/frontend:latest' },
    x => { x.images['product-service'] = x.images['auth-service'] },
    x => { x.origin = 'https://foodrescue.invalid' },
    x => { x.smtp = 'smtp-test.invalid' }
  ]) {
    const bad = structuredClone(input)
    change(bad)
    assert.throws(() => generate(bad))
  }
  console.log('OK generation and 5 rejection cases')
} else {
  const input = JSON.parse(read(release))
  const expected = generate(input)
  const raw = read(rendered)
  assert(!/\.invalid|review-only|:latest\b/.test(raw))
  const docs = yaml.loadAll(raw).filter(Boolean)
  assert.equal(docs.length, 33)
  const objects = new Map(docs.map(d => [d.kind + '/' + d.metadata.name, d]))
  assert.equal(objects.size, docs.length)
  assert(docs.every(d => d.metadata.namespace === 'foodrescue-app'))
  for (const {name} of expected.replicas) {
    const spec = objects.get('Deployment/' + name).spec
    assert.equal(spec.replicas, 1)
    const key = name === 'eureka-server' ? 'discovery-service' : name
    assert.deepEqual(spec.template.spec.containers.map(c => c.image), [input.images[key]])
    assert.equal(objects.get('Service/' + name).spec.type, 'ClusterIP')
    if (name !== 'frontend') assert(objects.has('ConfigMap/' + name))
  }
  for (const {target, patch} of expected.patches) {
    const [op] = JSON.parse(patch)
    assert.equal(objects.get('ConfigMap/' + target.name).data[op.path.split('/')[2]], op.value)
  }
  const pvc = objects.get('PersistentVolumeClaim/product-uploads')
  assert.equal(pvc.metadata.annotations['argocd.argoproj.io/sync-options'], 'Prune=false,Delete=false')
  console.log('OK 33 objects, 11 immutable images, protected PVC')
}
