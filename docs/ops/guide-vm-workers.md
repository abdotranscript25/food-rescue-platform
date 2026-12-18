# Guide d'installation des VM workers k3s-2 et k3s-3 (SCRUM-72)

Ce guide s'adresse aux membres OPS qui préparent une VM worker (agent K3s) :

| Nœud | Responsable | Rôle |
|---|---|---|
| `k3s-1` | Mounir | server (plan de contrôle, PostgreSQL, RabbitMQ) : **déjà installé** |
| `k3s-2` | Hiba | agent : microservices et frontend |
| `k3s-3` | Malak | agent : microservices et frontend |

Les agents ne font tourner que des pods. Ils n'ont besoin ni de Docker, ni de Helm, ni de kubectl, ni de Cilium installé à la main :
Cilium s'installe tout seul sur chaque nouveau nœud (DaemonSet), et les images sont téléchargées depuis Docker Hub.

## 1. Ce que la VM doit avoir

| Élément | Minimum | Recommandé | Pourquoi |
|---|---|---|---|
| Système | Ubuntu Server 24.04 LTS (64 bits) | idem | Même système que k3s-1 |
| Processeur | 2 vCPU | 4 vCPU | ~5 microservices Spring Boot par agent |
| Mémoire | 4 Go | 6 à 8 Go | Chaque service Java consomme 300 à 600 Mo |
| Disque | 30 Go | 40 Go | Images des services et du frontend, journaux |
| Réseau | accès Internet | idem | Tailscale, installation de K3s, téléchargement des images Docker Hub |
| Nom de la machine | `k3s-2` ou `k3s-3` | idem | Doit être unique dans le cluster |

Mode réseau de la VM (VirtualBox / VMware) : **NAT** ou **pont (bridged)**, peu importe : la communication entre nœuds passe par Tailscale.

Ne pas cloner la VM de k3s-1. Si une VM est clonée malgré tout, régénérer son identifiant avant toute autre étape :
```bash
sudo rm -f /etc/machine-id && sudo systemd-machine-id-setup
```

## 2. Préparer le système

Pendant l'installation d'Ubuntu, cocher **Install OpenSSH server**. Puis, sur la VM :
```bash
sudo hostnamectl set-hostname k3s-2          # k3s-3 pour Malak
sudo apt update && sudo apt -y upgrade
sudo apt install -y curl git
timedatectl                                   # "System clock synchronized: yes" attendu
```
Une horloge désynchronisée empêche le nœud de rejoindre le cluster (certificats refusés).

## 3. Rejoindre le réseau Tailscale

1. **Mounir** invite la personne dans le tailnet : https://login.tailscale.com/admin/users > *Invite users*.
2. La personne accepte l'invitation avec son compte.
3. Sur la VM :
   ```bash
   curl -fsSL https://tailscale.com/install.sh | sh
   sudo tailscale up --hostname=k3s-2         # k3s-3 pour Malak
   ```
   Ouvrir le lien affiché dans le navigateur et se connecter avec le compte invité.
4. Vérifier :
   ```bash
   tailscale ip -4                            # IP en 100.x.y.z
   tailscale status                           # k3s-1 doit apparaître
   tailscale ping <IP_TAILSCALE_DE_K3S_1>     # "pong from k3s-1" attendu
   ```

La VM doit être **dans le même tailnet** que k3s-1 : un nœud simplement « partagé » ne suffit pas,
car les nœuds doivent se joindre dans les deux sens.

Si le pare-feu `ufw` est actif (`sudo ufw status`) :
```bash
sudo ufw allow in on tailscale0
```

## 4. Ce que Mounir doit transmettre

| Information | Commande sur k3s-1 | Transmission |
|---|---|---|
| IP Tailscale de k3s-1 | `tailscale ip -4` | libre |
| Version de K3s | `kubectl get nodes` (colonne VERSION, ex. `v1.37.3+k3s1`) | libre |
| Jeton du cluster | `sudo cat /var/lib/rancher/k3s/server/node-token` | **canal privé uniquement**, jamais dans Git, Jira ou un groupe |

## 5. Rejoindre le cluster K3s

```bash
git clone https://github.com/abdotranscript25/food-rescue-platform.git
cd food-rescue-platform
chmod +x infra/scripts/join-agent.sh
./infra/scripts/join-agent.sh k3s-2 <IP_TAILSCALE_DE_K3S_1> <VERSION_K3S>
```
Exemple : `./infra/scripts/join-agent.sh k3s-2 100.64.0.1 v1.37.3+k3s1`

Le script :
- vérifie que Tailscale est connecté et que k3s-1 répond sur le port 6443 ;
- demande le jeton **sans l'afficher** ;
- écrit `/etc/rancher/k3s/config.yaml` (droits 600) à partir de `infra/k3s/config-agent.yaml.example` :
  nom du nœud, IP Tailscale, label `foodrescue/role=app` (pas de `disable-kube-proxy` : option du server
  uniquement, transmise aux agents ; l'ajouter sur un agent le fait redémarrer en boucle) ;
- installe l'agent K3s dans la version demandée.

Vérifier sur l'agent :
```bash
sudo systemctl status k3s-agent --no-pager   # "active (running)" attendu
```

## 6. Vérification par Mounir (sur k3s-1)

```bash
kubectl get nodes -o wide
kubectl get nodes --show-labels | grep foodrescue
kubectl -n kube-system get pods -o wide | grep cilium
cilium status
```
Résultat attendu :
- `k3s-2` (et `k3s-3`) en `Ready`, avec leur IP Tailscale en `INTERNAL-IP` et le label `foodrescue/role=app` ;
- un pod `cilium-xxxxx` en `Running` sur chaque nœud ;
- `cilium status` : tout au vert.

Le nouveau nœud reste `NotReady` 1 à 3 minutes, le temps que Cilium s'y installe.

## 7. En cas de problème

| Symptôme | Où regarder | Cause probable |
|---|---|---|
| Le script s'arrête : « server injoignable » | `tailscale status`, `tailscale ping` | VM pas dans le même tailnet, Tailscale déconnecté |
| `k3s-agent` redémarre en boucle | `sudo journalctl -u k3s-agent -n 50 --no-pager` | jeton incorrect, version différente du server, horloge désynchronisée |
| Le nœud n'apparaît pas | idem | nom déjà utilisé par un autre nœud, VM clonée sans nouveau machine-id |
| Le nœud reste `NotReady` | `kubectl -n kube-system get pods -o wide` sur k3s-1 | pod Cilium du nœud en erreur (`kubectl -n kube-system logs <pod> -c cilium-agent`) |
| Nœud `Ready` mais `kubectl logs` en `TLS handshake timeout`, trafic Tailscale de plusieurs Go | `tailscale status` sur k3s-1 : pair en `direct 10.42.x.y` | Boucle Tailscale ↔ Cilium : lancer `./infra/scripts/install-garde-tailscale.sh` sur chaque nœud |
| Pods d'un namespace avec règle DNS Cilium (`rules.dns`) : DNS en `timed out` ; règles HTTP L7 sans réponse | `sysctl net.ipv4.conf.all.src_valid_mark` sur le nœud du pod : `1` | Tailscale a activé `src_valid_mark` : lancer `./infra/scripts/install-garde-tailscale.sh` (détails : `installation-cluster.md`, « Garde src_valid_mark ») |
| Un pod ne démarre pas : `ImagePullBackOff` | `kubectl describe pod ...` | pas d'accès Internet, ou dépôt Docker Hub privé |

Recommencer proprement :
```bash
sudo /usr/local/bin/k3s-agent-uninstall.sh     # sur l'agent
kubectl delete node k3s-2                       # sur k3s-1
```
Puis reprendre à l'étape 5.

## 8. À ne jamais faire

- Écrire le jeton du cluster, une clé Tailscale ou un mot de passe dans Git, Jira ou une conversation de groupe.
- Copier `/etc/rancher/k3s/config.yaml` d'un agent ailleurs : il contient le jeton.
- Installer K3s en mode server sur k3s-2 ou k3s-3 : seul k3s-1 est server.

## 9. Preuves à joindre à SCRUM-72

- Sortie de `kubectl get nodes -o wide` montrant les 3 nœuds `Ready` avec leurs IP Tailscale.
- Sortie de `tailscale status` sur chaque VM.
- Sortie de `cilium status` après l'arrivée des agents.
