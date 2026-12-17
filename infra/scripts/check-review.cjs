// Contrôles hors cluster. Accepte aussi le rendu de kubectl kustomize en argument.
const yaml = require('js-yaml')
const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const read = p => fs.readFileSync(p, 'utf8')
function collect(dir) {
  const k = yaml.load(read(path.join(dir,'kustomization.yaml')))
  assert.equal(k.namespace,'foodrescue-app')
  return k.resources.flatMap(s => {
    const p = path.resolve(dir,s)
    return fs.statSync(p).isDirectory() ? collect(p) : yaml.loadAll(read(p))
  })
}
const rendered = process.argv[2]
const docs = rendered ? yaml.loadAll(read(rendered)) : collect(path.resolve(__dirname, '../../deploy/k8s/apps/review'))
const index = new Map()
for (const d of docs) {
  if(rendered) assert.equal(d.metadata.namespace,'foodrescue-app')
  const key = d.kind+'/'+d.metadata.name
  assert(!index.has(key),key)
  index.set(key,d)
}
assert.equal(index.size,34)
const pvc = index.get('PersistentVolumeClaim/product-uploads')
assert.equal(pvc.metadata.namespace,'foodrescue-app')
assert.equal(pvc.metadata.annotations['argocd.argoproj.io/sync-options'],'Prune=false,Delete=false')
assert.equal(pvc.spec.storageClassName,'local-path')
assert.deepEqual(pvc.spec.accessModes,['ReadWriteOnce'])
assert.equal(pvc.spec.resources.requests.storage,'2Gi')
const ports = {'eureka-server':8761,'api-gateway':8080,frontend:8080}
for(const [i,id] of 'offer reservation auth user notification payment product delivery'.split(' ').entries()) ports[id+'-service']=8081+i
let mem=0, cpu=0, db=0, mq=0, clients=0
for(const [name,port] of Object.entries(ports)){
  const dep=index.get('Deployment/'+name).spec
  assert.equal(dep.replicas,0)
  const pod=dep.template.spec, c=pod.containers[0]
  const svc=index.get('Service/'+name).spec
  assert.equal(svc.type,'ClusterIP')
  assert.deepEqual(svc.selector,dep.selector.matchLabels)
  for(const [k,v] of Object.entries(svc.selector)) assert.equal(dep.template.metadata.labels[k],v)
  assert.equal(svc.ports[0].port,port)
  assert.equal(svc.ports[0].targetPort,c.ports[0].name)
  assert.equal(c.ports[0].containerPort,port)
  assert.equal(pod.nodeSelector['foodrescue/role'],'app')
  assert.equal(pod.automountServiceAccountToken,false)
  assert(pod.securityContext.runAsNonRoot && c.securityContext.readOnlyRootFilesystem)
  assert.match(c.image,/^registry\.invalid\/.+:review-only$/)
  for(const p of [c.startupProbe,c.readinessProbe,c.livenessProbe]) assert.equal((p.tcpSocket||p.httpGet).port,'http')
  for(const e of c.env||[]) assert.deepEqual(e,{name:e.name,valueFrom:{secretKeyRef:{name:name+'-runtime',key:e.name}}})
  mem+=parseInt(c.resources.requests.memory)
  cpu+=parseInt(c.resources.requests.cpu)
  if(name==='frontend') continue
  const data=index.get('ConfigMap/'+c.envFrom[0].configMapRef.name).data
  for(const [key,value] of Object.entries(data)){
    assert.equal(typeof value,'string')
    assert(!/PASSWORD|SECRET|TOKEN|KEY/.test(key))
  }
  if(name!=='eureka-server'){
    assert.equal(data.EUREKA_CLIENT_SERVICEURL_DEFAULTZONE,'http://eureka-server:8761/eureka/')
    clients++
  }
  if(data.SPRING_DATASOURCE_URL){
    assert.equal(data.SPRING_DATASOURCE_URL,'jdbc:postgresql://postgres.foodrescue-infra.svc.cluster.local:5432/foodrescue_'+data.SPRING_DATASOURCE_USERNAME.slice(4))
    db++
  }
  if(data.SPRING_RABBITMQ_HOST){
    assert.equal(data.SPRING_RABBITMQ_HOST,'rabbitmq.foodrescue-infra.svc.cluster.local')
    mq++
  }
  if(name==='product-service'){
    assert.equal(dep.strategy.type,'Recreate')
    assert.equal(pod.volumes.find(v=>v.name==='uploads').persistentVolumeClaim.claimName,'product-uploads')
    assert.equal(c.volumeMounts.find(v=>v.name==='uploads').mountPath,'/app/uploads')
  }
}
assert.deepEqual([clients,db,mq],[9,7,5])
const ingress=index.get('Ingress/foodrescue-internal').spec
assert.equal(ingress.ingressClassName,'traefik-internal')
assert.deepEqual(ingress.rules[0].http.paths.map(p=>[p.path,p.backend.service.name,p.backend.service.port.number]),[['/api','api-gateway',8080],['/','frontend',8080]])
console.log('OK',rendered?'rendu':'sources',docs.length,'objets, 11 applications, Eureka',clients,'DB',db,'AMQP',mq,'requests',mem+'Mi',cpu+'m')
