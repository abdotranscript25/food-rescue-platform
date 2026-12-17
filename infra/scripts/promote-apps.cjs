// Generate a reviewable Kustomize overlay. No cluster or registry access.
const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const yaml = require('js-yaml')
const apps = path.resolve(__dirname, '../../deploy/k8s/apps')
const read = file => fs.readFileSync(file, 'utf8')
const base = file => read(path.join(apps, 'base', file))
const docs = yaml.load(base('kustomization.yaml')).resources.flatMap(f => yaml.loadAll(base(f)))
const deployments = docs.filter(d => d.kind === 'Deployment')
const services = deployments.map(d => {
  const containers = d.spec.template.spec.containers
  assert.equal(containers.length, 1)
  const name = d.metadata.name === 'eureka-server' ? 'discovery-service' : d.metadata.name
  assert.equal(containers[0].image, 'registry.invalid/' + name + ':review-only')
  return name
})
assert.equal(deployments.length, 11)
assert.equal(new Set(services).size, 11)

function generate({origin, smtp, images}) {
  assert.equal(typeof origin, 'string')
  const url = new URL(origin)
  assert(url.protocol === 'https:' && origin === url.origin, 'Expected HTTPS origin without path')
  for (const host of [url.hostname, smtp]) {
    assert(typeof host === 'string' && host.length <= 253 &&
      /^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/.test(host) &&
      !host.endsWith('.invalid'), 'Expected a DNS hostname')
  }
  assert.deepEqual(Object.keys(images).sort(), [...services].sort(), 'Expected exactly 11 images')
  const settings = [
    ['api-gateway', 'CORS_ALLOWED_ORIGINS', origin],
    ['payment-service', 'APP_FRONTEND_URL', origin],
    ['notification-service', 'SPRING_MAIL_HOST', smtp]
  ]
  return {
    apiVersion: 'kustomize.config.k8s.io/v1beta1', kind: 'Kustomization',
    resources: ['../base'],
    replicas: deployments.map(d => ({name: d.metadata.name, count: 1})),
    images: services.map(name => {
      const ref = images[name]
      assert(typeof ref === 'string' && /^docker\.io\/abdo202\/[a-z0-9_-]+@sha256:[a-f0-9]{64}$/.test(ref),
        'Missing immutable Docker Hub image for ' + name)
      const [newName, digest] = ref.split('@')
      if (name !== 'frontend') assert.equal(newName, 'docker.io/abdo202/' + name)
      else assert(!services.slice().filter(s => s !== 'frontend').includes(newName.split('/').pop()))
      return {name: 'registry.invalid/' + name, newName, digest}
    }),
    patches: settings.map(([name, key, value]) => ({
      target: {kind: 'ConfigMap', name},
      patch: JSON.stringify([{op: 'replace', path: '/data/' + key, value}])
    }))
  }
}

if (require.main === module) {
  const file = process.argv[2]
  if (file === '--template') {
    console.log(JSON.stringify({origin: '', smtp: '', images: Object.fromEntries(services.map(s => [s, '']))}, null, 2))
  } else {
    assert(file, 'Provide a release JSON file or --template')
    const output = yaml.dump(generate(JSON.parse(read(file))), {lineWidth: -1})
    const dir = path.join(apps, 'recette')
    fs.mkdirSync(dir, {recursive: true})
    fs.writeFileSync(path.join(dir, 'kustomization.yaml'), output)
  }
}
module.exports = {generate, services}
