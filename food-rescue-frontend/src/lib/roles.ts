// Le backend renvoie parfois "CONSUMER", parfois "ROLE_CONSUMER" : on compare toujours sans le préfixe.
export function normalizeRole(role?: string | null): string {
  return (role ?? '').replace(/^ROLE_/, '').toUpperCase();
}

export function hasRole(role: string | null | undefined, ...allowed: string[]): boolean {
  const current = normalizeRole(role);
  return allowed.some((r) => normalizeRole(r) === current);
}

export function roleLabel(role?: string | null): string {
  switch (normalizeRole(role)) {
    case 'CONSUMER': return 'Client';
    case 'MERCHANT': return 'Commerçant';
    case 'DRIVER': return 'Livreur';
    case 'ADMIN': return 'Administrateur';
    default: return 'Utilisateur';
  }
}
