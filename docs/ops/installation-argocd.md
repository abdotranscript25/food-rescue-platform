# Installation d'Argo CD sur le cluster (SCRUM-77)

Argo CD applique dans le cluster ce qui est décrit dans Git (configuration de l'application : `deploy/k8s/argocd/`,
SCRUM-60). Ce document décrit son installation, faite une seule fois par l'administrateur du cluster sur k3s-1 :
les kubeconfig limités de l'équipe (SCRUM-72) ne permettent pas de créer des CRD ni le namespace `argocd`.

## 1. Choix retenus

| Point | Choix | Raison |
|---|---|---|
| Version | Argo CD v3.6.7, manifests épinglés par SHA de commit, images par digest | Installation reproductible, aucun tag modifiable |
| Mode d'installation | `namespace-install.yaml` + CRD | Aucun ClusterRole. `install.yaml` donne au contrôleur `*` sur tout le cluster (équivalent cluster-admin) |
| Droits sur l'application | Role dans `foodrescue-app` uniquement (`deploy/k8s/security/rbac/argocd-foodrescue-app.yaml`) | Argo CD ne peut toucher ni `foodrescue-infra`, ni les Secrets, ni le RBAC |
| Cluster de destination | `in-cluster` limité à `foodrescue-app`, sans ressources de cluster (`infra/argocd/cluster-in-cluster.yaml`) | Aucun jeton stocké : Argo CD utilise le ServiceAccount de son pod |
| Pod Security | namespace `argocd` en `restricted` | Tous les conteneurs Argo CD sont compatibles |
| Placement | k3s-1 (`foodrescue/role=infra`) | Les jetons d'Argo CD restent sur le nœud de l'administrateur |
| Exposition | Service ClusterIP, accès par `kubectl port-forward` | Aucune interface exposée sur le réseau |
| Comptes | `admin` désactivé ; comptes nominatifs `mounir` (administrateur), `hiba` (consulter et synchroniser le projet `foodrescue-app`) et `malak` (consulter seulement) ; rôle par défaut vide | Traçabilité et moindre privilège |
| Composants | Dex, notifications et ApplicationSet arrêtés (0 réplique) ; Helm et Jsonnet désactivés ; `exec` désactivé | Surface d'attaque réduite |
| Projet `default` | verrouillé (aucune source, aucune destination) | Toute Application passe par le projet `foodrescue-app` |
| Accès au dépôt | dépôt public, aucun identifiant | Aucun secret de dépôt à gérer |

Fichiers :

```
infra/argocd/crds/kustomization.yaml          # CRD (Application, ApplicationSet, AppProject)
infra/argocd/kustomization.yaml               # installation + configuration
infra/argocd/namespace.yaml                   # namespace argocd (Pod Security restricted)
infra/argocd/cluster-in-cluster.yaml          # destination limitée à foodrescue-app
infra/argocd/appproject-default.yaml          # projet default verrouillé
deploy/k8s/security/rbac/argocd-foodrescue-app.yaml   # droits d'Argo CD dans foodrescue-app
deploy/k8s/security/policies/services-internes.yaml   # Services ClusterIP uniquement (pas de NodePort/LoadBalancer)
```

## 2. Installation (sur k3s-1, kubeconfig administrateur)

Prérequis : dépôt à jour sur k3s-1, namespace `foodrescue-app` existant, nœud k3s-1 étiqueté `foodrescue/role=infra`.

```bash
# Ressources disponibles sur k3s-1 (Argo CD consomme environ 0,5 à 1 Go de RAM)
free -h
kubectl get nodes -L foodrescue/role

# 1. Contrôle du rendu : aucun ClusterRole, 4 pods actifs attendus
kubectl kustomize infra/argocd | grep -E '^kind: Cluster' || echo "aucune ressource de cluster"

# 2. CRD (server-side : les CRD d'Argo CD dépassent la taille d'annotation de l'apply classique)
kubectl apply --server-side --force-conflicts -k infra/argocd/crds
kubectl get crd | grep argoproj.io

# 3. Namespace, puis test à blanc côté serveur (affiche les éventuels avertissements Pod Security)
kubectl apply --server-side -f infra/argocd/namespace.yaml
kubectl apply --server-side --force-conflicts --dry-run=server -k infra/argocd

# 4. Installation, puis droits dans foodrescue-app
kubectl apply --server-side --force-conflicts -k infra/argocd
kubectl apply -f deploy/k8s/security/rbac/argocd-foodrescue-app.yaml

# 5. Vérification : 4 pods Running sur k3s-1, Service argocd-server en ClusterIP
kubectl -n argocd rollout status statefulset/argocd-application-controller --timeout=300s
kubectl -n argocd rollout status deployment/argocd-server --timeout=300s
kubectl -n argocd get pods -o wide
kubectl -n argocd get svc argocd-server
```

### Services internes uniquement (politique d'admission)

Argo CD et les comptes OPS peuvent créer des Services dans `foodrescue-app`. Un Service `NodePort` ou
`LoadBalancer` ouvrirait un port sur toutes les adresses des nœuds (réseau local compris) en contournant le WAF.
La politique `deploy/k8s/security/policies/services-internes.yaml` (ValidatingAdmissionPolicy) n'accepte que des
Services `ClusterIP` sans `externalIPs` dans `foodrescue-app` et `foodrescue-infra`, quel que soit l'auteur.

```bash
# Avant : aucun Service existant ne doit être NodePort / LoadBalancer
kubectl get svc -A | grep -E 'NodePort|LoadBalancer' || echo "aucun Service exposé"
kubectl apply -f deploy/k8s/security/policies/services-internes.yaml
kubectl get validatingadmissionpolicy,validatingadmissionpolicybinding
sleep 10   # la politique met quelques secondes à être chargée : tester trop tôt la laisse passer
```

## 3. CLI Argo CD et comptes

```bash
# CLI de la même version, vérifiée par somme de contrôle
cd /tmp
curl -fsSLO https://github.com/argoproj/argo-cd/releases/download/v3.6.7/argocd-linux-amd64
curl -fsSLO https://github.com/argoproj/argo-cd/releases/download/v3.6.7/cli_checksums.txt
grep ' argocd-linux-amd64$' cli_checksums.txt | sha256sum -c -
sudo install -m 0755 argocd-linux-amd64 /usr/local/bin/argocd
rm -f argocd-linux-amd64 cli_checksums.txt
argocd version --client --short
```

Mot de passe d'un compte : seule son empreinte bcrypt est stockée, dans le Secret `argocd-secret` du cluster
(jamais dans Git). Le mot de passe est saisi sans écho et n'apparaît pas dans l'historique du shell.

```bash
COMPTE=mounir    # puis COMPTE=hiba, COMPTE=malak (mot de passe provisoire, transmis hors Git et hors messagerie publique)
read -rs -p "Mot de passe Argo CD pour $COMPTE : " MDP; echo
HASH=$(argocd account bcrypt --password "$MDP"); unset MDP
kubectl -n argocd patch secret argocd-secret --type merge \
  -p "{\"stringData\":{\"accounts.$COMPTE.password\":\"$HASH\",\"accounts.$COMPTE.passwordMtime\":\"$(date -u +%FT%TZ)\"}}"
unset HASH

# Le compte admin est désactivé : son mot de passe initial ne sert à rien, on le supprime sans l'afficher
kubectl -n argocd delete secret argocd-initial-admin-secret --ignore-not-found
```

## 4. Accès à Argo CD

Tunnel local en arrière-plan (un seul terminal suffit) :

```bash
kubectl -n argocd port-forward svc/argocd-server 8080:443 >/tmp/pf-argocd.log 2>&1 &
sleep 3
# --insecure : certificat auto-signé d'Argo CD, accès local uniquement
argocd login localhost:8080 --insecure --username mounir
argocd account get-user-info
argocd cluster list     # in-cluster, « (1 namespaces) » : foodrescue-app uniquement
argocd proj list        # default (verrouillé), puis foodrescue-app après l'étape de SCRUM-60
argocd logout localhost:8080   # répondre y à « Proceed insecurely » (certificat auto-signé)
kill %1                        # ferme le tunnel
```

Accès de Hiba (le temps d'une session, uniquement sur l'adresse Tailscale de k3s-1) :

```bash
kubectl -n argocd port-forward --address "$(tailscale ip -4 | head -n1)" svc/argocd-server 8080:443
# Hiba, depuis k3s-2 : argocd login <IP Tailscale de k3s-1>:8080 --insecure --username hiba
#                      argocd account update-password   (remplace le mot de passe provisoire)
```

## 5. Tests de refus (à joindre au ticket)

```bash
CTRL=system:serviceaccount:argocd:argocd-application-controller
kubectl auth can-i create deployments -n foodrescue-app --as=$CTRL               # yes
kubectl auth can-i create persistentvolumeclaims -n foodrescue-app --as=$CTRL    # yes
kubectl auth can-i delete persistentvolumeclaims -n foodrescue-app --as=$CTRL    # no
kubectl auth can-i get secrets -n foodrescue-app --as=$CTRL                      # no
kubectl auth can-i create rolebindings -n foodrescue-app --as=$CTRL              # no
kubectl auth can-i create deployments -n foodrescue-infra --as=$CTRL             # no
kubectl auth can-i create clusterrolebindings --as=$CTRL                         # no
kubectl auth can-i list nodes --as=$CTRL                                         # no

SRV=system:serviceaccount:argocd:argocd-server
kubectl auth can-i delete deployments -n foodrescue-app --as=$SRV                # no
kubectl auth can-i create pods/exec -n foodrescue-app --as=$SRV                  # no
kubectl auth can-i get secrets -n foodrescue-app --as=$SRV                       # no

# Exposition réseau : NodePort / LoadBalancer refusés, ClusterIP accepté (test à blanc côté serveur)
kubectl -n foodrescue-app create service nodeport test-expo --tcp=80:8080 --dry-run=server --as=$CTRL                 # refusé
kubectl -n foodrescue-app create service loadbalancer test-expo --tcp=80:8080 --dry-run=server \
  --as=system:serviceaccount:foodrescue-access:ops-hiba                                                                # refusé
kubectl -n foodrescue-app create service clusterip test-interne --tcp=80:8080 --dry-run=server --as=$CTRL            # accepté

# Compte admin désactivé : la connexion doit échouer (tunnel de la section 4 ouvert)
argocd login localhost:8080 --insecure --username admin --password refus-attendu

# Après la première synchronisation de SCRUM-60 : aucune erreur de droits inattendue
kubectl -n argocd logs statefulset/argocd-application-controller | grep -i forbidden
```

## 6. Mise à jour et désinstallation

- **Mise à jour** : remplacer le SHA de commit (CRD et `namespace-install.yaml`) et les digests des images dans
  `infra/argocd/`, relire les notes de version, faire relire la PR, puis rejouer les étapes 2 et 5.
- **Désinstallation** : `kubectl delete -k infra/argocd`, `kubectl delete -f deploy/k8s/security/rbac/argocd-foodrescue-app.yaml`,
  puis `kubectl delete -k infra/argocd/crds`. Les applications déjà déployées dans `foodrescue-app` restent en place.

## 7. Risques connus

- Toute fusion sur `main` qui modifie `deploy/k8s/apps/recette` (ou `base`) sera appliquée par Argo CD dès que la
  synchronisation automatique sera activée : la protection de la branche `main` et la relecture des PR sont la
  première barrière.
- Un Deployment fusionné peut utiliser les Secrets de `foodrescue-app` : c'est le fonctionnement normal des
  applications. Pod Security `restricted` empêche toute sortie vers le nœud.
- Une overlay Kustomize peut référencer une ressource distante (URL) : l'AppProject ne contrôle que le dépôt de
  l'Application, pas ces URL. La relecture des PR doit refuser toute ressource distante dans `deploy/k8s/apps`.
- `argocd-server` est joignable depuis les autres pods du cluster tant que les NetworkPolicies « default deny »
  (SCRUM-36) ne sont pas en place ; l'authentification reste obligatoire (aucun accès anonyme).
